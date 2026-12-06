package com.example.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import com.example.data.local.AdBlockRuleEntity
import com.example.data.local.BrowserDao
import com.example.data.local.SettingsDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateMetadata(
    val latestVersionName: String,
    val latestVersionCode: Int,
    val releaseTitle: String,
    val changelog: String,
    val publishedAt: String,
    val updateActionUrl: String,
    val storeUrl: String,
    val apkDownloadUrl: String = ""
)

sealed interface AppUpdateCheckState {
    data object Idle : AppUpdateCheckState
    data object Checking : AppUpdateCheckState
    data class Available(val metadata: AppUpdateMetadata) : AppUpdateCheckState
    data class UpToDate(val currentVersionName: String, val checkedAtMs: Long) : AppUpdateCheckState
    data class Error(val message: String) : AppUpdateCheckState
}

sealed interface OtaSyncState {
    data object Idle : OtaSyncState
    data object Syncing : OtaSyncState
    data class Updated(
        val versionName: String,
        val contentVersion: Int,
        val updatedItemsCount: Int,
        val summary: String,
        val changelog: String = ""
    ) : OtaSyncState
    data class AlreadyUpToDate(
        val versionName: String,
        val contentVersion: Int,
        val summary: String,
        val checkedAtMs: Long
    ) : OtaSyncState
    data class Error(val message: String) : OtaSyncState
}

data class OtaPreviewManifest(
    val versionName: String,
    val contentVersion: Int,
    val currentContentVersion: Int,
    val changelog: String,
    val extensionNames: List<String>,
    val extensionFiles: List<String>,
    val adBlockRuleCount: Int,
    val speedDialTitles: List<String>,
    val willRefreshEasyList: Boolean,
    val sourceUrl: String
)

sealed interface OtaPreviewState {
    data object Idle : OtaPreviewState
    data object Loading : OtaPreviewState
    data class Ready(val manifest: OtaPreviewManifest) : OtaPreviewState
    data class NoManifest(val sourceUrl: String) : OtaPreviewState
    data class Error(val message: String) : OtaPreviewState
}

/**
 * Checks for Kestrel application updates and provides an in-app OTA content updater
 * that installs web extension files, AdBlock lists/rules, and Start Page elements directly
 * inside the app without downloading an APK (Play-Policy compliant: no DCL / executable binaries).
 */
class AppUpdateManager(private val context: Context) {

    fun currentVersionName(): String = BuildConfig.VERSION_NAME
    fun currentVersionCode(): Int = BuildConfig.VERSION_CODE

