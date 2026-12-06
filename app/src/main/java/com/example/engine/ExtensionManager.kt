package com.example.engine

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.local.BrowserDao
import com.example.data.local.ExtensionEntity
import com.example.data.local.ExtensionStorageEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class InterceptedMediaEntry(
    val kind: String,
    val url: String,
    val label: String,
    val quality: String = "",
    val source: String = "network-intercept",
    val referer: String = ""
)

data class TabSnapshotInfo(
    val stringId: String,
    val numericId: Int,
    val url: String,
    val title: String,
    val active: Boolean
)

data class ExtensionDebugLogEntry(
    val id: String = UUID.randomUUID().toString().take(8),
    val extensionId: String,
    val extensionName: String,
    val level: String = "INFO", // INFO, WARN, ERROR, API
    val source: String = "runtime",
    val message: String,
    val timestamp: Long = System.currentTimeMillis()
)

interface ExtensionRuntimeHost {
    fun getActiveTabInfo(): TabSnapshotInfo?
    fun getAllTabsInfo(): List<TabSnapshotInfo>
    fun getTabInfoByNumericId(numericId: Int): TabSnapshotInfo?
    fun createTabForExtension(url: String, active: Boolean, onCreated: (TabSnapshotInfo?) -> Unit)
    fun updateTabForExtension(numericTabId: Int, url: String?, active: Boolean?, onUpdated: (TabSnapshotInfo?, String?) -> Unit)
    fun removeTabForExtension(numericTabIds: List<Int>, onDone: (String?) -> Unit)
    fun evaluateJsInTab(tabId: String, jsCode: String, onDone: ((String?) -> Unit)? = null)
    fun startDownloadFromExtension(url: String, filename: String, mode: String, refererUrl: String = "")
    fun inspectM3u8VariantsJson(m3u8Url: String, refererUrl: String = ""): String
    fun enableBackgroundMediaPlayback(): Boolean
    fun setExtensionKeepAlive(enabled: Boolean, label: String): Boolean
}

/**
 * Manages importing, sandboxing, inspecting, exporting, and running unpacked Chrome/Firefox WebExtensions (MV2/MV3).
 * Enforces strict path traversal confinement inside filesDir/extensions/.
 */
