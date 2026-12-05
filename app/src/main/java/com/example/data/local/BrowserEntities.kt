package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "bookmarks",
    indices = [Index(value = ["url"], unique = true)]
)
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val title: String,
    val url: String,
    val folder: String = "Général",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false
)

@Entity(
    tableName = "history",
    indices = [Index(value = ["visitedAt"])]
)
data class HistoryEntity(
    @PrimaryKey val id: String,
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis(),
    val visitCount: Int = 1,
    val deleted: Boolean = false
)

@Entity(tableName = "extensions")
data class ExtensionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val version: String,
    val description: String,
    val manifestVersion: Int,
    val enabled: Boolean = true,
    val sourceType: String, // UNPACKED_FOLDER, ZIP_ARCHIVE, CUSTOM_LOCAL, CHROME_WEB_STORE
    val installDirName: String,
    val permissionsJson: String,
    val contentScriptsJson: String,
    val popupPath: String? = null,
    val sidePanelPath: String? = null,
    val backgroundPath: String? = null,
    val installedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "extension_storage",
    primaryKeys = ["extensionId", "storageKey"]
)
data class ExtensionStorageEntity(
    val extensionId: String,
    val storageKey: String,
    val valueJson: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "offline_pages")
data class OfflinePageEntity(
    @PrimaryKey val id: String,
    val title: String,
    val url: String,
    val filePath: String,
    val sizeBytes: Long,
    val format: String = "HTML", // HTML or MHTML
    val prefetched: Boolean = false,
    val savedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "adblock_rules")
data class AdBlockRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val pattern: String,
    val isAllowlist: Boolean = false,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "saved_credentials",
    indices = [Index(value = ["host", "username"], unique = true)]
)
data class SavedCredentialEntity(
    @PrimaryKey val id: String,
    val host: String,
    val origin: String,
    val username: String,
    val encryptedPassword: String,
    val encryptedTotpSecret: String = "",
    val neverSave: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: String,
    val systemDownloadId: Long = -1L,
    val fileName: String,
    val url: String,
    val mimeType: String,
    val sizeBytes: Long,
    val status: String = "EN COURS", // EN COURS, EN PAUSE, TERMINÉ, ERREUR, ANNULÉ
    val category: String = "GÉNÉRAL", // VIDÉOS, AUDIO, IMAGES, DOCUMENTS, ARCHIVES, EXTENSIONS, GÉNÉRAL
    val progressPercent: Int = 0,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val localFilePath: String = "",
    val safTreeUri: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "site_permissions")
data class SitePermissionEntity(
    @PrimaryKey val host: String,
    val allowPopups: Boolean = false,
    val allowLocation: Boolean = false,
    val allowCamera: Boolean = false,
    val allowMic: Boolean = false,
    val allowJs: Boolean = true,
    val allowAdBlock: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "reader_highlights",
    indices = [Index(value = ["url"])]
)
data class ReaderHighlightEntity(
    @PrimaryKey val id: String,
    val url: String,
    val text: String,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "browser_profiles")
data class BrowserProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val badgeEmoji: String = "🌐",
    val accentId: String = "cyan",
    val speedDialJson: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "userscripts")
data class UserscriptEntity(
    @PrimaryKey val id: String,
    val name: String,
    val namespace: String = "kestrel.local",
    val version: String = "1.0",
    val description: String = "",
    val matchPatternsJson: String = "[\"*://*/*\"]",
    val excludePatternsJson: String = "[]",
    val runAt: String = "document_end",
    val code: String,
    val enabled: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_tab_sessions")
data class SavedTabSessionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val tabsJson: String,
    val tabCount: Int,
    val isAutoArchive: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "rss_feeds",
    indices = [Index(value = ["feedUrl"], unique = true)]
)
data class RssFeedEntity(
    @PrimaryKey val id: String,
    val title: String,
    val feedUrl: String,
    val siteUrl: String = "",
    val lastFetchedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "rss_articles",
    indices = [Index(value = ["feedId"]), Index(value = ["link"], unique = true)]
)
data class RssArticleEntity(
    @PrimaryKey val id: String,
    val feedId: String,
    val title: String,
    val link: String,
    val summary: String = "",
    val publishedLabel: String = "",
    val publishedAt: Long = System.currentTimeMillis(),
    val isRead: Boolean = false
)

@Entity(
    tableName = "domain_firewall_rules",
    primaryKeys = ["host", "scopeHost"]
)
data class DomainFirewallRuleEntity(
    val host: String,
    val scopeHost: String = "*",
    val action: String = "BLOCK", // BLOCK or ALLOW
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "reading_list",
    indices = [Index(value = ["url"], unique = true)]
)
data class ReadingListEntity(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val excerpt: String = "",
    val estimatedMinutes: Int = 3,
    val isRead: Boolean = false,
    val offlineFilePath: String = "",
    val savedAt: Long = System.currentTimeMillis()
)
