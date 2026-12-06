package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.engine.SpeedDialCodec
import com.example.engine.UserAgentPreset
import com.example.ui.theme.AccentTheme
import com.example.ui.theme.CornerStyle
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.kestrelPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "kestrel_settings")

enum class AddressBarPosition(val id: String, val labelFr: String) {
    TOP("top", "En haut"),
    BOTTOM("bottom", "En bas (une main)");

    companion object {
        fun fromId(id: String?): AddressBarPosition =
            entries.firstOrNull { it.id == id } ?: TOP
    }
}

enum class TabLayoutStyle(val id: String, val labelFr: String) {
    GRID("grid", "Grille"),
    LIST("list", "Liste compacte");

    companion object {
        fun fromId(id: String?): TabLayoutStyle =
            entries.firstOrNull { it.id == id } ?: GRID
    }
}

enum class UiDensity(val id: String, val labelFr: String, val verticalPaddingDp: Int) {
    COMPACT("compact", "Compact", 6),
    STANDARD("standard", "Standard", 12),
    CONFORT("confort", "Confort", 18);

    companion object {
        fun fromId(id: String?): UiDensity =
            entries.firstOrNull { it.id == id } ?: STANDARD
    }
}

enum class WallpaperPreset(val id: String, val labelFr: String) {
    ICE_BLUE("ice_blue", "Bleu Glacier"),
    AURORA_CYAN("aurora", "Aurore Cyan"),
    MIDNIGHT_SLATE("midnight", "Ardoise Nuit"),
    PURE_MINIMAL("minimal", "Minimal Pur"),
    CUSTOM_PHOTO("custom", "Photo perso");

    companion object {
        fun fromId(id: String?): WallpaperPreset =
            entries.firstOrNull { it.id == id } ?: ICE_BLUE
    }
}

enum class ReaderFontChoice(val id: String, val labelFr: String) {
    SANS("sans", "Inter (Sans)"),
    SERIF("serif", "Merriweather (Serif)"),
    MONO("mono", "JetBrains Mono");

    companion object {
        fun fromId(id: String?): ReaderFontChoice =
            entries.firstOrNull { it.id == id } ?: SANS
    }
}

