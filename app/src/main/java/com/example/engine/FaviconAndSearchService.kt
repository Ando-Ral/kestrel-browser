package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * #25 & #31: Local favicon disk/memory cache (for Speed Dial, Bookmarks, Tab Switcher)
 * and live autocomplete search suggestions.
 */
class FaviconAndSearchService(context: Context) {
    private val faviconDir = File(context.applicationContext.cacheDir, "favicons").apply { mkdirs() }
    private val memoryCache = LruCache<String, Bitmap>(96)

    fun extractHost(url: String): String {
        return runCatching { Uri.parse(url).host?.lowercase().orEmpty() }.getOrDefault("")
    }

    fun cacheFavicon(host: String, bitmap: Bitmap) {
        val cleanHost = sanitizeHost(host)
        if (cleanHost.isBlank()) return
        memoryCache.put(cleanHost, bitmap)
        runCatching {
            val scaled = if (bitmap.width > 96 || bitmap.height > 96) {
                Bitmap.createScaledBitmap(bitmap, 96, 96, true)
            } else bitmap
            FileOutputStream(File(faviconDir, "$cleanHost.png")).use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
        }
    }

    fun getCachedFavicon(urlOrHost: String): Bitmap? {
        val host = if (urlOrHost.contains("://")) extractHost(urlOrHost) else urlOrHost
        val cleanHost = sanitizeHost(host)
        if (cleanHost.isBlank()) return null
        memoryCache.get(cleanHost)?.let { return it }
        val file = File(faviconDir, "$cleanHost.png")
        if (!file.exists()) return null
        return runCatching {
            BitmapFactory.decodeFile(file.absolutePath)?.also { bmp ->
                memoryCache.put(cleanHost, bmp)
            }
        }.getOrNull()
    }

    fun fallbackFaviconUrl(pageUrl: String): String? {
        val host = extractHost(pageUrl)
        if (host.isBlank()) return null
        return "https://www.google.com/s2/favicons?domain=${URLEncoder.encode(host, "UTF-8")}&sz=64"
    }

    suspend fun fetchLiveSuggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2 || q.startsWith("http://") || q.startsWith("https://")) {
            return@withContext emptyList()
        }
        runCatching {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val url = "https://duckduckgo.com/ac/?q=$encoded&type=list"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 4000
                setRequestProperty("User-Agent", "KestrelBrowser/2.0")
            }
            try {
                if (conn.responseCode !in 200..299) return@withContext emptyList()
                val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
                // Format: ["query", ["sugg1", "sugg2", ...]]
                val root = JSONArray(raw)
                val suggArr = root.optJSONArray(1) ?: return@withContext emptyList()
                buildList {
                    for (i in 0 until minOf(suggArr.length(), 6)) {
                        val s = suggArr.optString(i)
                        if (s.isNotBlank()) add(s)
                    }
                }
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(emptyList())
    }

    private fun sanitizeHost(host: String): String =
        host.lowercase().replace(Regex("[^a-z0-9.-]"), "_").take(80)
}