class ExtensionManager(
    context: Context,
    private val dao: BrowserDao,
    private val adBlockEngine: AdBlockEngine? = null
) {
    private val appContext = context.applicationContext
    private val extensionsRoot = File(appContext.filesDir, "extensions").apply { mkdirs() }
    private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val memoryStorageCache = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()
    private val dynamicDnrByExt = ConcurrentHashMap<String, MutableList<DnrRule>>()
    private val contextMenusByExt = ConcurrentHashMap<String, MutableList<ExtensionContextMenuItem>>()
    private val interceptedMediaByTab = ConcurrentHashMap<String, MutableList<InterceptedMediaEntry>>()

    // Tab numeric ID mapping (starts at 2 so legacy hardcoded tabId=1 can fall back to active tab)
    private val nextNumericTabId = AtomicInteger(2)
    private val stringToNumericTabId = ConcurrentHashMap<String, Int>()
    private val numericToStringTabId = ConcurrentHashMap<Int, String>()

    private class KeepAliveWorkerWebView(context: Context) : WebView(context) {
        @Volatile
        private var destroyed = false
        fun markDestroyed() { destroyed = true }
        override fun onWindowVisibilityChanged(visibility: Int) {
            val effective = if (!destroyed && visibility != android.view.View.VISIBLE) {
                android.view.View.VISIBLE
            } else visibility
            super.onWindowVisibilityChanged(effective)
        }
    }

    // Background workers, panels, alarms & webRequest watchers
    private class BackgroundWorkerEntry(
        val extension: ExtensionEntity,
        val webView: KeepAliveWorkerWebView,
        var ready: Boolean = false,
        val pendingJs: MutableList<String> = mutableListOf()
    )
    private class AlarmEntry(
        val extId: String,
        val name: String,
        val scheduledTime: Long,
        val periodMs: Long,
        val job: Job
    )

    private val backgroundWorkers = ConcurrentHashMap<String, BackgroundWorkerEntry>()
    private val panelWebViews = ConcurrentHashMap<String, MutableList<WebView>>()
    private val activeAlarms = ConcurrentHashMap<String, AlarmEntry>()
    private val webRequestWatchers = ConcurrentHashMap<String, List<String>>()
    private val recentWebRequestEvents = ConcurrentHashMap<String, Long>()

    @Volatile
    private var runtimeHost: ExtensionRuntimeHost? = null

    @Volatile
    var onExtensionStorageChanged: ((String) -> Unit)? = null

    private val _contextMenusFlow = MutableStateFlow<List<ExtensionContextMenuItem>>(emptyList())
    val contextMenusFlow: StateFlow<List<ExtensionContextMenuItem>> = _contextMenusFlow.asStateFlow()

    private val _backgroundWebViewsFlow = MutableStateFlow<List<WebView>>(emptyList())
    val backgroundWebViewsFlow: StateFlow<List<WebView>> = _backgroundWebViewsFlow.asStateFlow()

    private val _debugLogsFlow = MutableStateFlow<List<ExtensionDebugLogEntry>>(emptyList())
    val debugLogsFlow: StateFlow<List<ExtensionDebugLogEntry>> = _debugLogsFlow.asStateFlow()

    private val extensionNameCache = ConcurrentHashMap<String, String>()

    fun logExtensionDebug(
        extensionId: String,
        level: String = "INFO",
        source: String = "runtime",
        message: String,
        extensionName: String? = null
    ) {
        val resolvedName = extensionName ?: extensionNameCache[extensionId] ?: extensionId.take(16)
        val entry = ExtensionDebugLogEntry(
            extensionId = extensionId,
            extensionName = resolvedName,
            level = level,
            source = source,
            message = message.take(500)
        )
        _debugLogsFlow.value = (listOf(entry) + _debugLogsFlow.value).take(250)
    }

    fun clearDebugLogs() {
        _debugLogsFlow.value = emptyList()
    }

    fun setRuntimeHost(host: ExtensionRuntimeHost?) {
        runtimeHost = host
    }

    fun getOrAssignNumericTabId(tabStringId: String): Int {
        return stringToNumericTabId.getOrPut(tabStringId) {
            val allocated = nextNumericTabId.getAndIncrement()
            numericToStringTabId[allocated] = tabStringId
            allocated
        }
    }

    fun unregisterNumericTabId(tabStringId: String) {
        val removed = stringToNumericTabId.remove(tabStringId)
        if (removed != null) {
            numericToStringTabId.remove(removed)
        }
    }

    fun resolveTabStringId(numericTabId: Int): String? {
        numericToStringTabId[numericTabId]?.let { return it }
        if (numericTabId <= 1) {
            return runtimeHost?.getActiveTabInfo()?.stringId
        }
        return null
    }

    /**
     * Resolves a relative path safely inside an extension directory, throwing SecurityException
     * if path traversal (.. or symlink escape) is attempted.
     */
    fun resolveSafeExtensionFile(installDirName: String, relativePath: String): File {
        val extBase = File(extensionsRoot, installDirName).canonicalFile
        val cleanRel = relativePath.trimStart('/', '\\')
        val target = File(extBase, cleanRel).canonicalFile
        val basePrefix = extBase.path + File.separator
        if (target.path != extBase.path && !target.path.startsWith(basePrefix)) {
            throw SecurityException("Chemin d'extension non autorisé : $relativePath")
        }
        return target
    }

    /**
     * #17: Records ANY media/manifest/subtitle/CDN URLs intercepted inside WebView across ALL sites without restriction.
     */
    fun recordInterceptedMediaUrl(
        tabId: String,
        url: String,
        refererUrl: String = "",
        sourceHint: String = "network-intercept"
    ) {
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) return
        val lowerUrl = url.lowercase()
        val pathPart = lowerUrl.substringBefore('?').substringBefore('#')
        val queryPart = lowerUrl.substringAfter('?', "")

        var normalizedUrl = url
        val isVideoPlaybackEndpoint = lowerUrl.contains("/videoplayback")
        val isAudioMime = queryPart.contains("mime=audio") || queryPart.contains("mime=audio%2f") ||
            queryPart.contains("content_type=audio") || queryPart.contains("type=audio")
        val isVideoMime = queryPart.contains("mime=video") || queryPart.contains("mime=video%2f") ||
            queryPart.contains("content_type=video") || queryPart.contains("type=video")

        val kind = when {
            pathPart.endsWith(".m3u8") || queryPart.contains(".m3u8") ||
                (lowerUrl.contains("/hls/") && (lowerUrl.contains("master") || lowerUrl.contains("playlist"))) -> "HLS"
            pathPart.endsWith(".mpd") || queryPart.contains(".mpd") || queryPart.contains("format=mpd") -> "DASH"
            pathPart.endsWith(".vtt") || pathPart.endsWith(".srt") || pathPart.endsWith(".ttml") -> "SUBTITLE"
            pathPart.endsWith(".mp3") || pathPart.endsWith(".m4a") || pathPart.endsWith(".aac") ||
                pathPart.endsWith(".ogg") || pathPart.endsWith(".opus") || pathPart.endsWith(".wav") ||
                pathPart.endsWith(".flac") || isAudioMime -> "AUDIO"
            pathPart.endsWith(".mp4") || pathPart.endsWith(".webm") || pathPart.endsWith(".m4v") ||
                pathPart.endsWith(".mov") || pathPart.endsWith(".mkv") || pathPart.endsWith(".flv") ||
                isVideoMime || isVideoPlaybackEndpoint -> "VIDEO"
            else -> return
        }

        // For adaptive range-sliced progressive streams (e.g. googlevideo/videoplayback), strip range/rn/rbuf so the download grabs the complete stream
        if (isVideoPlaybackEndpoint && lowerUrl.contains("range=")) {
            normalizedUrl = normalizeProgressiveStreamUrl(url)
        }

        val itagQuality = resolveItagQuality(url)
        val regexQuality = Regex("(2160p|1440p|1080p|720p|480p|360p|240p)", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.getOrNull(1)?.uppercase().orEmpty()
        val quality = itagQuality.ifBlank { regexQuality }

        val hostLabel = runCatching { Uri.parse(normalizedUrl).host.orEmpty() }.getOrDefault("")
        val label = when (kind) {
            "HLS" -> "Flux HLS (.m3u8) • $hostLabel"
            "DASH" -> "Flux DASH (.mpd) • $hostLabel"
            "SUBTITLE" -> "Sous-titres • $hostLabel"
            "AUDIO" -> if (isVideoPlaybackEndpoint) "Piste Audio CDN • $hostLabel" else "Flux Audio • $hostLabel"
            else -> if (isVideoPlaybackEndpoint) "Flux Vidéo CDN • $hostLabel" else "Flux Vidéo • $hostLabel"
        }.trim().trimEnd('•').trim()

        val list = interceptedMediaByTab.getOrPut(tabId) { java.util.Collections.synchronizedList(mutableListOf()) }
        synchronized(list) {
            if (list.any { it.url == normalizedUrl }) return
            list.add(
                0,
                InterceptedMediaEntry(
                    kind = kind,
                    url = normalizedUrl,
                    label = label,
                    quality = quality,
                    source = sourceHint,
                    referer = refererUrl
                )
            )
            if (list.size > 60) list.removeAt(list.lastIndex)
        }
    }

    private fun normalizeProgressiveStreamUrl(rawUrl: String): String {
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

    private fun resolveItagQuality(url: String): String {
        val itag = Regex("""(?:^|[?&])itag=(\d+)""").find(url)?.groupValues?.getOrNull(1) ?: return ""
        return when (itag) {
            "313", "315", "401" -> "2160p"
            "271", "308", "400" -> "1440p"
            "137", "248", "299", "303", "399", "37" -> "1080p"
            "136", "247", "298", "302", "398", "22" -> "720p"
            "135", "244", "397" -> "480p"
            "134", "243", "396", "18" -> "360p"
            "133", "242", "395" -> "240p"
            "140", "141" -> "AAC"
            "249", "250", "251" -> "OPUS"
            else -> "ITAG $itag"
        }
    }

    fun clearInterceptedMediaForTab(tabId: String) {
        interceptedMediaByTab.remove(tabId)
    }

    fun getInterceptedMediaJsonForTab(tabId: String): String {
        val list = interceptedMediaByTab[tabId] ?: return "[]"
        val arr = JSONArray()
        synchronized(list) {
            list.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("kind", item.kind)
                        put("url", item.url)
                        put("label", item.label)
                        put("quality", item.quality)
                        put("source", item.source)
                        put("referer", item.referer)
                    }
                )
            }
        }
        return arr.toString()
    }

    /**
     * #2: Syncs static & dynamic declarativeNetRequest rules from all enabled extensions into AdBlockEngine.
     */
    suspend fun syncDnrRulesForAllEnabledExtensions() = withContext(Dispatchers.IO) {
        val engine = adBlockEngine ?: return@withContext
        engine.clearAllExtensionDnrRules()
        val enabled = dao.getEnabledExtensions()
        for (ext in enabled) {
            val combined = mutableListOf<DnrRule>()
            val manifestText = runCatching {
                resolveSafeExtensionFile(ext.installDirName, "manifest.json").readText(Charsets.UTF_8)
            }.getOrNull()
            if (manifestText != null) {
                val paths = ExtensionManifestParser.parseDnrRulePaths(manifestText)
                for (path in paths) {
                    val rulesJson = runCatching {
                        resolveSafeExtensionFile(ext.installDirName, path).readText(Charsets.UTF_8)
                    }.getOrNull() ?: continue
                    combined.addAll(parseDnrJsonArray(rulesJson))
                }
            }
            dynamicDnrByExt[ext.id]?.let { combined.addAll(it) }
            if (combined.isNotEmpty()) {
                engine.setExtensionDnrRules(ext.id, combined)
            }
        }
    }

    fun updateDynamicDnrRulesFromJs(extId: String, removeIdsJson: String, addRulesJson: String) {
        val removeIds = runCatching {
            val arr = JSONArray(removeIdsJson)
            buildSet { for (i in 0 until arr.length()) add(arr.optInt(i)) }
        }.getOrDefault(emptySet())
        val added = parseDnrJsonArray(addRulesJson)
        val current = dynamicDnrByExt.getOrPut(extId) { mutableListOf() }
        synchronized(current) {
            current.removeAll { it.id in removeIds }
            current.addAll(added)
            adBlockEngine?.setExtensionDnrRules(extId, current.toList())
        }
    }

    private fun parseDnrJsonArray(jsonStr: String): List<DnrRule> {
        val arr = runCatching { JSONArray(jsonStr) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optInt("id", i + 1)
                val actionType = obj.optJSONObject("action")?.optString("type", "block").orEmpty()
                val filter = obj.optJSONObject("condition")?.optString("urlFilter").orEmpty()
                if (filter.isNotBlank() && (actionType == "block" || actionType == "allow")) {
                    add(DnrRule(id = id, urlFilter = filter, isAllow = actionType == "allow"))
                }
            }
        }
    }

    /**
     * #3: chrome.contextMenus registry for active extensions.
     */
    fun registerContextMenu(extensionId: String, menuId: String, title: String, contextsCsv: String) {
        val extName = runBlocking(Dispatchers.IO) {
            dao.getEnabledExtensions().firstOrNull { it.id == extensionId }?.name
        } ?: extensionId
        val list = contextMenusByExt.getOrPut(extensionId) { mutableListOf() }
        synchronized(list) {
            list.removeAll { it.menuId == menuId }
            list.add(
                ExtensionContextMenuItem(
                    extensionId = extensionId,
                    extensionName = extName,
                    menuId = menuId,
                    title = title,
                    contexts = contextsCsv.split(',').map { it.trim() }.filter { it.isNotBlank() }
                )
            )
        }
        publishContextMenus()
    }

    fun removeContextMenu(extensionId: String, menuId: String) {
        val list = contextMenusByExt[extensionId] ?: return
        synchronized(list) {
            if (menuId.isBlank()) list.clear() else list.removeAll { it.menuId == menuId }
        }
        publishContextMenus()
    }

    private fun publishContextMenus() {
        _contextMenusFlow.value = contextMenusByExt.values.flatten()
    }

    /**
     * Imports an unpacked extension directory selected via Android SAF OpenDocumentTree.
     */
    suspend fun importUnpackedFolder(treeUri: Uri): ExtensionImportResult = withContext(Dispatchers.IO) {
        val dirName = "ext_${UUID.randomUUID().toString().take(12)}"
        val targetDir = File(extensionsRoot, dirName)
        try {
            targetDir.mkdirs()
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            copySafTreeRecursive(treeUri, rootDocId, targetDir, dirName, "")

            val manifestFile = findManifestFile(targetDir)
                ?: run {
                    targetDir.deleteRecursively()
                    return@withContext ExtensionImportResult.Error("Aucun fichier manifest.json trouvé dans le dossier sélectionné.")
                }

            val actualRoot = manifestFile.parentFile ?: targetDir
            val finalDirName = if (actualRoot != targetDir) {
                val movedName = "ext_${UUID.randomUUID().toString().take(12)}"
                val movedDir = File(extensionsRoot, movedName)
                actualRoot.copyRecursively(movedDir, overwrite = true)
                targetDir.deleteRecursively()
                movedName
            } else {
                dirName
            }

            val finalManifest = resolveSafeExtensionFile(finalDirName, "manifest.json").readText(Charsets.UTF_8)
            val parsedBase = ExtensionManifestParser.normalizeManifest(
                manifestText = finalManifest,
                fallbackId = finalDirName,
                sourceType = "UNPACKED_FOLDER",
                installDirName = finalDirName,
                defaultEnabled = false
            )
            val perms = ExtensionManifestParser.parsePermissions(parsedBase.permissionsJson)
            val needsConsent = ExtensionManifestParser.findSensitivePermissions(perms).isNotEmpty()
            val entity = parsedBase.copy(enabled = !needsConsent)
            dao.upsertExtension(entity)
            if (entity.enabled) syncDnrRulesForAllEnabledExtensions()
            ExtensionImportResult.Success(entity, requiresPermissionApproval = needsConsent)
        } catch (e: Exception) {
            targetDir.deleteRecursively()
            ExtensionImportResult.Error(e.localizedMessage ?: "Échec de l'importation du dossier.")
        }
    }

    /**
     * Imports a .zip / .xpi / .crx extension archive selected via SAF OpenDocument.
     */
    suspend fun importExtensionArchive(fileUri: Uri): ExtensionImportResult = withContext(Dispatchers.IO) {
        val rawBytes = appContext.contentResolver.openInputStream(fileUri)?.use { it.readBytes() }
            ?: return@withContext ExtensionImportResult.Error("Impossible de lire le fichier sélectionné.")
        installExtensionFromArchiveBytes(
            rawBytes = rawBytes,
            fallbackExtId = null,
            sourceType = "ZIP_ARCHIVE"
        )
    }

    /**
     * Downloads and installs a WebExtension directly from Chrome Web Store URL / ID
     * or from a direct .crx / .zip / .xpi archive URL.
     */
    suspend fun installFromChromeWebStoreOrUrl(rawInput: String): ExtensionImportResult = withContext(Dispatchers.IO) {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) {
            return@withContext ExtensionImportResult.Error("Entrez un lien Chrome Web Store, un ID d'extension ou une URL .crx/.zip.")
        }

        val cwsId = extractChromeStoreExtensionId(trimmed)
        val isDirectHttp = trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)

        val downloadUrl = when {
            cwsId != null -> buildChromeStoreCrxUrl(cwsId)
            isDirectHttp -> trimmed
            else -> return@withContext ExtensionImportResult.Error(
                "Format non reconnu. Collez une URL Chrome Web Store, un ID de 32 lettres, ou un lien .crx / .zip."
            )
        }

        val bytes = try {
            downloadArchiveBytesWithRedirects(downloadUrl)
        } catch (e: Exception) {
            return@withContext ExtensionImportResult.Error(
                e.localizedMessage ?: "Échec du téléchargement depuis le Chrome Web Store."
            )
        }

        installExtensionFromArchiveBytes(
            rawBytes = bytes,
            fallbackExtId = cwsId,
            sourceType = if (cwsId != null || downloadUrl.contains("clients2.google", ignoreCase = true)) {
                "CHROME_WEB_STORE"
            } else {
                "ZIP_ARCHIVE"
            }
        )
    }

    private suspend fun installExtensionFromArchiveBytes(
        rawBytes: ByteArray,
        fallbackExtId: String?,
        sourceType: String
    ): ExtensionImportResult {
        val dirName = "ext_${UUID.randomUUID().toString().take(12)}"
        val targetDir = File(extensionsRoot, dirName)
        return try {
            if (rawBytes.isEmpty()) {
                return ExtensionImportResult.Error("Archive vide reçue.")
            }
            if (rawBytes.size > MAX_EXTENSION_ARCHIVE_BYTES) {
                return ExtensionImportResult.Error("Archive trop volumineuse (max 25 Mo).")
            }
            targetDir.mkdirs()

            val zipStream = openZipPayloadStream(rawBytes)
            ZipInputStream(zipStream).use { zis ->
                var entry = zis.nextEntry
                var fileCount = 0
                while (entry != null) {
                    if (++fileCount > 1200) {
                        throw SecurityException("Trop de fichiers dans l'archive d'extension.")
                    }
                    val entryName = entry.name.replace('\\', '/')
                    val lowerName = entryName.lowercase()
                    val isDisallowedBinary = lowerName.endsWith(".dex") ||
                        lowerName.endsWith(".jar") ||
                        lowerName.endsWith(".apk") ||
                        lowerName.endsWith(".so") ||
                        lowerName.endsWith(".exe") ||
                        lowerName.endsWith(".dll")
                    if (!entry.isDirectory && !entryName.startsWith("__MACOSX") && !isDisallowedBinary) {
                        val outFile = resolveSafeExtensionFile(dirName, entryName)
                        outFile.parentFile?.mkdirs()
                        outFile.outputStream().use { out -> zis.copyTo(out) }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            val manifestFile = findManifestFile(targetDir)
                ?: run {
                    targetDir.deleteRecursively()
                    return ExtensionImportResult.Error("Aucun fichier manifest.json valide trouvé dans l'archive.")
                }

            val actualRoot = manifestFile.parentFile ?: targetDir
            val finalDirName = if (actualRoot != targetDir) {
                val movedName = "ext_${UUID.randomUUID().toString().take(12)}"
                val movedDir = File(extensionsRoot, movedName)
                actualRoot.copyRecursively(movedDir, overwrite = true)
                targetDir.deleteRecursively()
                movedName
            } else {
                dirName
            }

            val finalManifest = resolveSafeExtensionFile(finalDirName, "manifest.json").readText(Charsets.UTF_8)
            val parsedBase = ExtensionManifestParser.normalizeManifest(
                manifestText = finalManifest,
                fallbackId = fallbackExtId ?: finalDirName,
                sourceType = sourceType,
                installDirName = finalDirName,
                defaultEnabled = false
            )
            val defaultLocale = runCatching { JSONObject(finalManifest).optString("default_locale") }.getOrNull()
            val localeMessages = loadLocaleMessagesMap(finalDirName, defaultLocale)
            val resolvedName = resolveMsgTokens(parsedBase.name, localeMessages).ifBlank { parsedBase.name }
            val resolvedDesc = resolveMsgTokens(parsedBase.description, localeMessages)
            val perms = ExtensionManifestParser.parsePermissions(parsedBase.permissionsJson)
            val needsConsent = ExtensionManifestParser.findSensitivePermissions(perms).isNotEmpty()
            val entity = parsedBase.copy(
                name = resolvedName.take(80),
                description = resolvedDesc.take(300),
                enabled = !needsConsent
            )
            dao.upsertExtension(entity)
            if (entity.enabled) syncDnrRulesForAllEnabledExtensions()
            ExtensionImportResult.Success(entity, requiresPermissionApproval = needsConsent)
        } catch (e: Exception) {
            targetDir.deleteRecursively()
            ExtensionImportResult.Error(e.localizedMessage ?: "Échec de l'importation de l'archive.")
        }
    }

    /**
     * #9: Exports an installed extension + its chrome.storage.local state as a portable .zip archive.
     */
    suspend fun exportExtensionZip(extension: ExtensionEntity, outputUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val baseDir = File(extensionsRoot, extension.installDirName).canonicalFile
            if (!baseDir.exists()) throw IllegalStateException("Dossier d'extension introuvable.")
            appContext.contentResolver.openOutputStream(outputUri)?.use { os ->
                ZipOutputStream(os).use { zos ->
                    baseDir.walkTopDown()
                        .filter { it.isFile }
                        .forEach { file ->
                            val rel = file.canonicalFile.toRelativeString(baseDir).replace('\\', '/')
                            zos.putNextEntry(ZipEntry(rel))
                            file.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                        }
                    val storageJson = loadStorageJsonAndWarmCache(extension.id)
                    zos.putNextEntry(ZipEntry("kestrel_storage.json"))
                    zos.write(storageJson.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            } ?: throw IllegalStateException("Impossible d'ouvrir le fichier cible.")
        }
    }

    suspend fun createCustomUnpackedExtension(
        name: String,
        version: String,
        description: String,
        matchPattern: String,
        contentScriptJs: String,
        contentStyleCss: String
    ): ExtensionImportResult = withContext(Dispatchers.IO) {
        val dirName = "ext_${UUID.randomUUID().toString().take(12)}"
        val targetDir = File(extensionsRoot, dirName)
        try {
            targetDir.mkdirs()
            val hasJs = contentScriptJs.isNotBlank()
            val hasCss = contentStyleCss.isNotBlank()
            if (hasJs) {
                resolveSafeExtensionFile(dirName, "content.js").writeText(contentScriptJs, Charsets.UTF_8)
            }
            if (hasCss) {
                resolveSafeExtensionFile(dirName, "styles.css").writeText(contentStyleCss, Charsets.UTF_8)
            }

            val popupHtml = """
                <!DOCTYPE html>
                <html lang="fr">
                <head>
                  <meta charset="utf-8" />
                  <meta name="viewport" content="width=device-width,initial-scale=1" />
                  <style>
                    body { font-family: system-ui, sans-serif; padding: 14px; margin: 0; background: #0f172a; color: #f8fafc; }
                    h3 { margin: 0 0 6px; font-size: 16px; }
                    p { margin: 0 0 10px; font-size: 13px; color: #94a3b8; }
                    code { font-family: monospace; background: #1e293b; padding: 2px 6px; border-radius: 4px; }
                    button { background: #38bdf8; color: #0f172a; border: none; padding: 8px 12px; border-radius: 8px; font-weight: 600; cursor: pointer; }
                  </style>
                </head>
                <body>
                  <h3>${escapeHtml(name)}</h3>
                  <p>${escapeHtml(description.ifBlank { "Extension Web active en parallèle de votre navigation." })}</p>
                  <p>Cible : <code>${escapeHtml(matchPattern)}</code></p>
                  <button id="run-btn">Exécuter sur l'onglet actif</button>
                  <script>
                    document.getElementById('run-btn').addEventListener('click', function() {
                      if (window.chrome && chrome.tabs) {
                        chrome.tabs.query({ active: true }, function(tabs) {
                          const t = tabs && tabs[0] ? tabs[0].url : '';
                          chrome.tabs.sendMessage(1, { type: 'KESTREL_TRIGGER', url: t });
                        });
                      }
                    });
                  </script>
                </body>
                </html>
            """.trimIndent()
            resolveSafeExtensionFile(dirName, "popup.html").writeText(popupHtml, Charsets.UTF_8)

            val csEntry = JSONObject().apply {
                put("matches", JSONArray(listOf(matchPattern.ifBlank { "<all_urls>" })))
                if (hasJs) put("js", JSONArray(listOf("content.js")))
                if (hasCss) put("css", JSONArray(listOf("styles.css")))
                put("run_at", "document_end")
            }
            val manifestObj = JSONObject().apply {
                put("manifest_version", 3)
                put("name", name.ifBlank { "Extension personnalisée" })
                put("version", version.ifBlank { "1.0.0" })
                put("description", description)
                put("permissions", JSONArray(listOf("storage", "activeTab", "scripting", "sidePanel")))
                put("action", JSONObject().apply {
                    put("default_popup", "popup.html")
                    put("default_title", name)
                })
                put("side_panel", JSONObject().apply {
                    put("default_path", "popup.html")
                })
                put("content_scripts", JSONArray(listOf(csEntry)))
            }
            val manifestText = manifestObj.toString(2)
            resolveSafeExtensionFile(dirName, "manifest.json").writeText(manifestText, Charsets.UTF_8)

            val entity = ExtensionManifestParser.normalizeManifest(
                manifestText = manifestText,
                fallbackId = dirName,
                sourceType = "CUSTOM_LOCAL",
                installDirName = dirName
            )
            dao.upsertExtension(entity)
            ExtensionImportResult.Success(entity, requiresPermissionApproval = false)
        } catch (e: Exception) {
            targetDir.deleteRecursively()
            ExtensionImportResult.Error(e.localizedMessage ?: "Impossible de créer l'extension.")
        }
    }

    /**
     * Installs or upgrades the built-in MV3 "Capture Vidéo & Iframe" extension (#11, #12, #13, #14, #17).
     */
    suspend fun installDefaultIframeMediaExtension(): ExtensionImportResult = withContext(Dispatchers.IO) {
        val dirName = "ext_kestrel_media_iframe"
        val targetDir = File(extensionsRoot, dirName)
        try {
            targetDir.mkdirs()
            val manifestObj = JSONObject().apply {
                put("manifest_version", 3)
                put("name", "Capture Vidéo & Iframe")
                put("version", BuiltinMediaExtensionSource.VERSION)
                put(
                    "description",
                    "Détecte <video>, <audio>, <track>, HLS (.m3u8) et <iframe> (y compris flux réseau cross-origin), propose la sélection de qualité et l'extraction audio .m4a."
                )
                put("permissions", JSONArray(listOf("storage", "activeTab", "scripting", "downloads", "sidePanel")))
                put("host_permissions", JSONArray(listOf("<all_urls>")))
                put("action", JSONObject().apply {
                    put("default_popup", "popup.html")
                    put("default_title", "Capture Vidéo & Iframe")
                })
                put("side_panel", JSONObject().apply {
                    put("default_path", "popup.html")
                })
                put(
                    "content_scripts",
                    JSONArray(
                        listOf(
                            JSONObject().apply {
                                put("matches", JSONArray(listOf("<all_urls>")))
                                put("js", JSONArray(listOf("content.js")))
                                put("run_at", "document_start")
                                put("all_frames", true)
                            }
                        )
                    )
                )
            }

            val manifestText = manifestObj.toString(2)
            resolveSafeExtensionFile(dirName, "content.js").writeText(BuiltinMediaExtensionSource.contentJs, Charsets.UTF_8)
            resolveSafeExtensionFile(dirName, "panel.css").writeText(BuiltinMediaExtensionSource.panelCss, Charsets.UTF_8)
            resolveSafeExtensionFile(dirName, "panel.js").writeText(BuiltinMediaExtensionSource.panelJs, Charsets.UTF_8)
            resolveSafeExtensionFile(dirName, "popup.html").writeText(BuiltinMediaExtensionSource.panelHtml, Charsets.UTF_8)
            resolveSafeExtensionFile(dirName, "manifest.json").writeText(manifestText, Charsets.UTF_8)

            val entity = ExtensionManifestParser.normalizeManifest(
                manifestText = manifestText,
                fallbackId = "kestrel_media_iframe_dl",
                sourceType = "CUSTOM_LOCAL",
                installDirName = dirName
            ).copy(id = "kestrel_media_iframe_dl")
            dao.upsertExtension(entity)
            ExtensionImportResult.Success(entity, requiresPermissionApproval = false)
        } catch (e: Exception) {
            targetDir.deleteRecursively()
            ExtensionImportResult.Error(e.localizedMessage ?: "Erreur d'installation de l'extension.")
        }
    }

    /**
     * Installs or upgrades the embedded MV3 "pr.social Instagram Auto" extension directly from user assets.
     */
    suspend fun installBuiltinPrSocialExtension(): ExtensionImportResult = withContext(Dispatchers.IO) {
        val dirName = "ext_pr_social_instagram_auto"
        val targetDir = File(extensionsRoot, dirName)
        try {
            targetDir.mkdirs()
            resolveSafeExtensionFile(dirName, "manifest.json").writeText(BuiltinPrSocialExtensionSource.manifestJson, Charsets.UTF_8)
            resolveSafeExtensionFile(dirName, "background.js").writeText(BuiltinPrSocialExtensionSource.backgroundJs, Charsets.UTF_8)
            resolveSafeExtensionFile(dirName, "content-pr.js").writeText(BuiltinPrSocialExtensionSource.contentPrJs, Charsets.UTF_8)
            resolveSafeExtensionFile(dirName, "content-insta.js").writeText(BuiltinPrSocialExtensionSource.contentInstaJs, Charsets.UTF_8)
            resolveSafeExtensionFile(dirName, "popup.html").writeText(BuiltinPrSocialExtensionSource.popupHtml, Charsets.UTF_8)
            resolveSafeExtensionFile(dirName, "popup.css").writeText(BuiltinPrSocialExtensionSource.popupCss, Charsets.UTF_8)
            resolveSafeExtensionFile(dirName, "popup.js").writeText(BuiltinPrSocialExtensionSource.popupJs, Charsets.UTF_8)
            resolveSafeExtensionFile(dirName, "README.md").writeText(BuiltinPrSocialExtensionSource.readmeMd, Charsets.UTF_8)

            val entity = ExtensionManifestParser.normalizeManifest(
                manifestText = BuiltinPrSocialExtensionSource.manifestJson,
                fallbackId = BuiltinPrSocialExtensionSource.EXTENSION_ID,
                sourceType = "CUSTOM_LOCAL",
                installDirName = dirName,
                defaultEnabled = true
            ).copy(id = BuiltinPrSocialExtensionSource.EXTENSION_ID, enabled = true)
            dao.upsertExtension(entity)
            withContext(Dispatchers.Main) {
                restartBackgroundWorker(BuiltinPrSocialExtensionSource.EXTENSION_ID)
            }
            ExtensionImportResult.Success(entity, requiresPermissionApproval = false)
        } catch (e: Exception) {
            targetDir.deleteRecursively()
            ExtensionImportResult.Error(e.localizedMessage ?: "Erreur d'installation d'Ando BOT.")
        }
    }

    suspend fun listExtensionFiles(extension: ExtensionEntity): List<ExtensionFileEntry> = withContext(Dispatchers.IO) {
        val baseDir = File(extensionsRoot, extension.installDirName).canonicalFile
        if (!baseDir.exists()) return@withContext emptyList()
        baseDir.walkTopDown()
            .filter { it.isFile }
            .map { file ->
                val rel = file.canonicalFile.toRelativeString(baseDir).replace('\\', '/')
                ExtensionFileEntry(relativePath = rel, sizeBytes = file.length())
            }
            .sortedBy { it.relativePath }
            .toList()
    }

    suspend fun readExtensionFile(extension: ExtensionEntity, relativePath: String): String = withContext(Dispatchers.IO) {
        val file = resolveSafeExtensionFile(extension.installDirName, relativePath)
        if (!file.exists()) return@withContext ""
        file.readText(Charsets.UTF_8)
    }

    suspend fun saveExtensionFile(
        extension: ExtensionEntity,
        relativePath: String,
        newContent: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val file = resolveSafeExtensionFile(extension.installDirName, relativePath)
            file.parentFile?.mkdirs()
            file.writeText(newContent, Charsets.UTF_8)
            if (relativePath == "manifest.json") {
                val updated = ExtensionManifestParser.normalizeManifest(
                    manifestText = newContent,
                    fallbackId = extension.id,
                    sourceType = extension.sourceType,
                    installDirName = extension.installDirName
                ).copy(id = extension.id, enabled = extension.enabled, installedAt = extension.installedAt)
                dao.upsertExtension(updated)
                syncDnrRulesForAllEnabledExtensions()
            }
            if (relativePath == "manifest.json" || relativePath == extension.backgroundPath) {
                withContext(Dispatchers.Main) {
                    restartBackgroundWorker(extension.id)
                }
            }
        }
    }

    /**
     * Installs or updates extension web files (.html/.css/.js/.json/.txt/.md/.svg) from an OTA bundle
     * strictly inside filesDir/extensions without touching native/executable code.
     */
    suspend fun applyOtaExtensionFiles(
        extId: String,
        manifestJson: String?,
        files: Map<String, String>,
        enabledByDefault: Boolean = true
    ): Result<ExtensionEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanId = extId.trim()
            require(cleanId.isNotBlank()) { "ID d'extension OTA manquant." }

            val allowedExts = setOf("html", "htm", "css", "js", "mjs", "json", "md", "txt", "svg")
            val blockedExts = setOf("apk", "dex", "jar", "so", "elf", "exe", "sh", "bat", "bin", "dylib", "dll")
            fun validateRelPath(relPath: String) {
                val trimmed = relPath.trim()
                require(trimmed.isNotBlank() && !trimmed.startsWith("/") && !trimmed.contains("..")) {
                    "Chemin OTA invalide : $relPath"
                }
                val fileExt = trimmed.substringAfterLast('.', "").lowercase()
                require(fileExt !in blockedExts && fileExt in allowedExts) {
                    "Type de fichier non autorisé pour OTA : .$fileExt"
                }
            }

            files.keys.forEach { validateRelPath(it) }

            val existing = dao.getExtensionById(cleanId)
            val dirName = existing?.installDirName?.takeIf { it.isNotBlank() }
                ?: "ext_${cleanId.replace(Regex("[^a-zA-Z0-9_-]"), "_")}"
            val targetDir = File(extensionsRoot, dirName)
            targetDir.mkdirs()

            files.forEach { (relPath, content) ->
                val outFile = resolveSafeExtensionFile(dirName, relPath)
                outFile.parentFile?.mkdirs()
                outFile.writeText(content, Charsets.UTF_8)
            }

            val resolvedManifest = manifestJson?.trim()?.takeIf { it.isNotBlank() }
                ?: files["manifest.json"]
                ?: run {
                    val mFile = resolveSafeExtensionFile(dirName, "manifest.json")
                    if (mFile.exists()) mFile.readText(Charsets.UTF_8) else ""
                }
            require(resolvedManifest.isNotBlank()) { "manifest.json manquant pour l'extension OTA $cleanId" }

            if (manifestJson != null && !files.containsKey("manifest.json")) {
                resolveSafeExtensionFile(dirName, "manifest.json").writeText(resolvedManifest, Charsets.UTF_8)
            }

            val normalized = ExtensionManifestParser.normalizeManifest(
                manifestText = resolvedManifest,
                fallbackId = cleanId,
                sourceType = existing?.sourceType ?: "OTA_INTERNAL",
                installDirName = dirName,
                defaultEnabled = existing?.enabled ?: enabledByDefault
            ).copy(
                id = cleanId,
                enabled = existing?.enabled ?: enabledByDefault,
                installedAt = existing?.installedAt ?: System.currentTimeMillis()
            )
            dao.upsertExtension(normalized)
            syncDnrRulesForAllEnabledExtensions()
            if (normalized.enabled) {
                withContext(Dispatchers.Main) {
                    restartBackgroundWorker(cleanId)
                }
            }
            normalized
        }
    }

    suspend fun deleteExtension(extension: ExtensionEntity) = withContext(Dispatchers.IO) {
        withContext(Dispatchers.Main) {
            stopBackgroundWorker(extension.id)
        }
        val dir = File(extensionsRoot, extension.installDirName)
        if (dir.exists()) dir.deleteRecursively()
        dynamicDnrByExt.remove(extension.id)
        contextMenusByExt.remove(extension.id)
        webRequestWatchers.remove(extension.id)
        clearAllAlarms(extension.id)
        publishContextMenus()
        adBlockEngine?.removeExtensionDnrRules(extension.id)
        dao.clearExtensionStorage(extension.id)
        dao.deleteExtensionById(extension.id)
    }

    suspend fun buildInjectionScript(
        pageUrl: String,
        runAtPhase: String,
        tabNumericId: Int = 1
    ): String = withContext(Dispatchers.IO) {
        if (!pageUrl.startsWith("http://") && !pageUrl.startsWith("https://")) return@withContext ""
        val enabledExtensions = dao.getEnabledExtensions()
        if (enabledExtensions.isEmpty()) return@withContext ""

        val sb = StringBuilder()
        for (ext in enabledExtensions) {
            val contentScripts = ExtensionManifestParser.parseContentScripts(ext.contentScriptsJson)
            val matching = contentScripts.filter { cs ->
                val matchesPhase = when (runAtPhase) {
                    "document_start" -> cs.runAt == "document_start"
                    else -> cs.runAt != "document_start"
                }
                matchesPhase &&
                    cs.matches.any { ExtensionManifestParser.matchesWebExtPattern(pageUrl, it) } &&
                    cs.excludeMatches.none { ExtensionManifestParser.matchesWebExtPattern(pageUrl, it) }
            }
            if (matching.isEmpty()) continue

            val storageJson = loadStorageJsonAndWarmCache(ext.id)
            val manifestText = runCatching {
                resolveSafeExtensionFile(ext.installDirName, "manifest.json").readText(Charsets.UTF_8)
            }.getOrDefault("{}")

            sb.append("(function(){\n")
            sb.append(
                BuiltinMediaExtensionSource.buildWebExtPolyfillJs(
                    extId = ext.id,
                    manifestJson = manifestText,
                    initialStorageJson = storageJson,
                    isPanelContext = false,
                    contextRole = "tab",
                    tabNumericId = tabNumericId
                )
            )
            extensionNameCache[ext.id] = ext.name
            logExtensionDebug(ext.id, "INFO", "content", "Injection (${matching.size} bloc(s), $runAtPhase) sur ${pageUrl.take(90)}", ext.name)
            for (cs in matching) {
                for (cssRel in cs.cssFiles) {
                    val cssCode = runCatching {
                        resolveSafeExtensionFile(ext.installDirName, cssRel).readText(Charsets.UTF_8)
                    }.getOrNull() ?: continue
                    val encodedCss = JSONObject.quote(cssCode)
                    sb.append(
                        """
                        try {
                          var st = document.createElement('style');
                          st.setAttribute('data-kestrel-ext', ${JSONObject.quote(ext.id)});
                          st.textContent = $encodedCss;
                          (document.head || document.documentElement).appendChild(st);
                        } catch(e) {}
                        """.trimIndent()
                    ).append('\n')
                }
                for (jsRel in cs.jsFiles) {
                    val jsCode = runCatching {
                        resolveSafeExtensionFile(ext.installDirName, jsRel).readText(Charsets.UTF_8)
                    }.getOrNull() ?: continue
                    sb.append("try {\n")
                    sb.append(jsCode)
                    sb.append("\n} catch(err) { console.warn('[KestrelExt:${ext.name}]', err); try { window.KestrelExtBridge && window.KestrelExtBridge.reportDebugLog(${JSONObject.quote(ext.id)}, 'ERROR', ${JSONObject.quote(jsRel)}, String(err && err.message ? err.message : err)); } catch(_e) {} }\n")
                }
            }
            sb.append("})();\n")
        }
        sb.toString()
    }

    suspend fun loadPopupHtml(
        extension: ExtensionEntity,
        preferSidePanel: Boolean = false
    ): String = withContext(Dispatchers.IO) {
        val targetRel = if (preferSidePanel) {
            extension.sidePanelPath ?: extension.popupPath ?: "index.html"
        } else {
            extension.popupPath ?: extension.sidePanelPath ?: "index.html"
        }
        val htmlFile = resolveSafeExtensionFile(extension.installDirName, targetRel)
        if (!htmlFile.exists()) {
            return@withContext buildFallbackPanelHtml(extension)
        }
        val rawHtml = htmlFile.readText(Charsets.UTF_8)
        val htmlParentRel = targetRel.substringBeforeLast('/', "")
        val inlinedHtml = inlineRelativeAssets(extension.installDirName, htmlParentRel, rawHtml)

        val storageJson = loadStorageJsonAndWarmCache(extension.id)
        val manifestText = runCatching {
            resolveSafeExtensionFile(extension.installDirName, "manifest.json").readText(Charsets.UTF_8)
        }.getOrDefault("{}")
        val polyfillTag = "<script>(function(){${BuiltinMediaExtensionSource.buildWebExtPolyfillJs(extension.id, manifestText, storageJson, isPanelContext = true, contextRole = "panel", tabNumericId = 0)}})();</script>"
        val headMatch = Regex("<head\\b[^>]*>", RegexOption.IGNORE_CASE).find(inlinedHtml)
        if (headMatch != null) {
            val insertPos = headMatch.range.last + 1
            inlinedHtml.substring(0, insertPos) + polyfillTag + inlinedHtml.substring(insertPos)
        } else {
            "$polyfillTag\n$inlinedHtml"
        }
    }

    private fun buildFallbackPanelHtml(extension: ExtensionEntity): String {
        val safeName = escapeHtml(extension.name)
        val safeDesc = escapeHtml(extension.description.ifBlank { "Extension Web active sur l'onglet en cours." })
        return """
            <!DOCTYPE html>
            <html lang="fr">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <style>
                body { font-family: system-ui, sans-serif; padding: 14px; margin: 0; background: #0f172a; color: #e2e8f0; }
                h3 { margin: 0 0 4px; font-size: 15px; color: #f8fafc; }
                p { margin: 0 0 10px; font-size: 12px; color: #94a3b8; }
                .badge { display: inline-block; padding: 2px 8px; border-radius: 99px; background: #1e293b; color: #38bdf8; font-size: 11px; margin-bottom: 10px; }
              </style>
            </head>
            <body>
              <span class="badge">MV${extension.manifestVersion} • v${escapeHtml(extension.version)}</span>
              <h3>$safeName</h3>
              <p>$safeDesc</p>
              <p>Les scripts de contenu de cette extension sont injectés automatiquement dans votre navigation.</p>
            </body>
            </html>
        """.trimIndent()
    }

    private fun inlineRelativeAssets(installDirName: String, baseRelDir: String, html: String): String {
        var result = html
        val scriptRegex = Regex("""<script\b[^>]*\bsrc=["']([^"']+)["'][^>]*>\s*</script>""", RegexOption.IGNORE_CASE)
        result = scriptRegex.replace(result) { match ->
            val src = match.groupValues[1]
            if (src.startsWith("http://") || src.startsWith("https://") || src.startsWith("//")) {
                match.value
            } else {
                val resolved = if (baseRelDir.isBlank() || src.startsWith("/")) src.trimStart('/') else "$baseRelDir/$src"
                val jsText = runCatching { resolveSafeExtensionFile(installDirName, resolved).readText(Charsets.UTF_8) }.getOrNull()
                if (jsText != null) "<script>\n$jsText\n</script>" else match.value
            }
        }
        val linkCssRegex = Regex("""<link\b[^>]*\brel=["']stylesheet["'][^>]*\bhref=["']([^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE)
        result = linkCssRegex.replace(result) { match ->
            val href = match.groupValues[1]
            if (href.startsWith("http://") || href.startsWith("https://") || href.startsWith("//")) {
                match.value
            } else {
                val resolved = if (baseRelDir.isBlank() || href.startsWith("/")) href.trimStart('/') else "$baseRelDir/$href"
                val cssText = runCatching { resolveSafeExtensionFile(installDirName, resolved).readText(Charsets.UTF_8) }.getOrNull()
                if (cssText != null) "<style>\n$cssText\n</style>" else match.value
            }
        }
        return result
    }

    suspend fun resolveExtensionScriptsForTab(
        extensionId: String,
        files: List<String>,
        tabNumericId: Int = 1
    ): String = withContext(Dispatchers.IO) {
        val ext = dao.getEnabledExtensions().firstOrNull { it.id == extensionId } ?: return@withContext ""
        val storageJson = loadStorageJsonAndWarmCache(ext.id)
        val manifestText = runCatching {
            resolveSafeExtensionFile(ext.installDirName, "manifest.json").readText(Charsets.UTF_8)
        }.getOrDefault("{}")
        buildString {
            append("(function(){\n")
            append(
                BuiltinMediaExtensionSource.buildWebExtPolyfillJs(
                    extId = ext.id,
                    manifestJson = manifestText,
                    initialStorageJson = storageJson,
                    isPanelContext = false,
                    contextRole = "tab",
                    tabNumericId = tabNumericId
                )
            ).append('\n')
            for (rel in files) {
                val code = runCatching {
                    resolveSafeExtensionFile(ext.installDirName, rel).readText(Charsets.UTF_8)
                }.getOrNull() ?: continue
                append("try {\n").append(code).append("\n} catch(err) { console.warn('[KestrelExt]', err); }\n")
            }
            append("})();\n")
        }
    }

    private suspend fun loadStorageJsonAndWarmCache(extensionId: String): String {
        val map = ensureStorageMap(extensionId)
        return JSONObject().apply {
            map.forEach { (k, v) -> put(k, v) }
        }.toString()
    }

    private fun ensureStorageMap(extensionId: String): ConcurrentHashMap<String, String> {
        memoryStorageCache[extensionId]?.let { return it }
        val loaded = ConcurrentHashMap<String, String>()
        runBlocking(Dispatchers.IO) {
            dao.getExtensionStorage(extensionId).forEach { entry ->
                loaded[entry.storageKey] = entry.valueJson
            }
        }
        return memoryStorageCache.putIfAbsent(extensionId, loaded) ?: loaded
    }

    fun getStorageSnapshotJson(extensionId: String): String {
        val map = ensureStorageMap(extensionId)
        return JSONObject().apply {
            map.forEach { (k, v) -> put(k, v) }
        }.toString()
    }

    private fun parseJsonValueOrNull(rawJson: String?): Any {
        if (rawJson == null) return JSONObject.NULL
        return runCatching { JSONTokener(rawJson).nextValue() ?: JSONObject.NULL }.getOrDefault(rawJson)
    }

    private fun emitStorageChanged(extensionId: String, changesObj: JSONObject) {
        if (changesObj.length() == 0) return
        val js = "window.__kestrelDispatchStorageChanged && window.__kestrelDispatchStorageChanged(${JSONObject.quote(extensionId)}, ${JSONObject.quote(changesObj.toString())}, 'local');"
        dispatchToBackgroundWorker(extensionId, js)
        dispatchToPanelWebViews(extensionId, js)
        runtimeHost?.getActiveTabInfo()?.let { active ->
            runtimeHost?.evaluateJsInTab(active.stringId, js)
        }
        onExtensionStorageChanged?.invoke(extensionId)
    }

    fun setStorageValueSync(extensionId: String, key: String, valueJson: String) {
        val map = ensureStorageMap(extensionId)
        val oldRaw = map.put(key, valueJson)
        val changes = JSONObject().apply {
            put(key, JSONObject().apply {
                put("oldValue", parseJsonValueOrNull(oldRaw))
                put("newValue", parseJsonValueOrNull(valueJson))
            })
        }
        emitStorageChanged(extensionId, changes)
        logExtensionDebug(extensionId, "API", "storage.set", "Clé '$key' mise à jour (${valueJson.length} octets)")
        runtimeScope.launch(Dispatchers.IO) {
            dao.putExtensionStorage(ExtensionStorageEntity(extensionId, key, valueJson))
        }
    }

    fun setStorageBatchSync(extensionId: String, batchJson: String) {
        val obj = runCatching { JSONObject(batchJson) }.getOrNull() ?: return
        val map = ensureStorageMap(extensionId)
        val changes = JSONObject()
        val toPersist = mutableListOf<ExtensionStorageEntity>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val newRaw = obj.optString(k)
            val oldRaw = map.put(k, newRaw)
            changes.put(k, JSONObject().apply {
                put("oldValue", parseJsonValueOrNull(oldRaw))
                put("newValue", parseJsonValueOrNull(newRaw))
            })
            toPersist.add(ExtensionStorageEntity(extensionId, k, newRaw))
        }
        emitStorageChanged(extensionId, changes)
        if (toPersist.isNotEmpty()) {
            runtimeScope.launch(Dispatchers.IO) {
                toPersist.forEach { dao.putExtensionStorage(it) }
            }
        }
    }

    fun removeStorageKeySync(extensionId: String, key: String) {
        val map = ensureStorageMap(extensionId)
        val oldRaw = map.remove(key) ?: return
        val changes = JSONObject().apply {
            put(key, JSONObject().apply {
                put("oldValue", parseJsonValueOrNull(oldRaw))
                put("newValue", JSONObject.NULL)
            })
        }
        emitStorageChanged(extensionId, changes)
        runtimeScope.launch(Dispatchers.IO) {
            dao.removeExtensionStorageKey(extensionId, key)
        }
    }

    fun clearStorageSync(extensionId: String) {
        val map = ensureStorageMap(extensionId)
        val changes = JSONObject()
        map.forEach { (k, oldRaw) ->
            changes.put(k, JSONObject().apply {
                put("oldValue", parseJsonValueOrNull(oldRaw))
                put("newValue", JSONObject.NULL)
            })
        }
        map.clear()
        emitStorageChanged(extensionId, changes)
        runtimeScope.launch(Dispatchers.IO) {
            dao.clearExtensionStorage(extensionId)
        }
    }

    suspend fun setStorageValue(extensionId: String, key: String, valueJson: String) {
        setStorageValueSync(extensionId, key, valueJson)
    }

    suspend fun removeStorageKey(extensionId: String, key: String) {
        removeStorageKeySync(extensionId, key)
    }

    suspend fun clearStorage(extensionId: String) {
        clearStorageSync(extensionId)
    }

    // --- MV3 Background Service Worker & Panel Host ---

    fun registerPanelWebView(extId: String, webView: WebView) {
        val list = panelWebViews.getOrPut(extId) { java.util.Collections.synchronizedList(mutableListOf()) }
        synchronized(list) {
            if (!list.contains(webView)) list.add(webView)
        }
    }

    fun unregisterPanelWebView(extId: String, webView: WebView) {
        val list = panelWebViews[extId] ?: return
        synchronized(list) {
            list.remove(webView)
        }
    }

    private fun dispatchToPanelWebViews(extId: String, jsCode: String) {
        val list = panelWebViews[extId]?.toList().orEmpty()
        list.forEach { wv ->
            wv.post { wv.evaluateJavascript(jsCode, null) }
        }
    }

    fun evaluateInBackgroundWorker(extId: String, jsCode: String) {
        dispatchToBackgroundWorker(extId, jsCode)
    }

    fun hasBackgroundWorker(extId: String): Boolean = backgroundWorkers.containsKey(extId)

    private fun dispatchToBackgroundWorker(extId: String, jsCode: String) {
        runtimeScope.launch(Dispatchers.Main.immediate) {
            val entry = backgroundWorkers[extId]
            if (entry != null) {
                if (entry.ready) {
                    entry.webView.evaluateJavascript(jsCode, null)
                } else {
                    entry.pendingJs.add(jsCode)
                }
            }
        }
    }

    private fun publishBackgroundWebViews() {
        _backgroundWebViewsFlow.value = backgroundWorkers.values.map { it.webView }
    }

    fun syncBackgroundWorkers() {
        runtimeScope.launch(Dispatchers.Main.immediate) {
            val enabledList = withContext(Dispatchers.IO) { dao.getEnabledExtensions() }
            val expectedIds = enabledList.filter { !it.backgroundPath.isNullOrBlank() }.associateBy { it.id }

            // Stop removed/disabled workers
            backgroundWorkers.keys.toList().forEach { id ->
                val expected = expectedIds[id]
                val current = backgroundWorkers[id]
                if (expected == null || current == null || expected.backgroundPath != current.extension.backgroundPath) {
                    stopBackgroundWorkerInternal(id)
                }
            }

            // Start missing workers
            expectedIds.values.forEach { ext ->
                if (!backgroundWorkers.containsKey(ext.id)) {
                    startBackgroundWorkerInternal(ext)
                }
            }
            publishBackgroundWebViews()
        }
    }

    fun restartBackgroundWorker(extId: String) {
        runtimeScope.launch(Dispatchers.Main.immediate) {
            stopBackgroundWorkerInternal(extId)
            val ext = withContext(Dispatchers.IO) {
                dao.getEnabledExtensions().firstOrNull { it.id == extId }
            }
            if (ext != null && !ext.backgroundPath.isNullOrBlank()) {
                startBackgroundWorkerInternal(ext)
            }
            publishBackgroundWebViews()
        }
    }

    fun stopBackgroundWorker(extId: String) {
        runtimeScope.launch(Dispatchers.Main.immediate) {
            stopBackgroundWorkerInternal(extId)
            publishBackgroundWebViews()
        }
    }

    fun stopAllBackgroundWorkers() {
        activeAlarms.values.forEach { it.job.cancel() }
        activeAlarms.clear()
        backgroundWorkers.keys.toList().forEach { id ->
            stopBackgroundWorkerInternal(id)
        }
        publishBackgroundWebViews()
    }

    private fun stopBackgroundWorkerInternal(extId: String) {
        backgroundWorkers.remove(extId)?.let { entry ->
            runCatching {
                entry.webView.markDestroyed()
                entry.webView.stopLoading()
                entry.webView.onPause()
                entry.webView.removeAllViews()
                entry.webView.destroy()
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun startBackgroundWorkerInternal(ext: ExtensionEntity) {
        val bgPath = ext.backgroundPath ?: return
        val bgData = withContext(Dispatchers.IO) {
            val bgCode = runCatching {
                resolveSafeExtensionFile(ext.installDirName, bgPath).readText(Charsets.UTF_8)
            }.getOrNull() ?: return@withContext null
            val manifestText = runCatching {
                resolveSafeExtensionFile(ext.installDirName, "manifest.json").readText(Charsets.UTF_8)
            }.getOrDefault("{}")
            val storageJson = loadStorageJsonAndWarmCache(ext.id)
            Triple(bgCode, manifestText, storageJson)
        } ?: return

        val (bgCode, manifestText, storageJson) = bgData
        val polyfillJs = BuiltinMediaExtensionSource.buildWebExtPolyfillJs(
            extId = ext.id,
            manifestJson = manifestText,
            initialStorageJson = storageJson,
            isPanelContext = true,
            contextRole = "bg",
            tabNumericId = 0
        )
        val safeBgCode = bgCode.replace("</script>", "<\\/script>", ignoreCase = true)
        val html = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8" /></head>
            <body>
            <script>
            try {
              Object.defineProperty(document, 'hidden', { configurable: true, get: function() { return false; } });
              Object.defineProperty(document, 'visibilityState', { configurable: true, get: function() { return 'visible'; } });
              document.hasFocus = function() { return true; };
            } catch (e) {}
            </script>
            <script>
            $polyfillJs
            </script>
            <script>
            try {
            $safeBgCode
            } catch (err) {
              console.error('[KestrelExtBgError:${ext.id}]', err && err.stack ? err.stack : err);
            }
            </script>
            </body>
            </html>
        """.trimIndent()

        val wv = KeepAliveWorkerWebView(appContext)
        val entry = BackgroundWorkerEntry(extension = ext, webView = wv, ready = false)
        backgroundWorkers[ext.id] = entry

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(wv, true)

        extensionNameCache[ext.id] = ext.name
        logExtensionDebug(ext.id, "INFO", "background", "Service worker démarré (${ext.backgroundPath})", ext.name)
        wv.addJavascriptInterface(createExtJsBridge(runtimeScope), "KestrelExtBridge")
        wv.addJavascriptInterface(createPanelJsBridge(), "KestrelPanelBridge")
        wv.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                if (consoleMessage != null) {
                    val lvl = when (consoleMessage.messageLevel()) {
                        ConsoleMessage.MessageLevel.ERROR -> "ERROR"
                        ConsoleMessage.MessageLevel.WARNING -> "WARN"
                        else -> "INFO"
                    }
                    logExtensionDebug(
                        extensionId = ext.id,
                        level = lvl,
                        source = "bg:${consoleMessage.lineNumber()}",
                        message = consoleMessage.message().orEmpty(),
                        extensionName = ext.name
                    )
                    Log.d("KestrelExtBg[${ext.id}]", "${consoleMessage.message()} (${consoleMessage.lineNumber()})")
                }
                return true
            }

            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                result?.confirm()
                return true
            }
        }
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                entry.ready = true
                if (entry.pendingJs.isNotEmpty()) {
                    val pending = entry.pendingJs.toList()
                    entry.pendingJs.clear()
                    pending.forEach { js ->
                        view?.evaluateJavascript(js, null)
                    }
                }
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                stopBackgroundWorkerInternal(ext.id)
                publishBackgroundWebViews()
                return true
            }
        }
        runCatching {
            val wSpec = android.view.View.MeasureSpec.makeMeasureSpec(412, android.view.View.MeasureSpec.EXACTLY)
            val hSpec = android.view.View.MeasureSpec.makeMeasureSpec(892, android.view.View.MeasureSpec.EXACTLY)
            wv.measure(wSpec, hSpec)
            wv.layout(0, 0, 412, 892)
        }
        wv.onResume()
        wv.loadDataWithBaseURL(
            "https://extension.kestrel.local/bg/${ext.id}.html",
            html,
            "text/html",
            "UTF-8",
            null
        )
    }

    // --- Context Dispatchers & Messaging ---

    fun evaluateJsInContext(extId: String, ctxKey: String, jsCode: String) {
        when {
            ctxKey.startsWith("bg:") -> dispatchToBackgroundWorker(ctxKey.removePrefix("bg:").ifBlank { extId }, jsCode)
            ctxKey.startsWith("panel:") -> dispatchToPanelWebViews(ctxKey.removePrefix("panel:").ifBlank { extId }, jsCode)
            ctxKey.startsWith("tabnum:") -> {
                val num = ctxKey.removePrefix("tabnum:").toIntOrNull() ?: 0
                val strId = resolveTabStringId(num) ?: return
                runtimeHost?.evaluateJsInTab(strId, jsCode)
            }
            ctxKey.startsWith("tab:") -> {
                val strId = ctxKey.removePrefix("tab:")
                runtimeHost?.evaluateJsInTab(strId, jsCode)
            }
        }
    }

    private fun resolveRequestInContext(extId: String, ctxKey: String, reqId: String, respJson: String, errMsg: String = "") {
        if (ctxKey.isBlank() || reqId.isBlank()) return
        val js = "window.__kestrelResolveRequest && window.__kestrelResolveRequest(${JSONObject.quote(extId)}, ${JSONObject.quote(reqId)}, ${JSONObject.quote(respJson)}, ${JSONObject.quote(errMsg)});"
        evaluateJsInContext(extId, ctxKey, js)
    }

    fun routeRuntimeMessage(
        extId: String,
        ctxRole: String,
        tabNumId: Int,
        senderCtxKey: String,
        reqId: String,
        payloadJson: String
    ) {
        logExtensionDebug(extId, "API", "runtime.msg", "$ctxRole -> ${payloadJson.take(120)}")
        val senderObj = JSONObject().apply {
            put("id", extId)
            if (ctxRole == "tab") {
                val tabInfo = runtimeHost?.getTabInfoByNumericId(tabNumId)
                if (tabInfo != null) {
                    put("tab", JSONObject().apply {
                        put("id", tabInfo.numericId)
                        put("url", tabInfo.url)
                        put("title", tabInfo.title)
                        put("active", tabInfo.active)
                    })
                    put("url", tabInfo.url)
                }
            }
        }
        val hasBg = backgroundWorkers.containsKey(extId)
        val hasPanel = !panelWebViews[extId].isNullOrEmpty()

        val jsWithReq = "window.__kestrelDispatchMessage && window.__kestrelDispatchMessage(${JSONObject.quote(extId)}, ${JSONObject.quote(senderObj.toString())}, ${JSONObject.quote(reqId)}, ${JSONObject.quote(senderCtxKey)}, ${JSONObject.quote(payloadJson)});"
        val jsNotifyOnly = "window.__kestrelDispatchMessage && window.__kestrelDispatchMessage(${JSONObject.quote(extId)}, ${JSONObject.quote(senderObj.toString())}, '', '', ${JSONObject.quote(payloadJson)});"

        when (ctxRole) {
            "tab" -> {
                when {
                    hasBg -> {
                        dispatchToBackgroundWorker(extId, jsWithReq)
                        if (hasPanel) dispatchToPanelWebViews(extId, jsNotifyOnly)
                    }
                    hasPanel -> dispatchToPanelWebViews(extId, jsWithReq)
                    else -> resolveRequestInContext(extId, senderCtxKey, reqId, "null", "Could not establish connection. Receiving end does not exist.")
                }
            }
            "panel" -> {
                if (hasBg) {
                    dispatchToBackgroundWorker(extId, jsWithReq)
                } else {
                    val activeStrId = runtimeHost?.getActiveTabInfo()?.stringId
                    if (activeStrId != null) {
                        runtimeHost?.evaluateJsInTab(activeStrId, jsWithReq)
                    } else {
                        resolveRequestInContext(extId, senderCtxKey, reqId, "null", "Could not establish connection.")
                    }
                }
            }
            "bg" -> {
                if (hasPanel) {
                    dispatchToPanelWebViews(extId, jsWithReq)
                } else {
                    resolveRequestInContext(extId, senderCtxKey, reqId, "null", "Could not establish connection.")
                }
            }
            else -> resolveRequestInContext(extId, senderCtxKey, reqId, "null", "")
        }
    }

    fun routeMessageResponse(extId: String, targetCtxKey: String, reqId: String, respJson: String, errMsg: String) {
        resolveRequestInContext(extId, targetCtxKey, reqId, respJson, errMsg)
    }

    // --- chrome.alarms ---

    fun alarmCreate(extId: String, name: String, whenMs: Long, periodMs: Long) {
        val alarmKey = "$extId|$name"
        activeAlarms.remove(alarmKey)?.job?.cancel()
        val job = runtimeScope.launch(Dispatchers.Main.immediate) {
            val initialDelay = (whenMs - System.currentTimeMillis()).coerceAtLeast(10L)
            delay(initialDelay)
            while (isActive) {
                val alarmObj = JSONObject().apply {
                    put("name", name)
                    put("scheduledTime", System.currentTimeMillis())
                    if (periodMs > 0L) put("periodInMinutes", periodMs / 60000.0)
                }
                val js = "window.__kestrelDispatchAlarm && window.__kestrelDispatchAlarm(${JSONObject.quote(extId)}, ${JSONObject.quote(alarmObj.toString())});"
                dispatchToBackgroundWorker(extId, js)
                if (periodMs <= 0L) {
                    activeAlarms.remove(alarmKey)
                    break
                }
                delay(periodMs.coerceAtLeast(1000L))
            }
        }
        activeAlarms[alarmKey] = AlarmEntry(extId, name, whenMs, periodMs, job)
    }

    fun alarmClear(extId: String, name: String): Boolean {
        val entry = activeAlarms.remove("$extId|$name") ?: return false
        entry.job.cancel()
        return true
    }

    fun clearAllAlarms(extId: String) {
        activeAlarms.keys.filter { it.startsWith("$extId|") }.forEach { key ->
            activeAlarms.remove(key)?.job?.cancel()
        }
    }

    fun alarmGetJson(extId: String, name: String): String {
        val entry = activeAlarms["$extId|$name"] ?: return "null"
        return JSONObject().apply {
            put("name", entry.name)
            put("scheduledTime", entry.scheduledTime)
            if (entry.periodMs > 0L) put("periodInMinutes", entry.periodMs / 60000.0)
        }.toString()
    }

    fun alarmGetAllJson(extId: String): String {
        val arr = JSONArray()
        activeAlarms.values.filter { it.extId == extId }.forEach { entry ->
            arr.put(JSONObject().apply {
                put("name", entry.name)
                put("scheduledTime", entry.scheduledTime)
                if (entry.periodMs > 0L) put("periodInMinutes", entry.periodMs / 60000.0)
            })
        }
        return arr.toString()
    }

    // --- chrome.cookies ---

    fun cookiesGetAllJson(detailsJson: String): String {
        val details = runCatching { JSONObject(detailsJson) }.getOrDefault(JSONObject())
        val domainRaw = details.optString("domain").trim().trimStart('.')
        val explicitUrl = details.optString("url").trim()
        val nameFilter = details.optString("name").trim()

        val candidateUrls = buildList {
            if (explicitUrl.isNotBlank()) add(explicitUrl)
            if (domainRaw.isNotBlank()) {
                add("https://$domainRaw/")
                add("https://www.$domainRaw/")
            }
        }
        if (candidateUrls.isEmpty()) return "[]"

        val cm = CookieManager.getInstance()
        runCatching { cm.flush() }
        val seenNames = mutableSetOf<String>()
        val resultArr = JSONArray()
        for (targetUrl in candidateUrls) {
            val cookieStr = runCatching { cm.getCookie(targetUrl) }.getOrNull().orEmpty()
            if (cookieStr.isBlank()) continue
            val resolvedDomain = runCatching { Uri.parse(targetUrl).host.orEmpty() }.getOrDefault(domainRaw)
            cookieStr.split(';').forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) return@forEach
                val cName = pair.substring(0, idx).trim()
                val cVal = pair.substring(idx + 1).trim()
                if (cName.isBlank()) return@forEach
                if (nameFilter.isNotBlank() && cName != nameFilter) return@forEach
                if (!seenNames.add(cName)) return@forEach
                resultArr.put(JSONObject().apply {
                    put("name", cName)
                    put("value", cVal)
                    put("domain", if (domainRaw.isNotBlank()) ".$domainRaw" else resolvedDomain)
                    put("path", "/")
                    put("secure", targetUrl.startsWith("https://", ignoreCase = true))
                    put("httpOnly", false)
                    put("session", false)
                    put("storeId", "0")
                })
            }
        }
        return resultArr.toString()
    }

    // --- chrome.webRequest ---

    fun registerWebRequestFilter(extId: String, urlsJson: String) {
        val arr = runCatching { JSONArray(urlsJson) }.getOrNull() ?: return
        val patterns = buildList {
            for (i in 0 until arr.length()) {
                val p = arr.optString(i).trim()
                if (p.isNotBlank()) add(p)
            }
        }
        if (patterns.isNotEmpty()) {
            webRequestWatchers[extId] = patterns
        }
    }

    fun hasAnyWebRequestWatchers(): Boolean = webRequestWatchers.isNotEmpty()

    fun matchesAnyWebRequestWatcher(url: String): Boolean {
        if (webRequestWatchers.isEmpty()) return false
        return webRequestWatchers.values.any { patterns ->
            patterns.any { ExtensionManifestParser.matchesWebExtPattern(url, it) }
        }
    }

    fun dispatchWebRequestEvent(
        method: String,
        url: String,
        resourceType: String,
        rawBody: String? = null,
        headersMap: Map<String, String>? = null,
        fromJsHook: Boolean = false
    ) {
        if (webRequestWatchers.isEmpty()) return
        val upperMethod = method.uppercase().ifBlank { "GET" }
        val dedupeKey = "$upperMethod|$url"
        val now = System.currentTimeMillis()
        if (!fromJsHook) {
            val prev = recentWebRequestEvents[dedupeKey]
            if (prev != null && (now - prev) < 250L) return
        } else {
            recentWebRequestEvents[dedupeKey] = now
            if (recentWebRequestEvents.size > 200) recentWebRequestEvents.clear()
        }

        val chromeType = when (resourceType.uppercase()) {
            "DOC" -> "main_frame"
            "XHR" -> "xmlhttprequest"
            "JS" -> "script"
            "CSS" -> "stylesheet"
            "IMG" -> "image"
            "FONT" -> "font"
            else -> "other"
        }

        val details = JSONObject().apply {
            put("requestId", "req_$now")
            put("url", url)
            put("method", upperMethod)
            put("type", chromeType)
            put("timeStamp", now)
            put("tabId", runtimeHost?.getActiveTabInfo()?.numericId ?: 1)
            if (!rawBody.isNullOrEmpty()) {
                val bytes = rawBody.toByteArray(Charsets.UTF_8)
                val arr = JSONArray()
                bytes.forEach { b -> arr.put(b.toInt() and 0xFF) }
                put("__rawBodyBytes", arr)
            }
            if (!headersMap.isNullOrEmpty()) {
                val hdrArr = JSONArray()
                headersMap.forEach { (k, v) ->
                    hdrArr.put(JSONObject().apply {
                        put("name", k)
                        put("value", v)
                    })
                }
                put("requestHeaders", hdrArr)
            }
        }
        val detailsJson = details.toString()

        webRequestWatchers.forEach { (extId, patterns) ->
            if (patterns.any { ExtensionManifestParser.matchesWebExtPattern(url, it) }) {
                val js = "window.__kestrelDispatchWebRequest && window.__kestrelDispatchWebRequest(${JSONObject.quote(extId)}, ${JSONObject.quote(detailsJson)});"
                dispatchToBackgroundWorker(extId, js)
            }
        }
    }

    // --- Shared Runtime / Panel JS Bridge Factories ---

    fun createExtJsBridge(
        scope: CoroutineScope = runtimeScope,
        onElementPickedCallback: (host: String, selector: String) -> Unit = { _, _ -> },
        onDomNodeInspectedCallback: (SelectedDomNode) -> Unit = {}
    ): KestrelExtJsBridge = KestrelExtJsBridge(
        extensionManager = this,
        scope = scope,
        onElementPickedCallback = onElementPickedCallback,
        onDomNodeInspectedCallback = onDomNodeInspectedCallback
    )

    fun createPanelJsBridge(
        getTabIdOverride: (() -> String)? = null,
        getTabUrlOverride: (() -> String)? = null,
        getTabTitleOverride: (() -> String)? = null,
        onOpenTabFallback: ((String) -> Unit)? = null,
        onDownloadFallback: ((String, String, String) -> Unit)? = null,
        onExecuteFilesFallback: ((String, List<String>) -> Unit)? = null,
        onRelayMessageFallback: ((String, String) -> Unit)? = null,
        onInspectM3u8JsonOverride: (suspend (String) -> String)? = null
    ): KestrelPanelJsBridge = KestrelPanelJsBridge(
        extensionManager = this,
        scope = runtimeScope,
        getTabIdOverride = getTabIdOverride,
        getTabUrlOverride = getTabUrlOverride,
        getTabTitleOverride = getTabTitleOverride,
        onOpenTabFallback = onOpenTabFallback,
        onDownloadFallback = onDownloadFallback,
        onExecuteFilesFallback = onExecuteFilesFallback,
        onRelayMessageFallback = onRelayMessageFallback,
        onInspectM3u8JsonOverride = onInspectM3u8JsonOverride
    )

    internal fun getRuntimeHostOrNull(): ExtensionRuntimeHost? = runtimeHost
    internal fun getRuntimeScope(): CoroutineScope = runtimeScope

    private fun downloadArchiveBytesWithRedirects(startUrl: String): ByteArray {
        var currentUrl = startUrl
        for (hop in 0 until 6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15000
                readTimeout = 30000
                requestMethod = "GET"
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                )
                setRequestProperty("Accept", "*/*")
            }
            try {
                val code = conn.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val loc = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("Redirection invalide ($code).")
                    currentUrl = URL(URL(currentUrl), loc).toString()
                    continue
                }
                if (code == 204 || code == 404) {
                    throw IllegalStateException("Extension introuvable sur le Chrome Web Store (HTTP $code).")
                }
                if (code !in 200..299) {
                    throw IllegalStateException("Erreur serveur Chrome Web Store (HTTP $code).")
                }
                val declaredLen = conn.contentLengthLong
                if (declaredLen > MAX_EXTENSION_ARCHIVE_BYTES) {
                    throw IllegalStateException("Archive trop volumineuse (max 25 Mo).")
                }
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                conn.inputStream.use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_EXTENSION_ARCHIVE_BYTES) {
                            throw IllegalStateException("Archive trop volumineuse (max 25 Mo).")
                        }
                        out.write(buf, 0, read)
                    }
                }
                val bytes = out.toByteArray()
                if (bytes.isEmpty()) {
                    throw IllegalStateException("Le Chrome Web Store n'a renvoyé aucun fichier.")
                }
                return bytes
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalStateException("Trop de redirections lors du téléchargement de l'extension.")
    }

    private fun loadLocaleMessagesMap(installDirName: String, defaultLocale: String?): Map<String, String> {
        val candidates = listOfNotNull(
            "fr",
            defaultLocale?.takeIf { it.isNotBlank() },
            "en",
            "en_US",
            "en_GB"
        ).distinct()
        for (loc in candidates) {
            val file = runCatching { resolveSafeExtensionFile(installDirName, "_locales/$loc/messages.json") }.getOrNull()
            if (file != null && file.exists() && file.isFile) {
                val parsed = runCatching { JSONObject(file.readText(Charsets.UTF_8)) }.getOrNull() ?: continue
                val map = mutableMapOf<String, String>()
                val keys = parsed.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val msg = parsed.optJSONObject(key)?.optString("message").orEmpty()
                    if (msg.isNotBlank()) map[key.lowercase()] = msg
                }
                if (map.isNotEmpty()) return map
            }
        }
        return emptyMap()
    }

    private fun resolveMsgTokens(raw: String, messages: Map<String, String>): String {
        if (!raw.contains("__MSG_") || messages.isEmpty()) return raw
        return MSG_TOKEN_REGEX.replace(raw) { match ->
            val key = match.groupValues[1].lowercase()
            messages[key] ?: match.value
        }
    }

    private fun openZipPayloadStream(rawBytes: ByteArray): InputStream {
        if (rawBytes.size >= 12 &&
            rawBytes[0] == 'C'.code.toByte() &&
            rawBytes[1] == 'r'.code.toByte() &&
            rawBytes[2] == '2'.code.toByte() &&
            rawBytes[3] == '4'.code.toByte()
        ) {
            val version = ByteBuffer.wrap(rawBytes, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (version == 3) {
                val headerSize = ByteBuffer.wrap(rawBytes, 8, 4).order(ByteOrder.LITTLE_ENDIAN).int
                val zipOffset = 12 + headerSize
                if (headerSize >= 0 && zipOffset + 4 <= rawBytes.size && isPkZipHeaderAt(rawBytes, zipOffset)) {
                    return ByteArrayInputStream(rawBytes, zipOffset, rawBytes.size - zipOffset)
                }
            } else if (version == 2 && rawBytes.size >= 16) {
                val pubKeyLen = ByteBuffer.wrap(rawBytes, 8, 4).order(ByteOrder.LITTLE_ENDIAN).int
                val sigLen = ByteBuffer.wrap(rawBytes, 12, 4).order(ByteOrder.LITTLE_ENDIAN).int
                val zipOffset = 16 + pubKeyLen + sigLen
                if (pubKeyLen >= 0 && sigLen >= 0 && zipOffset + 4 <= rawBytes.size && isPkZipHeaderAt(rawBytes, zipOffset)) {
                    return ByteArrayInputStream(rawBytes, zipOffset, rawBytes.size - zipOffset)
                }
            }
            for (i in 4 until (rawBytes.size - 4)) {
                if (isPkZipHeaderAt(rawBytes, i)) {
                    return ByteArrayInputStream(rawBytes, i, rawBytes.size - i)
                }
            }
        }
        return ByteArrayInputStream(rawBytes)
    }

    private fun isPkZipHeaderAt(bytes: ByteArray, offset: Int): Boolean =
        bytes[offset] == 0x50.toByte() &&
            bytes[offset + 1] == 0x4B.toByte() &&
            bytes[offset + 2] == 0x03.toByte() &&
            bytes[offset + 3] == 0x04.toByte()

    private fun findManifestFile(rootDir: File): File? {
        val direct = File(rootDir, "manifest.json")
        if (direct.exists() && direct.isFile) return direct
        return rootDir.walkTopDown()
            .maxDepth(2)
            .firstOrNull { it.isFile && it.name == "manifest.json" }
    }

    private fun copySafTreeRecursive(
        treeUri: Uri,
        parentDocId: String,
        destDir: File,
        rootDirName: String,
        relPrefix: String
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        appContext.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val docId = cursor.getString(idCol)
                val name = cursor.getString(nameCol) ?: continue
                val mime = cursor.getString(mimeCol) ?: ""
                if (name.startsWith(".")) continue
                val relPath = if (relPrefix.isEmpty()) name else "$relPrefix/$name"
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    val subDir = resolveSafeExtensionFile(rootDirName, relPath)
                    subDir.mkdirs()
                    copySafTreeRecursive(treeUri, docId, destDir, rootDirName, relPath)
                } else {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val outFile = resolveSafeExtensionFile(rootDirName, relPath)
                    outFile.parentFile?.mkdirs()
                    appContext.contentResolver.openInputStream(docUri)?.use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
        }
    }

    private fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    companion object {
        const val CHROME_WEB_STORE_HOME_URL = "https://chromewebstore.google.com"
        private const val MAX_EXTENSION_ARCHIVE_BYTES = 25 * 1024 * 1024
        private val MSG_TOKEN_REGEX = Regex("__MSG_([A-Za-z0-9_@]+)__")
        private val CHROME_STORE_ID_REGEX = Regex(
            "(?:chromewebstore\\.google\\.com|chrome\\.google\\.com/webstore)/detail/(?:[^/?#]+/)?([a-p]{32})",
            RegexOption.IGNORE_CASE
        )
        private val RAW_CHROME_ID_REGEX = Regex("^[a-p]{32}$", RegexOption.IGNORE_CASE)

        fun extractChromeStoreExtensionId(rawInput: String): String? {
            val trimmed = rawInput.trim()
            if (RAW_CHROME_ID_REGEX.matches(trimmed)) return trimmed.lowercase()
            val match = CHROME_STORE_ID_REGEX.find(trimmed)
            return match?.groupValues?.getOrNull(1)?.lowercase()
        }

        fun buildChromeStoreCrxUrl(extensionId: String): String {
            val cleanId = extensionId.trim().lowercase()
            return "https://clients2.google.com/service/update2/crx" +
                "?response=redirect&prodversion=131.0.6778.200&acceptformat=crx2,crx3" +
                "&x=id%3D${cleanId}%26installsource%3Dondemand%26uc"
        }
    }
}