enum class SearchEngineOption(
    val id: String,
    val label: String,
    val searchUrlTemplate: String
) {
    GOOGLE("google", "Google", "https://www.google.com/search?q=%s"),
    DUCKDUCKGO("ddg", "DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    QWANT("qwant", "Qwant", "https://www.qwant.com/?q=%s"),
    STARTPAGE("startpage", "Startpage", "https://www.startpage.com/sp/search?query=%s"),
    BRAVE("brave", "Brave Search", "https://search.brave.com/search?q=%s"),
    ECOSIA("ecosia", "Ecosia", "https://www.ecosia.org/search?q=%s"),
    WIKIPEDIA("wikipedia", "Wikipédia (FR)", "https://fr.wikipedia.org/w/index.php?search=%s");

    companion object {
        fun fromId(id: String?): SearchEngineOption =
            entries.firstOrNull { it.id == id } ?: GOOGLE
    }
}

data class BrowserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accentTheme: AccentTheme = AccentTheme.CYAN,
    val addressBarPosition: AddressBarPosition = AddressBarPosition.TOP,
    val tabLayoutStyle: TabLayoutStyle = TabLayoutStyle.GRID,
    val uiDensity: UiDensity = UiDensity.STANDARD,
    val wallpaperPreset: WallpaperPreset = WallpaperPreset.ICE_BLUE,
    val customWallpaperPath: String = "",
    val searchEngine: SearchEngineOption = SearchEngineOption.GOOGLE,
    val adBlockEnabled: Boolean = true,
    val httpsOnlyEnabled: Boolean = true,
    val offlineStrictMode: Boolean = false,
    val javaScriptEnabled: Boolean = true,
    val doNotTrackEnabled: Boolean = true,
    val autoSavePasswords: Boolean = true,
    val autoConnectGoogleWeb: Boolean = true,
    val forceDarkWeb: Boolean = false,
    val dataSaverNoImages: Boolean = false,
    val stripTrackingParams: Boolean = true,
    val antiFingerprintEnabled: Boolean = true,
    val userAgentPreset: UserAgentPreset = UserAgentPreset.MOBILE_DEFAULT,
    val customUserAgent: String = "",
    val maxActiveTabsInMemory: Int = 3,
    val autoHibernationMinutes: Int = 15,
    val liveSearchSuggestionsEnabled: Boolean = true,
    val blockPopupsEnabled: Boolean = true,
    val antiPhishingEnabled: Boolean = true,
    val backgroundAudioEnabled: Boolean = true,
    val downloadSafFolderUri: String = "",
    val downloadSpeedLimitKbps: Int = 0,
    val wifiOnlyPrefetchOffline: Boolean = true,
    val toolbarActionsOrderCsv: String = "back,forward,home,toolbox,extensions,tabs",
    val activeProfileId: String = "default",
    val readerFontChoice: ReaderFontChoice = ReaderFontChoice.SANS,
    val readerLineHeightScale: Float = 1.45f,
    val readerColumnMaxDp: Int = 680,
    val totalAdsBlocked: Long = 0L,
    val totalTrackersStripped: Long = 0L,
    val totalPagesVisited: Long = 0L,
    val bytesSavedByAdBlock: Long = 0L,
    val bytesSavedByDataSaver: Long = 0L,
    val homepageUrl: String = "kestrel://start",
    val speedDialJson: String = SpeedDialCodec.encode(SpeedDialCodec.defaultShortcuts),
    val scratchpadNote: String = "",
    val seededDefaultMediaExt: Boolean = false,
    val seededPrSocialExt: Boolean = false,
    val updateManifestUrl: String = "https://api.github.com/repos/Ando-Ral/kestrel-browser/releases/latest",
    val biometricLockPrivateTabs: Boolean = false,
    val biometricLockPasswords: Boolean = false,
    val biometricLockSensitiveDownloads: Boolean = false,
    val addressBarSwipeTabsEnabled: Boolean = true,
    val autoDismissCookieBanners: Boolean = true,
    val autoRedirectAmpToCanonical: Boolean = true,
    val autoCloseInactiveTabDays: Int = 0,
    val autoArchiveInactiveTabs: Boolean = true,
    val otaAutoSyncEnabled: Boolean = true,
    val otaContentVersion: Int = 1,
    val otaContentVersionName: String = "1.2",
    val otaLastSyncAtMs: Long = 0L,
    val otaLastSyncSummary: String = "",
    val dynamicColorEnabled: Boolean = false,
    val cornerStyle: CornerStyle = CornerStyle.STANDARD,
    val dynamicSiteTintEnabled: Boolean = true,
    val glassBarsEnabled: Boolean = true,
    val wallpaperBlurDp: Int = 0,
    val wallpaperDimAlpha: Float = 0.65f,
    val wallpaperAccentColorArgb: Int = 0,
    val autoPipOnVideoEnabled: Boolean = true,
    val darkWebBypassHostsCsv: String = "",
    val botMinBatteryPercent: Int = 15,
    val botWifiOnly: Boolean = false,
    val botHourlyLimit: Int = 0
)

