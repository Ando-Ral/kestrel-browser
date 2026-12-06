package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BrowserDao {

    // Bookmarks
    @Query("SELECT * FROM bookmarks WHERE deleted = 0 ORDER BY updatedAt DESC")
    fun observeBookmarks(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks")
    suspend fun getAllBookmarksIncludingDeleted(): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks WHERE url = :url AND deleted = 0 LIMIT 1")
    suspend fun findBookmarkByUrl(url: String): BookmarkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmark(bookmark: BookmarkEntity)

    @Query("UPDATE bookmarks SET deleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun softDeleteBookmark(id: String, updatedAt: Long = System.currentTimeMillis())

    // History
    @Query("SELECT * FROM history WHERE deleted = 0 ORDER BY visitedAt DESC LIMIT 500")
    fun observeHistory(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history")
    suspend fun getAllHistoryIncludingDeleted(): List<HistoryEntity>

    @Query("SELECT * FROM history WHERE url = :url AND deleted = 0 LIMIT 1")
    suspend fun findHistoryByUrl(url: String): HistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entry: HistoryEntity)

    @Query("UPDATE history SET deleted = 1, visitedAt = :updatedAt WHERE id = :id")
    suspend fun softDeleteHistory(id: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE history SET deleted = 1, visitedAt = :updatedAt WHERE deleted = 0")
    suspend fun softClearAllHistory(updatedAt: Long = System.currentTimeMillis())

    // Extensions
    @Query("SELECT * FROM extensions ORDER BY installedAt DESC")
    fun observeExtensions(): Flow<List<ExtensionEntity>>

    @Query("SELECT * FROM extensions WHERE enabled = 1")
    suspend fun getEnabledExtensions(): List<ExtensionEntity>

    @Query("SELECT * FROM extensions WHERE id = :id LIMIT 1")
    suspend fun getExtensionById(id: String): ExtensionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExtension(extension: ExtensionEntity)

    @Query("UPDATE extensions SET enabled = :enabled WHERE id = :id")
    suspend fun setExtensionEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM extensions WHERE id = :id")
    suspend fun deleteExtensionById(id: String)

    // Extension WebStorage (chrome.storage.local)
    @Query("SELECT * FROM extension_storage WHERE extensionId = :extensionId")
    suspend fun getExtensionStorage(extensionId: String): List<ExtensionStorageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putExtensionStorage(entry: ExtensionStorageEntity)

    @Query("DELETE FROM extension_storage WHERE extensionId = :extensionId AND storageKey = :key")
    suspend fun removeExtensionStorageKey(extensionId: String, key: String)

    @Query("DELETE FROM extension_storage WHERE extensionId = :extensionId")
    suspend fun clearExtensionStorage(extensionId: String)

    // Offline Pages
    @Query("SELECT * FROM offline_pages ORDER BY savedAt DESC")
    fun observeOfflinePages(): Flow<List<OfflinePageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOfflinePage(page: OfflinePageEntity)

    @Query("DELETE FROM offline_pages WHERE id = :id")
    suspend fun deleteOfflinePageById(id: String)

    // AdBlock Custom Rules
    @Query("SELECT * FROM adblock_rules ORDER BY createdAt DESC")
    fun observeAdBlockRules(): Flow<List<AdBlockRuleEntity>>

    @Query("SELECT * FROM adblock_rules")
    suspend fun getAllAdBlockRules(): List<AdBlockRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAdBlockRule(rule: AdBlockRuleEntity)

    @Query("UPDATE adblock_rules SET enabled = :enabled WHERE id = :id")
    suspend fun setAdBlockRuleEnabled(id: Long, enabled: Boolean)

    @Query("DELETE FROM adblock_rules WHERE id = :id")
    suspend fun deleteAdBlockRule(id: Long)

    // Saved Credentials (Encrypted Password Vault + TOTP)
    @Query("SELECT * FROM saved_credentials WHERE neverSave = 0 ORDER BY updatedAt DESC")
    fun observeSavedCredentials(): Flow<List<SavedCredentialEntity>>

    @Query("SELECT * FROM saved_credentials WHERE neverSave = 0")
    suspend fun getAllSavedCredentials(): List<SavedCredentialEntity>

    @Query("SELECT * FROM saved_credentials WHERE host = :host")
    suspend fun getCredentialsForHost(host: String): List<SavedCredentialEntity>

    @Query("SELECT * FROM saved_credentials WHERE host = :host AND username = :username LIMIT 1")
    suspend fun findCredential(host: String, username: String): SavedCredentialEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCredential(credential: SavedCredentialEntity)

    @Query("DELETE FROM saved_credentials WHERE id = :id")
    suspend fun deleteCredentialById(id: String)

    // Downloads
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC LIMIT 200")
    fun observeDownloads(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE fileName = :fileName LIMIT 1")
    suspend fun findDownloadByFileName(fileName: String): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownload(download: DownloadEntity)

    @Query("UPDATE downloads SET status = :status WHERE id = :id")
    suspend fun updateDownloadStatus(id: String, status: String)

    @Query("UPDATE downloads SET status = :status, progressPercent = :progress, downloadedBytes = :downloaded, sizeBytes = :total, speedBytesPerSec = :speedBps, localFilePath = :localPath WHERE id = :id")
    suspend fun updateDownloadProgress(
        id: String,
        status: String,
        progress: Int,
        downloaded: Long,
        total: Long,
        speedBps: Long,
        localPath: String
    )

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteDownloadById(id: String)

    @Query("DELETE FROM downloads")
    suspend fun clearDownloads()

    // Site Permissions
    @Query("SELECT * FROM site_permissions")
    fun observeSitePermissions(): Flow<List<SitePermissionEntity>>

    @Query("SELECT * FROM site_permissions WHERE host = :host LIMIT 1")
    suspend fun getSitePermission(host: String): SitePermissionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSitePermission(perm: SitePermissionEntity)

    @Query("DELETE FROM site_permissions WHERE host = :host")
    suspend fun deleteSitePermission(host: String)

    // Reader Highlights
    @Query("SELECT * FROM reader_highlights WHERE url = :url ORDER BY createdAt DESC")
    fun observeReaderHighlightsForUrl(url: String): Flow<List<ReaderHighlightEntity>>

    @Query("SELECT * FROM reader_highlights ORDER BY createdAt DESC")
    fun observeAllReaderHighlights(): Flow<List<ReaderHighlightEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReaderHighlight(item: ReaderHighlightEntity)

    @Query("DELETE FROM reader_highlights WHERE id = :id")
    suspend fun deleteReaderHighlight(id: String)

    // Local Profiles
    @Query("SELECT * FROM browser_profiles ORDER BY createdAt ASC")
    fun observeProfiles(): Flow<List<BrowserProfileEntity>>

    @Query("SELECT * FROM browser_profiles ORDER BY createdAt ASC")
    suspend fun getAllProfiles(): List<BrowserProfileEntity>

    @Query("SELECT * FROM browser_profiles WHERE id = :id LIMIT 1")
    suspend fun getProfileById(id: String): BrowserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: BrowserProfileEntity)

    @Query("DELETE FROM browser_profiles WHERE id = :id")
    suspend fun deleteProfileById(id: String)

    // Userscripts (.user.js)
    @Query("SELECT * FROM userscripts ORDER BY updatedAt DESC")
    fun observeUserscripts(): Flow<List<UserscriptEntity>>

    @Query("SELECT * FROM userscripts WHERE enabled = 1")
    suspend fun getEnabledUserscripts(): List<UserscriptEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUserscript(script: UserscriptEntity)

    @Query("UPDATE userscripts SET enabled = :enabled, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setUserscriptEnabled(id: String, enabled: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM userscripts WHERE id = :id")
    suspend fun deleteUserscriptById(id: String)

    // Saved Tab Sessions & Auto Archives
    @Query("SELECT * FROM saved_tab_sessions ORDER BY createdAt DESC")
    fun observeSavedTabSessions(): Flow<List<SavedTabSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSavedTabSession(session: SavedTabSessionEntity)

    @Query("DELETE FROM saved_tab_sessions WHERE id = :id")
    suspend fun deleteSavedTabSessionById(id: String)

    // RSS / Atom Feeds & Articles
    @Query("SELECT * FROM rss_feeds ORDER BY lastFetchedAt DESC")
    fun observeRssFeeds(): Flow<List<RssFeedEntity>>

    @Query("SELECT * FROM rss_feeds")
    suspend fun getAllRssFeeds(): List<RssFeedEntity>

    @Query("SELECT * FROM rss_feeds WHERE feedUrl = :feedUrl LIMIT 1")
    suspend fun findRssFeedByUrl(feedUrl: String): RssFeedEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRssFeed(feed: RssFeedEntity)

    @Query("DELETE FROM rss_feeds WHERE id = :id")
    suspend fun deleteRssFeedById(id: String)

    @Query("SELECT * FROM rss_articles ORDER BY publishedAt DESC LIMIT 300")
    fun observeRssArticles(): Flow<List<RssArticleEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRssArticlesIgnore(articles: List<RssArticleEntity>)

    @Query("UPDATE rss_articles SET isRead = :isRead WHERE id = :id")
    suspend fun setRssArticleRead(id: String, isRead: Boolean)

    @Query("UPDATE rss_articles SET isRead = 1 WHERE feedId = :feedId")
    suspend fun markAllFeedArticlesRead(feedId: String)

    @Query("DELETE FROM rss_articles WHERE feedId = :feedId")
    suspend fun deleteRssArticlesForFeed(feedId: String)

    // Domain Third-Party Firewall Rules
    @Query("SELECT * FROM domain_firewall_rules ORDER BY updatedAt DESC")
    fun observeDomainFirewallRules(): Flow<List<DomainFirewallRuleEntity>>

    @Query("SELECT * FROM domain_firewall_rules")
    suspend fun getAllDomainFirewallRules(): List<DomainFirewallRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDomainFirewallRule(rule: DomainFirewallRuleEntity)

    @Query("DELETE FROM domain_firewall_rules WHERE host = :host AND scopeHost = :scopeHost")
    suspend fun deleteDomainFirewallRule(host: String, scopeHost: String)

    @Query("DELETE FROM domain_firewall_rules")
    suspend fun clearDomainFirewallRules()

    // Reading List (À lire plus tard)
    @Query("SELECT * FROM reading_list ORDER BY savedAt DESC")
    fun observeReadingList(): Flow<List<ReadingListEntity>>

    @Query("SELECT * FROM reading_list WHERE url = :url LIMIT 1")
    suspend fun findReadingListByUrl(url: String): ReadingListEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadingListItem(item: ReadingListEntity)

    @Query("UPDATE reading_list SET isRead = :isRead WHERE id = :id")
    suspend fun setReadingListItemRead(id: String, isRead: Boolean)

    @Query("DELETE FROM reading_list WHERE id = :id")
    suspend fun deleteReadingListItemById(id: String)
}
