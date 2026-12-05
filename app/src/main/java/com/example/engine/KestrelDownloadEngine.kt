package com.example.engine

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.webkit.CookieManager
import com.example.data.local.BrowserDao
import com.example.data.local.DownloadEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.coroutineContext

enum class DownloadMode {
    DIRECT,
    HLS_STREAM,
    DASH_STREAM,
    AUDIO_EXTRACT
}

class KestrelDownloadEngine(
    private val context: Context,
    private val dao: BrowserDao,
    private val scope: CoroutineScope
) {
    private val downloadsDir = File(context.applicationContext.filesDir, "kestrel_downloads").apply { mkdirs() }
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pausedIds = ConcurrentHashMap.newKeySet<String>()
    private val cancelledIds = ConcurrentHashMap.newKeySet<String>()
    private val refererByDownloadId = ConcurrentHashMap<String, String>()
    private val refererByUrl = ConcurrentHashMap<String, String>()

    fun getLocalDownloadFile(fileName: String): File {
        val safeName = sanitizeFileName(fileName)
        return File(downloadsDir, safeName)
    }

    suspend fun findDuplicateByName(fileName: String): DownloadEntity? {
        val clean = sanitizeFileName(fileName)
        return dao.findDownloadByFileName(clean)
    }

    fun buildUniqueFileName(desiredName: String): String {
        val clean = sanitizeFileName(desiredName)
        val dotIdx = clean.lastIndexOf('.')
        val stem = if (dotIdx > 0) clean.substring(0, dotIdx) else clean
        val ext = if (dotIdx > 0) clean.substring(dotIdx) else ""
        var candidate = clean
        var index = 1
        while (File(downloadsDir, candidate).exists()) {
            candidate = "${stem}_($index)$ext"
            index++
        }
        return candidate
    }

    fun startDownload(
        url: String,
        requestedFileName: String,
        mimeType: String,
        mode: DownloadMode = DownloadMode.DIRECT,
        safTreeUri: String = "",
        speedLimitKbps: Int = 0,
        overwriteExisting: Boolean = false,
        refererUrl: String = ""
    ): String {
        val id = "dl_${UUID.randomUUID().toString().take(12)}"
        val sanitized = sanitizeFileName(requestedFileName)
        val finalName = when {
            mode == DownloadMode.AUDIO_EXTRACT && !sanitized.endsWith(".m4a", true) && !sanitized.endsWith(".mp3", true) ->
                sanitized.substringBeforeLast('.') + ".m4a"
            mode == DownloadMode.HLS_STREAM && sanitized.endsWith(".m3u8", true) ->
                sanitized.substringBeforeLast('.') + ".ts"
            mode == DownloadMode.DASH_STREAM && sanitized.endsWith(".mpd", true) ->
                sanitized.substringBeforeLast('.') + ".mp4"
            else -> sanitized
        }
        val targetFile = File(downloadsDir, finalName)
        if (overwriteExisting && targetFile.exists()) {
            targetFile.delete()
        }
        val effectiveMime = when (mode) {
            DownloadMode.AUDIO_EXTRACT -> "audio/mp4"
            DownloadMode.HLS_STREAM -> "video/mp2t"
            DownloadMode.DASH_STREAM -> "video/mp4"
            else -> mimeType.ifBlank { guessMimeFromName(finalName) }
        }
        val category = classifyCategory(finalName, effectiveMime)
        val effectiveUrl = if ((mode == DownloadMode.DIRECT || mode == DownloadMode.AUDIO_EXTRACT) &&
            url.lowercase().contains("/videoplayback") &&
            url.lowercase().contains("range=")
        ) {
            stripRangeQueryParams(url)
        } else {
            url
        }

        if (refererUrl.isNotBlank()) {
            refererByDownloadId[id] = refererUrl
            refererByUrl[effectiveUrl] = refererUrl
            refererByUrl[url] = refererUrl
        }

        val entity = DownloadEntity(
            id = id,
            systemDownloadId = -1L,
            fileName = finalName,
            url = effectiveUrl,
            mimeType = effectiveMime,
            sizeBytes = 0L,
            status = "EN COURS",
            category = category,
            progressPercent = 0,
            downloadedBytes = 0L,
            speedBytesPerSec = 0L,
            localFilePath = targetFile.absolutePath,
            safTreeUri = safTreeUri,
            createdAt = System.currentTimeMillis()
        )

        pausedIds.remove(id)
        cancelledIds.remove(id)

        val job = scope.launch(Dispatchers.IO) {
            dao.upsertDownload(entity)
            runDownloadTask(
                entity = entity,
                targetFile = targetFile,
                mode = mode,
                safTreeUri = safTreeUri,
                speedLimitKbps = speedLimitKbps,
                isResume = false,
                refererUrl = refererUrl
            )
        }
        activeJobs[id] = job
        return id
    }

    fun pauseDownload(id: String) {
        pausedIds.add(id)
        activeJobs.remove(id)?.cancel()
        scope.launch(Dispatchers.IO) {
            dao.updateDownloadStatus(id, "EN PAUSE")
        }
    }

    fun resumeDownload(entity: DownloadEntity, safTreeUri: String, speedLimitKbps: Int) {
        if (activeJobs.containsKey(entity.id)) return
        pausedIds.remove(entity.id)
        cancelledIds.remove(entity.id)
        val targetFile = if (entity.localFilePath.isNotBlank()) {
            File(entity.localFilePath)
        } else {
            File(downloadsDir, sanitizeFileName(entity.fileName))
        }
        val mode = when {
            entity.url.contains(".m3u8", ignoreCase = true) -> DownloadMode.HLS_STREAM
            entity.url.contains(".mpd", ignoreCase = true) -> DownloadMode.DASH_STREAM
            entity.mimeType == "audio/mp4" && !entity.url.endsWith(".m4a", true) -> DownloadMode.AUDIO_EXTRACT
            else -> DownloadMode.DIRECT
        }
        val ref = refererByDownloadId[entity.id] ?: refererByUrl[entity.url].orEmpty()
        val job = scope.launch(Dispatchers.IO) {
            dao.updateDownloadStatus(entity.id, "EN COURS")
            runDownloadTask(
                entity = entity,
                targetFile = targetFile,
                mode = mode,
                safTreeUri = safTreeUri.ifBlank { entity.safTreeUri },
                speedLimitKbps = speedLimitKbps,
                isResume = true,
                refererUrl = ref
            )
        }
        activeJobs[entity.id] = job
    }

    fun cancelDownload(id: String, localFilePath: String) {
        cancelledIds.add(id)
        pausedIds.remove(id)
        refererByDownloadId.remove(id)
        activeJobs.remove(id)?.cancel()
        scope.launch(Dispatchers.IO) {
            if (localFilePath.isNotBlank()) {
                runCatching { File(localFilePath).delete() }
            }
            dao.updateDownloadStatus(id, "ANNULÉ")
        }
    }

    private suspend fun runDownloadTask(
        entity: DownloadEntity,
        targetFile: File,
        mode: DownloadMode,
        safTreeUri: String,
        speedLimitKbps: Int,
        isResume: Boolean,
        refererUrl: String
    ) {
        try {
            targetFile.parentFile?.mkdirs()
            when (mode) {
                DownloadMode.HLS_STREAM -> downloadHlsPlaylist(entity, targetFile, speedLimitKbps, refererUrl)
                DownloadMode.DASH_STREAM -> downloadDashManifest(entity, targetFile, speedLimitKbps, refererUrl)
                DownloadMode.AUDIO_EXTRACT -> downloadAndExtractAudio(entity, targetFile, speedLimitKbps, refererUrl)
                DownloadMode.DIRECT -> downloadDirectResumable(entity, targetFile, speedLimitKbps, isResume, refererUrl)
            }

            if (pausedIds.contains(entity.id) || cancelledIds.contains(entity.id)) return

            if (safTreeUri.isNotBlank() && targetFile.exists()) {
                exportFileToSafTree(safTreeUri, targetFile, entity.mimeType)
            }

            val finalBytes = targetFile.length()
            dao.updateDownloadProgress(
                id = entity.id,
                status = "TERMINÉ",
                progress = 100,
                downloaded = finalBytes,
                total = finalBytes,
                speedBps = 0L,
                localPath = targetFile.absolutePath
            )
        } catch (ce: CancellationException) {
            if (pausedIds.contains(entity.id)) {
                val currBytes = if (targetFile.exists()) targetFile.length() else 0L
                val pct = if (entity.sizeBytes > 0L) ((currBytes * 100L) / entity.sizeBytes).toInt().coerceIn(0, 99) else entity.progressPercent
                dao.updateDownloadProgress(
                    id = entity.id,
                    status = "EN PAUSE",
                    progress = pct,
                    downloaded = currBytes,
                    total = entity.sizeBytes,
                    speedBps = 0L,
                    localPath = targetFile.absolutePath
                )
            } else if (cancelledIds.contains(entity.id)) {
                dao.updateDownloadStatus(entity.id, "ANNULÉ")
            }
            throw ce
        } catch (_: Exception) {
            dao.updateDownloadProgress(
                id = entity.id,
                status = "ERREUR",
                progress = 0,
                downloaded = if (targetFile.exists()) targetFile.length() else 0L,
                total = entity.sizeBytes,
                speedBps = 0L,
                localPath = targetFile.absolutePath
            )
        } finally {
            activeJobs.remove(entity.id)
        }
    }

    private fun openAuthorizedConnection(
        urlStr: String,
        refererUrl: String = "",
        readTimeoutMs: Int = 30000,
        rangeOffset: Long = 0L
    ): HttpURLConnection {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = readTimeoutMs
            instanceFollowRedirects = true
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
            setRequestProperty("Accept", "*/*")
            val effectiveRef = refererUrl.ifBlank {
                runCatching {
                    val u = URL(urlStr)
                    "${u.protocol}://${u.host}/"
                }.getOrDefault("")
            }
            if (effectiveRef.startsWith("http://") || effectiveRef.startsWith("https://")) {
                setRequestProperty("Referer", effectiveRef)
                runCatching {
                    val refUrl = URL(effectiveRef)
                    setRequestProperty("Origin", "${refUrl.protocol}://${refUrl.host}")
                }
            }
            val cookie = runCatching { CookieManager.getInstance().getCookie(urlStr) }.getOrNull()
                ?: runCatching {
                    if (effectiveRef.isNotBlank()) CookieManager.getInstance().getCookie(effectiveRef) else null
                }.getOrNull()
            if (!cookie.isNullOrBlank()) {
                setRequestProperty("Cookie", cookie)
            }
            if (rangeOffset > 0L) {
                setRequestProperty("Range", "bytes=$rangeOffset-")
            }
        }
        return conn
    }

    private suspend fun downloadDirectResumable(
        entity: DownloadEntity,
        targetFile: File,
        speedLimitKbps: Int,
        isResume: Boolean,
        refererUrl: String,
        overrideUrl: String? = null
    ) {
        val sourceUrl = overrideUrl ?: entity.url
        if (sourceUrl.startsWith("data:", ignoreCase = true)) {
            val commaIdx = sourceUrl.indexOf(',')
            if (commaIdx < 0) throw IllegalArgumentException("Data URI invalide.")
            val header = sourceUrl.substring(5, commaIdx)
            val rawPayload = sourceUrl.substring(commaIdx + 1)
            val bytes = if (header.contains(";base64", ignoreCase = true)) {
                android.util.Base64.decode(rawPayload, android.util.Base64.DEFAULT)
            } else {
                val safeForDecoder = rawPayload.replace("+", "%2B")
                java.net.URLDecoder.decode(safeForDecoder, "UTF-8").toByteArray(Charsets.UTF_8)
            }
            targetFile.outputStream().use { it.write(bytes) }
            dao.updateDownloadProgress(
                id = entity.id,
                status = "EN COURS",
                progress = 99,
                downloaded = bytes.size.toLong(),
                total = bytes.size.toLong(),
                speedBps = bytes.size.toLong(),
                localPath = targetFile.absolutePath
            )
            return
        }

        var activeSourceUrl = sourceUrl
        val existingBytes = if (isResume && targetFile.exists()) targetFile.length() else 0L
        var conn = openAuthorizedConnection(
            urlStr = activeSourceUrl,
            refererUrl = refererUrl,
            readTimeoutMs = 30000,
            rangeOffset = existingBytes
        )
        try {
            var code = conn.responseCode
            if ((code == 403 || code == 400 || code == 416) &&
                activeSourceUrl.lowercase().contains("/videoplayback") &&
                !activeSourceUrl.lowercase().contains("range=")
            ) {
                conn.disconnect()
                val sep = if ('?' in activeSourceUrl) '&' else '?'
                activeSourceUrl = "${activeSourceUrl}${sep}range=0-"
                conn = openAuthorizedConnection(
                    urlStr = activeSourceUrl,
                    refererUrl = refererUrl,
                    readTimeoutMs = 30000,
                    rangeOffset = existingBytes
                )
                code = conn.responseCode
            }
            if (code !in 200..299 && code != 206) {
                throw IllegalStateException("HTTP $code")
            }
            val acceptsRange = code == 206 && existingBytes > 0L
            val contentLen = conn.contentLengthLong.coerceAtLeast(0L)
            val totalSize = if (acceptsRange && contentLen > 0L) existingBytes + contentLen else contentLen

            var downloaded = if (acceptsRange) existingBytes else 0L
            if (!acceptsRange && existingBytes > 0L) {
                targetFile.delete()
            }

            val raf = RandomAccessFile(targetFile, "rw")
            raf.use { output ->
                if (acceptsRange) output.seek(existingBytes)
                val buffer = ByteArray(16 * 1024)
                var windowStartMs = SystemClock.elapsedRealtime()
                var windowBytes = 0L
                var lastDbUpdateMs = 0L

                conn.inputStream.use { input ->
                    while (coroutineContext.isActive) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        windowBytes += read

                        val nowMs = SystemClock.elapsedRealtime()
                        val elapsedMs = (nowMs - windowStartMs).coerceAtLeast(1L)

                        if (speedLimitKbps > 0) {
                            val targetMs = (windowBytes * 1000L) / (speedLimitKbps.toLong() * 1024L)
                            if (targetMs > elapsedMs) {
                                delay((targetMs - elapsedMs).coerceAtMost(500L))
                            }
                        }

                        if (nowMs - lastDbUpdateMs >= 450L) {
                            val speedBps = (windowBytes * 1000L) / (SystemClock.elapsedRealtime() - windowStartMs).coerceAtLeast(1L)
                            val pct = if (totalSize > 0L) ((downloaded * 100L) / totalSize).toInt().coerceIn(0, 99) else 0
                            dao.updateDownloadProgress(
                                id = entity.id,
                                status = "EN COURS",
                                progress = pct,
                                downloaded = downloaded,
                                total = totalSize,
                                speedBps = speedBps,
                                localPath = targetFile.absolutePath
                            )
                            lastDbUpdateMs = nowMs
                            if (elapsedMs >= 2000L) {
                                windowStartMs = nowMs
                                windowBytes = 0L
                            }
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun downloadHlsPlaylist(
        entity: DownloadEntity,
        targetFile: File,
        speedLimitKbps: Int,
        refererUrl: String
    ) {
        val playlistText = fetchText(entity.url, refererUrl)
        val baseUrl = URL(entity.url)
        val (resolvedPlaylistText, segmentBase) = if (playlistText.contains("#EXT-X-STREAM-INF")) {
            val variantRel = playlistText.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
                ?: throw IllegalStateException("Variante HLS introuvable.")
            val variantUrl = URL(baseUrl, variantRel)
            fetchText(variantUrl.toString(), refererUrl) to variantUrl
        } else {
            playlistText to baseUrl
        }

        val mediaSequenceStart = Regex("""#EXT-X-MEDIA-SEQUENCE:(\d+)""")
            .find(resolvedPlaylistText)
            ?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L

        val initMapUrl = Regex("""#EXT-X-MAP:[^\n]*URI="([^"]+)"""")
            .find(resolvedPlaylistText)
            ?.groupValues?.getOrNull(1)
            ?.let { URL(segmentBase, it).toString() }

        val keyCache = HashMap<String, ByteArray>()
        var currentMethod = "NONE"
        var currentKeyBytes: ByteArray? = null
        var currentExplicitIv: ByteArray? = null
        var segCounter = 0L

        val segments = mutableListOf<SegmentSpec>()
        if (!initMapUrl.isNullOrBlank()) {
            segments.add(SegmentSpec(url = initMapUrl))
        }

        for (rawLine in resolvedPlaylistText.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXT-X-KEY:")) {
                val method = Regex("""METHOD=([^,\s]+)""").find(line)?.groupValues?.getOrNull(1)?.uppercase().orEmpty()
                if (method.contains("SAMPLE-AES") || method.contains("WIDEVINE") || method.contains("FAIRPLAY")) {
                    throw IllegalStateException("Flux protégé par DRM matériel ($method).")
                }
                currentMethod = method
                val keyUri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.getOrNull(1)
                currentKeyBytes = if (method == "AES-128" && !keyUri.isNullOrBlank()) {
                    val absKeyUrl = URL(segmentBase, keyUri).toString()
                    keyCache.getOrPut(absKeyUrl) { fetchBytes(absKeyUrl, refererUrl) }
                } else {
                    null
                }
                val ivHex = Regex("""IV=0[xX]([0-9a-fA-F]+)""").find(line)?.groupValues?.getOrNull(1)
                currentExplicitIv = ivHex?.let { parseHexIv16(it) }
                continue
            }
            if (line.startsWith("#")) continue

            val segUrl = URL(segmentBase, line).toString()
            val ivBytes = if (currentMethod == "AES-128" && currentKeyBytes != null) {
                currentExplicitIv ?: sequenceNumberIv16(mediaSequenceStart + segCounter)
            } else {
                null
            }
            segments.add(
                SegmentSpec(
                    url = segUrl,
                    aesKey = if (currentMethod == "AES-128") currentKeyBytes else null,
                    aesIv = ivBytes
                )
            )
            segCounter++
        }

        if (segments.isEmpty()) {
            throw IllegalStateException("Aucun segment vidéo détecté dans le manifeste HLS.")
        }

        downloadSegmentedList(entity, targetFile, segments, speedLimitKbps, refererUrl)
    }

    private suspend fun downloadDashManifest(
        entity: DownloadEntity,
        targetFile: File,
        speedLimitKbps: Int,
        refererUrl: String
    ) {
        val text = fetchText(entity.url, refererUrl)
        val baseUrl = URL(entity.url)
        val trimmed = text.trimStart()
        if (!trimmed.startsWith("<")) {
            if (trimmed.contains("#EXTM3U")) {
                downloadHlsPlaylist(entity, targetFile, speedLimitKbps, refererUrl)
            } else {
                downloadDirectResumable(entity, targetFile, speedLimitKbps, isResume = false, refererUrl = refererUrl)
            }
            return
        }

        if (text.contains("ContentProtection", ignoreCase = true) &&
            text.contains("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed", ignoreCase = true)
        ) {
            throw IllegalStateException("Flux DASH chiffré par DRM Widevine.")
        }

        val baseUrls = Regex("""<BaseURL[^>]*>([^<]+)</BaseURL>""", RegexOption.IGNORE_CASE)
            .findAll(text)
            .map { URL(baseUrl, it.groupValues[1].trim()).toString() }
            .distinct()
            .toList()

        val segmentUrls = mutableListOf<SegmentSpec>()
        Regex("""<Initialization[^>]*\bsourceURL=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1)?.let { initPath ->
                val segBase = baseUrls.firstOrNull()?.let { URL(it) } ?: baseUrl
                segmentUrls.add(SegmentSpec(URL(segBase, initPath).toString()))
            }
        Regex("""<SegmentURL[^>]*\bmedia=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(text).forEach { m ->
                val segBase = baseUrls.firstOrNull()?.let { URL(it) } ?: baseUrl
                segmentUrls.add(SegmentSpec(URL(segBase, m.groupValues[1]).toString()))
            }

        if (segmentUrls.isNotEmpty()) {
            downloadSegmentedList(entity, targetFile, segmentUrls, speedLimitKbps, refererUrl)
            return
        }

        // DASH SegmentTemplate ($Number$ / $RepresentationID$) support
        val tmplMatch = Regex("""<SegmentTemplate\b([^>]*)>""", RegexOption.IGNORE_CASE).find(text)
        if (tmplMatch != null) {
            val attrs = tmplMatch.groupValues[1]
            val mediaPattern = Regex("""\bmedia=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(attrs)?.groupValues?.getOrNull(1)
            val initPattern = Regex("""\binitialization=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(attrs)?.groupValues?.getOrNull(1)
            if (!mediaPattern.isNullOrBlank() && mediaPattern.contains("\$Number")) {
                val repId = Regex("""<Representation\b[^>]*\bid=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(text)?.groupValues?.getOrNull(1).orEmpty()
                val startNum = Regex("""\bstartNumber=["'](\d+)["']""", RegexOption.IGNORE_CASE)
                    .find(attrs)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
                val timescale = Regex("""\btimescale=["'](\d+)["']""", RegexOption.IGNORE_CASE)
                    .find(attrs)?.groupValues?.getOrNull(1)?.toLongOrNull()?.coerceAtLeast(1L) ?: 1L
                val segDur = Regex("""\bduration=["'](\d+)["']""", RegexOption.IGNORE_CASE)
                    .find(attrs)?.groupValues?.getOrNull(1)?.toLongOrNull()?.coerceAtLeast(1L) ?: (timescale * 4L)
                val totalSeconds = parseIsoDurationSeconds(
                    Regex("""mediaPresentationDuration=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                        .find(text)?.groupValues?.getOrNull(1).orEmpty()
                ).coerceAtLeast(30.0)
                val segCount = ((totalSeconds * timescale) / segDur).toInt().coerceIn(1, 5000)
                val segBase = baseUrls.firstOrNull()?.let { URL(it) } ?: baseUrl
                val tmplSegments = mutableListOf<SegmentSpec>()
                if (!initPattern.isNullOrBlank()) {
                    val initResolved = initPattern.replace("\$RepresentationID\$", repId)
                    tmplSegments.add(SegmentSpec(URL(segBase, initResolved).toString()))
                }
                for (n in startNum until (startNum + segCount)) {
                    val mediaResolved = mediaPattern
                        .replace("\$RepresentationID\$", repId)
                        .replace("\$Number\$", n.toString())
                    tmplSegments.add(SegmentSpec(URL(segBase, mediaResolved).toString()))
                }
                downloadSegmentedList(entity, targetFile, tmplSegments, speedLimitKbps, refererUrl)
                return
            }
        }

        val progressiveUrl = baseUrls.firstOrNull()
            ?: throw IllegalStateException("Flux DASH sans BaseURL ou SegmentURL exploitable.")
        downloadDirectResumable(
            entity = entity,
            targetFile = targetFile,
            speedLimitKbps = speedLimitKbps,
            isResume = false,
            refererUrl = refererUrl,
            overrideUrl = progressiveUrl
        )
    }

    private data class SegmentSpec(
        val url: String,
        val aesKey: ByteArray? = null,
        val aesIv: ByteArray? = null
    )

    private suspend fun downloadSegmentedList(
        entity: DownloadEntity,
        targetFile: File,
        segments: List<SegmentSpec>,
        speedLimitKbps: Int,
        refererUrl: String
    ) {
        var downloadedTotal = 0L
        FileOutputStream(targetFile, false).use { out ->
            val buf = ByteArray(16 * 1024)
            segments.forEachIndexed { idx, spec ->
                if (!coroutineContext.isActive) return
                val startMs = SystemClock.elapsedRealtime()
                var segBytes = 0L
                val conn = openAuthorizedConnection(spec.url, refererUrl, readTimeoutMs = 20000)
                try {
                    if (conn.responseCode in 200..299) {
                        if (spec.aesKey != null && spec.aesIv != null) {
                            val raw = conn.inputStream.readBytes()
                            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                            cipher.init(
                                Cipher.DECRYPT_MODE,
                                SecretKeySpec(spec.aesKey, "AES"),
                                IvParameterSpec(spec.aesIv)
                            )
                            val plain = cipher.doFinal(raw)
                            out.write(plain)
                            segBytes = plain.size.toLong()
                            downloadedTotal += segBytes
                        } else {
                            conn.inputStream.use { input ->
                                while (coroutineContext.isActive) {
                                    val read = input.read(buf)
                                    if (read <= 0) break
                                    out.write(buf, 0, read)
                                    segBytes += read
                                    downloadedTotal += read
                                }
                            }
                        }
                    }
                } finally {
                    conn.disconnect()
                }
                if (speedLimitKbps > 0) {
                    val expectedMs = (segBytes * 1000L) / (speedLimitKbps.toLong() * 1024L)
                    val spentMs = SystemClock.elapsedRealtime() - startMs
                    if (expectedMs > spentMs) delay((expectedMs - spentMs).coerceAtMost(800L))
                }
                val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
                val speed = (segBytes * 1000L) / elapsed
                val pct = (((idx + 1) * 99) / segments.size).coerceIn(1, 99)
                dao.updateDownloadProgress(
                    id = entity.id,
                    status = "EN COURS",
                    progress = pct,
                    downloaded = downloadedTotal,
                    total = 0L,
                    speedBps = speed,
                    localPath = targetFile.absolutePath
                )
            }
        }
    }

    private fun fetchBytes(urlStr: String, refererUrl: String): ByteArray {
        val conn = openAuthorizedConnection(urlStr, refererUrl, readTimeoutMs = 15000)
        return try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
            conn.inputStream.readBytes()
        } finally {
            conn.disconnect()
        }
    }

    private fun parseHexIv16(hexStr: String): ByteArray {
        val clean = hexStr.trim().padStart(32, '0').takeLast(32)
        return ByteArray(16) { idx ->
            clean.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
    }

    private fun sequenceNumberIv16(seq: Long): ByteArray {
        val bb = ByteBuffer.allocate(16)
        bb.putLong(0L)
        bb.putLong(seq)
        return bb.array()
    }

    private fun parseIsoDurationSeconds(iso: String): Double {
        if (iso.isBlank()) return 0.0
        val m = Regex("""PT(?:(\d+(?:\.\d+)?)H)?(?:(\d+(?:\.\d+)?)M)?(?:(\d+(?:\.\d+)?)S)?""", RegexOption.IGNORE_CASE)
            .find(iso) ?: return 0.0
        val h = m.groupValues[1].toDoubleOrNull() ?: 0.0
        val min = m.groupValues[2].toDoubleOrNull() ?: 0.0
        val s = m.groupValues[3].toDoubleOrNull() ?: 0.0
        return h * 3600.0 + min * 60.0 + s
    }

    private suspend fun downloadAndExtractAudio(
        entity: DownloadEntity,
        targetM4aFile: File,
        speedLimitKbps: Int,
        refererUrl: String
    ) {
        val tempVideo = File(context.cacheDir, "kestrel_tmp_${entity.id}.mp4")
        try {
            when {
                entity.url.contains(".m3u8", ignoreCase = true) ->
                    downloadHlsPlaylist(entity, tempVideo, speedLimitKbps, refererUrl)
                entity.url.contains(".mpd", ignoreCase = true) ->
                    downloadDashManifest(entity, tempVideo, speedLimitKbps, refererUrl)
                else ->
                    downloadDirectResumable(entity, tempVideo, speedLimitKbps, isResume = false, refererUrl = refererUrl)
            }
            if (pausedIds.contains(entity.id) || cancelledIds.contains(entity.id)) return

            dao.updateDownloadProgress(
                id = entity.id,
                status = "EXTRACTION AUDIO…",
                progress = 95,
                downloaded = tempVideo.length(),
                total = tempVideo.length(),
                speedBps = 0L,
                localPath = targetM4aFile.absolutePath
            )

            val extracted = extractAudioTrackToM4a(tempVideo, targetM4aFile)
            if (!extracted) {
                tempVideo.copyTo(targetM4aFile, overwrite = true)
            }
        } finally {
            tempVideo.delete()
        }
    }

    private fun extractAudioTrackToM4a(sourceVideo: File, destAudio: File): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            extractor.setDataSource(sourceVideo.absolutePath)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) return false
            extractor.selectTrack(audioTrackIndex)
            muxer = MediaMuxer(destAudio.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val dstTrack = muxer.addTrack(audioFormat)
            muxer.start()
            val maxInput = runCatching { audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) }.getOrDefault(256 * 1024)
            val buffer = ByteBuffer.allocate(maxInput.coerceIn(64 * 1024, 1024 * 1024))
            val info = android.media.MediaCodec.BufferInfo()
            while (true) {
                info.offset = 0
                info.size = extractor.readSampleData(buffer, 0)
                if (info.size < 0) break
                info.presentationTimeUs = extractor.sampleTime
                info.flags = extractor.sampleFlags
                muxer.writeSampleData(dstTrack, buffer, info)
                extractor.advance()
            }
            muxer.stop()
            true
        } catch (_: Exception) {
            false
        } finally {
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun exportFileToSafTree(safTreeUriStr: String, sourceFile: File, mimeType: String) {
        runCatching {
            val treeUri = Uri.parse(safTreeUriStr)
            val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            val docUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                mimeType.ifBlank { "application/octet-stream" },
                sourceFile.name
            ) ?: return
            context.contentResolver.openOutputStream(docUri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            }
        }
    }

    suspend fun inspectM3u8Variants(mediaUrl: String, refererUrl: String = ""): List<MediaVariantOption> = withContext(Dispatchers.IO) {
        runCatching {
            val text = fetchText(mediaUrl, refererUrl)
            val base = URL(mediaUrl)
            val isDash = mediaUrl.substringBefore('?').endsWith(".mpd", ignoreCase = true) || text.trimStart().startsWith("<")
            if (isDash) {
                val dashVariants = mutableListOf<MediaVariantOption>()
                val repRegex = Regex("""<Representation\b([^>]*)>([\s\S]*?)</Representation>""", RegexOption.IGNORE_CASE)
                repRegex.findAll(text).forEach { match ->
                    val attrs = match.groupValues[1]
                    val body = match.groupValues[2]
                    val bw = Regex("""bandwidth=["'](\d+)["']""", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                    val h = Regex("""height=["'](\d+)["']""", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    val mime = Regex("""mimeType=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.getOrNull(1).orEmpty()
                    val baseRel = Regex("""<BaseURL[^>]*>([^<]+)</BaseURL>""", RegexOption.IGNORE_CASE).find(body)?.groupValues?.getOrNull(1)?.trim()
                    val resolvedUrl = if (!baseRel.isNullOrBlank()) URL(base, baseRel).toString() else mediaUrl
                    val kind = if (!baseRel.isNullOrBlank()) "VIDEO_MP4" else "DASH_STREAM"
                    val label = when {
                        mime.startsWith("audio") -> "Audio DASH (${bw / 1000} kbps)"
                        h != null -> "${h}p DASH (${bw / 1000} kbps)"
                        bw > 0 -> "DASH ${bw / 1000} kbps"
                        else -> "Flux DASH"
                    }
                    dashVariants.add(MediaVariantOption(label, resolvedUrl, kind, bw))
                }
                if (dashVariants.isEmpty()) {
                    dashVariants.add(MediaVariantOption("Flux DASH Original", mediaUrl, "DASH_STREAM"))
                }
                return@runCatching dashVariants.sortedByDescending { it.bandwidthBps }
            }

            val lines = text.lines()
            val variants = mutableListOf<MediaVariantOption>()
            for (i in lines.indices) {
                val line = lines[i].trim()
                if (line.startsWith("#EXT-X-STREAM-INF")) {
                    val nextUrlLine = lines.drop(i + 1)
                        .firstOrNull { it.isNotBlank() && !it.trim().startsWith("#") }
                        ?.trim() ?: continue
                    val res = Regex("""RESOLUTION=(\d+x\d+)""").find(line)?.groupValues?.getOrNull(1)
                    val bw = Regex("""BANDWIDTH=(\d+)""").find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                    val height = res?.substringAfter('x')?.toIntOrNull()
                    val label = when {
                        height != null -> "${height}p (${bw / 1000} kbps)"
                        bw > 0 -> "${bw / 1000} kbps"
                        else -> "Flux HLS"
                    }
                    variants.add(
                        MediaVariantOption(
                            label = label,
                            url = URL(base, nextUrlLine).toString(),
                            kind = "HLS_STREAM",
                            bandwidthBps = bw
                        )
                    )
                }
            }
            if (variants.isEmpty()) {
                variants.add(MediaVariantOption("Flux HLS Original", mediaUrl, "HLS_STREAM"))
            }
            variants.sortedByDescending { it.bandwidthBps }
        }.getOrDefault(
            if (mediaUrl.substringBefore('?').endsWith(".mpd", ignoreCase = true)) {
                listOf(MediaVariantOption("Flux DASH Original", mediaUrl, "DASH_STREAM"))
            } else {
                listOf(MediaVariantOption("Flux HLS Original", mediaUrl, "HLS_STREAM"))
            }
        )
    }

    private fun fetchText(urlStr: String, refererUrl: String = ""): String {
        val conn = openAuthorizedConnection(urlStr, refererUrl, readTimeoutMs = 20000)
        return try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
            conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
        } finally {
            conn.disconnect()
        }
    }

    private fun stripRangeQueryParams(rawUrl: String): String {
        return runCatching {
            val uri = Uri.parse(rawUrl)
            val builder = uri.buildUpon().clearQuery()
            uri.queryParameterNames.forEach { name ->
                if (name != "range" && name != "rn" && name != "rbuf") {
                    uri.getQueryParameters(name).forEach { v ->
                        builder.appendQueryParameter(name, v)
                    }
                }
            }
            builder.build().toString()
        }.getOrDefault(rawUrl)
    }

    companion object {
        fun sanitizeFileName(raw: String): String {
            val base = raw.trim().substringAfterLast('/').substringBefore('?')
            return base.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .ifBlank { "kestrel_download_${System.currentTimeMillis()}.bin" }
                .take(120)
        }

        fun guessMimeFromName(fileName: String): String {
            val lower = fileName.lowercase()
            return when {
                lower.endsWith(".mp4") || lower.endsWith(".m4v") -> "video/mp4"
                lower.endsWith(".webm") -> "video/webm"
                lower.endsWith(".ts") -> "video/mp2t"
                lower.endsWith(".m3u8") -> "application/vnd.apple.mpegurl"
                lower.endsWith(".mpd") -> "application/dash+xml"
                lower.endsWith(".mp3") -> "audio/mpeg"
                lower.endsWith(".m4a") -> "audio/mp4"
                lower.endsWith(".ogg") -> "audio/ogg"
                lower.endsWith(".vtt") -> "text/vtt"
                lower.endsWith(".srt") -> "application/x-subrip"
                lower.endsWith(".pdf") -> "application/pdf"
                lower.endsWith(".png") -> "image/png"
                lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
                lower.endsWith(".webp") -> "image/webp"
                lower.endsWith(".json") -> "application/json"
                lower.endsWith(".txt") -> "text/plain"
                lower.endsWith(".zip") -> "application/zip"
                lower.endsWith(".crx") -> "application/x-chrome-extension"
                else -> "application/octet-stream"
            }
        }

        fun classifyCategory(fileName: String, mimeType: String): String {
            val lower = fileName.lowercase()
            val mime = mimeType.lowercase()
            return when {
                mime.startsWith("video/") || lower.endsWith(".mp4") || lower.endsWith(".webm") ||
                    lower.endsWith(".mkv") || lower.endsWith(".ts") || lower.endsWith(".m3u8") ||
                    lower.endsWith(".mpd") -> "VIDÉOS"
                mime.startsWith("audio/") || lower.endsWith(".mp3") || lower.endsWith(".m4a") ||
                    lower.endsWith(".aac") || lower.endsWith(".ogg") || lower.endsWith(".wav") -> "AUDIO"
                mime.startsWith("image/") || lower.endsWith(".png") || lower.endsWith(".jpg") ||
                    lower.endsWith(".jpeg") || lower.endsWith(".webp") || lower.endsWith(".gif") -> "IMAGES"
                lower.endsWith(".crx") || lower.endsWith(".xpi") -> "EXTENSIONS"
                lower.endsWith(".zip") || lower.endsWith(".rar") || lower.endsWith(".7z") ||
                    lower.endsWith(".tar") || lower.endsWith(".kestrelbackup") -> "ARCHIVES"
                mime.startsWith("text/") || mime == "application/pdf" || mime == "application/json" ||
                    lower.endsWith(".pdf") || lower.endsWith(".txt") || lower.endsWith(".json") ||
                    lower.endsWith(".vtt") || lower.endsWith(".srt") || lower.endsWith(".html") -> "DOCUMENTS"
                else -> "GÉNÉRAL"
            }
        }
    }
}