class SettingsDataStore(context: Context) {
    private val store = context.applicationContext.kestrelPrefsDataStore

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_THEME = stringPreferencesKey("accent_theme")
        val ADDRESS_BAR_POS = stringPreferencesKey("address_bar_pos")
        val TAB_LAYOUT = stringPreferencesKey("tab_layout")
        val UI_DENSITY = stringPreferencesKey("ui_density")
        val WALLPAPER_PRESET = stringPreferencesKey("wallpaper_preset")
        val CUSTOM_WALLPAPER_PATH = stringPreferencesKey("custom_wallpaper_path")
        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val ADBLOCK_ENABLED = booleanPreferencesKey("adblock_enabled")
        val HTTPS_ONLY = booleanPreferencesKey("https_only")
        val OFFLINE_STRICT = booleanPreferencesKey("offline_strict")
        val JS_ENABLED = booleanPreferencesKey("js_enabled")
        val DNT_ENABLED = booleanPreferencesKey("dnt_enabled")
        val AUTO_SAVE_PASSWORDS = booleanPreferencesKey("auto_save_passwords")
        val AUTO_CONNECT_GOOGLE_WEB = booleanPreferencesKey("auto_connect_google_web")
        val FORCE_DARK_WEB = booleanPreferencesKey("force_dark_web")
        val DATA_SAVER_NO_IMAGES = booleanPreferencesKey("data_saver_no_images")
        val STRIP_TRACKING_PARAMS = booleanPreferencesKey("strip_tracking_params")
        val ANTI_FINGERPRINT = booleanPreferencesKey("anti_fingerprint")
        val USER_AGENT_PRESET = stringPreferencesKey("user_agent_preset")
        val CUSTOM_USER_AGENT = stringPreferencesKey("custom_user_agent")
        val MAX_ACTIVE_TABS = intPreferencesKey("max_active_tabs")
        val AUTO_HIBERNATION_MINUTES = intPreferencesKey("auto_hibernation_minutes")
        val LIVE_SEARCH_SUGGESTIONS = booleanPreferencesKey("live_search_suggestions")
        val BLOCK_POPUPS = booleanPreferencesKey("block_popups")
        val ANTI_PHISHING = booleanPreferencesKey("anti_phishing")
        val BACKGROUND_AUDIO = booleanPreferencesKey("background_audio")
        val DOWNLOAD_SAF_FOLDER_URI = stringPreferencesKey("download_saf_folder_uri")
        val DOWNLOAD_SPEED_LIMIT_KBPS = intPreferencesKey("download_speed_limit_kbps")
        val WIFI_ONLY_PREFETCH = booleanPreferencesKey("wifi_only_prefetch")
        val TOOLBAR_ACTIONS_ORDER = stringPreferencesKey("toolbar_actions_order")
        val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        val READER_FONT = stringPreferencesKey("reader_font")
        val READER_LINE_HEIGHT = floatPreferencesKey("reader_line_height")
        val READER_COLUMN_DP = intPreferencesKey("reader_column_dp")
        val TOTAL_ADS_BLOCKED = longPreferencesKey("total_ads_blocked")
        val TOTAL_TRACKERS_STRIPPED = longPreferencesKey("total_trackers_stripped")
        val TOTAL_PAGES_VISITED = longPreferencesKey("total_pages_visited")
        val BYTES_SAVED_ADBLOCK = longPreferencesKey("bytes_saved_adblock")
        val BYTES_SAVED_DATASAVER = longPreferencesKey("bytes_saved_datasaver")
        val HOMEPAGE_URL = stringPreferencesKey("homepage_url")
        val SPEED_DIAL_JSON = stringPreferencesKey("speed_dial_json")
        val SCRATCHPAD_NOTE = stringPreferencesKey("scratchpad_note")
        val SEEDED_DEFAULT_MEDIA_EXT = booleanPreferencesKey("seeded_default_media_ext")
        val SEEDED_PR_SOCIAL_EXT = booleanPreferencesKey("seeded_pr_social_ext")
        val UPDATE_MANIFEST_URL = stringPreferencesKey("update_manifest_url")
        val BIOMETRIC_LOCK_PRIVATE = booleanPreferencesKey("biometric_lock_private")
        val BIOMETRIC_LOCK_PASSWORDS = booleanPreferencesKey("biometric_lock_passwords")
        val BIOMETRIC_LOCK_DOWNLOADS = booleanPreferencesKey("biometric_lock_downloads")
        val ADDRESS_BAR_SWIPE_TABS = booleanPreferencesKey("address_bar_swipe_tabs")
        val AUTO_DISMISS_COOKIE_BANNERS = booleanPreferencesKey("auto_dismiss_cookie_banners")
        val AUTO_REDIRECT_AMP = booleanPreferencesKey("auto_redirect_amp")
        val AUTO_CLOSE_INACTIVE_TAB_DAYS = intPreferencesKey("auto_close_inactive_tab_days")
        val AUTO_ARCHIVE_INACTIVE_TABS = booleanPreferencesKey("auto_archive_inactive_tabs")
        val OTA_AUTO_SYNC_ENABLED = booleanPreferencesKey("ota_auto_sync_enabled")
        val OTA_CONTENT_VERSION = intPreferencesKey("ota_content_version")
        val OTA_CONTENT_VERSION_NAME = stringPreferencesKey("ota_content_version_name")
        val OTA_LAST_SYNC_AT_MS = longPreferencesKey("ota_last_sync_at_ms")
        val OTA_LAST_SYNC_SUMMARY = stringPreferencesKey("ota_last_sync_summary")
        val DYNAMIC_COLOR_ENABLED = booleanPreferencesKey("dynamic_color_enabled")
        val CORNER_STYLE = stringPreferencesKey("corner_style")
        val DYNAMIC_SITE_TINT = booleanPreferencesKey("dynamic_site_tint")
        val GLASS_BARS_ENABLED = booleanPreferencesKey("glass_bars_enabled")
        val WALLPAPER_BLUR_DP = intPreferencesKey("wallpaper_blur_dp")
        val WALLPAPER_DIM_ALPHA = floatPreferencesKey("wallpaper_dim_alpha")
        val WALLPAPER_ACCENT_ARGB = intPreferencesKey("wallpaper_accent_argb")
        val AUTO_PIP_ON_VIDEO = booleanPreferencesKey("auto_pip_on_video")
        val DARK_WEB_BYPASS_HOSTS = stringPreferencesKey("dark_web_bypass_hosts")
        val BOT_MIN_BATTERY_PCT = intPreferencesKey("bot_min_battery_pct")
        val BOT_WIFI_ONLY = booleanPreferencesKey("bot_wifi_only")
        val BOT_HOURLY_LIMIT = intPreferencesKey("bot_hourly_limit")
    }

    val settingsFlow: Flow<BrowserSettings> = store.data.map { prefs ->
        BrowserSettings(
            themeMode = ThemeMode.fromId(prefs[Keys.THEME_MODE]),
            accentTheme = AccentTheme.fromId(prefs[Keys.ACCENT_THEME]),
            addressBarPosition = AddressBarPosition.fromId(prefs[Keys.ADDRESS_BAR_POS]),
            tabLayoutStyle = TabLayoutStyle.fromId(prefs[Keys.TAB_LAYOUT]),
            uiDensity = UiDensity.fromId(prefs[Keys.UI_DENSITY]),
            wallpaperPreset = WallpaperPreset.fromId(prefs[Keys.WALLPAPER_PRESET]),
            customWallpaperPath = prefs[Keys.CUSTOM_WALLPAPER_PATH] ?: "",
            searchEngine = SearchEngineOption.fromId(prefs[Keys.SEARCH_ENGINE]),
            adBlockEnabled = prefs[Keys.ADBLOCK_ENABLED] ?: true,
            httpsOnlyEnabled = prefs[Keys.HTTPS_ONLY] ?: true,
            offlineStrictMode = prefs[Keys.OFFLINE_STRICT] ?: false,
            javaScriptEnabled = prefs[Keys.JS_ENABLED] ?: true,
            doNotTrackEnabled = prefs[Keys.DNT_ENABLED] ?: true,
            autoSavePasswords = prefs[Keys.AUTO_SAVE_PASSWORDS] ?: true,
            autoConnectGoogleWeb = prefs[Keys.AUTO_CONNECT_GOOGLE_WEB] ?: true,
            forceDarkWeb = prefs[Keys.FORCE_DARK_WEB] ?: false,
            dataSaverNoImages = prefs[Keys.DATA_SAVER_NO_IMAGES] ?: false,
            stripTrackingParams = prefs[Keys.STRIP_TRACKING_PARAMS] ?: true,
            antiFingerprintEnabled = prefs[Keys.ANTI_FINGERPRINT] ?: true,
            userAgentPreset = UserAgentPreset.fromId(prefs[Keys.USER_AGENT_PRESET]),
            customUserAgent = prefs[Keys.CUSTOM_USER_AGENT] ?: "",
            maxActiveTabsInMemory = (prefs[Keys.MAX_ACTIVE_TABS] ?: 3).coerceIn(2, 6),
            autoHibernationMinutes = prefs[Keys.AUTO_HIBERNATION_MINUTES] ?: 15,
            liveSearchSuggestionsEnabled = prefs[Keys.LIVE_SEARCH_SUGGESTIONS] ?: true,
            blockPopupsEnabled = prefs[Keys.BLOCK_POPUPS] ?: true,
            antiPhishingEnabled = prefs[Keys.ANTI_PHISHING] ?: true,
            backgroundAudioEnabled = prefs[Keys.BACKGROUND_AUDIO] ?: true,
            downloadSafFolderUri = prefs[Keys.DOWNLOAD_SAF_FOLDER_URI] ?: "",
            downloadSpeedLimitKbps = (prefs[Keys.DOWNLOAD_SPEED_LIMIT_KBPS] ?: 0).coerceAtLeast(0),
            wifiOnlyPrefetchOffline = prefs[Keys.WIFI_ONLY_PREFETCH] ?: true,
            toolbarActionsOrderCsv = prefs[Keys.TOOLBAR_ACTIONS_ORDER] ?: "back,forward,home,toolbox,extensions,tabs",
            activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID] ?: "default",
            readerFontChoice = ReaderFontChoice.fromId(prefs[Keys.READER_FONT]),
            readerLineHeightScale = (prefs[Keys.READER_LINE_HEIGHT] ?: 1.45f).coerceIn(1.1f, 2.1f),
            readerColumnMaxDp = (prefs[Keys.READER_COLUMN_DP] ?: 680).coerceIn(480, 920),
            totalAdsBlocked = prefs[Keys.TOTAL_ADS_BLOCKED] ?: 0L,
            totalTrackersStripped = prefs[Keys.TOTAL_TRACKERS_STRIPPED] ?: 0L,
            totalPagesVisited = prefs[Keys.TOTAL_PAGES_VISITED] ?: 0L,
            bytesSavedByAdBlock = prefs[Keys.BYTES_SAVED_ADBLOCK] ?: 0L,
            bytesSavedByDataSaver = prefs[Keys.BYTES_SAVED_DATASAVER] ?: 0L,
            homepageUrl = prefs[Keys.HOMEPAGE_URL] ?: "kestrel://start",
            speedDialJson = prefs[Keys.SPEED_DIAL_JSON] ?: SpeedDialCodec.encode(SpeedDialCodec.defaultShortcuts),
            scratchpadNote = prefs[Keys.SCRATCHPAD_NOTE] ?: "",
            seededDefaultMediaExt = prefs[Keys.SEEDED_DEFAULT_MEDIA_EXT] ?: false,
            seededPrSocialExt = prefs[Keys.SEEDED_PR_SOCIAL_EXT] ?: false,
            updateManifestUrl = prefs[Keys.UPDATE_MANIFEST_URL]
                ?.takeUnless { it == "https://api.github.com/repos/ralambomananaando/kestrel-browser/releases/latest" }
                ?: "https://api.github.com/repos/Ando-Ral/kestrel-browser/releases/latest",
            biometricLockPrivateTabs = prefs[Keys.BIOMETRIC_LOCK_PRIVATE] ?: false,
            biometricLockPasswords = prefs[Keys.BIOMETRIC_LOCK_PASSWORDS] ?: false,
            biometricLockSensitiveDownloads = prefs[Keys.BIOMETRIC_LOCK_DOWNLOADS] ?: false,
            addressBarSwipeTabsEnabled = prefs[Keys.ADDRESS_BAR_SWIPE_TABS] ?: true,
            autoDismissCookieBanners = prefs[Keys.AUTO_DISMISS_COOKIE_BANNERS] ?: true,
            autoRedirectAmpToCanonical = prefs[Keys.AUTO_REDIRECT_AMP] ?: true,
            autoCloseInactiveTabDays = (prefs[Keys.AUTO_CLOSE_INACTIVE_TAB_DAYS] ?: 0).coerceAtLeast(0),
            autoArchiveInactiveTabs = prefs[Keys.AUTO_ARCHIVE_INACTIVE_TABS] ?: true,
            otaAutoSyncEnabled = prefs[Keys.OTA_AUTO_SYNC_ENABLED] ?: true,
            otaContentVersion = (prefs[Keys.OTA_CONTENT_VERSION] ?: 1).coerceAtLeast(1),
            otaContentVersionName = prefs[Keys.OTA_CONTENT_VERSION_NAME] ?: "1.2",
            otaLastSyncAtMs = prefs[Keys.OTA_LAST_SYNC_AT_MS] ?: 0L,
            otaLastSyncSummary = prefs[Keys.OTA_LAST_SYNC_SUMMARY] ?: "",
            dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR_ENABLED] ?: false,
            cornerStyle = CornerStyle.fromId(prefs[Keys.CORNER_STYLE]),
            dynamicSiteTintEnabled = prefs[Keys.DYNAMIC_SITE_TINT] ?: true,
            glassBarsEnabled = prefs[Keys.GLASS_BARS_ENABLED] ?: true,
            wallpaperBlurDp = (prefs[Keys.WALLPAPER_BLUR_DP] ?: 0).coerceIn(0, 24),
            wallpaperDimAlpha = (prefs[Keys.WALLPAPER_DIM_ALPHA] ?: 0.65f).coerceIn(0.20f, 0.90f),
            wallpaperAccentColorArgb = prefs[Keys.WALLPAPER_ACCENT_ARGB] ?: 0,
            autoPipOnVideoEnabled = prefs[Keys.AUTO_PIP_ON_VIDEO] ?: true,
            darkWebBypassHostsCsv = prefs[Keys.DARK_WEB_BYPASS_HOSTS] ?: "",
            botMinBatteryPercent = (prefs[Keys.BOT_MIN_BATTERY_PCT] ?: 15).coerceIn(0, 50),
            botWifiOnly = prefs[Keys.BOT_WIFI_ONLY] ?: false,
            botHourlyLimit = (prefs[Keys.BOT_HOURLY_LIMIT] ?: 0).coerceAtLeast(0)
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) { store.edit { it[Keys.THEME_MODE] = mode.id } }
    suspend fun setAccentTheme(accent: AccentTheme) { store.edit { it[Keys.ACCENT_THEME] = accent.id } }
    suspend fun setAddressBarPosition(position: AddressBarPosition) { store.edit { it[Keys.ADDRESS_BAR_POS] = position.id } }
    suspend fun setTabLayoutStyle(style: TabLayoutStyle) { store.edit { it[Keys.TAB_LAYOUT] = style.id } }
    suspend fun setUiDensity(density: UiDensity) { store.edit { it[Keys.UI_DENSITY] = density.id } }
    suspend fun setWallpaperPreset(preset: WallpaperPreset) { store.edit { it[Keys.WALLPAPER_PRESET] = preset.id } }
    suspend fun setCustomWallpaperPath(path: String) { store.edit { it[Keys.CUSTOM_WALLPAPER_PATH] = path } }
    suspend fun setSearchEngine(engine: SearchEngineOption) { store.edit { it[Keys.SEARCH_ENGINE] = engine.id } }
    suspend fun setAdBlockEnabled(enabled: Boolean) { store.edit { it[Keys.ADBLOCK_ENABLED] = enabled } }
    suspend fun setHttpsOnlyEnabled(enabled: Boolean) { store.edit { it[Keys.HTTPS_ONLY] = enabled } }
    suspend fun setOfflineStrictMode(enabled: Boolean) { store.edit { it[Keys.OFFLINE_STRICT] = enabled } }
    suspend fun setJavaScriptEnabled(enabled: Boolean) { store.edit { it[Keys.JS_ENABLED] = enabled } }
    suspend fun setDoNotTrackEnabled(enabled: Boolean) { store.edit { it[Keys.DNT_ENABLED] = enabled } }
    suspend fun setAutoSavePasswords(enabled: Boolean) { store.edit { it[Keys.AUTO_SAVE_PASSWORDS] = enabled } }
    suspend fun setAutoConnectGoogleWeb(enabled: Boolean) { store.edit { it[Keys.AUTO_CONNECT_GOOGLE_WEB] = enabled } }
    suspend fun setForceDarkWeb(enabled: Boolean) { store.edit { it[Keys.FORCE_DARK_WEB] = enabled } }
    suspend fun setDataSaverNoImages(enabled: Boolean) { store.edit { it[Keys.DATA_SAVER_NO_IMAGES] = enabled } }
    suspend fun setStripTrackingParams(enabled: Boolean) { store.edit { it[Keys.STRIP_TRACKING_PARAMS] = enabled } }
    suspend fun setAntiFingerprintEnabled(enabled: Boolean) { store.edit { it[Keys.ANTI_FINGERPRINT] = enabled } }
    suspend fun setUserAgentPreset(preset: UserAgentPreset) { store.edit { it[Keys.USER_AGENT_PRESET] = preset.id } }
    suspend fun setCustomUserAgent(ua: String) { store.edit { it[Keys.CUSTOM_USER_AGENT] = ua } }
    suspend fun setMaxActiveTabsInMemory(count: Int) { store.edit { it[Keys.MAX_ACTIVE_TABS] = count.coerceIn(2, 6) } }
    suspend fun setAutoHibernationMinutes(mins: Int) { store.edit { it[Keys.AUTO_HIBERNATION_MINUTES] = mins.coerceAtLeast(0) } }
    suspend fun setLiveSearchSuggestionsEnabled(enabled: Boolean) { store.edit { it[Keys.LIVE_SEARCH_SUGGESTIONS] = enabled } }
    suspend fun setBlockPopupsEnabled(enabled: Boolean) { store.edit { it[Keys.BLOCK_POPUPS] = enabled } }
    suspend fun setAntiPhishingEnabled(enabled: Boolean) { store.edit { it[Keys.ANTI_PHISHING] = enabled } }
    suspend fun setBackgroundAudioEnabled(enabled: Boolean) { store.edit { it[Keys.BACKGROUND_AUDIO] = enabled } }
    suspend fun setDownloadSafFolderUri(uri: String) { store.edit { it[Keys.DOWNLOAD_SAF_FOLDER_URI] = uri } }
    suspend fun setDownloadSpeedLimitKbps(kbps: Int) { store.edit { it[Keys.DOWNLOAD_SPEED_LIMIT_KBPS] = kbps.coerceAtLeast(0) } }
    suspend fun setWifiOnlyPrefetchOffline(wifiOnly: Boolean) { store.edit { it[Keys.WIFI_ONLY_PREFETCH] = wifiOnly } }
    suspend fun setToolbarActionsOrderCsv(csv: String) { store.edit { it[Keys.TOOLBAR_ACTIONS_ORDER] = csv } }
    suspend fun setActiveProfileId(id: String) { store.edit { it[Keys.ACTIVE_PROFILE_ID] = id } }
    suspend fun setReaderFontChoice(choice: ReaderFontChoice) { store.edit { it[Keys.READER_FONT] = choice.id } }
    suspend fun setReaderLineHeightScale(scale: Float) { store.edit { it[Keys.READER_LINE_HEIGHT] = scale.coerceIn(1.1f, 2.1f) } }
    suspend fun setReaderColumnMaxDp(dp: Int) { store.edit { it[Keys.READER_COLUMN_DP] = dp.coerceIn(480, 920) } }
    suspend fun setSpeedDialJson(json: String) { store.edit { it[Keys.SPEED_DIAL_JSON] = json } }
    suspend fun setScratchpadNote(text: String) { store.edit { it[Keys.SCRATCHPAD_NOTE] = text } }
    suspend fun setSeededDefaultMediaExt(seeded: Boolean) { store.edit { it[Keys.SEEDED_DEFAULT_MEDIA_EXT] = seeded } }
    suspend fun setSeededPrSocialExt(seeded: Boolean) { store.edit { it[Keys.SEEDED_PR_SOCIAL_EXT] = seeded } }
    suspend fun setUpdateManifestUrl(url: String) { store.edit { it[Keys.UPDATE_MANIFEST_URL] = url.trim() } }
    suspend fun setBiometricLockPrivateTabs(enabled: Boolean) { store.edit { it[Keys.BIOMETRIC_LOCK_PRIVATE] = enabled } }
    suspend fun setBiometricLockPasswords(enabled: Boolean) { store.edit { it[Keys.BIOMETRIC_LOCK_PASSWORDS] = enabled } }
    suspend fun setBiometricLockSensitiveDownloads(enabled: Boolean) { store.edit { it[Keys.BIOMETRIC_LOCK_DOWNLOADS] = enabled } }
    suspend fun setAddressBarSwipeTabsEnabled(enabled: Boolean) { store.edit { it[Keys.ADDRESS_BAR_SWIPE_TABS] = enabled } }
    suspend fun setAutoDismissCookieBanners(enabled: Boolean) { store.edit { it[Keys.AUTO_DISMISS_COOKIE_BANNERS] = enabled } }
    suspend fun setAutoRedirectAmpToCanonical(enabled: Boolean) { store.edit { it[Keys.AUTO_REDIRECT_AMP] = enabled } }
    suspend fun setAutoCloseInactiveTabDays(days: Int) { store.edit { it[Keys.AUTO_CLOSE_INACTIVE_TAB_DAYS] = days.coerceAtLeast(0) } }
    suspend fun setAutoArchiveInactiveTabs(archive: Boolean) { store.edit { it[Keys.AUTO_ARCHIVE_INACTIVE_TABS] = archive } }
    suspend fun setOtaAutoSyncEnabled(enabled: Boolean) { store.edit { it[Keys.OTA_AUTO_SYNC_ENABLED] = enabled } }
    suspend fun recordOtaSyncResult(version: Int, versionName: String, summary: String, syncedAtMs: Long = System.currentTimeMillis()) {
        store.edit {
            it[Keys.OTA_CONTENT_VERSION] = version.coerceAtLeast(1)
            it[Keys.OTA_CONTENT_VERSION_NAME] = versionName.ifBlank { "1.2" }
            it[Keys.OTA_LAST_SYNC_AT_MS] = syncedAtMs
            it[Keys.OTA_LAST_SYNC_SUMMARY] = summary.take(240)
        }
    }
    suspend fun setDynamicColorEnabled(enabled: Boolean) { store.edit { it[Keys.DYNAMIC_COLOR_ENABLED] = enabled } }
    suspend fun setCornerStyle(style: CornerStyle) { store.edit { it[Keys.CORNER_STYLE] = style.id } }
    suspend fun setDynamicSiteTintEnabled(enabled: Boolean) { store.edit { it[Keys.DYNAMIC_SITE_TINT] = enabled } }
    suspend fun setGlassBarsEnabled(enabled: Boolean) { store.edit { it[Keys.GLASS_BARS_ENABLED] = enabled } }
    suspend fun setWallpaperBlurDp(blurDp: Int) { store.edit { it[Keys.WALLPAPER_BLUR_DP] = blurDp.coerceIn(0, 24) } }
    suspend fun setWallpaperDimAlpha(alpha: Float) { store.edit { it[Keys.WALLPAPER_DIM_ALPHA] = alpha.coerceIn(0.20f, 0.90f) } }
    suspend fun setWallpaperAccentColorArgb(argb: Int) { store.edit { it[Keys.WALLPAPER_ACCENT_ARGB] = argb } }
    suspend fun setAutoPipOnVideoEnabled(enabled: Boolean) { store.edit { it[Keys.AUTO_PIP_ON_VIDEO] = enabled } }
    suspend fun setDarkWebBypassHostsCsv(csv: String) { store.edit { it[Keys.DARK_WEB_BYPASS_HOSTS] = csv } }
    suspend fun setBotMinBatteryPercent(pct: Int) { store.edit { it[Keys.BOT_MIN_BATTERY_PCT] = pct.coerceIn(0, 50) } }
    suspend fun setBotWifiOnly(wifiOnly: Boolean) { store.edit { it[Keys.BOT_WIFI_ONLY] = wifiOnly } }
    suspend fun setBotHourlyLimit(limit: Int) { store.edit { it[Keys.BOT_HOURLY_LIMIT] = limit.coerceAtLeast(0) } }

    suspend fun incrementAdsBlocked(delta: Long = 1L, estimatedBytes: Long = 42_000L) {
        store.edit {
            it[Keys.TOTAL_ADS_BLOCKED] = (it[Keys.TOTAL_ADS_BLOCKED] ?: 0L) + delta
            it[Keys.BYTES_SAVED_ADBLOCK] = (it[Keys.BYTES_SAVED_ADBLOCK] ?: 0L) + (delta * estimatedBytes)
        }
    }

    suspend fun incrementDataSaverBytes(estimatedBytes: Long = 95_000L) {
        store.edit {
            it[Keys.BYTES_SAVED_DATASAVER] = (it[Keys.BYTES_SAVED_DATASAVER] ?: 0L) + estimatedBytes
        }
    }

    suspend fun incrementTrackersStripped(delta: Long = 1L) {
        store.edit {
            it[Keys.TOTAL_TRACKERS_STRIPPED] = (it[Keys.TOTAL_TRACKERS_STRIPPED] ?: 0L) + delta
        }
    }

    suspend fun incrementPagesVisited(delta: Long = 1L) {
        store.edit {
            it[Keys.TOTAL_PAGES_VISITED] = (it[Keys.TOTAL_PAGES_VISITED] ?: 0L) + delta
        }
    }
}