class KestrelExtJsBridge(
    private val extensionManager: ExtensionManager,
    private val scope: CoroutineScope,
    private val onElementPickedCallback: (host: String, selector: String) -> Unit = { _, _ -> },
    private val onDomNodeInspectedCallback: (SelectedDomNode) -> Unit = {}
) {
    @JavascriptInterface
    fun storageGetAllJson(extensionId: String): String {
        if (extensionId.length > 64) return "{}"
        return extensionManager.getStorageSnapshotJson(extensionId)
    }

    @JavascriptInterface
    fun storageSet(extensionId: String, key: String, valueJson: String) {
        if (extensionId.length > 64 || key.length > 128 || valueJson.length > 262144) return
        extensionManager.setStorageValueSync(extensionId, key, valueJson)
    }

    @JavascriptInterface
    fun storageSetBatch(extensionId: String, batchJson: String) {
        if (extensionId.length > 64 || batchJson.length > 524288) return
        extensionManager.setStorageBatchSync(extensionId, batchJson)
    }

    @JavascriptInterface
    fun storageRemove(extensionId: String, key: String) {
        if (extensionId.length > 64 || key.length > 128) return
        extensionManager.removeStorageKeySync(extensionId, key)
    }

    @JavascriptInterface
    fun storageClear(extensionId: String) {
        if (extensionId.length > 64) return
        extensionManager.clearStorageSync(extensionId)
    }

    @JavascriptInterface
    fun sendRuntimeMessage(
        extensionId: String,
        ctxRole: String,
        tabNumId: Int,
        senderCtxKey: String,
        reqId: String,
        payloadJson: String
    ) {
        if (extensionId.length > 64) return
        extensionManager.routeRuntimeMessage(extensionId, ctxRole, tabNumId, senderCtxKey, reqId, payloadJson)
    }

    @JavascriptInterface
    fun sendMessageResponse(
        extensionId: String,
        targetCtxKey: String,
        reqId: String,
        respJson: String,
        errMsg: String
    ) {
        if (extensionId.length > 64) return
        extensionManager.routeMessageResponse(extensionId, targetCtxKey, reqId, respJson, errMsg)
    }

    @JavascriptInterface
    fun alarmCreate(extensionId: String, name: String, whenMs: Long, periodMs: Long) {
        if (extensionId.length > 64 || name.length > 128) return
        extensionManager.alarmCreate(extensionId, name, whenMs, periodMs)
    }

    @JavascriptInterface
    fun alarmClear(extensionId: String, name: String): Boolean {
        if (extensionId.length > 64) return false
        return extensionManager.alarmClear(extensionId, name)
    }

    @JavascriptInterface
    fun alarmClearAll(extensionId: String) {
        if (extensionId.length > 64) return
        extensionManager.clearAllAlarms(extensionId)
    }

    @JavascriptInterface
    fun alarmGetJson(extensionId: String, name: String): String {
        if (extensionId.length > 64) return "null"
        return extensionManager.alarmGetJson(extensionId, name)
    }

    @JavascriptInterface
    fun alarmGetAllJson(extensionId: String): String {
        if (extensionId.length > 64) return "[]"
        return extensionManager.alarmGetAllJson(extensionId)
    }

    @JavascriptInterface
    fun cookiesGetAllJson(detailsJson: String): String {
        return extensionManager.cookiesGetAllJson(detailsJson)
    }

    @JavascriptInterface
    fun registerWebRequestFilter(extensionId: String, urlsJson: String) {
        if (extensionId.length > 64) return
        extensionManager.registerWebRequestFilter(extensionId, urlsJson)
    }

    @JavascriptInterface
    fun notifyWebRequestCaptured(payloadJson: String) {
        if (!extensionManager.hasAnyWebRequestWatchers()) return
        runCatching {
            val obj = JSONObject(payloadJson)
            val method = obj.optString("method", "GET")
            val url = obj.optString("url")
            if (!url.startsWith("http://") && !url.startsWith("https://")) return
            val body = obj.optString("body").takeIf { obj.has("body") && !obj.isNull("body") && it.isNotEmpty() }
            val hdrObj = obj.optJSONObject("headers")
            val headers = buildMap {
                if (hdrObj != null) {
                    val keys = hdrObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        put(k, hdrObj.optString(k))
                    }
                }
            }
            extensionManager.dispatchWebRequestEvent(
                method = method,
                url = url,
                resourceType = "XHR",
                rawBody = body,
                headersMap = headers,
                fromJsHook = true
            )
        }
    }

    @JavascriptInterface
    fun registerContextMenu(extensionId: String, menuId: String, title: String, contextsCsv: String) {
        if (extensionId.length > 64 || menuId.length > 64 || title.length > 120) return
        extensionManager.registerContextMenu(extensionId, menuId, title, contextsCsv)
    }

    @JavascriptInterface
    fun removeContextMenu(extensionId: String, menuId: String) {
        if (extensionId.length > 64) return
        extensionManager.removeContextMenu(extensionId, menuId)
    }

    @JavascriptInterface
    fun updateDynamicDnrRules(extensionId: String, removeIdsJson: String, addRulesJson: String) {
        if (extensionId.length > 64) return
        extensionManager.updateDynamicDnrRulesFromJs(extensionId, removeIdsJson, addRulesJson)
    }

    @JavascriptInterface
    fun onElementPicked(host: String, selector: String) {
        if (selector.isNotBlank() && selector.length < 300) {
            onElementPickedCallback(host.lowercase(), selector)
        }
    }

    @JavascriptInterface
    fun onDomNodeInspected(payloadJson: String) {
        runCatching {
            val obj = JSONObject(payloadJson)
            onDomNodeInspectedCallback(
                SelectedDomNode(
                    selector = obj.optString("selector"),
                    tagName = obj.optString("tagName"),
                    idAttr = obj.optString("idAttr"),
                    classList = obj.optString("classList"),
                    innerText = obj.optString("innerText"),
                    computedColor = obj.optString("computedColor"),
                    computedBg = obj.optString("computedBg"),
                    fontSize = obj.optString("fontSize"),
                    display = obj.optString("display")
                )
            )
        }
    }

    @JavascriptInterface
    fun reportDebugLog(extensionId: String, level: String, source: String, message: String) {
        if (extensionId.length > 64 || message.isBlank()) return
        extensionManager.logExtensionDebug(
            extensionId = extensionId,
            level = level.uppercase().take(12),
            source = source.take(64),
            message = message.take(500)
        )
    }

    @JavascriptInterface
    fun setExtensionKeepAlive(enabled: Boolean, label: String): Boolean {
        return extensionManager.getRuntimeHostOrNull()?.setExtensionKeepAlive(enabled, label) ?: false
    }
}

