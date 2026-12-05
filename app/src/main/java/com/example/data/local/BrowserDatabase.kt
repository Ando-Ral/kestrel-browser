package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        BookmarkEntity::class,
        HistoryEntity::class,
        ExtensionEntity::class,
        ExtensionStorageEntity::class,
        OfflinePageEntity::class,
        AdBlockRuleEntity::class,
        SavedCredentialEntity::class,
        DownloadEntity::class,
        SitePermissionEntity::class,
        ReaderHighlightEntity::class,
        BrowserProfileEntity::class,
        UserscriptEntity::class,
        SavedTabSessionEntity::class,
        RssFeedEntity::class,
        RssArticleEntity::class,
        DomainFirewallRuleEntity::class,
        ReadingListEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class BrowserDatabase : RoomDatabase() {
    abstract fun browserDao(): BrowserDao

    companion object {
        @Volatile
        private var INSTANCE: BrowserDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE extensions ADD COLUMN sidePanelPath TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_credentials` (
                        `id` TEXT NOT NULL,
                        `host` TEXT NOT NULL,
                        `origin` TEXT NOT NULL,
                        `username` TEXT NOT NULL,
                        `encryptedPassword` TEXT NOT NULL,
                        `neverSave` INTEGER NOT NULL DEFAULT 0,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_saved_credentials_host_username` ON `saved_credentials` (`host`, `username`)"
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `downloads` (
                        `id` TEXT NOT NULL,
                        `systemDownloadId` INTEGER NOT NULL DEFAULT -1,
                        `fileName` TEXT NOT NULL,
                        `url` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `status` TEXT NOT NULL DEFAULT 'EN COURS',
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE saved_credentials ADD COLUMN encryptedTotpSecret TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE offline_pages ADD COLUMN format TEXT NOT NULL DEFAULT 'HTML'")
                db.execSQL("ALTER TABLE offline_pages ADD COLUMN prefetched INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE downloads ADD COLUMN category TEXT NOT NULL DEFAULT 'GÉNÉRAL'")
                db.execSQL("ALTER TABLE downloads ADD COLUMN progressPercent INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE downloads ADD COLUMN downloadedBytes INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE downloads ADD COLUMN speedBytesPerSec INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE downloads ADD COLUMN localFilePath TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE downloads ADD COLUMN safTreeUri TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `site_permissions` (
                        `host` TEXT NOT NULL,
                        `allowPopups` INTEGER NOT NULL DEFAULT 0,
                        `allowLocation` INTEGER NOT NULL DEFAULT 0,
                        `allowCamera` INTEGER NOT NULL DEFAULT 0,
                        `allowMic` INTEGER NOT NULL DEFAULT 0,
                        `allowJs` INTEGER NOT NULL DEFAULT 1,
                        `allowAdBlock` INTEGER NOT NULL DEFAULT 1,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`host`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reader_highlights` (
                        `id` TEXT NOT NULL,
                        `url` TEXT NOT NULL,
                        `text` TEXT NOT NULL,
                        `note` TEXT NOT NULL DEFAULT '',
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_reader_highlights_url` ON `reader_highlights` (`url`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `browser_profiles` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `badgeEmoji` TEXT NOT NULL DEFAULT '🌐',
                        `accentId` TEXT NOT NULL DEFAULT 'cyan',
                        `speedDialJson` TEXT NOT NULL DEFAULT '',
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `userscripts` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `namespace` TEXT NOT NULL DEFAULT 'kestrel.local',
                        `version` TEXT NOT NULL DEFAULT '1.0',
                        `description` TEXT NOT NULL DEFAULT '',
                        `matchPatternsJson` TEXT NOT NULL DEFAULT '["*://*/*"]',
                        `excludePatternsJson` TEXT NOT NULL DEFAULT '[]',
                        `runAt` TEXT NOT NULL DEFAULT 'document_end',
                        `code` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL DEFAULT 1,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_tab_sessions` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `tabsJson` TEXT NOT NULL,
                        `tabCount` INTEGER NOT NULL,
                        `isAutoArchive` INTEGER NOT NULL DEFAULT 0,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `rss_feeds` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `feedUrl` TEXT NOT NULL,
                        `siteUrl` TEXT NOT NULL DEFAULT '',
                        `lastFetchedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_rss_feeds_feedUrl` ON `rss_feeds` (`feedUrl`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `rss_articles` (
                        `id` TEXT NOT NULL,
                        `feedId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `link` TEXT NOT NULL,
                        `summary` TEXT NOT NULL DEFAULT '',
                        `publishedLabel` TEXT NOT NULL DEFAULT '',
                        `publishedAt` INTEGER NOT NULL,
                        `isRead` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_rss_articles_feedId` ON `rss_articles` (`feedId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_rss_articles_link` ON `rss_articles` (`link`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `domain_firewall_rules` (
                        `host` TEXT NOT NULL,
                        `scopeHost` TEXT NOT NULL DEFAULT '*',
                        `action` TEXT NOT NULL DEFAULT 'BLOCK',
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`host`, `scopeHost`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reading_list` (
                        `id` TEXT NOT NULL,
                        `url` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `excerpt` TEXT NOT NULL DEFAULT '',
                        `estimatedMinutes` INTEGER NOT NULL DEFAULT 3,
                        `isRead` INTEGER NOT NULL DEFAULT 0,
                        `offlineFilePath` TEXT NOT NULL DEFAULT '',
                        `savedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_reading_list_url` ON `reading_list` (`url`)")
            }
        }

        fun getInstance(context: Context): BrowserDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    BrowserDatabase::class.java,
                    "kestrel_browser.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
