package com.example.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.local.BrowserDao
import com.example.data.local.OfflinePageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Manages self-contained offline webpage snapshots (HTML & MHTML archives) and smart Wi-Fi prefetching.
 */
class OfflineSnapshotManager(
    context: Context,
    private val dao: BrowserDao
) {
    private val appContext = context.applicationContext
    private val offlineRoot = File(appContext.filesDir, "offline_pages").apply { mkdirs() }

    private fun resolveSafeFile(fileName: String): File {
        val base = offlineRoot.canonicalFile
        val target = File(base, fileName).canonicalFile
        if (!target.path.startsWith(base.path + File.separator)) {
            throw SecurityException("Chemin de page hors ligne invalide.")
        }
        return target
    }

    fun newMhtmlDestinationFile(): Pair<String, File> {
        val id = "off_${UUID.randomUUID().toString().take(12)}"
        val fileName = "$id.mhtml"
        return id to resolveSafeFile(fileName)
    }

    suspend fun registerSavedMhtml(
        id: String,
        title: String,
        url: String,
        file: File,
        prefetched: Boolean = false
    ): Result<OfflinePageEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val size = if (file.exists()) file.length() else 0L
            require(size > 0L) { "Fichier MHTML vide ou non créé." }
            val entity = OfflinePageEntity(
                id = id,
                title = title.ifBlank { url },
                url = url,
                filePath = file.name,
                sizeBytes = size,
                format = "MHTML",
                prefetched = prefetched,
                savedAt = System.currentTimeMillis()
            )
            dao.upsertOfflinePage(entity)
            entity
        }
    }

    suspend fun saveSnapshot(
        title: String,
        url: String,
        htmlContent: String,
        prefetched: Boolean = false
    ): Result<OfflinePageEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val id = "off_${UUID.randomUUID().toString().take(12)}"
            val fileName = "$id.html"
            val file = resolveSafeFile(fileName)
            val bytes = htmlContent.toByteArray(Charsets.UTF_8)
            file.writeBytes(bytes)
            val entity = OfflinePageEntity(
                id = id,
                title = title.ifBlank { url },
                url = url,
                filePath = fileName,
                sizeBytes = bytes.size.toLong(),
                format = "HTML",
                prefetched = prefetched,
                savedAt = System.currentTimeMillis()
            )
            dao.upsertOfflinePage(entity)
            entity
        }
    }

    suspend fun loadSnapshotHtml(page: OfflinePageEntity): String? = withContext(Dispatchers.IO) {
        runCatching {
            val file = resolveSafeFile(page.filePath)
            if (file.exists()) file.readText(Charsets.UTF_8) else null
        }.getOrNull()
    }

    fun getSnapshotFileIfExists(page: OfflinePageEntity): File? {
        val f = runCatching { resolveSafeFile(page.filePath) }.getOrNull()
        return f?.takeIf { it.exists() }
    }

    fun isOnUnmeteredWifi(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    suspend fun prefetchUrlIfWifi(title: String, url: String, requireWifi: Boolean): Result<OfflinePageEntity> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (requireWifi && !isOnUnmeteredWifi()) {
                    throw IllegalStateException("Wi-Fi non disponible pour le préchargement.")
                }
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 15000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) Kestrel/2.0")
                }
                val html = try {
                    if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
                    conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
                } finally {
                    conn.disconnect()
                }
                saveSnapshot(title = title, url = url, htmlContent = html, prefetched = true).getOrThrow()
            }
        }

    suspend fun deleteSnapshot(page: OfflinePageEntity) = withContext(Dispatchers.IO) {
        runCatching {
            val file = resolveSafeFile(page.filePath)
            if (file.exists()) file.delete()
        }
        dao.deleteOfflinePageById(page.id)
    }
}