class KestrelPanelJsBridge(
    private val extensionManager: ExtensionManager,
    private val scope: CoroutineScope,
    private val getTabIdOverride: (() -> String)? = null,
    private val getTabUrlOverride: (() -> String)? = null,
    private val getTabTitleOverride: (() -> String)? = null,
    private val onOpenTabFallback: ((String) -> Unit)? = null,
    private val onDownloadFallback: ((String, String, String) -> Unit)? = null,
    private val onExecuteFilesFallback: ((String, List<String>) -> Unit)? = null,
    private val onRelayMessageFallback: ((String, String) -> Unit)? = null,
    private val onInspectM3u8JsonOverride: (suspend (String) -> String)? = null
) {
    private fun TabSnapshotInfo.toChromeTabJson(): JSONObject = JSONObject().apply {
        put("id", numericId)
        put("active", active)
        put("url", url)
        put("title", title)
    }

    @JavascriptInterface
    fun getActiveTabJson(): String {
        val host = extensionManager.getRuntimeHostOrNull()
        val info = host?.getActiveTabInfo()
        if (info != null) return info.toChromeTabJson().toString()
        val tabStrId = getTabIdOverride?.invoke().orEmpty()
        val numId = if (tabStrId.isNotBlank()) extensionManager.getOrAssignNumericTabId(tabStrId) else 1
        return JSONObject().apply {
            put("id", numId)
            put("active", true)
            put("url", getTabUrlOverride?.invoke().orEmpty())
            put("title", getTabTitleOverride?.invoke().orEmpty())
        }.toString()
    }

    @JavascriptInterface
    fun queryTabsJson(queryJson: String): String {
        val q = runCatching { JSONObject(queryJson) }.getOrDefault(JSONObject())
        val filterActive = if (q.has("active") && !q.isNull("active")) q.optBoolean("active") else null
        val urlFilter = q.optString("url").trim()
        val all = extensionManager.getRuntimeHostOrNull()?.getAllTabsInfo() ?: run {
            val tabStrId = getTabIdOverride?.invoke().orEmpty()
            val numId = if (tabStrId.isNotBlank()) extensionManager.getOrAssignNumericTabId(tabStrId) else 1
            listOf(
                TabSnapshotInfo(
                    stringId = tabStrId,
                    numericId = numId,
                    url = getTabUrlOverride?.invoke().orEmpty(),
                    title = getTabTitleOverride?.invoke().orEmpty(),
                    active = true
                )
            )
        }
        val arr = JSONArray()
        all.filter { t ->
            val matchActive = filterActive == null || t.active == filterActive
            val matchUrl = urlFilter.isBlank() || ExtensionManifestParser.matchesWebExtPattern(t.url, urlFilter)
            matchActive && matchUrl
        }.forEach { arr.put(it.toChromeTabJson()) }
        return arr.toString()
    }

    @JavascriptInterface
    fun getTabByIdJson(tabId: Int): String {
        val info = extensionManager.getRuntimeHostOrNull()?.getTabInfoByNumericId(tabId)
        return info?.toChromeTabJson()?.toString() ?: "null"
    }

    @JavascriptInterface
    fun tabsCreate(extId: String, senderCtxKey: String, reqId: String, url: String, makeActive: Boolean) {
        val host = extensionManager.getRuntimeHostOrNull()
        if (host != null) {
            host.createTabForExtension(url, makeActive) { created ->
                if (created != null) {
                    val js = "window.__kestrelResolveRequest && window.__kestrelResolveRequest(${JSONObject.quote(extId)}, ${JSONObject.quote(reqId)}, ${JSONObject.quote(created.toChromeTabJson().toString())}, '');"
                    extensionManager.evaluateJsInContext(extId, senderCtxKey, js)
                } else {
                    val js = "window.__kestrelResolveRequest && window.__kestrelResolveRequest(${JSONObject.quote(extId)}, ${JSONObject.quote(reqId)}, 'null', 'Impossible de créer l’onglet.');"
                    extensionManager.evaluateJsInContext(extId, senderCtxKey, js)
                }
            }
        } else {
            if (url.startsWith("http://") || url.startsWith("https://")) {
                onOpenTabFallback?.invoke(url)
            }
            val js = "window.__kestrelResolveRequest && window.__kestrelResolveRequest(${JSONObject.quote(extId)}, ${JSONObject.quote(reqId)}, ${JSONObject.quote("{\"id\":2,\"active\":$makeActive,\"url\":${JSONObject.quote(url)}}")}, '');"
            extensionManager.evaluateJsInContext(extId, senderCtxKey, js)
        }
    }

    @JavascriptInterface
    fun tabsUpdate(
        extId: String,
        senderCtxKey: String,
        reqId: String,
        tabId: Int,
        urlStr: String,
        hasActive: Boolean,
        activeVal: Boolean
    ) {
        val host = extensionManager.getRuntimeHostOrNull()
        if (host == null) {
            if (urlStr.startsWith("http://") || urlStr.startsWith("https://")) {
                onOpenTabFallback?.invoke(urlStr)
            }
            val js = "window.__kestrelResolveRequest && window.__kestrelResolveRequest(${JSONObject.quote(extId)}, ${JSONObject.quote(reqId)}, ${JSONObject.quote("{\"id\":$tabId,\"url\":${JSONObject.quote(urlStr)}}")}, '');"
            extensionManager.evaluateJsInContext(extId, senderCtxKey, js)
            return
        }
        host.updateTabForExtension(
            numericTabId = tabId,
            url = urlStr.takeIf { it.isNotBlank() },
            active = if (hasActive) activeVal else null
        ) { updated, err ->
            val respJson = updated?.toChromeTabJson()?.toString() ?: "null"
            val js = "window.__kestrelResolveRequest && window.__kestrelResolveRequest(${JSONObject.quote(extId)}, ${JSONObject.quote(reqId)}, ${JSONObject.quote(respJson)}, ${JSONObject.quote(err.orEmpty())});"
            extensionManager.evaluateJsInContext(extId, senderCtxKey, js)
        }
    }

    @JavascriptInterface
    fun tabsRemove(extId: String, senderCtxKey: String, reqId: String, tabIdsJson: String) {
        val ids = runCatching {
            val arr = JSONArray(tabIdsJson)
            buildList { for (i in 0 until arr.length()) add(arr.optInt(i)) }
        }.getOrDefault(emptyList())
        val host = extensionManager.getRuntimeHostOrNull()
        if (host == null) {
            val js = "window.__kestrelResolveRequest && window.__kestrelResolveRequest(${JSONObject.quote(extId)}, ${JSONObject.quote(reqId)}, 'null', '');"
            extensionManager.evaluateJsInContext(extId, senderCtxKey, js)
            return
        }
        host.removeTabForExtension(ids) { err ->
            val js = "window.__kestrelResolveRequest && window.__kestrelResolveRequest(${JSONObject.quote(extId)}, ${JSONObject.quote(reqId)}, 'null', ${JSONObject.quote(err.orEmpty())});"
            extensionManager.evaluateJsInContext(extId, senderCtxKey, js)
        }
    }

    @JavascriptInterface
    fun sendMessageToTabId(extId: String, senderCtxKey: String, reqId: String, tabId: Int, payloadJson: String) {
        val strTabId = extensionManager.resolveTabStringId(tabId)
        val host = extensionManager.getRuntimeHostOrNull()
        if (strTabId == null || host == null) {
            if (tabId <= 1 && onRelayMessageFallback != null) {
                onRelayMessageFallback.invoke(extId, payloadJson)
            }
            val jsErr = "window.__kestrelResolveRequest && window.__kestrelResolveRequest(${JSONObject.quote(extId)}, ${JSONObject.quote(reqId)}, 'null', ${JSONObject.quote("Receiving end does not exist (tab $tabId).")});"
            extensionManager.evaluateJsInContext(extId, senderCtxKey, jsErr)
            return
        }
        val js = "window.__kestrelDispatchMessage && window.__kestrelDispatchMessage(${JSONObject.quote(extId)}, ${JSONObject.quote("{\"id\":${JSONObject.quote(extId)}}")}, ${JSONObject.quote(reqId)}, ${JSONObject.quote(senderCtxKey)}, ${JSONObject.quote(payloadJson)});"
        host.evaluateJsInTab(strTabId, js)
    }

    @JavascriptInterface
    fun sendMessageToActiveTab(extensionId: String, payloadJson: String) {
        val host = extensionManager.getRuntimeHostOrNull()
        val activeId = host?.getActiveTabInfo()?.stringId
        if (activeId != null) {
            val js = "window.__kestrelDispatchMessage && window.__kestrelDispatchMessage(${JSONObject.quote(extensionId)}, ${JSONObject.quote(payloadJson)});"
            host.evaluateJsInTab(activeId, js)
        } else {
            onRelayMessageFallback?.invoke(extensionId, payloadJson)
        }
    }

    @JavascriptInterface
    fun executeFilesInTabId(extId: String, senderCtxKey: String, reqId: String, tabId: Int, filesJson: String) {
        val arr = runCatching { JSONArray(filesJson) }.getOrNull() ?: return
        val files = buildList {
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
        val strTabId = extensionManager.resolveTabStringId(tabId)
        val host = extensionManager.getRuntimeHostOrNull()
        if (strTabId == null || host == null) {
            val jsErr = "window.__kestrelResolveRequest && window.__kestrelResolveRequest(${JSONObject.quote(extId)}, ${JSONObject.quote(reqId)}, 'null', 'Tab introuvable.');"
            extensionManager.evaluateJsInContext(extId, senderCtxKey, jsErr)
            return
        }
        val numId = extensionManager.getOrAssignNumericTabId(strTabId)
        scope.launch {
            val script = extensionManager.resolveExtensionScriptsForTab(extId, files, numId)
            if (script.isBlank()) {
                val jsDone = "window.__kestrelResolveRequest && window.__kestrelResolveRequest(${JSONObject.quote(extId)}, ${JSONObject.quote(reqId)}, '[]', '');"
                extensionManager.evaluateJsInContext(extId, senderCtxKey, jsDone)
            } else {
                host.evaluateJsInTab(strTabId, script) {
                    val jsDone = "window.__kestrelResolveRequest && window.__kestrelResolveRequest(${JSONObject.quote(extId)}, ${JSONObject.quote(reqId)}, '[]', '');"
                    extensionManager.evaluateJsInContext(extId, senderCtxKey, jsDone)
                }
            }
        }
    }

    @JavascriptInterface
    fun executeFilesInActiveTab(extensionId: String, filesJson: String) {
        val arr = runCatching { JSONArray(filesJson) }.getOrNull() ?: return
        val files = buildList {
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
        val host = extensionManager.getRuntimeHostOrNull()
        val activeInfo = host?.getActiveTabInfo()
        if (activeInfo != null) {
            scope.launch {
                val script = extensionManager.resolveExtensionScriptsForTab(extensionId, files, activeInfo.numericId)
                if (script.isNotBlank()) host.evaluateJsInTab(activeInfo.stringId, script)
            }
        } else {
            onExecuteFilesFallback?.invoke(extensionId, files)
        }
    }

    @JavascriptInterface
    fun openTabUrl(url: String) {
        if (url.startsWith("http://") || url.startsWith("https://")) {
            val host = extensionManager.getRuntimeHostOrNull()
            if (host != null) {
                host.createTabForExtension(url, true) {}
            } else {
                onOpenTabFallback?.invoke(url)
            }
        }
    }

    @JavascriptInterface
    fun downloadUrl(url: String, filename: String) {
        val lower = url.trim().lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("data:")) {
            val host = extensionManager.getRuntimeHostOrNull()
            val refUrl = host?.getActiveTabInfo()?.url.orEmpty().ifBlank { getTabUrlOverride?.invoke().orEmpty() }
            if (host != null) {
                host.startDownloadFromExtension(url, filename, "DIRECT", refUrl)
            } else {
                onDownloadFallback?.invoke(url, filename, "DIRECT")
            }
        }
    }

    @JavascriptInterface
    fun getInterceptedMediaJson(): String {
        val activeStrId = getTabIdOverride?.invoke()?.takeIf { it.isNotBlank() }
            ?: extensionManager.getRuntimeHostOrNull()?.getActiveTabInfo()?.stringId
            ?: return "[]"
        return extensionManager.getInterceptedMediaJsonForTab(activeStrId)
    }

    @JavascriptInterface
    fun reportJsCapturedMedia(url: String, referer: String, sourceHint: String) {
        val activeStrId = getTabIdOverride?.invoke()?.takeIf { it.isNotBlank() }
            ?: extensionManager.getRuntimeHostOrNull()?.getActiveTabInfo()?.stringId
            ?: return
        extensionManager.recordInterceptedMediaUrl(
            tabId = activeStrId,
            url = url,
            refererUrl = referer.ifBlank { getTabUrlOverride?.invoke().orEmpty() },
            sourceHint = sourceHint.ifBlank { "js-hook" }
        )
    }

    @JavascriptInterface
    fun inspectM3u8VariantsJson(m3u8Url: String): String {
        if (!m3u8Url.startsWith("http://") && !m3u8Url.startsWith("https://")) return "[]"
        return runCatching {
            val host = extensionManager.getRuntimeHostOrNull()
            val refUrl = host?.getActiveTabInfo()?.url.orEmpty().ifBlank { getTabUrlOverride?.invoke().orEmpty() }
            if (host != null) {
                host.inspectM3u8VariantsJson(m3u8Url, refUrl)
            } else if (onInspectM3u8JsonOverride != null) {
                runBlocking(Dispatchers.IO) { onInspectM3u8JsonOverride.invoke(m3u8Url) }
            } else "[]"
        }.getOrDefault("[]")
    }

    @JavascriptInterface
    fun downloadMediaWithMode(url: String, filename: String, mode: String) {
        val lower = url.trim().lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("data:")) {
            val host = extensionManager.getRuntimeHostOrNull()
            val refUrl = host?.getActiveTabInfo()?.url.orEmpty().ifBlank { getTabUrlOverride?.invoke().orEmpty() }
            if (host != null) {
                host.startDownloadFromExtension(url, filename, mode, refUrl)
            } else {
                onDownloadFallback?.invoke(url, filename, mode)
            }
        }
    }

    @JavascriptInterface
    fun enableBackgroundMediaPlayback(): Boolean {
        return extensionManager.getRuntimeHostOrNull()?.enableBackgroundMediaPlayback() ?: false
    }

    @JavascriptInterface
    fun setExtensionKeepAlive(enabled: Boolean, label: String): Boolean {
        return extensionManager.getRuntimeHostOrNull()?.setExtensionKeepAlive(enabled, label) ?: false
    }

    @JavascriptInterface
    fun setAndoBotNotifMode(enabled: Boolean): Boolean {
        KestrelBotRuntime.setNotifModeEnabled(appContextSafe(), enabled)
        return true
    }

    @JavascriptInterface
    fun getAndoBotNotifMode(): Boolean {
        return KestrelBotRuntime.botSnapshot.value.notifModeEnabled
    }

    @JavascriptInterface
    fun pinAndoBotWidget(): Boolean {
        return com.example.widget.AndoBotWidgetProvider.requestPinWidget(appContextSafe())
    }

    private fun appContextSafe(): Context {
        return KestrelBotRuntime.appContextOrNull()
            ?: throw IllegalStateException("KestrelBotRuntime non initialisé")
    }
}
