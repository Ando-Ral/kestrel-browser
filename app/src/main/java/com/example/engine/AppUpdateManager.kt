package com.example.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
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

/**
 * Checks for Kestrel application updates against a GitHub Releases API/URL or custom Kestrel JSON manifest
 * and routes directly to the APK asset / release page or store via Intent.ACTION_VIEW.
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