    suspend fun checkForUpdates(manifestUrl: String): AppUpdateCheckState = withContext(Dispatchers.IO) {
        val targetUrl = normalizeManifestUrl(manifestUrl)
        if (!targetUrl.startsWith("https://") && !targetUrl.startsWith("http://")) {
            return@withContext AppUpdateCheckState.Error("URL de source de mise à jour invalide.")
        }
        try {
            val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 12000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json, application/json")
                setRequestProperty("User-Agent", "KestrelBrowser/${BuildConfig.VERSION_NAME} (Android)")
            }
            val body = try {
                val code = conn.responseCode
                if (code == 404) {
                    return@withContext AppUpdateCheckState.UpToDate(
                        currentVersionName = BuildConfig.VERSION_NAME,
                        checkedAtMs = System.currentTimeMillis()
                    )
                }
                if (code !in 200..299) {
                    return@withContext AppUpdateCheckState.Error("Serveur de mise à jour indisponible (HTTP $code).")
                }
                conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
            } finally {
                conn.disconnect()
            }

            val json = JSONObject(body)
            val parsed = parseManifestJson(json, targetUrl)
            val hasNewerCode = parsed.latestVersionCode > BuildConfig.VERSION_CODE
            val hasNewerSemver = compareSemver(parsed.latestVersionName, BuildConfig.VERSION_NAME) > 0

            if (hasNewerCode || hasNewerSemver) {
                AppUpdateCheckState.Available(parsed)
            } else {
                AppUpdateCheckState.UpToDate(
                    currentVersionName = BuildConfig.VERSION_NAME,
                    checkedAtMs = System.currentTimeMillis()
                )
            }
        } catch (e: Exception) {
            AppUpdateCheckState.Error(
                e.localizedMessage ?: "Impossible de contacter le serveur de mises à jour."
            )
        }
    }

    private fun fetchOtaManifestJson(manifestUrl: String): Pair<JSONObject?, String?> {
        val candidates = resolveOtaManifestCandidates(manifestUrl)
        for (candidateUrl in candidates) {
            val text = fetchSafeText(candidateUrl, maxBytes = 1024 * 1024) ?: continue
            val obj = runCatching { JSONObject(text) }.getOrNull() ?: continue
            val isOtaManifest = obj.has("contentVersion") ||
                obj.has("extensions") ||
                obj.has("adBlockRules") ||
                obj.has("speedDialAdditions") ||
                obj.has("refreshAdBlock")
            if (isOtaManifest) {
                return obj to candidateUrl
            }
            val assets = obj.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name").lowercase()
                    val dlUrl = asset.optString("browser_download_url").trim()
                    if (name == "kestrel-ota.json" && dlUrl.startsWith("https://")) {
                        val assetText = fetchSafeText(dlUrl, maxBytes = 1024 * 1024)
                        val assetObj = assetText?.let { runCatching { JSONObject(it) }.getOrNull() }
                        if (assetObj != null) {
                            return assetObj to dlUrl
                        }
                    }
                }
            }
        }
        return null to candidates.firstOrNull()
    }

    suspend fun previewInternalOta(
        manifestUrl: String,
        currentContentVersion: Int,
        currentVersionName: String
    ): OtaPreviewState = withContext(Dispatchers.IO) {
        try {
            val (fetchedManifest, matchedUrl) = fetchOtaManifestJson(manifestUrl)
            if (fetchedManifest == null) {
                return@withContext OtaPreviewState.NoManifest(
                    sourceUrl = matchedUrl ?: manifestUrl
                )
            }
            val remoteVer = fetchedManifest.optInt("contentVersion", currentContentVersion)
            val remoteVerName = fetchedManifest.optString("contentVersionName", "")
                .ifBlank { fetchedManifest.optString("versionName", currentVersionName.ifBlank { BuildConfig.VERSION_NAME }) }
            val changelog = fetchedManifest.optString("changelog", "")
            val extNames = mutableListOf<String>()
            val extFiles = mutableListOf<String>()
            val extArr = fetchedManifest.optJSONArray("extensions")
            if (extArr != null) {
                for (i in 0 until extArr.length()) {
                    val extObj = extArr.optJSONObject(i) ?: continue
                    val id = extObj.optString("id").trim()
                    val label = extObj.optString("name").trim().ifBlank { id }
                    if (label.isNotBlank()) extNames.add(label)
                    extObj.optJSONObject("files")?.keys()?.forEach { p ->
                        if (isAllowedOtaWebPath(p)) extFiles.add("$label: $p")
                    }
                    extObj.optJSONObject("filesUrl")?.keys()?.forEach { p ->
                        if (isAllowedOtaWebPath(p)) extFiles.add("$label: $p")
                    }
                }
            }
            val ruleArr = fetchedManifest.optJSONArray("adBlockRules")
            val sdArr = fetchedManifest.optJSONArray("speedDialAdditions")
            val sdTitles = buildList {
                if (sdArr != null) {
                    for (i in 0 until sdArr.length()) {
                        val sObj = sdArr.optJSONObject(i) ?: continue
                        val t = sObj.optString("title").trim().ifBlank { sObj.optString("url").trim() }
                        if (t.isNotBlank()) add(t)
                    }
                }
            }
            OtaPreviewState.Ready(
                OtaPreviewManifest(
                    versionName = remoteVerName,
                    contentVersion = remoteVer,
                    currentContentVersion = currentContentVersion,
                    changelog = changelog,
                    extensionNames = extNames,
                    extensionFiles = extFiles,
                    adBlockRuleCount = ruleArr?.length() ?: 0,
                    speedDialTitles = sdTitles,
                    willRefreshEasyList = fetchedManifest.optBoolean("refreshAdBlock", false),
                    sourceUrl = matchedUrl ?: manifestUrl
                )
            )
        } catch (e: Exception) {
            OtaPreviewState.Error(e.localizedMessage ?: "Erreur lors de l'analyse du manifeste OTA.")
        }
    }

    /**
     * Fetches and installs in-app OTA content updates (extensions .js/.html/.css/.json,
     * AdBlock rules/EasyList, Speed Dial items, and config) without downloading or launching any APK.
     */
    suspend fun syncInternalElementsOta(
        manifestUrl: String,
        currentContentVersion: Int,
        currentVersionName: String,
        forceSyncFiltersAndAssets: Boolean,
        adBlockEngine: AdBlockEngine,
        extensionManager: ExtensionManager,
        dao: BrowserDao,
        settingsStore: SettingsDataStore
    ): OtaSyncState = withContext(Dispatchers.IO) {
        try {
            val (fetchedManifest, _) = fetchOtaManifestJson(manifestUrl)

            var updatedItems = 0
            val parts = mutableListOf<String>()
            var targetVersion = currentContentVersion.coerceAtLeast(1)
            var targetVersionName = currentVersionName.ifBlank { BuildConfig.VERSION_NAME }
            var changelog = ""
            var shouldRefreshEasyList = forceSyncFiltersAndAssets

            if (fetchedManifest != null) {
                val remoteVer = fetchedManifest.optInt("contentVersion", currentContentVersion)
                val remoteVerName = fetchedManifest.optString("contentVersionName", "")
                    .ifBlank { fetchedManifest.optString("versionName", targetVersionName) }
                changelog = fetchedManifest.optString("changelog", "")
                val hasNewerContent = remoteVer > currentContentVersion
                if (fetchedManifest.optBoolean("refreshAdBlock", false)) {
                    shouldRefreshEasyList = true
                }

                if (hasNewerContent || forceSyncFiltersAndAssets) {
                    targetVersion = maxOf(currentContentVersion, remoteVer)
                    targetVersionName = remoteVerName

                    // 1. Apply safe text/web files for extensions (e.g. Ando BOT, Capture Vidéo, custom modules)
                    val extArr = fetchedManifest.optJSONArray("extensions")
                    if (extArr != null) {
                        for (i in 0 until extArr.length()) {
                            val extObj = extArr.optJSONObject(i) ?: continue
                            val extId = extObj.optString("id").trim()
                            if (extId.isBlank()) continue
                            val enabledDefault = extObj.optBoolean("enabled", true)
                            val inlineManifest = extObj.optString("manifestJson").takeIf { it.isNotBlank() }
                            val fileMap = linkedMapOf<String, String>()

                            val inlineFiles = extObj.optJSONObject("files")
                            if (inlineFiles != null) {
                                val keys = inlineFiles.keys()
                                while (keys.hasNext()) {
                                    val path = keys.next()
                                    if (isAllowedOtaWebPath(path)) {
                                        fileMap[path] = inlineFiles.optString(path)
                                    }
                                }
                            }

                            val urlFiles = extObj.optJSONObject("filesUrl")
                            if (urlFiles != null) {
                                val keys = urlFiles.keys()
                                while (keys.hasNext()) {
                                    val path = keys.next()
                                    val fileUrl = urlFiles.optString(path).trim()
                                    if (isAllowedOtaWebPath(path) &&
                                        (fileUrl.startsWith("https://") || fileUrl.startsWith("http://"))
                                    ) {
                                        val body = fetchSafeText(fileUrl, maxBytes = 512 * 1024)
                                        if (body != null) {
                                            fileMap[path] = body
                                        }
                                    }
                                }
                            }

                            if (fileMap.isNotEmpty() || inlineManifest != null) {
                                val applied = extensionManager.applyOtaExtensionFiles(
                                    extId = extId,
                                    manifestJson = inlineManifest,
                                    files = fileMap,
                                    enabledByDefault = enabledDefault
                                )
                                if (applied.isSuccess) {
                                    updatedItems++
                                }
                            }
                        }
                        if (updatedItems > 0) {
                            parts.add("$updatedItems module(s)/extension(s)")
                        }
                    }

                    // 2. Apply incremental AdBlock rules
                    val ruleArr = fetchedManifest.optJSONArray("adBlockRules")
                    if (ruleArr != null && ruleArr.length() > 0) {
                        val existingPatterns = dao.getAllAdBlockRules().map { it.pattern.lowercase() }.toHashSet()
                        var addedRules = 0
                        for (i in 0 until ruleArr.length()) {
                            val rObj = ruleArr.optJSONObject(i) ?: continue
                            val pattern = rObj.optString("pattern").trim()
                            if (pattern.isBlank() || pattern.lowercase() in existingPatterns) continue
                            dao.insertAdBlockRule(
                                AdBlockRuleEntity(
                                    pattern = pattern,
                                    isAllowlist = rObj.optBoolean("isAllowlist", false),
                                    enabled = rObj.optBoolean("enabled", true)
                                )
                            )
                            existingPatterns.add(pattern.lowercase())
                            addedRules++
                        }
                        if (addedRules > 0) {
                            updatedItems += addedRules
                            parts.add("$addedRules règle(s) AdBlock")
                        }
                    }

                    // 3. Merge Speed Dial shortcuts cleanly
                    val sdArr = fetchedManifest.optJSONArray("speedDialAdditions")
                    if (sdArr != null && sdArr.length() > 0) {
                        val currentSettings = settingsStore.settingsFlow.first()
                        val existingList = SpeedDialCodec.decode(currentSettings.speedDialJson).toMutableList()
                        val existingIds = existingList.map { it.id }.toHashSet()
                        var addedDial = 0
                        for (i in 0 until sdArr.length()) {
                            val sObj = sdArr.optJSONObject(i) ?: continue
                            val id = sObj.optString("id").trim()
                            val title = sObj.optString("title").trim()
                            val url = sObj.optString("url").trim()
                            if (id.isNotBlank() && (url.startsWith("https://") || url.startsWith("http://")) && id !in existingIds) {
                                existingList.add(SpeedDialShortcut(id = id, title = title.ifBlank { url }, url = url))
                                existingIds.add(id)
                                addedDial++
                            }
                        }
                        if (addedDial > 0) {
                            settingsStore.setSpeedDialJson(SpeedDialCodec.encode(existingList))
                            updatedItems += addedDial
                            parts.add("$addedDial raccourci(s)")
                        }
                    }
                }
            }

            // 4. Refresh remote EasyList / EasyPrivacy filter lists if requested or stale (>24h)
            val now = System.currentTimeMillis()
            val filterAgeMs = now - adBlockEngine.lastFilterUpdateTimestamp
            val staleFilters = adBlockEngine.lastFilterUpdateTimestamp == 0L || filterAgeMs > 24 * 60 * 60 * 1000L
            if (shouldRefreshEasyList || staleFilters) {
                val filterRes = adBlockEngine.refreshRemoteFilterLists(context)
                if (filterRes.isSuccess) {
                    val count = filterRes.getOrDefault(0)
                    if (forceSyncFiltersAndAssets || fetchedManifest != null) {
                        updatedItems++
                        parts.add("filtres AdBlock ($count)")
                    }
                }
            }

            // 5. Ensure extension DNR rules, workers, and Ando BOT runtime snapshot are live & up-to-date
            extensionManager.syncDnrRulesForAllEnabledExtensions()
            withContext(Dispatchers.Main) {
                extensionManager.syncBackgroundWorkers()
            }
            KestrelBotRuntime.refreshSnapshotFromStorage(context, extensionManager)

            val summaryText = if (parts.isNotEmpty()) {
                "Mis à jour dans l'app : ${parts.joinToString(", ")}"
            } else {
                "Fichiers internes, extensions et filtres à jour (contenu v$targetVersionName)"
            }
            settingsStore.recordOtaSyncResult(
                version = targetVersion,
                versionName = targetVersionName,
                summary = summaryText,
                syncedAtMs = now
            )

            if (updatedItems > 0) {
                OtaSyncState.Updated(
                    versionName = targetVersionName,
                    contentVersion = targetVersion,
                    updatedItemsCount = updatedItems,
                    summary = summaryText,
                    changelog = changelog
                )
            } else {
                OtaSyncState.AlreadyUpToDate(
                    versionName = targetVersionName,
                    contentVersion = targetVersion,
                    summary = summaryText,
                    checkedAtMs = now
                )
            }
        } catch (e: Exception) {
            OtaSyncState.Error(e.localizedMessage ?: "Échec de la mise à jour interne.")
        }
    }

    private fun fetchSafeText(urlStr: String, maxBytes: Int): String? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 12000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json, text/plain, */*")
                setRequestProperty("User-Agent", "KestrelBrowser/${BuildConfig.VERSION_NAME} (Android)")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val len = conn.contentLength
                if (len > maxBytes) return@runCatching null
                val bytes = conn.inputStream.use { input ->
                    val buffer = ByteArray(8192)
                    val out = java.io.ByteArrayOutputStream()
                    var total = 0
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > maxBytes) return@runCatching null
                        out.write(buffer, 0, read)
                    }
                    out.toString(Charsets.UTF_8.name())
                }
                bytes
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun parseManifestJson(json: JSONObject, sourceUrl: String): AppUpdateMetadata {
        val rawTag = json.optString("tag_name")
            .ifBlank { json.optString("versionName") }
            .ifBlank { json.optString("version", BuildConfig.VERSION_NAME) }
        val cleanVersion = rawTag.trim().removePrefix("v").removePrefix("V")
        val remoteCode = json.optInt("versionCode", 0)
        val title = json.optString("name")
            .ifBlank { json.optString("title", "Kestrel $cleanVersion") }
        val changelog = json.optString("body")
            .ifBlank { json.optString("changelog", "Améliorations de stabilité, performances Chromium et sécurité.") }
        val publishedAt = json.optString("published_at").take(10)
        val htmlUrl = json.optString("html_url")
            .ifBlank { json.optString("releaseUrl") }
            .ifBlank { sourceUrl }
        val storeUrl = json.optString("storeUrl")
            .ifBlank { "https://play.google.com/store/apps/details?id=${context.packageName}" }

        var apkUrl = json.optString("apkUrl")
            .ifBlank { json.optString("downloadUrl") }
            .trim()
        if (apkUrl.isBlank()) {
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name").lowercase()
                    val mime = asset.optString("content_type").lowercase()
                    val dlUrl = asset.optString("browser_download_url").trim()
                    if (dlUrl.isNotBlank() && (name.endsWith(".apk") || mime == "application/vnd.android.package-archive")) {
                        apkUrl = dlUrl
                        break
                    }
                }
            }
        }

        return AppUpdateMetadata(
            latestVersionName = cleanVersion,
            latestVersionCode = remoteCode,
            releaseTitle = title,
            changelog = changelog,
            publishedAt = publishedAt,
            updateActionUrl = htmlUrl,
            storeUrl = storeUrl,
            apkDownloadUrl = apkUrl
        )
    }

    fun openUpdateDestination(metadata: AppUpdateMetadata, preferStore: Boolean = false): Boolean {
        val primary = when {
            metadata.apkDownloadUrl.isNotBlank() && !preferStore -> metadata.apkDownloadUrl
            preferStore && metadata.apkDownloadUrl.isBlank() && metadata.storeUrl.contains("play.google.com") ->
                "market://details?id=${context.packageName}"
            else -> metadata.updateActionUrl.ifBlank { metadata.apkDownloadUrl.ifBlank { metadata.storeUrl } }
        }
        val launchedPrimary = runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(primary)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)

        if (launchedPrimary) return true

        val fallbackUrl = metadata.updateActionUrl.ifBlank { metadata.storeUrl }
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    companion object {
        private val allowedOtaWebExtensions = setOf("html", "htm", "css", "js", "mjs", "json", "md", "txt", "svg")
        private val blockedBinaryExtensions = setOf("apk", "dex", "jar", "so", "elf", "exe", "sh", "bat", "bin", "dylib", "dll")

        fun isAllowedOtaWebPath(relativePath: String): Boolean {
            val p = relativePath.trim()
            if (p.isBlank() || p.startsWith("/") || p.contains("..")) return false
            val ext = p.substringAfterLast('.', "").lowercase()
            return ext !in blockedBinaryExtensions && ext in allowedOtaWebExtensions
        }

        fun resolveOtaManifestCandidates(raw: String): List<String> {
            val trimmed = raw.trim()
            val list = linkedSetOf<String>()
            if (trimmed.isBlank()) return emptyList()

            val apiMatch = Regex("^https?://api\\.github\\.com/repos/([^/]+)/([^/]+)/releases(?:/latest)?/?$", RegexOption.IGNORE_CASE)
                .find(trimmed)
            val ghMatch = Regex("^https?://github\\.com/([^/]+)/([^/#?]+?)(?:\\.git)?(?:/releases(?:/latest)?)?/?$", RegexOption.IGNORE_CASE)
                .find(trimmed)

            val ownerRepo = when {
                apiMatch != null -> apiMatch.groupValues[1] to apiMatch.groupValues[2]
                ghMatch != null -> ghMatch.groupValues[1] to ghMatch.groupValues[2]
                else -> null
            }

            if (ownerRepo != null) {
                val (owner, repo) = ownerRepo
                list.add("https://raw.githubusercontent.com/$owner/$repo/main/kestrel-ota.json")
                list.add("https://raw.githubusercontent.com/$owner/$repo/master/kestrel-ota.json")
                list.add("https://api.github.com/repos/$owner/$repo/releases/latest")
            } else {
                list.add(trimmed)
                if (!trimmed.endsWith(".json", ignoreCase = true)) {
                    val base = trimmed.trimEnd('/')
                    list.add("$base/kestrel-ota.json")
                }
            }
            return list.toList()
        }

        fun normalizeManifestUrl(raw: String): String {
            val trimmed = raw.trim()
            val ghMatch = Regex("^https?://github\\.com/([^/]+)/([^/#?]+?)(?:\\.git)?(?:/releases(?:/latest)?)?/?$", RegexOption.IGNORE_CASE)
                .find(trimmed)
            return if (ghMatch != null) {
                val owner = ghMatch.groupValues[1]
                val repo = ghMatch.groupValues[2]
                "https://api.github.com/repos/$owner/$repo/releases/latest"
            } else {
                trimmed
            }
        }

        fun compareSemver(candidate: String, current: String): Int {
            val a = candidate.split('.', '-', '+').mapNotNull { it.toIntOrNull() }
            val b = current.split('.', '-', '+').mapNotNull { it.toIntOrNull() }
            val len = maxOf(a.size, b.size)
            for (i in 0 until len) {
                val av = a.getOrElse(i) { 0 }
                val bv = b.getOrElse(i) { 0 }
                if (av != bv) return av.compareTo(bv)
            }
            return 0
        }
    }
}
