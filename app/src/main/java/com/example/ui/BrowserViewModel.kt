package com.example.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Log
import android.view.View
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AdBlockRuleEntity
import com.example.data.local.AddressBarPosition
import com.example.data.local.BookmarkEntity
import com.example.data.local.BrowserDao
import com.example.data.local.BrowserProfileEntity
import com.example.data.local.BrowserSettings
import com.example.data.local.DomainFirewallRuleEntity
import com.example.data.local.DownloadEntity
import com.example.data.local.ExtensionEntity
import com.example.data.local.HistoryEntity
import com.example.data.local.OfflinePageEntity
import com.example.data.local.PasswordVaultManager
import com.example.data.local.ReaderFontChoice
import com.example.data.local.ReaderHighlightEntity
import com.example.data.local.ReadingListEntity
import com.example.data.local.RssArticleEntity
import com.example.data.local.RssFeedEntity
import com.example.data.local.SavedCredentialEntity
import com.example.data.local.SavedTabSessionEntity
import com.example.data.local.SearchEngineOption
import com.example.data.local.SettingsDataStore
import com.example.data.local.SitePermissionEntity
import com.example.data.local.TabLayoutStyle
import com.example.data.local.UiDensity
import com.example.data.local.UserscriptEntity
import com.example.data.local.WallpaperPreset
import com.example.data.sync.BookmarkPlainPayload
import com.example.data.sync.E2eeCryptoManager
import com.example.data.sync.EncryptedSyncRecord
import com.example.data.sync.EncryptedSyncRepository
import com.example.data.sync.HistoryPlainPayload
import com.example.data.sync.PreferencesSyncPayload
import com.example.data.sync.SharedTabPayload
import com.example.data.sync.VaultMeta
import com.example.engine.AdBlockEngine
import com.example.engine.AndoBotSnapshot
import com.example.engine.AppUpdateCheckState
import com.example.engine.AppUpdateManager
import com.example.engine.AppUpdateMetadata
import com.example.engine.OtaPreviewState
import com.example.engine.OtaSyncState
import com.example.engine.BrowserTabState
import com.example.engine.ChromiumAdvancedTools
import com.example.engine.ChromiumTabManager
import com.example.engine.ConsoleLogEntry
import com.example.engine.ConsoleLogLevel
import com.example.engine.CssThemeAnalysis
import com.example.engine.DomInspectionResult
import com.example.engine.DownloadMode
import com.example.engine.DownloadRequestInfo
import com.example.engine.EncryptionBackupManager
import com.example.engine.ExtensionContextMenuItem
import com.example.engine.ExtensionDebugLogEntry
import com.example.engine.ExtensionFileEntry
import com.example.engine.ExtensionImportResult
import com.example.engine.ExtensionManager
import com.example.engine.ExtensionRuntimeHost
import com.example.engine.KestrelBotRuntime
import com.example.engine.TabGroupColor
import com.example.engine.TabSessionCodec
import com.example.engine.TabSnapshotInfo
import com.example.engine.FaviconAndSearchService
import com.example.engine.FindInPageState
import com.example.engine.HarExporter
import com.example.engine.MediaPlaybackService
import com.example.engine.NetscapeBookmarkCodec
import com.example.engine.NetworkLogEntry
import com.example.engine.NetworkThrottleProfile
import com.example.engine.OfflineSnapshotManager
import com.example.engine.OmniboxCalculator
import com.example.engine.PageLinksMediaResult
import com.example.engine.PendingCredentialSave
import com.example.engine.PomodoroState
import com.example.engine.ReaderArticleResult
import com.example.engine.ReaderTtsController
import com.example.engine.RssFeedEngine
import com.example.engine.SelectedDomNode
import com.example.engine.SeoAuditResult
import com.example.engine.SpeedDialCodec
import com.example.engine.SpeedDialShortcut
import com.example.engine.SslCertInspectionResult
import com.example.engine.StorageInspectionResult
import com.example.engine.SystemResourceSnapshot
import com.example.engine.TrackingUrlCleaner
import com.example.engine.UserAgentPreset
import com.example.engine.UserscriptCodec
import com.example.engine.WebVitalsReport
import com.example.engine.KestrelDownloadEngine
import com.example.widget.AndoBotWidgetProvider
import com.example.ui.theme.AccentTheme
import com.example.ui.theme.CornerStyle
import com.example.ui.theme.ThemeMode
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.UUID

enum class BrowserDestination {
    BROWSER,
    TABS,
    EXTENSIONS,
    BOOKMARKS_HISTORY,
    OFFLINE_VAULT,
    PASSWORDS,
    DOWNLOADS,
    RSS_READER,
    SETTINGS,
    ABOUT
}

sealed interface E2eeSyncUiState {
    data object OfflineOnly : E2eeSyncUiState
    data object Loading : E2eeSyncUiState
    data object NeedsVaultCreation : E2eeSyncUiState
    data class Locked(val meta: VaultMeta) : E2eeSyncUiState
    data class Unlocked(val fingerprint: String, val syncedCount: Int) : E2eeSyncUiState
    data class Error(val message: String) : E2eeSyncUiState
}

enum class SearchSuggestionType {
    BOOKMARK,
    HISTORY,
    WEB_SEARCH,
    DIRECT_URL,
    CALCULATOR
}

data class SearchSuggestion(
    val title: String,
    val subtitle: String,
    val targetInput: String,
    val type: SearchSuggestionType
)

data class PendingDuplicateDownload(
    val url: String,
    val fileName: String,
    val mimeType: String,
    val mode: DownloadMode,
    val refererUrl: String = ""
)

class BrowserViewModel(
    private val appContext: Context,
    private val dao: BrowserDao,
    private val settingsStore: SettingsDataStore,
    val adBlockEngine: AdBlockEngine,
    val extensionManager: ExtensionManager,
    private val offlineSnapshotManager: OfflineSnapshotManager,
    private val passwordVaultManager: PasswordVaultManager,
    private val e2eeCryptoManager: E2eeCryptoManager,
    private val syncRepository: EncryptedSyncRepository?,
    val downloadEngine: KestrelDownloadEngine,
    val appUpdateManager: AppUpdateManager,
    val faviconService: FaviconAndSearchService,
    private val backupManager: EncryptionBackupManager,
    val currentUserId: String?,
    val currentUserEmail: String?,
    val currentUserName: String?
) : ViewModel() {

    private val _tabs = MutableStateFlow(listOf(BrowserTabState()))
    val tabs: StateFlow<List<BrowserTabState>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow(_tabs.value.first().id)
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    private val _recentlyClosedTabs = MutableStateFlow<List<BrowserTabState>>(emptyList())
    val recentlyClosedTabs: StateFlow<List<BrowserTabState>> = _recentlyClosedTabs.asStateFlow()

    private val _currentDestination = MutableStateFlow(BrowserDestination.BROWSER)
    val currentDestination: StateFlow<BrowserDestination> = _currentDestination.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _e2eeSyncState = MutableStateFlow<E2eeSyncUiState>(
        if (currentUserId == null || syncRepository == null) E2eeSyncUiState.OfflineOnly
        else E2eeSyncUiState.Loading
    )
    val e2eeSyncState: StateFlow<E2eeSyncUiState> = _e2eeSyncState.asStateFlow()

    private val _resourceSnapshot = MutableStateFlow(
        SystemResourceSnapshot(0, 0, 1, 0, 0, 3)
    )
    val resourceSnapshot: StateFlow<SystemResourceSnapshot> = _resourceSnapshot.asStateFlow()

    // Desktop-style simultaneous extension panel + DevTools + SEO/Links states
    private val _activeSidePanelExtension = MutableStateFlow<ExtensionEntity?>(null)
    val activeSidePanelExtension: StateFlow<ExtensionEntity?> = _activeSidePanelExtension.asStateFlow()

    private val _devToolsVisible = MutableStateFlow(false)
    val devToolsVisible: StateFlow<Boolean> = _devToolsVisible.asStateFlow()

    private val _networkLogs = MutableStateFlow<List<NetworkLogEntry>>(emptyList())
    val networkLogs: StateFlow<List<NetworkLogEntry>> = _networkLogs.asStateFlow()

    private val _consoleLogs = MutableStateFlow<List<ConsoleLogEntry>>(emptyList())
    val consoleLogs: StateFlow<List<ConsoleLogEntry>> = _consoleLogs.asStateFlow()

    private val _domAnalysis = MutableStateFlow(DomInspectionResult())
    val domAnalysis: StateFlow<DomInspectionResult> = _domAnalysis.asStateFlow()

    private val _cssThemeAnalysis = MutableStateFlow(CssThemeAnalysis())
    val cssThemeAnalysis: StateFlow<CssThemeAnalysis> = _cssThemeAnalysis.asStateFlow()

    private val _storageAnalysis = MutableStateFlow(StorageInspectionResult())
    val storageAnalysis: StateFlow<StorageInspectionResult> = _storageAnalysis.asStateFlow()

    private val _seoAudit = MutableStateFlow(SeoAuditResult())
    val seoAudit: StateFlow<SeoAuditResult> = _seoAudit.asStateFlow()

    private val _linksMedia = MutableStateFlow(PageLinksMediaResult())
    val linksMedia: StateFlow<PageLinksMediaResult> = _linksMedia.asStateFlow()

    private val _domOutlinesEnabled = MutableStateFlow(false)
    val domOutlinesEnabled: StateFlow<Boolean> = _domOutlinesEnabled.asStateFlow()

    private val _networkThrottleProfile = MutableStateFlow(NetworkThrottleProfile.NORMAL)
    val networkThrottleProfile: StateFlow<NetworkThrottleProfile> = _networkThrottleProfile.asStateFlow()

    private val _selectedDomNode = MutableStateFlow<SelectedDomNode?>(null)
    val selectedDomNode: StateFlow<SelectedDomNode?> = _selectedDomNode.asStateFlow()

    private val _webVitalsReport = MutableStateFlow(WebVitalsReport())
    val webVitalsReport: StateFlow<WebVitalsReport> = _webVitalsReport.asStateFlow()

    // Reader Mode, Find-in-Page, Fullscreen, Toolbox, Pomodoro, SSL Inspector, Eyedropper
    private val _findInPageState = MutableStateFlow(FindInPageState())
    val findInPageState: StateFlow<FindInPageState> = _findInPageState.asStateFlow()

    private val _isImmersiveFullscreen = MutableStateFlow(false)
    val isImmersiveFullscreen: StateFlow<Boolean> = _isImmersiveFullscreen.asStateFlow()

    private val _readerArticle = MutableStateFlow<ReaderArticleResult?>(null)
    val readerArticle: StateFlow<ReaderArticleResult?> = _readerArticle.asStateFlow()

    private val _toolboxVisible = MutableStateFlow(false)
    val toolboxVisible: StateFlow<Boolean> = _toolboxVisible.asStateFlow()

    private val _sslInspection = MutableStateFlow<SslCertInspectionResult?>(null)
    val sslInspection: StateFlow<SslCertInspectionResult?> = _sslInspection.asStateFlow()

    private val _eyedropperBitmap = MutableStateFlow<Bitmap?>(null)
    val eyedropperBitmap: StateFlow<Bitmap?> = _eyedropperBitmap.asStateFlow()

    private val _pomodoroState = MutableStateFlow(PomodoroState())
    val pomodoroState: StateFlow<PomodoroState> = _pomodoroState.asStateFlow()
    private var pomodoroJob: Job? = null

    private val _isInstallingExtension = MutableStateFlow(false)
    val isInstallingExtension: StateFlow<Boolean> = _isInstallingExtension.asStateFlow()

    private val _pendingExtensionConsent = MutableStateFlow<ExtensionEntity?>(null)
    val pendingExtensionConsent: StateFlow<ExtensionEntity?> = _pendingExtensionConsent.asStateFlow()

    private val _pendingDuplicateDownload = MutableStateFlow<PendingDuplicateDownload?>(null)
    val pendingDuplicateDownload: StateFlow<PendingDuplicateDownload?> = _pendingDuplicateDownload.asStateFlow()

    private val _elementPickerActive = MutableStateFlow(false)
    val elementPickerActive: StateFlow<Boolean> = _elementPickerActive.asStateFlow()

    private val _showQrScanner = MutableStateFlow(false)
    val showQrScanner: StateFlow<Boolean> = _showQrScanner.asStateFlow()

    private val _liveSearchSuggestions = MutableStateFlow<List<String>>(emptyList())
    val liveSearchSuggestions: StateFlow<List<String>> = _liveSearchSuggestions.asStateFlow()
    private var liveSuggestJob: Job? = null

    private val _appCacheMb = MutableStateFlow(0L)
    val appCacheMb: StateFlow<Long> = _appCacheMb.asStateFlow()

    private val _remoteAdBlockRuleCount = MutableStateFlow(0)
    val remoteAdBlockRuleCount: StateFlow<Int> = _remoteAdBlockRuleCount.asStateFlow()

    // App Update Checker (#Update System) & In-App OTA Content Updater
    private val _updateCheckState = MutableStateFlow<AppUpdateCheckState>(AppUpdateCheckState.Idle)
    val updateCheckState: StateFlow<AppUpdateCheckState> = _updateCheckState.asStateFlow()

    private val _otaSyncState = MutableStateFlow<OtaSyncState>(OtaSyncState.Idle)
    val otaSyncState: StateFlow<OtaSyncState> = _otaSyncState.asStateFlow()
    private val _otaPreviewState = MutableStateFlow<OtaPreviewState>(OtaPreviewState.Idle)
    val otaPreviewState: StateFlow<OtaPreviewState> = _otaPreviewState.asStateFlow()
    private var attemptedStartupOtaSync = false

    private val _showUpdateDialog = MutableStateFlow(false)
    val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog.asStateFlow()

    private val _incomingSharedTabs = MutableStateFlow<List<SharedTabPayload>>(emptyList())
    val incomingSharedTabs: StateFlow<List<SharedTabPayload>> = _incomingSharedTabs.asStateFlow()

    private val _fullscreenVideoView = MutableStateFlow<View?>(null)
    val fullscreenVideoView: StateFlow<View?> = _fullscreenVideoView.asStateFlow()
    private var fullscreenVideoCallback: WebChromeClient.CustomViewCallback? = null

    val ttsController = ReaderTtsController(appContext)

    // Password save prompt
    private val _pendingSaveCredential = MutableStateFlow<PendingCredentialSave?>(null)
    val pendingSaveCredential: StateFlow<PendingCredentialSave?> = _pendingSaveCredential.asStateFlow()

    val settings: StateFlow<BrowserSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), BrowserSettings())

    val bookmarks: StateFlow<List<BookmarkEntity>> = dao.observeBookmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val history: StateFlow<List<HistoryEntity>> = dao.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val extensions: StateFlow<List<ExtensionEntity>> = dao.observeExtensions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val offlinePages: StateFlow<List<OfflinePageEntity>> = dao.observeOfflinePages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val adBlockRules: StateFlow<List<AdBlockRuleEntity>> = dao.observeAdBlockRules()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val savedCredentials: StateFlow<List<SavedCredentialEntity>> = dao.observeSavedCredentials()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val downloads: StateFlow<List<DownloadEntity>> = dao.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val sitePermissions: StateFlow<List<SitePermissionEntity>> = dao.observeSitePermissions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allReaderHighlights: StateFlow<List<ReaderHighlightEntity>> = dao.observeAllReaderHighlights()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val profiles: StateFlow<List<BrowserProfileEntity>> = dao.observeProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val userscripts: StateFlow<List<UserscriptEntity>> = dao.observeUserscripts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val savedTabSessions: StateFlow<List<SavedTabSessionEntity>> = dao.observeSavedTabSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val rssFeeds: StateFlow<List<RssFeedEntity>> = dao.observeRssFeeds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val rssArticles: StateFlow<List<RssArticleEntity>> = dao.observeRssArticles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val domainFirewallRules: StateFlow<List<DomainFirewallRuleEntity>> = dao.observeDomainFirewallRules()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val readingList: StateFlow<List<ReadingListEntity>> = dao.observeReadingList()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val extensionDebugLogs: StateFlow<List<ExtensionDebugLogEntry>> = extensionManager.debugLogsFlow

    private val _biometricUnlocked = MutableStateFlow(false)
    val biometricUnlocked: StateFlow<Boolean> = _biometricUnlocked.asStateFlow()

    val contextMenus: StateFlow<List<ExtensionContextMenuItem>> = extensionManager.contextMenusFlow

    val tabManager: ChromiumTabManager = ChromiumTabManager(
        context = appContext.applicationContext,
        adBlockEngine = adBlockEngine,
        extensionManager = extensionManager,
        scope = viewModelScope,
        onTabUpdated = { tabId, reducer ->
            _tabs.update { list ->
                list.map { if (it.id == tabId) reducer(it) else it }
            }
        },
        onPageVisited = { url, title, isPrivate ->
            viewModelScope.launch { settingsStore.incrementPagesVisited(1L) }
            if (!isPrivate) {
                recordHistoryVisit(url, title)
            }
        },
        onAdBlocked = { tabId ->
            _tabs.update { list ->
                list.map { if (it.id == tabId) it.copy(adsBlockedInTab = it.adsBlockedInTab + 1) else it }
            }
            viewModelScope.launch { settingsStore.incrementAdsBlocked(1L) }
        },
        onNetworkRequestLogged = { entry ->
            _networkLogs.update { list -> (listOf(entry) + list).take(200) }
        },
        onConsoleLogged = { entry ->
            _consoleLogs.update { list -> (listOf(entry) + list).take(150) }
        },
        onCredentialsDetected = { pending -> handleDetectedCredentials(pending) },
        onDownloadRequested = { info -> enqueueDownload(info) },
        onFindMatchesUpdated = { activeOrd, total ->
            _findInPageState.update {
                it.copy(
                    activeMatchIndex = if (total > 0) activeOrd + 1 else 0,
                    totalMatches = total
                )
            }
        },
        onFullscreenVideoChanged = { view, callback ->
            fullscreenVideoCallback = callback
            _fullscreenVideoView.value = view
        },
        faviconService = faviconService,
        onElementPicked = { host, selector ->
            saveHiddenElementSelector(host, selector)
        },
        onDomNodeInspected = { node ->
            _selectedDomNode.value = node
            _statusBanner.value = "Nœud sélectionné : <${node.tagName}> (${node.selector})"
        },
        onDataSaverBlockedImage = {
            viewModelScope.launch { settingsStore.incrementDataSaverBytes(95_000L) }
        },
        onMediaPlaybackChanged = { tabId, isPlaying, title, host ->
            if (settings.value.backgroundAudioEnabled) {
                if (isPlaying) {
                    MediaPlaybackService.start(appContext, title, host, tabId)
                } else {
                    val cur = MediaPlaybackService.status.value
                    if (cur.isActive && cur.tabId == tabId) {
                        MediaPlaybackService.updateState(appContext, title, host, tabId, isPaused = true)
                    }
                }
            }
        }
    )

    private var latestRemoteBookmarks: List<EncryptedSyncRecord> = emptyList()
    private var latestRemoteHistory: List<EncryptedSyncRecord> = emptyList()
    private var latestRemoteSettings: List<EncryptedSyncRecord> = emptyList()
    private var latestRemoteTabs: List<EncryptedSyncRecord> = emptyList()
    private var lastAppliedRemoteSettingsTs: Long = 0L
    private var attemptedDefaultExtSeed = false
    private var attemptedDefaultExtUpgrade = false
    private var attemptedPrSocialExtSeed = false
    private var runtimeHostInstance: ExtensionRuntimeHost? = null

    val botSnapshot: StateFlow<AndoBotSnapshot> = KestrelBotRuntime.botSnapshot
    val notifPanelPinned: StateFlow<Boolean> = KestrelBotRuntime.notifPanelPinned

    private val _pendingOpenAndoBotPopup = MutableStateFlow(false)
    val pendingOpenAndoBotPopup: StateFlow<Boolean> = _pendingOpenAndoBotPopup.asStateFlow()

    init {
        val uiHost = object : ExtensionRuntimeHost {
                private fun BrowserTabState.toSnapshot(): TabSnapshotInfo = TabSnapshotInfo(
                    stringId = id,
                    numericId = extensionManager.getOrAssignNumericTabId(id),
                    url = url,
                    title = title,
                    active = id == _activeTabId.value
                )

                override fun getActiveTabInfo(): TabSnapshotInfo? =
                    _tabs.value.find { it.id == _activeTabId.value }?.toSnapshot()

                override fun getAllTabsInfo(): List<TabSnapshotInfo> =
                    _tabs.value.map { it.toSnapshot() }

                override fun getTabInfoByNumericId(numericId: Int): TabSnapshotInfo? {
                    val strId = extensionManager.resolveTabStringId(numericId) ?: return null
                    return _tabs.value.find { it.id == strId }?.toSnapshot()
                }

                override fun createTabForExtension(url: String, active: Boolean, onCreated: (TabSnapshotInfo?) -> Unit) {
                    viewModelScope.launch(Dispatchers.Main.immediate) {
                        val safeUrl = url.ifBlank { "kestrel://start" }
                        val newTab = BrowserTabState(
                            url = safeUrl,
                            title = if (active) "Nouvel onglet" else "Onglet extension",
                            isBackgroundWorkerTab = !active
                        )
                        extensionManager.getOrAssignNumericTabId(newTab.id)
                        _tabs.update { sortTabsWithPinned(it + newTab) }
                        if (active) {
                            _activeTabId.value = newTab.id
                            _currentDestination.value = BrowserDestination.BROWSER
                        }
                        if (safeUrl != "kestrel://start") {
                            tabManager.getOrCreateWebView(newTab)
                        }
                        tabManager.enforceMemoryBudget(_tabs.value, _activeTabId.value)
                        refreshResourceSnapshot()
                        onCreated(newTab.toSnapshot())
                    }
                }

                override fun updateTabForExtension(
                    numericTabId: Int,
                    url: String?,
                    active: Boolean?,
                    onUpdated: (TabSnapshotInfo?, String?) -> Unit
                ) {
                    viewModelScope.launch(Dispatchers.Main.immediate) {
                        val strId = extensionManager.resolveTabStringId(numericTabId)
                        val target = _tabs.value.find { it.id == strId }
                        if (target == null) {
                            onUpdated(null, "Onglet introuvable ($numericTabId)")
                            return@launch
                        }
                        var updated = target
                        val cleanUrl = url?.trim()?.takeIf { it.isNotBlank() }
                        if (cleanUrl != null) {
                            updated = updated.copy(url = cleanUrl, isLoading = true, isHibernated = false)
                            _tabs.update { list -> list.map { if (it.id == target.id) updated else it } }
                            if (tabManager.getWebViewIfAlive(target.id) != null) {
                                tabManager.loadUrlInTab(target.id, cleanUrl)
                            } else {
                                tabManager.getOrCreateWebView(updated)
                            }
                        }
                        if (active == true) {
                            _activeTabId.value = target.id
                            _currentDestination.value = BrowserDestination.BROWSER
                        }
                        tabManager.enforceMemoryBudget(_tabs.value, _activeTabId.value)
                        refreshResourceSnapshot()
                        onUpdated(updated.toSnapshot(), null)
                    }
                }

                override fun removeTabForExtension(numericTabIds: List<Int>, onDone: (String?) -> Unit) {
                    viewModelScope.launch(Dispatchers.Main.immediate) {
                        numericTabIds.forEach { numId ->
                            val strId = extensionManager.resolveTabStringId(numId)
                            if (strId != null && _tabs.value.any { it.id == strId }) {
                                closeTab(strId)
                            }
                        }
                        onDone(null)
                    }
                }

                override fun evaluateJsInTab(tabId: String, jsCode: String, onDone: ((String?) -> Unit)?) {
                    tabManager.executeScriptInTab(tabId, jsCode) {
                        onDone?.invoke(null)
                    }
                }

                override fun startDownloadFromExtension(url: String, filename: String, mode: String, refererUrl: String) {
                    downloadFromExtensionPanelWithMode(url, filename, mode, refererUrl)
                }

                override fun inspectM3u8VariantsJson(m3u8Url: String, refererUrl: String): String {
                    return runBlocking(Dispatchers.IO) {
                        this@BrowserViewModel.inspectM3u8VariantsJson(m3u8Url, refererUrl)
                    }
                }

                override fun enableBackgroundMediaPlayback(): Boolean {
                    viewModelScope.launch {
                        settingsStore.setBackgroundAudioEnabled(true)
                        startBackgroundAudioForActiveTab()
                    }
                    return true
                }

                override fun setExtensionKeepAlive(enabled: Boolean, label: String): Boolean {
                    MediaPlaybackService.setExtensionKeepAlive(
                        appContext,
                        enabled,
                        label.ifBlank { "Extension active écran éteint" }
                    )
                    viewModelScope.launch(Dispatchers.Main.immediate) {
                        tabManager.applyExtensionKeepAliveToAllWebViews(enabled)
                        tabManager.enforceMemoryBudget(_tabs.value, _activeTabId.value)
                    }
                    return true
                }
            }
        runtimeHostInstance = uiHost
        KestrelBotRuntime.attachUiHost(appContext, uiHost)

        viewModelScope.launch(Dispatchers.IO) {
            adBlockEngine.loadCachedRemoteFilterLists(appContext)
            _remoteAdBlockRuleCount.value = adBlockEngine.remoteRuleCount
            refreshCacheSize()
            if (dao.getAllProfiles().isEmpty()) {
                dao.upsertProfile(
                    BrowserProfileEntity(
                        id = "default",
                        name = "Principal",
                        badgeEmoji = "🌐",
                        accentId = "cyan",
                        speedDialJson = SpeedDialCodec.encode(SpeedDialCodec.defaultShortcuts)
                    )
                )
            }
        }
        viewModelScope.launch {
            settings.collectLatest { s ->
                tabManager.onSettingsChanged(s)
                tabManager.enforceMemoryBudget(_tabs.value, _activeTabId.value)
                refreshResourceSnapshot()
                if (!s.seededDefaultMediaExt && !attemptedDefaultExtSeed) {
                    attemptedDefaultExtSeed = true
                    launch {
                        settingsStore.setSeededDefaultMediaExt(true)
                        extensionManager.installDefaultIframeMediaExtension()
                        extensionManager.syncDnrRulesForAllEnabledExtensions()
                    }
                }
                if (!s.seededPrSocialExt && !attemptedPrSocialExtSeed) {
                    attemptedPrSocialExtSeed = true
                    launch {
                        settingsStore.setSeededPrSocialExt(true)
                        extensionManager.installBuiltinPrSocialExtension()
                        extensionManager.syncBackgroundWorkers()
                    }
                }
                if (s.otaAutoSyncEnabled && !attemptedStartupOtaSync) {
                    attemptedStartupOtaSync = true
                    launch {
                        syncInternalOtaNow(
                            manifestUrl = s.updateManifestUrl,
                            forceFilters = false,
                            silent = true
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            extensions.collectLatest { list ->
                val builtIn = list.firstOrNull { it.id == "kestrel_media_iframe_dl" }
                if (builtIn != null &&
                    AppUpdateManager.compareSemver(com.example.engine.BuiltinMediaExtensionSource.VERSION, builtIn.version) > 0 &&
                    !attemptedDefaultExtUpgrade
                ) {
                    attemptedDefaultExtUpgrade = true
                    extensionManager.installDefaultIframeMediaExtension()
                }
                val prSocial = list.firstOrNull { it.id == com.example.engine.BuiltinPrSocialExtensionSource.EXTENSION_ID }
                if (prSocial != null &&
                    AppUpdateManager.compareSemver(com.example.engine.BuiltinPrSocialExtensionSource.VERSION, prSocial.version) > 0
                ) {
                    extensionManager.installBuiltinPrSocialExtension()
                }
                extensionManager.syncDnrRulesForAllEnabledExtensions()
                extensionManager.syncBackgroundWorkers()
                KestrelBotRuntime.refreshSnapshotFromStorage(appContext, extensionManager)
            }
        }
        viewModelScope.launch {
            adBlockRules.collectLatest { rules ->
                val networkRules = rules.filterNot { it.pattern.startsWith(COSMETIC_RULE_PREFIX) }
                adBlockEngine.updateCustomRules(networkRules)
                val cosmeticByHost = rules
                    .filter { it.enabled && it.pattern.startsWith(COSMETIC_RULE_PREFIX) }
                    .mapNotNull { rule ->
                        val rest = rule.pattern.removePrefix(COSMETIC_RULE_PREFIX)
                        val host = rest.substringBefore('#').trim().lowercase()
                        val selector = rest.substringAfter('#', "").trim()
                        if (host.isNotBlank() && selector.isNotBlank()) host to selector else null
                    }
                    .groupBy({ it.first }, { it.second })
                cosmeticByHost.forEach { (host, selectors) ->
                    tabManager.updateHiddenSelectorsForHost(host, selectors)
                }
            }
        }
        viewModelScope.launch {
            sitePermissions.collectLatest { perms ->
                tabManager.updateSitePermissions(perms)
            }
        }
        viewModelScope.launch {
            userscripts.collectLatest { scripts ->
                tabManager.updateUserscripts(scripts)
            }
        }
        viewModelScope.launch {
            domainFirewallRules.collectLatest { rules ->
                tabManager.updateDomainFirewallRules(rules)
            }
        }
        // #48 Periodic Auto-Hibernation + #10 Auto-Archive/Close Inactive Tabs loop
        viewModelScope.launch {
            while (true) {
                delay(60_000L)
                val current = settings.value
                val mins = current.autoHibernationMinutes
                if (mins > 0) {
                    val thresholdMs = mins * 60_000L
                    val now = System.currentTimeMillis()
                    val activeId = _activeTabId.value
                    var hibernatedAny = false
                    _tabs.value.forEach { tab ->
                        if (tab.id != activeId && !tab.isPinned && !tab.isHibernated &&
                            tab.url != "kestrel://start" && (now - tab.lastActiveAt) > thresholdMs
                        ) {
                            tabManager.hibernateTab(tab.id)
                            hibernatedAny = true
                        }
                    }
                    if (hibernatedAny) refreshResourceSnapshot()
                }
                if (current.autoCloseInactiveTabDays > 0) {
                    sweepInactiveTabs(current.autoCloseInactiveTabDays, current.autoArchiveInactiveTabs)
                }
            }
        }

        MediaPlaybackService.onCommandFromNotification = { action ->
            val targetTabId = MediaPlaybackService.status.value.tabId.ifBlank { _activeTabId.value }
            when (action) {
                MediaPlaybackService.ACTION_TOGGLE_PLAY_PAUSE ->
                    tabManager.toggleMediaPlayPauseInTab(targetTabId)
                MediaPlaybackService.ACTION_PAUSE_FROM_FOCUS ->
                    tabManager.pauseAllMediaInTab(targetTabId)
                MediaPlaybackService.ACTION_RESUME_FROM_FOCUS ->
                    tabManager.resumeAllMediaInTab(targetTabId)
                MediaPlaybackService.ACTION_STOP ->
                    tabManager.pauseAllMediaInTab(targetTabId)
            }
        }

        if (currentUserId != null && syncRepository != null) {
            viewModelScope.launch {
                withContext(Dispatchers.IO) {
                    e2eeCryptoManager.tryRestoreLocalKey(currentUserId)
                }
                startCloudSyncListeners(currentUserId, syncRepository)
            }
        }
    }

    private fun startCloudSyncListeners(uid: String, repo: EncryptedSyncRepository) {
        viewModelScope.launch {
            repo.observeVaultMeta(uid)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val root = fsErr ?: error
                    Log.w(TAG, "Vault meta error", root)
                    _e2eeSyncState.value = E2eeSyncUiState.Error(
                        root.localizedMessage ?: "Erreur d'accès au coffre de synchronisation."
                    )
                }
                .collectLatest { meta ->
                    if (meta == null) {
                        _e2eeSyncState.value = E2eeSyncUiState.NeedsVaultCreation
                    } else if (e2eeCryptoManager.isUnlocked()) {
                        _e2eeSyncState.value = E2eeSyncUiState.Unlocked(
                            fingerprint = e2eeCryptoManager.currentFingerprint() ?: meta.keyFingerprint,
                            syncedCount = latestRemoteBookmarks.size + latestRemoteHistory.size
                        )
                        mergeRemoteDataIntoLocal()
                    } else {
                        _e2eeSyncState.value = E2eeSyncUiState.Locked(meta)
                    }
                }
        }

        viewModelScope.launch {
            repo.observeEncryptedBookmarks(uid)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    Log.w(TAG, "Encrypted bookmarks listener error", fsErr ?: error)
                }
                .collectLatest { records ->
                    latestRemoteBookmarks = records
                    if (e2eeCryptoManager.isUnlocked()) {
                        mergeRemoteDataIntoLocal()
                        updateUnlockedSyncCount()
                    }
                }
        }

        viewModelScope.launch {
            repo.observeEncryptedHistory(uid)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    Log.w(TAG, "Encrypted history listener error", fsErr ?: error)
                }
                .collectLatest { records ->
                    latestRemoteHistory = records
                    if (e2eeCryptoManager.isUnlocked()) {
                        mergeRemoteDataIntoLocal()
                        updateUnlockedSyncCount()
                    }
                }
        }

        viewModelScope.launch {
            repo.observeEncryptedSettings(uid)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    Log.w(TAG, "Encrypted settings listener error", fsErr ?: error)
                }
                .collectLatest { records ->
                    latestRemoteSettings = records
                    if (e2eeCryptoManager.isUnlocked()) {
                        mergeRemoteSettingsIntoLocal()
                    }
                }
        }

        viewModelScope.launch {
            repo.observeEncryptedTabs(uid)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    Log.w(TAG, "Encrypted tabs listener error", fsErr ?: error)
                }
                .collectLatest { records ->
                    latestRemoteTabs = records
                    if (e2eeCryptoManager.isUnlocked()) {
                        refreshIncomingSharedTabs()
                    }
                }
        }
    }

    private fun updateUnlockedSyncCount() {
        val current = _e2eeSyncState.value
        if (current is E2eeSyncUiState.Unlocked) {
            _e2eeSyncState.value = current.copy(
                syncedCount = latestRemoteBookmarks.size + latestRemoteHistory.size
            )
        }
    }

    fun navigateToDestination(dest: BrowserDestination) {
        _currentDestination.value = dest
        _toolboxVisible.value = false
        if (dest == BrowserDestination.TABS || dest == BrowserDestination.SETTINGS || dest == BrowserDestination.ABOUT) {
            refreshResourceSnapshot()
            refreshCacheSize()
        }
    }

    fun refreshResourceSnapshot() {
        _resourceSnapshot.value = tabManager.readMemorySnapshot(_tabs.value)
    }

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            val bytes = ChromiumAdvancedTools.computeAppCacheBytes(appContext)
            _appCacheMb.value = bytes / (1024L * 1024L)
        }
    }

    fun trimAppCache() {
        viewModelScope.launch(Dispatchers.IO) {
            val freed = ChromiumAdvancedTools.trimOldCaches(appContext, keepFaviconsAndThumbs = true)
            refreshCacheSize()
            val freedMb = freed / (1024L * 1024L)
            _statusBanner.value = "Cache optimisé ($freedMb Mo libérés, favicons conservés)."
        }
    }

    fun clearStatusBanner() { _statusBanner.value = null }
    fun showStatus(message: String) { _statusBanner.value = message }

    // --- Tab & Navigation Operations ---

    fun openUrlInActiveTab(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return
        if (trimmed.startsWith("calc://")) {
            val value = trimmed.removePrefix("calc://")
            copyToClipboard("Calcul Kestrel", value)
            _statusBanner.value = "Résultat copié : $value"
            return
        }

        var resolvedUrl = resolveOmniboxInput(trimmed, settings.value)
        if (settings.value.stripTrackingParams && (resolvedUrl.startsWith("http://") || resolvedUrl.startsWith("https://"))) {
            val (cleaned, removed) = TrackingUrlCleaner.cleanUrl(resolvedUrl)
            if (removed > 0) {
                resolvedUrl = cleaned
                viewModelScope.launch { settingsStore.incrementTrackersStripped(removed.toLong()) }
            }
        }

        val tabId = _activeTabId.value
        extensionManager.clearInterceptedMediaForTab(tabId)
        _currentDestination.value = BrowserDestination.BROWSER
        _toolboxVisible.value = false
        _domOutlinesEnabled.value = false
        _elementPickerActive.value = false
        closeFindInPage()

        if (resolvedUrl == "kestrel://start") {
            _tabs.update { list ->
                list.map {
                    if (it.id == tabId) {
                        it.copy(
                            url = "kestrel://start",
                            title = "Nouvel onglet",
                            isLoading = false,
                            phishingWarning = null,
                            isTranslatedToFrench = false,
                            offlineHtmlOverride = null
                        )
                    } else it
                }
            }
            return
        }

        _tabs.update { list ->
            list.map {
                if (it.id == tabId) {
                    it.copy(
                        url = resolvedUrl,
                        isHibernated = false,
                        lastActiveAt = System.currentTimeMillis(),
                        offlineHtmlOverride = null
                    )
                } else it
            }
        }
        tabManager.getWebViewIfAlive(tabId)?.loadUrl(resolvedUrl)
        tabManager.enforceMemoryBudget(_tabs.value, tabId)
        refreshResourceSnapshot()
    }

    fun openGoogleSearch(query: String, categoryParam: String = "") {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val url = if (categoryParam.isBlank()) {
            settings.value.searchEngine.searchUrlTemplate.replace("%s", encoded)
        } else {
            "https://www.google.com/search?q=$encoded&tbm=$categoryParam"
        }
        openUrlInActiveTab(url)
    }

    fun refreshLiveSearchSuggestions(query: String) {
        liveSuggestJob?.cancel()
        val q = query.trim()
        if (!settings.value.liveSearchSuggestionsEnabled || q.length < 2 || q.contains("://") || q.contains('.')) {
            _liveSearchSuggestions.value = emptyList()
            return
        }
        liveSuggestJob = viewModelScope.launch {
            delay(260L)
            _liveSearchSuggestions.value = faviconService.fetchLiveSuggestions(q)
        }
    }

    fun buildSearchSuggestions(query: String): List<SearchSuggestion> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val lower = q.lowercase()
        val suggestions = mutableListOf<SearchSuggestion>()

        OmniboxCalculator.tryEvaluate(q)?.let { calcResult ->
            suggestions.add(
                SearchSuggestion(
                    title = "= $calcResult",
                    subtitle = "Calculatrice instantanée • Toucher pour copier",
                    targetInput = "calc://$calcResult",
                    type = SearchSuggestionType.CALCULATOR
                )
            )
        }

        if (!q.contains(' ') && q.contains('.') && !q.startsWith(".") && !q.endsWith(".")) {
            val resolved = resolveOmniboxInput(q, settings.value)
            suggestions.add(
                SearchSuggestion(
                    title = resolved,
                    subtitle = "Accéder directement au site",
                    targetInput = resolved,
                    type = SearchSuggestionType.DIRECT_URL
                )
            )
        }

        bookmarks.value
            .filter { it.title.lowercase().contains(lower) || it.url.lowercase().contains(lower) }
            .take(3)
            .forEach { bm ->
                suggestions.add(
                    SearchSuggestion(
                        title = bm.title,
                        subtitle = bm.url,
                        targetInput = bm.url,
                        type = SearchSuggestionType.BOOKMARK
                    )
                )
            }

        history.value
            .filter {
                (it.title.lowercase().contains(lower) || it.url.lowercase().contains(lower)) &&
                    suggestions.none { s -> s.targetInput == it.url }
            }
            .take(3)
            .forEach { h ->
                suggestions.add(
                    SearchSuggestion(
                        title = h.title,
                        subtitle = h.url,
                        targetInput = h.url,
                        type = SearchSuggestionType.HISTORY
                    )
                )
            }

        _liveSearchSuggestions.value
            .filter { s -> !s.equals(q, ignoreCase = true) }
            .take(4)
            .forEach { live ->
                suggestions.add(
                    SearchSuggestion(
                        title = live,
                        subtitle = "Suggestion ${settings.value.searchEngine.label}",
                        targetInput = live,
                        type = SearchSuggestionType.WEB_SEARCH
                    )
                )
            }

        suggestions.add(
            SearchSuggestion(
                title = q,
                subtitle = "Rechercher sur ${settings.value.searchEngine.label}",
                targetInput = q,
                type = SearchSuggestionType.WEB_SEARCH
            )
        )
        return suggestions.take(9)
    }

    fun createNewTab(isPrivate: Boolean = false, initialUrl: String = "kestrel://start") {
        val prefix = if (isPrivate) "priv_" else "tab_"
        val newTab = BrowserTabState(
            id = prefix + UUID.randomUUID().toString().take(8),
            url = initialUrl,
            title = if (isPrivate) "Navigation privée" else "Nouvel onglet",
            isPrivate = isPrivate,
            lastActiveAt = System.currentTimeMillis()
        )
        _tabs.update { sortTabsWithPinned(it + newTab) }
        _activeTabId.value = newTab.id
        _currentDestination.value = BrowserDestination.BROWSER
        tabManager.enforceMemoryBudget(_tabs.value, newTab.id)
        refreshResourceSnapshot()
    }

    fun switchToTab(tabId: String) {
        _tabs.update { list ->
            list.map {
                if (it.id == tabId) it.copy(lastActiveAt = System.currentTimeMillis(), isHibernated = false)
                else it
            }
        }
        _activeTabId.value = tabId
        _currentDestination.value = BrowserDestination.BROWSER
        closeFindInPage()
        tabManager.enforceMemoryBudget(_tabs.value, tabId)
        refreshResourceSnapshot()
    }

    fun closeTab(tabId: String) {
        val currentList = _tabs.value
        val target = currentList.find { it.id == tabId } ?: return
        if (!target.isPrivate && !target.isBackgroundWorkerTab && target.url != "kestrel://start") {
            _recentlyClosedTabs.update { (listOf(target.copy(savedWebState = null)) + it).take(12) }
        }
        extensionManager.clearInterceptedMediaForTab(tabId)
        tabManager.destroyTab(tabId, target.isPrivate)
        val remaining = currentList.filterNot { it.id == tabId }
        if (remaining.isEmpty()) {
            val fresh = BrowserTabState()
            _tabs.value = listOf(fresh)
            _activeTabId.value = fresh.id
        } else {
            _tabs.value = remaining
            if (_activeTabId.value == tabId) {
                _activeTabId.value = remaining.last().id
            }
        }
        tabManager.enforceMemoryBudget(_tabs.value, _activeTabId.value)
        refreshResourceSnapshot()
    }

    fun togglePinTab(tabId: String) {
        _tabs.update { list ->
            val updated = list.map { if (it.id == tabId) it.copy(isPinned = !it.isPinned) else it }
            sortTabsWithPinned(updated)
        }
        val isPinned = _tabs.value.find { it.id == tabId }?.isPinned == true
        _statusBanner.value = if (isPinned) "Onglet épinglé." else "Onglet désépinglé."
    }

    fun duplicateTab(tabId: String = _activeTabId.value) {
        val src = _tabs.value.find { it.id == tabId } ?: return
        createNewTab(isPrivate = src.isPrivate, initialUrl = src.url)
        _statusBanner.value = "Onglet dupliqué."
    }

    fun reopenLastClosedTab() {
        val list = _recentlyClosedTabs.value
        val last = list.firstOrNull()
        if (last == null) {
            _statusBanner.value = "Aucun onglet fermé récemment."
            return
        }
        _recentlyClosedTabs.value = list.drop(1)
        createNewTab(isPrivate = false, initialUrl = last.url)
        _statusBanner.value = "Onglet restauré : ${last.title}"
    }

    fun closeOtherTabs() {
        val activeId = _activeTabId.value
        val toClose = _tabs.value.filter { it.id != activeId && !it.isPinned }
        toClose.forEach { tab ->
            if (!tab.isPrivate && tab.url != "kestrel://start") {
                _recentlyClosedTabs.update { (listOf(tab.copy(savedWebState = null)) + it).take(12) }
            }
            extensionManager.clearInterceptedMediaForTab(tab.id)
            tabManager.destroyTab(tab.id, tab.isPrivate)
        }
        _tabs.update { list -> list.filter { it.id == activeId || it.isPinned } }
        refreshResourceSnapshot()
        _statusBanner.value = "${toClose.size} autre(s) onglet(s) fermé(s)."
    }

    fun closeAllPrivateTabs() {
        val privates = _tabs.value.filter { it.isPrivate }
        if (privates.isEmpty()) {
            _statusBanner.value = "Aucun onglet privé ouvert."
            return
        }
        privates.forEach {
            extensionManager.clearInterceptedMediaForTab(it.id)
            tabManager.destroyTab(it.id, true)
        }
        val remaining = _tabs.value.filterNot { it.isPrivate }
        if (remaining.isEmpty()) {
            val fresh = BrowserTabState()
            _tabs.value = listOf(fresh)
            _activeTabId.value = fresh.id
        } else {
            _tabs.value = remaining
            if (remaining.none { it.id == _activeTabId.value }) {
                _activeTabId.value = remaining.last().id
            }
        }
        refreshResourceSnapshot()
        _statusBanner.value = "${privates.size} onglet(s) privé(s) effacé(s)."
    }

    private fun sortTabsWithPinned(list: List<BrowserTabState>): List<BrowserTabState> =
        list.sortedByDescending { it.isPinned }

    fun hibernateBackgroundTabs() {
        val active = _activeTabId.value
        _tabs.value.filter { it.id != active && !it.isPinned }.forEach { tab ->
            tabManager.hibernateTab(tab.id)
        }
        refreshResourceSnapshot()
        _statusBanner.value = "Onglets inactifs mis en veille."
    }

    fun goBack(): Boolean {
        val tabId = _activeTabId.value
        val wv = tabManager.getWebViewIfAlive(tabId)
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
            return true
        }
        return false
    }

    fun goForward() {
        tabManager.getWebViewIfAlive(_activeTabId.value)?.let { wv ->
            if (wv.canGoForward()) wv.goForward()
        }
    }

    fun reloadOrStop() {
        val tabId = _activeTabId.value
        val activeTab = _tabs.value.find { it.id == tabId } ?: return
        val wv = tabManager.getWebViewIfAlive(tabId) ?: return
        if (activeTab.isLoading) wv.stopLoading() else wv.reload()
    }

    // --- QR Scanner (#33), Pip (#18), Audio Arrière-Plan (#19), Seek (#20) ---

    fun openQrScanner() { _showQrScanner.value = true }
    fun closeQrScanner() { _showQrScanner.value = false }

    fun handleQrScanned(rawValue: String) {
        _showQrScanner.value = false
        val trimmed = rawValue.trim()
        if (trimmed.isBlank()) return
        _statusBanner.value = "QR scanné : ${trimmed.take(60)}"
        openUrlInActiveTab(trimmed)
    }

    fun startBackgroundAudioForActiveTab() {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        val host = runCatching { Uri.parse(tab.url).host.orEmpty() }.getOrDefault("")
        MediaPlaybackService.start(appContext, tab.title.ifBlank { "Vidéo/Audio Web" }, host, tab.id)
        tabManager.resumeAllMediaInTab(tab.id)
        _statusBanner.value = "Lecture écran éteint / arrière-plan activée."
    }

    fun stopBackgroundAudio() {
        val targetTabId = MediaPlaybackService.status.value.tabId.ifBlank { _activeTabId.value }
        tabManager.pauseAllMediaInTab(targetTabId)
        MediaPlaybackService.stop(appContext)
    }

    fun seekActiveVideo(deltaSeconds: Int) {
        tabManager.seekActiveVideo(_activeTabId.value, deltaSeconds)
    }

    // --- Toolbox & Advanced Page Utilities ---

    fun openToolbox() { _toolboxVisible.value = true }
    fun closeToolbox() { _toolboxVisible.value = false }

    fun toggleDesktopModeForActiveTab() {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        val updated = tab.copy(isDesktopMode = !tab.isDesktopMode)
        _tabs.update { list -> list.map { if (it.id == tab.id) updated else it } }
        tabManager.setTabDesktopMode(updated, updated.isDesktopMode)
        _statusBanner.value = if (updated.isDesktopMode) "Mode Bureau activé." else "Mode Mobile rétabli."
    }

    fun adjustActiveTabZoom(delta: Int) {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        val next = if (delta == 0) 100 else (tab.textZoomPercent + delta).coerceIn(50, 200)
        _tabs.update { list -> list.map { if (it.id == tab.id) it.copy(textZoomPercent = next) else it } }
        tabManager.setTabTextZoom(tab.id, next)
    }

    fun toggleMuteActiveTab() {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        val next = !tab.isMuted
        _tabs.update { list -> list.map { if (it.id == tab.id) it.copy(isMuted = next) else it } }
        tabManager.applyMediaMute(tab.id, next)
        _statusBanner.value = if (next) "Son de l'onglet coupé." else "Son rétabli."
    }

    fun toggleDesignModeActiveTab() {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        val next = !tab.isDesignMode
        _tabs.update { list -> list.map { if (it.id == tab.id) it.copy(isDesignMode = next) else it } }
        tabManager.setDesignMode(tab.id, next)
        _statusBanner.value = if (next) "Éditeur live activé : touchez du texte sur la page." else "Éditeur live désactivé."
    }

    fun toggleFindInPage() {
        val visible = !_findInPageState.value.visible
        if (visible) _findInPageState.value = FindInPageState(visible = true)
        else closeFindInPage()
    }

    fun updateFindQuery(query: String) {
        _findInPageState.update { it.copy(query = query) }
        tabManager.findInPage(_activeTabId.value, query)
    }

    fun findNextMatch(forward: Boolean) = tabManager.findNext(_activeTabId.value, forward)

    fun closeFindInPage() {
        _findInPageState.value = FindInPageState(visible = false)
        tabManager.clearFindInPage(_activeTabId.value)
    }

    fun toggleImmersiveFullscreen() {
        _isImmersiveFullscreen.value = !_isImmersiveFullscreen.value
    }

    fun exitVideoFullscreen() {
        fullscreenVideoCallback?.onCustomViewHidden()
        fullscreenVideoCallback = null
        _fullscreenVideoView.value = null
    }

    fun openReaderMode(autoSpeak: Boolean = false) {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        if (!tab.url.startsWith("http://") && !tab.url.startsWith("https://")) {
            _statusBanner.value = "Ouvrez un article Web pour activer le Mode Lecture."
            return
        }
        tabManager.extractReaderArticle(tab.id) { result ->
            if (result.paragraphs.isEmpty()) {
                _statusBanner.value = "Aucun texte d'article détecté sur cette page."
            } else {
                _readerArticle.value = result
                if (autoSpeak) {
                    ttsController.speak("${result.title}. " + result.paragraphs.joinToString(". "))
                }
            }
        }
    }

    fun closeReaderMode() {
        ttsController.stop()
        _readerArticle.value = null
    }

    fun toggleReaderHighlight(paragraphText: String) {
        val articleUrl = _readerArticle.value?.url ?: return
        viewModelScope.launch {
            val existing = allReaderHighlights.value.firstOrNull {
                it.url == articleUrl && it.text == paragraphText
            }
            if (existing != null) {
                dao.deleteReaderHighlight(existing.id)
            } else {
                dao.upsertReaderHighlight(
                    ReaderHighlightEntity(
                        id = "hl_${UUID.randomUUID().toString().take(12)}",
                        url = articleUrl,
                        text = paragraphText
                    )
                )
            }
        }
    }

    fun scrollPageTop() = tabManager.scrollPageTop(_activeTabId.value)
    fun scrollPageBottom() = tabManager.scrollPageBottom(_activeTabId.value)

    fun copyCleanActiveUrl() {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        val (clean, stripped) = TrackingUrlCleaner.cleanUrl(tab.url)
        copyToClipboard("Lien propre Kestrel", clean)
        _statusBanner.value = if (stripped > 0) "Lien copié ($stripped traqueur(s) retiré(s))." else "Lien copié."
    }

    fun shareCurrentPage(activityContext: Context) {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        val (clean, _) = TrackingUrlCleaner.cleanUrl(tab.url)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, tab.title)
            putExtra(Intent.EXTRA_TEXT, "${tab.title}\n$clean")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            activityContext.startActivity(Intent.createChooser(intent, "Partager cette page"))
        }
    }

    // #40 Instant in-page DOM translation
    fun translateCurrentPageToFrench() {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        if (!tab.url.startsWith("http://") && !tab.url.startsWith("https://")) {
            _statusBanner.value = "Ouvrez une page web à traduire."
            return
        }
        tabManager.translatePageInPlace(tab.id)
        _statusBanner.value = "Traduction en français appliquée sur la page."
    }

    fun restoreOriginalPageLanguage() {
        tabManager.restorePageTranslation(_activeTabId.value)
        _statusBanner.value = "Langue d'origine restaurée."
    }

    fun exportActivePageToPdf(activity: Activity) {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        if (!tab.url.startsWith("http") && tab.offlineHtmlOverride == null) {
            _statusBanner.value = "Ouvrez une page Web pour l'exporter en PDF."
            return
        }
        val ok = tabManager.exportCurrentPagePdf(activity, tab.id, tab.title)
        if (!ok) _statusBanner.value = "Service d'impression PDF indisponible."
    }

    // #38 + #59 SSL & Per-Site Permissions
    fun inspectCurrentSslCertificate() {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        val (_, strippedCount) = TrackingUrlCleaner.cleanUrl(tab.url)
        val trackerInfo = "${settings.value.totalTrackersStripped} traqueurs URL neutralisés au total (actuel : $strippedCount)"
        _sslInspection.value = tabManager.inspectSslCertificate(tab.id, tab.url, trackerInfo)
    }

    fun closeSslInspection() { _sslInspection.value = null }

    fun getSitePermissionForHost(host: String): SitePermissionEntity {
        val clean = host.lowercase()
        return sitePermissions.value.firstOrNull { it.host == clean }
            ?: SitePermissionEntity(host = clean)
    }

    fun updateSitePermission(permission: SitePermissionEntity) {
        viewModelScope.launch {
            dao.upsertSitePermission(permission.copy(host = permission.host.lowercase(), updatedAt = System.currentTimeMillis()))
            _statusBanner.value = "Permissions mises à jour pour ${permission.host}."
        }
    }

    // #52 Element Picker
    fun startElementPickerActiveTab() {
        _elementPickerActive.value = true
        _toolboxVisible.value = false
        _sslInspection.value = null
        tabManager.startElementPicker(_activeTabId.value)
        _statusBanner.value = "Touchez une bannière ou un bloc sur la page pour le masquer définitivement."
    }

    fun cancelElementPicker() {
        _elementPickerActive.value = false
    }

    private fun saveHiddenElementSelector(host: String, selector: String) {
        _elementPickerActive.value = false
        val cleanHost = host.trim().lowercase()
        val cleanSel = selector.trim()
        if (cleanHost.isBlank() || cleanSel.isBlank()) return
        viewModelScope.launch {
            dao.insertAdBlockRule(
                AdBlockRuleEntity(
                    pattern = "$COSMETIC_RULE_PREFIX$cleanHost#$cleanSel",
                    isAllowlist = false,
                    enabled = true
                )
            )
            _statusBanner.value = "Élément masqué pour $cleanHost ($cleanSel)."
        }
    }

    fun countHiddenElementsForHost(host: String): Int {
        val prefix = "$COSMETIC_RULE_PREFIX${host.lowercase()}#"
        return adBlockRules.value.count { it.enabled && it.pattern.startsWith(prefix) }
    }

    fun resetHiddenElementsForHost(host: String) {
        val prefix = "$COSMETIC_RULE_PREFIX${host.lowercase()}#"
        viewModelScope.launch {
            adBlockRules.value.filter { it.pattern.startsWith(prefix) }.forEach {
                dao.deleteAdBlockRule(it.id)
            }
            tabManager.updateHiddenSelectorsForHost(host.lowercase(), emptyList())
            _statusBanner.value = "Règles visuelles réinitialisées pour $host. Actualisez la page."
        }
    }

    // #67 Full-Page PNG & #68 Eyedropper
    fun captureFullPagePng() {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        tabManager.captureFullPageScreenshot(tab.id, tab.title) { result ->
            _statusBanner.value = if (result.isSuccess) {
                "Capture PNG enregistrée : ${result.getOrNull()}"
            } else {
                "Échec de capture : ${result.exceptionOrNull()?.localizedMessage}"
            }
        }
    }

    fun startEyedropperActiveTab() {
        _toolboxVisible.value = false
        tabManager.captureViewportBitmap(_activeTabId.value) { bmp ->
            if (bmp == null) {
                _statusBanner.value = "Ouvrez une page web pour utiliser la pipette."
            } else {
                _eyedropperBitmap.value = bmp
            }
        }
    }

    fun copyEyedropperColor(hex: String) {
        copyToClipboard("Couleur CSS Kestrel", hex)
        _statusBanner.value = "Couleur copiée : $hex"
    }

    fun closeEyedropper() {
        _eyedropperBitmap.value?.recycle()
        _eyedropperBitmap.value = null
    }

    fun injectLiveCustomCss(css: String) {
        tabManager.injectCustomCss(_activeTabId.value, css)
        _statusBanner.value = if (css.isBlank()) "CSS personnalisé retiré." else "Style CSS appliqué en direct."
    }

    fun highlightAccessibilityIssues() {
        tabManager.highlightAccessibilityIssues(_activeTabId.value) { count ->
            _statusBanner.value = if (count == 0) {
                "Aucun problème d'accessibilité détecté sur les images/boutons."
            } else {
                "$count élément(s) sans texte alternatif surlignés sur la page."
            }
        }
    }

    fun clearActiveSiteCookiesAndStorage() {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        tabManager.clearCurrentDomainSiteData(tab.id, tab.url)
        _statusBanner.value = "Cookies et stockage du site actif effacés."
    }

    fun removeWebStorageEntry(kind: String, key: String) {
        tabManager.removeWebStorageKey(_activeTabId.value, kind, key) {
            refreshDevToolsAnalysis()
            _statusBanner.value = "Clé « $key » supprimée ($kind)."
        }
    }

    fun setActiveSiteCookie(name: String, value: String) {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        tabManager.setOrUpdateCookie(tab.id, tab.url, name, value) {
            refreshDevToolsAnalysis()
            _statusBanner.value = "Cookie « $name » mis à jour."
        }
    }

    // --- Downloads Manager (#71, #72, #73, #74, #76, #79 + HLS + Audio extract) ---

    fun enqueueDownload(info: DownloadRequestInfo) {
        val fileName = URLUtil.guessFileName(info.url, info.contentDisposition, info.mimeType)
        val lowerUrl = info.url.lowercase()
        val lowerMime = info.mimeType.lowercase()
        val isStoreOrExtensionPackage =
            lowerUrl.contains("clients2.google.com/service/update2/crx") ||
                lowerUrl.contains("clients2.googleusercontent.com/crx/") ||
                fileName.endsWith(".crx", ignoreCase = true) ||
                fileName.endsWith(".xpi", ignoreCase = true) ||
                lowerMime.contains("x-chrome-extension") ||
                lowerMime.contains("x-xpinstall")
        if (isStoreOrExtensionPackage) {
            installExtensionFromChromeStore(info.url)
            return
        }
        val mode = if (lowerUrl.substringBefore('?').endsWith(".m3u8")) {
            DownloadMode.HLS_STREAM
        } else {
            DownloadMode.DIRECT
        }
        startOrPromptDuplicateDownload(info.url, fileName, info.mimeType, mode)
    }

    fun downloadFromExtensionPanel(url: String, filename: String) {
        downloadFromExtensionPanelWithMode(url, filename, "DIRECT")
    }

    fun downloadFromExtensionPanelWithMode(
        url: String,
        filename: String,
        modeStr: String,
        refererUrl: String = ""
    ) {
        val cleanUrl = url.trim()
        val isHttp = cleanUrl.startsWith("http://", ignoreCase = true) || cleanUrl.startsWith("https://", ignoreCase = true)
        val isData = cleanUrl.startsWith("data:", ignoreCase = true)
        if (!isHttp && !isData) return
        val effectiveReferer = refererUrl.ifBlank {
            _tabs.value.find { it.id == _activeTabId.value }?.url.orEmpty()
        }
        val safeName = filename.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .ifBlank {
                if (isData) "export_${System.currentTimeMillis()}.json"
                else URLUtil.guessFileName(cleanUrl, null, null)
            }
        val mode = when (modeStr.uppercase()) {
            "HLS_STREAM" -> DownloadMode.HLS_STREAM
            "DASH_STREAM" -> DownloadMode.DASH_STREAM
            "AUDIO_EXTRACT" -> DownloadMode.AUDIO_EXTRACT
            else -> when {
                !isData && cleanUrl.substringBefore('?').endsWith(".m3u8", ignoreCase = true) -> DownloadMode.HLS_STREAM
                !isData && cleanUrl.substringBefore('?').endsWith(".mpd", ignoreCase = true) -> DownloadMode.DASH_STREAM
                else -> DownloadMode.DIRECT
            }
        }
        startOrPromptDuplicateDownload(cleanUrl, safeName, "", mode, effectiveReferer)
    }

    private fun startOrPromptDuplicateDownload(
        url: String,
        fileName: String,
        mimeType: String,
        mode: DownloadMode,
        refererUrl: String = ""
    ) {
        val effectiveRef = refererUrl.ifBlank {
            _tabs.value.find { it.id == _activeTabId.value }?.url.orEmpty()
        }
        viewModelScope.launch {
            val dup = downloadEngine.findDuplicateByName(fileName)
            if (dup != null) {
                _pendingDuplicateDownload.value = PendingDuplicateDownload(url, fileName, mimeType, mode, effectiveRef)
            } else {
                downloadEngine.startDownload(
                    url = url,
                    requestedFileName = fileName,
                    mimeType = mimeType,
                    mode = mode,
                    safTreeUri = settings.value.downloadSafFolderUri,
                    speedLimitKbps = settings.value.downloadSpeedLimitKbps,
                    refererUrl = effectiveRef
                )
                _statusBanner.value = "Téléchargement lancé : $fileName"
            }
        }
    }

    fun resolveDuplicateDownload(overwrite: Boolean) {
        val pending = _pendingDuplicateDownload.value ?: return
        _pendingDuplicateDownload.value = null
        val finalName = if (overwrite) {
            pending.fileName
        } else {
            downloadEngine.buildUniqueFileName(pending.fileName)
        }
        downloadEngine.startDownload(
            url = pending.url,
            requestedFileName = finalName,
            mimeType = pending.mimeType,
            mode = pending.mode,
            safTreeUri = settings.value.downloadSafFolderUri,
            speedLimitKbps = settings.value.downloadSpeedLimitKbps,
            overwriteExisting = overwrite,
            refererUrl = pending.refererUrl
        )
        _statusBanner.value = "Téléchargement lancé : $finalName"
    }

    fun dismissDuplicateDownload() {
        _pendingDuplicateDownload.value = null
    }

    suspend fun inspectM3u8VariantsJson(m3u8Url: String, refererUrl: String = ""): String {
        val effectiveRef = refererUrl.ifBlank {
            _tabs.value.find { it.id == _activeTabId.value }?.url.orEmpty()
        }
        val variants = downloadEngine.inspectM3u8Variants(m3u8Url, effectiveRef)
        val arr = JSONArray()
        variants.forEach { v ->
            arr.put(
                JSONObject().apply {
                    put("label", v.label)
                    put("url", v.url)
                    put("kind", v.kind)
                    put("bandwidthBps", v.bandwidthBps)
                }
            )
        }
        return arr.toString()
    }

    fun pauseDownload(item: DownloadEntity) { downloadEngine.pauseDownload(item.id) }

    fun resumeDownload(item: DownloadEntity) {
        downloadEngine.resumeDownload(
            entity = item,
            safTreeUri = settings.value.downloadSafFolderUri,
            speedLimitKbps = settings.value.downloadSpeedLimitKbps
        )
    }

    fun cancelDownload(item: DownloadEntity) {
        downloadEngine.cancelDownload(item.id, item.localFilePath)
    }

    fun deleteDownloadRecord(item: DownloadEntity) {
        downloadEngine.cancelDownload(item.id, item.localFilePath)
        viewModelScope.launch(Dispatchers.IO) { dao.deleteDownloadById(item.id) }
    }

    fun clearAllDownloads() {
        viewModelScope.launch(Dispatchers.IO) { dao.clearDownloads() }
    }

    // --- Speed Dial & Profiles (#86) & Scratchpad & Pomodoro ---

    fun createProfile(name: String, emoji: String) {
        val cleanName = name.trim().take(24)
        if (cleanName.isBlank()) return
        val profile = BrowserProfileEntity(
            id = "prof_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            badgeEmoji = emoji.ifBlank { "🌐" },
            accentId = settings.value.accentTheme.id,
            speedDialJson = SpeedDialCodec.encode(SpeedDialCodec.defaultShortcuts)
        )
        viewModelScope.launch {
            dao.upsertProfile(profile)
            selectProfile(profile)
            _statusBanner.value = "Profil « $cleanName » créé et activé."
        }
    }

    fun selectProfile(profile: BrowserProfileEntity) {
        viewModelScope.launch {
            val prevId = settings.value.activeProfileId
            val currentDial = settings.value.speedDialJson
            dao.getProfileById(prevId)?.let { prev ->
                dao.upsertProfile(prev.copy(speedDialJson = currentDial))
            }
            settingsStore.setActiveProfileId(profile.id)
            if (profile.speedDialJson.isNotBlank()) {
                settingsStore.setSpeedDialJson(profile.speedDialJson)
            }
            _statusBanner.value = "Profil actif : ${profile.badgeEmoji} ${profile.name}"
        }
    }

    fun deleteProfile(profile: BrowserProfileEntity) {
        if (profile.id == "default") return
        viewModelScope.launch {
            dao.deleteProfileById(profile.id)
            if (settings.value.activeProfileId == profile.id) {
                dao.getProfileById("default")?.let { selectProfile(it) }
                    ?: settingsStore.setActiveProfileId("default")
            }
            _statusBanner.value = "Profil supprimé."
        }
    }

    fun addSpeedDialShortcut(title: String, url: String) {
        val resolved = resolveOmniboxInput(url.trim(), settings.value)
        if (!resolved.startsWith("http")) return
        val current = SpeedDialCodec.decode(settings.value.speedDialJson).toMutableList()
        current.add(SpeedDialShortcut("sd_${UUID.randomUUID().toString().take(8)}", title.ifBlank { resolved }, resolved))
        val encoded = SpeedDialCodec.encode(current)
        viewModelScope.launch {
            settingsStore.setSpeedDialJson(encoded)
            dao.getProfileById(settings.value.activeProfileId)?.let { p ->
                dao.upsertProfile(p.copy(speedDialJson = encoded))
            }
            syncPreferencesToCloud()
        }
        _statusBanner.value = "Raccourci ajouté à l'accueil."
    }

    fun removeSpeedDialShortcut(id: String) {
        val current = SpeedDialCodec.decode(settings.value.speedDialJson).filterNot { it.id == id }
        val encoded = SpeedDialCodec.encode(current)
        viewModelScope.launch {
            settingsStore.setSpeedDialJson(encoded)
            dao.getProfileById(settings.value.activeProfileId)?.let { p ->
                dao.upsertProfile(p.copy(speedDialJson = encoded))
            }
            syncPreferencesToCloud()
        }
    }

    fun updateScratchpadNote(text: String) {
        viewModelScope.launch { settingsStore.setScratchpadNote(text) }
    }

    fun togglePomodoroTimer() {
        val current = _pomodoroState.value
        if (current.isRunning) {
            pomodoroJob?.cancel()
            _pomodoroState.update { it.copy(isRunning = false) }
        } else {
            _pomodoroState.update { it.copy(isRunning = true) }
            pomodoroJob = viewModelScope.launch {
                while (true) {
                    delay(1000L)
                    val st = _pomodoroState.value
                    if (!st.isRunning) break
                    if (st.remainingSeconds > 1) {
                        _pomodoroState.value = st.copy(remainingSeconds = st.remainingSeconds - 1)
                    } else {
                        val nextBreak = !st.isBreakMode
                        val nextSeconds = if (nextBreak) 5 * 60 else 25 * 60
                        val nextDone = if (!st.isBreakMode) st.completedSessions + 1 else st.completedSessions
                        _pomodoroState.value = PomodoroState(
                            remainingSeconds = nextSeconds,
                            isRunning = false,
                            isBreakMode = nextBreak,
                            completedSessions = nextDone
                        )
                        _statusBanner.value = if (nextBreak) "Session focus terminée ! Pause de 5 min." else "Pause terminée, prêt pour 25 min !"
                        break
                    }
                }
            }
        }
    }

    fun resetPomodoroTimer(breakMode: Boolean = false) {
        pomodoroJob?.cancel()
        _pomodoroState.update {
            it.copy(
                remainingSeconds = if (breakMode) 5 * 60 else 25 * 60,
                isRunning = false,
                isBreakMode = breakMode
            )
        }
    }

    // --- HTML Bookmarks Import / Export + Encrypted Backup (#89) ---

    fun exportBookmarksAsHtmlUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val html = NetscapeBookmarkCodec.exportHtml(bookmarks.value)
            runCatching {
                appContext.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(html.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                _statusBanner.value = "${bookmarks.value.size} favori(s) exporté(s) en HTML."
            }.onFailure {
                _statusBanner.value = "Erreur d'exportation HTML."
            }
        }
    }

    fun importBookmarksFromHtmlUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val content = runCatching {
                appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (content.isNullOrBlank()) {
                _statusBanner.value = "Fichier bookmarks.html illisible."
                return@launch
            }
            val parsed = NetscapeBookmarkCodec.importHtml(content)
            var added = 0
            parsed.forEach { (title, url, folder) ->
                val existing = dao.findBookmarkByUrl(url)
                if (existing == null) {
                    val now = System.currentTimeMillis()
                    val entity = BookmarkEntity(
                        id = "bm_${UUID.randomUUID().toString().take(12)}",
                        title = title,
                        url = url,
                        folder = folder,
                        createdAt = now,
                        updatedAt = now,
                        deleted = false
                    )
                    dao.upsertBookmark(entity)
                    pushBookmarkToE2eeSync(entity)
                    added++
                }
            }
            _statusBanner.value = "$added favori(s) importé(s) depuis HTML."
        }
    }

    fun exportEncryptedBackup(passphrase: String, destUri: Uri) {
        viewModelScope.launch {
            val res = backupManager.exportEncryptedBackup(passphrase, destUri)
            _statusBanner.value = if (res.isSuccess) {
                "Sauvegarde chiffrée .kestrelbackup enregistrée."
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Échec d'exportation chiffrée."
            }
        }
    }

    fun importEncryptedBackup(passphrase: String, sourceUri: Uri) {
        viewModelScope.launch {
            val res = backupManager.importEncryptedBackup(passphrase, sourceUri)
            _statusBanner.value = if (res.isSuccess) {
                val sum = res.getOrThrow()
                "Restauré : ${sum.bookmarksRestored} favoris, ${sum.credentialsRestored} clés, ${sum.adblockRulesRestored} filtres."
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Phrase secrète incorrecte ou fichier invalide."
            }
        }
    }

    // --- Password Manager + TOTP 2FA (#82) ---

    private fun handleDetectedCredentials(pending: PendingCredentialSave) {
        viewModelScope.launch(Dispatchers.IO) {
            val existingForHost = dao.getCredentialsForHost(pending.host)
            if (existingForHost.any { it.neverSave }) return@launch
            val existingSameUser = existingForHost.firstOrNull { it.username == pending.username }
            if (existingSameUser != null) {
                val decrypted = passwordVaultManager.decryptSecret(existingSameUser.encryptedPassword)
                if (decrypted == pending.password) return@launch
            }
            _pendingSaveCredential.value = pending
        }
    }

    fun confirmSaveCredential(save: Boolean, neverForThisSite: Boolean = false) {
        val pending = _pendingSaveCredential.value ?: return
        _pendingSaveCredential.value = null
        if (!save && !neverForThisSite) return

        viewModelScope.launch(Dispatchers.IO) {
            val existing = dao.findCredential(pending.host, pending.username)
            val encrypted = if (neverForThisSite) "" else passwordVaultManager.encryptSecret(pending.password)
            val entity = SavedCredentialEntity(
                id = existing?.id ?: "cred_${UUID.randomUUID().toString().take(12)}",
                host = pending.host,
                origin = pending.origin,
                username = pending.username,
                encryptedPassword = encrypted,
                encryptedTotpSecret = existing?.encryptedTotpSecret.orEmpty(),
                neverSave = neverForThisSite,
                updatedAt = System.currentTimeMillis()
            )
            dao.upsertCredential(entity)
            _statusBanner.value = if (neverForThisSite) {
                "Enregistrement désactivé pour ${pending.host}."
            } else {
                "Identifiants chiffrés enregistrés pour ${pending.host}."
            }
        }
    }

    fun autofillCredential(credential: SavedCredentialEntity) {
        val tabId = _activeTabId.value
        viewModelScope.launch(Dispatchers.IO) {
            val plain = passwordVaultManager.decryptSecret(credential.encryptedPassword)
            if (plain != null) {
                withContext(Dispatchers.Main) {
                    tabManager.autofillCredentials(tabId, credential.username, plain)
                }
                _statusBanner.value = "Identifiants remplis pour ${credential.username}."
            }
        }
    }

    fun autofillConnectedGoogleEmail() {
        val email = currentUserEmail ?: return
        tabManager.autofillEmailOnly(_activeTabId.value, email)
        _statusBanner.value = "Adresse Gmail insérée : $email"
    }

    fun addManualCredential(host: String, username: String, password: String, totpSecret: String = "") {
        val cleanHost = host.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore('/')
        if (cleanHost.isBlank() || username.isBlank() || password.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val existing = dao.findCredential(cleanHost, username.trim())
            val encTotp = if (totpSecret.trim().isNotBlank()) {
                passwordVaultManager.encryptSecret(totpSecret.trim())
            } else existing?.encryptedTotpSecret.orEmpty()
            val entity = SavedCredentialEntity(
                id = existing?.id ?: "cred_${UUID.randomUUID().toString().take(12)}",
                host = cleanHost,
                origin = "https://$cleanHost",
                username = username.trim(),
                encryptedPassword = passwordVaultManager.encryptSecret(password),
                encryptedTotpSecret = encTotp,
                neverSave = false,
                updatedAt = System.currentTimeMillis()
            )
            dao.upsertCredential(entity)
            _statusBanner.value = "Mot de passe ajouté pour $cleanHost."
        }
    }

    fun updateCredential(
        existing: SavedCredentialEntity,
        host: String,
        username: String,
        password: String,
        totpSecret: String = ""
    ) {
        val cleanHost = host.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore('/')
        val cleanUser = username.trim()
        if (cleanHost.isBlank() || cleanUser.isBlank() || password.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val encTotp = if (totpSecret.trim().isNotBlank()) {
                passwordVaultManager.encryptSecret(totpSecret.trim())
            } else ""
            val updated = existing.copy(
                host = cleanHost,
                origin = if (existing.host == cleanHost && existing.origin.isNotBlank()) existing.origin else "https://$cleanHost",
                username = cleanUser,
                encryptedPassword = passwordVaultManager.encryptSecret(password),
                encryptedTotpSecret = encTotp,
                neverSave = false,
                updatedAt = System.currentTimeMillis()
            )
            dao.upsertCredential(updated)
            _statusBanner.value = "Identifiant mis à jour pour $cleanHost."
        }
    }

    fun deleteCredential(credential: SavedCredentialEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteCredentialById(credential.id)
            _statusBanner.value = "Identifiant supprimé."
        }
    }

    suspend fun decryptCredentialPassword(credential: SavedCredentialEntity): String? =
        withContext(Dispatchers.IO) {
            passwordVaultManager.decryptSecret(credential.encryptedPassword)
        }

    suspend fun decryptCredentialTotp(credential: SavedCredentialEntity): String? =
        withContext(Dispatchers.IO) {
            if (credential.encryptedTotpSecret.isBlank()) null
            else passwordVaultManager.decryptSecret(credential.encryptedTotpSecret)
        }

    // --- Desktop-Style Extension Side Panel, Context Menus & Consent (#2, #3, #6, #9) ---

    fun openExtensionSidePanel(extension: ExtensionEntity) {
        _devToolsVisible.value = false
        _activeSidePanelExtension.value = extension
        _currentDestination.value = BrowserDestination.BROWSER
    }

    fun closeExtensionSidePanel() { _activeSidePanelExtension.value = null }

    fun relayExtensionMessageToActiveTab(extensionId: String, payloadJson: String) {
        tabManager.relayExtensionMessageToTab(_activeTabId.value, extensionId, payloadJson)
    }

    fun executeExtensionFilesInActiveTab(extensionId: String, files: List<String>) {
        val tabId = _activeTabId.value
        viewModelScope.launch {
            val code = extensionManager.resolveExtensionScriptsForTab(extensionId, files)
            if (code.isNotBlank()) {
                tabManager.executeScriptInTab(tabId, code)
            }
        }
    }

    fun triggerExtensionContextMenu(item: ExtensionContextMenuItem) {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        tabManager.dispatchContextMenuToActiveTab(item.extensionId, item.menuId, tab.url)
        _statusBanner.value = "Action « ${item.title} » envoyée à ${item.extensionName}."
    }

    fun confirmExtensionConsent(extension: ExtensionEntity, approved: Boolean) {
        _pendingExtensionConsent.value = null
        viewModelScope.launch {
            if (approved) {
                dao.setExtensionEnabled(extension.id, true)
                extensionManager.syncDnrRulesForAllEnabledExtensions()
                extensionManager.syncBackgroundWorkers()
                _statusBanner.value = "Extension « ${extension.name} » autorisée et activée."
            } else {
                extensionManager.deleteExtension(extension)
                _statusBanner.value = "Installation refusée : permissions rejetées."
            }
        }
    }

    fun exportExtensionZip(extension: ExtensionEntity, uri: Uri) {
        viewModelScope.launch {
            val res = extensionManager.exportExtensionZip(extension, uri)
            _statusBanner.value = if (res.isSuccess) {
                "Extension « ${extension.name} » exportée en .zip."
            } else {
                "Échec de l'export .zip : ${res.exceptionOrNull()?.localizedMessage}"
            }
        }
    }

    // --- Browser DevTools / Web Inspector Pack (#61, #64, #65, #66, #67, #68, #69) ---

    fun toggleDevTools() {
        val next = !_devToolsVisible.value
        _devToolsVisible.value = next
        if (next) {
            _activeSidePanelExtension.value = null
            refreshDevToolsAnalysis()
        }
    }

    fun closeDevTools() { _devToolsVisible.value = false }

    fun refreshDevToolsAnalysis() {
        val tabId = _activeTabId.value
        tabManager.inspectDomStructure(tabId) { _domAnalysis.value = it }
        tabManager.inspectCssAndTheme(tabId) { _cssThemeAnalysis.value = it }
        tabManager.inspectStorageAndPerf(tabId) { _storageAnalysis.value = it }
        tabManager.runSeoAudit(tabId) { _seoAudit.value = it }
        tabManager.extractLinksAndMedia(tabId) { _linksMedia.value = it }
        tabManager.inspectWebVitals(tabId) { _webVitalsReport.value = it }
    }

    fun refreshWebVitals() {
        tabManager.inspectWebVitals(_activeTabId.value) { _webVitalsReport.value = it }
    }

    fun setNetworkThrottleProfile(profile: NetworkThrottleProfile) {
        _networkThrottleProfile.value = profile
        tabManager.networkThrottleProfile = profile
        _statusBanner.value = "Profil réseau : ${profile.labelFr}"
    }

    fun exportHarToUri(uri: Uri) {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val harJson = HarExporter.buildHarJson(tab.title, tab.url, _networkLogs.value)
            runCatching {
                appContext.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(harJson.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                _statusBanner.value = "Journal réseau exporté en format .har (${_networkLogs.value.size} requêtes)."
            }.onFailure {
                _statusBanner.value = "Échec d'exportation .har."
            }
        }
    }

    fun startDomNodeInspector() {
        tabManager.startNodeInspector(_activeTabId.value)
        _statusBanner.value = "Touchez n'importe quel élément sur la page pour l'inspecter."
    }

    fun mutateInspectedDomNode(cssText: String?, newText: String?, remove: Boolean) {
        tabManager.mutateInspectedNode(_activeTabId.value, cssText, newText, remove)
        if (remove) _selectedDomNode.value = null
        refreshDevToolsAnalysis()
    }

    fun runDevToolsConsole(code: String) {
        val trimmed = code.trim()
        if (trimmed.isBlank()) return
        _consoleLogs.update { list ->
            (listOf(ConsoleLogEntry(level = ConsoleLogLevel.COMMAND, message = "> $trimmed")) + list).take(150)
        }
        tabManager.evaluateConsoleJs(_activeTabId.value, trimmed) { result ->
            _consoleLogs.update { list ->
                (listOf(ConsoleLogEntry(level = ConsoleLogLevel.RESULT, message = result)) + list).take(150)
            }
        }
    }

    fun toggleDomOutlines() {
        val next = !_domOutlinesEnabled.value
        _domOutlinesEnabled.value = next
        tabManager.toggleDomOutlines(_activeTabId.value, next)
    }

    fun clearDevToolsLogs() {
        _networkLogs.value = emptyList()
        _consoleLogs.value = emptyList()
    }

    fun exportDevToolsAuditJson() {
        val dom = _domAnalysis.value
        val css = _cssThemeAnalysis.value
        val seo = _seoAudit.value
        val vitals = _webVitalsReport.value
        val report = JSONObject().apply {
            put("title", dom.title)
            put("url", dom.url)
            put("domElements", dom.elementCount)
            put("scripts", dom.scriptsCount)
            put("stylesheets", dom.stylesheetsCount)
            put("colorScheme", css.colorScheme)
            put("bodyBg", css.bodyBgColor)
            put("headingFont", css.primaryHeadingFont)
            put("seoScore", seo.scorePercent)
            put("ttfbMs", vitals.ttfbMs)
            put("fcpMs", vitals.fcpMs)
            put("lcpMs", vitals.lcpMs)
            put("networkRequests", _networkLogs.value.size)
        }.toString(2)
        copyToClipboard("Rapport Kestrel DevTools JSON", report)
        _statusBanner.value = "Rapport JSON DevTools copié."
    }

    // --- Bookmarks & History + E2EE Sync ---

    fun toggleBookmarkForCurrentTab() {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        if (!tab.url.startsWith("http://") && !tab.url.startsWith("https://")) {
            _statusBanner.value = "Ouvrez une page web pour l'ajouter aux favoris."
            return
        }
        viewModelScope.launch {
            val existing = dao.findBookmarkByUrl(tab.url)
            if (existing != null) {
                val now = System.currentTimeMillis()
                dao.softDeleteBookmark(existing.id, now)
                pushBookmarkToE2eeSync(existing.copy(deleted = true, updatedAt = now))
                _statusBanner.value = "Favori retiré."
            } else {
                val now = System.currentTimeMillis()
                val entity = BookmarkEntity(
                    id = "bm_${UUID.randomUUID().toString().take(12)}",
                    title = tab.title.ifBlank { tab.url },
                    url = tab.url,
                    folder = "Général",
                    createdAt = now,
                    updatedAt = now,
                    deleted = false
                )
                dao.upsertBookmark(entity)
                pushBookmarkToE2eeSync(entity)
                _statusBanner.value = "Ajouté aux favoris."
            }
        }
    }

    fun addBookmark(title: String, url: String, folder: String = "Général") {
        val cleanUrl = resolveOmniboxInput(url, settings.value)
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val existing = dao.findBookmarkByUrl(cleanUrl)
            val entity = BookmarkEntity(
                id = existing?.id ?: "bm_${UUID.randomUUID().toString().take(12)}",
                title = title.ifBlank { cleanUrl },
                url = cleanUrl,
                folder = folder.ifBlank { "Général" },
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
                deleted = false
            )
            dao.upsertBookmark(entity)
            pushBookmarkToE2eeSync(entity)
            _statusBanner.value = "Favori enregistré."
        }
    }

    fun deleteBookmark(bookmark: BookmarkEntity) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            dao.softDeleteBookmark(bookmark.id, now)
            pushBookmarkToE2eeSync(bookmark.copy(deleted = true, updatedAt = now))
        }
    }

    private fun recordHistoryVisit(url: String, title: String) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val existing = dao.findHistoryByUrl(url)
            val entity = if (existing != null) {
                existing.copy(
                    title = title.ifBlank { existing.title },
                    visitedAt = now,
                    visitCount = existing.visitCount + 1,
                    deleted = false
                )
            } else {
                HistoryEntity(
                    id = "hist_${UUID.randomUUID().toString().take(12)}",
                    title = title.ifBlank { url },
                    url = url,
                    visitedAt = now,
                    visitCount = 1,
                    deleted = false
                )
            }
            dao.upsertHistory(entity)
            pushHistoryToE2eeSync(entity)
        }
    }

    fun deleteHistoryEntry(entry: HistoryEntity) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            dao.softDeleteHistory(entry.id, now)
            pushHistoryToE2eeSync(entry.copy(deleted = true, visitedAt = now))
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val all = dao.getAllHistoryIncludingDeleted().filter { !it.deleted }
            dao.softClearAllHistory(now)
            all.forEach { entry -> pushHistoryToE2eeSync(entry.copy(deleted = true, visitedAt = now)) }
            _statusBanner.value = "Historique effacé."
        }
    }

    // --- E2EE Vault, Preferences Sync (#87) & Send Tab (#88) ---

    fun createE2eeVault(passphrase: String) {
        val uid = currentUserId ?: return
        val repo = syncRepository ?: return
        viewModelScope.launch {
            try {
                val created = withContext(Dispatchers.Default) {
                    e2eeCryptoManager.createNewVaultKey(uid, passphrase)
                }
                val res = repo.saveVaultMeta(
                    userId = uid,
                    keySalt = created.keySaltBase64,
                    keyVerifier = created.keyVerifierBase64,
                    keyFingerprint = created.keyFingerprint
                )
                if (res.isSuccess) {
                    _e2eeSyncState.value = E2eeSyncUiState.Unlocked(
                        fingerprint = created.keyFingerprint,
                        syncedCount = 0
                    )
                    syncAllLocalToCloud()
                    _statusBanner.value = "Coffre E2EE activé et synchronisé."
                } else {
                    _statusBanner.value = res.exceptionOrNull()?.localizedMessage
                        ?: "Erreur lors de la création du coffre."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Phrase secrète invalide."
            }
        }
    }

    fun unlockE2eeVault(passphrase: String, meta: VaultMeta) {
        val uid = currentUserId ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.Default) {
                e2eeCryptoManager.unlockExistingVault(
                    uid = uid,
                    passphrase = passphrase,
                    keySaltBase64 = meta.keySalt,
                    keyVerifierBase64 = meta.keyVerifier
                )
            }
            if (res.isSuccess) {
                val fp = res.getOrThrow()
                _e2eeSyncState.value = E2eeSyncUiState.Unlocked(
                    fingerprint = fp,
                    syncedCount = latestRemoteBookmarks.size + latestRemoteHistory.size
                )
                mergeRemoteDataIntoLocal()
                mergeRemoteSettingsIntoLocal()
                refreshIncomingSharedTabs()
                syncAllLocalToCloud()
                _statusBanner.value = "Synchronisation E2EE déverrouillée."
            } else {
                _statusBanner.value = "Phrase secrète incorrecte."
            }
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            if (currentUserId == null || syncRepository == null || !e2eeCryptoManager.isUnlocked()) {
                _statusBanner.value = "Déverrouillez le coffre E2EE pour synchroniser."
                return@launch
            }
            mergeRemoteDataIntoLocal()
            mergeRemoteSettingsIntoLocal()
            refreshIncomingSharedTabs()
            syncAllLocalToCloud()
            _statusBanner.value = "Synchronisation chiffrée terminée."
        }
    }

    fun sendActiveTabToDevices() {
        val uid = currentUserId
        val repo = syncRepository
        if (uid == null || repo == null || !e2eeCryptoManager.isUnlocked()) {
            _statusBanner.value = "Connectez votre compte Google et déverrouillez E2EE pour envoyer cet onglet."
            return
        }
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        if (!tab.url.startsWith("http")) {
            _statusBanner.value = "Ouvrez une page web pour la partager vers vos autres appareils."
            return
        }
        val id = "tabshare_${UUID.randomUUID().toString().take(10)}"
        val payloadJson = JSONObject().apply {
            put("id", id)
            put("title", tab.title.ifBlank { tab.url })
            put("url", tab.url)
            put("senderDevice", Build.MODEL ?: "Android")
            put("sentAt", System.currentTimeMillis())
            put("deleted", false)
        }.toString()
        viewModelScope.launch {
            val cipher = withContext(Dispatchers.Default) {
                e2eeCryptoManager.encryptJsonPayload(payloadJson)
            }
            val res = repo.upsertEncryptedTab(uid, id, cipher, deleted = false)
            _statusBanner.value = if (res.isSuccess) {
                "Onglet envoyé via coffre chiffré aux autres appareils."
            } else {
                "Erreur lors de l'envoi de l'onglet."
            }
        }
    }

    fun openSharedTab(shared: SharedTabPayload) {
        createNewTab(isPrivate = false, initialUrl = shared.url)
        dismissSharedTab(shared)
    }

    fun dismissSharedTab(shared: SharedTabPayload) {
        _incomingSharedTabs.update { list -> list.filterNot { it.id == shared.id } }
        val uid = currentUserId ?: return
        val repo = syncRepository ?: return
        if (!e2eeCryptoManager.isUnlocked()) return
        viewModelScope.launch {
            val json = JSONObject().apply {
                put("id", shared.id)
                put("title", shared.title)
                put("url", shared.url)
                put("senderDevice", shared.senderDevice)
                put("sentAt", shared.sentAt)
                put("deleted", true)
            }.toString()
            val cipher = withContext(Dispatchers.Default) { e2eeCryptoManager.encryptJsonPayload(json) }
            repo.upsertEncryptedTab(uid, shared.id, cipher, deleted = true)
        }
    }

    private fun refreshIncomingSharedTabs() {
        val currentDevice = Build.MODEL ?: "Android"
        val items = latestRemoteTabs.mapNotNull { rec ->
            val raw = e2eeCryptoManager.decryptJsonPayload(rec.ciphertext) ?: return@mapNotNull null
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return@mapNotNull null
            if (obj.optBoolean("deleted", rec.deleted)) return@mapNotNull null
            SharedTabPayload(
                id = obj.optString("id", rec.id),
                title = obj.optString("title"),
                url = obj.optString("url"),
                senderDevice = obj.optString("senderDevice", "Appareil"),
                sentAt = obj.optLong("sentAt", 0L),
                deleted = false
            )
        }.filter { it.url.startsWith("http") && it.senderDevice != currentDevice }
        _incomingSharedTabs.value = items
    }

    private suspend fun syncPreferencesToCloud() {
        val uid = currentUserId ?: return
        val repo = syncRepository ?: return
        if (!e2eeCryptoManager.isUnlocked()) return
        val s = settings.value
        val now = System.currentTimeMillis()
        lastAppliedRemoteSettingsTs = now
        val payload = JSONObject().apply {
            put("speedDialJson", s.speedDialJson)
            put("customRulesJson", "[]")
            put("searchEngineId", s.searchEngine.id)
            put("toolbarOrderCsv", s.toolbarActionsOrderCsv)
            put("updatedAt", now)
        }.toString()
        val cipher = withContext(Dispatchers.Default) { e2eeCryptoManager.encryptJsonPayload(payload) }
        repo.upsertEncryptedSettings(uid, "kestrel_prefs_v1", cipher, deleted = false)
    }

    private suspend fun mergeRemoteSettingsIntoLocal() {
        if (!e2eeCryptoManager.isUnlocked()) return
        val rec = latestRemoteSettings.firstOrNull { it.id == "kestrel_prefs_v1" } ?: return
        val raw = e2eeCryptoManager.decryptJsonPayload(rec.ciphertext) ?: return
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return
        val remoteTs = obj.optLong("updatedAt", 0L)
        if (remoteTs <= lastAppliedRemoteSettingsTs) return
        lastAppliedRemoteSettingsTs = remoteTs
        obj.optString("speedDialJson").takeIf { it.isNotBlank() }?.let { settingsStore.setSpeedDialJson(it) }
        obj.optString("searchEngineId").takeIf { it.isNotBlank() }?.let {
            settingsStore.setSearchEngine(SearchEngineOption.fromId(it))
        }
        obj.optString("toolbarOrderCsv").takeIf { it.isNotBlank() }?.let { settingsStore.setToolbarActionsOrderCsv(it) }
    }

    fun lockLocalE2eeKey() {
        e2eeCryptoManager.lockAndClear(currentUserId)
    }

    private suspend fun pushBookmarkToE2eeSync(entity: BookmarkEntity) {
        val uid = currentUserId ?: return
        val repo = syncRepository ?: return
        if (!e2eeCryptoManager.isUnlocked()) return
        val cipher = withContext(Dispatchers.Default) {
            e2eeCryptoManager.encryptBookmark(
                BookmarkPlainPayload(
                    id = entity.id,
                    title = entity.title,
                    url = entity.url,
                    folder = entity.folder,
                    createdAt = entity.createdAt,
                    updatedAt = entity.updatedAt,
                    deleted = entity.deleted
                )
            )
        }
        repo.upsertEncryptedBookmark(uid, entity.id, cipher, entity.deleted)
    }

    private suspend fun pushHistoryToE2eeSync(entity: HistoryEntity) {
        val uid = currentUserId ?: return
        val repo = syncRepository ?: return
        if (!e2eeCryptoManager.isUnlocked()) return
        val cipher = withContext(Dispatchers.Default) {
            e2eeCryptoManager.encryptHistory(
                HistoryPlainPayload(
                    id = entity.id,
                    title = entity.title,
                    url = entity.url,
                    visitedAt = entity.visitedAt,
                    visitCount = entity.visitCount,
                    deleted = entity.deleted
                )
            )
        }
        repo.upsertEncryptedHistory(uid, entity.id, cipher, entity.deleted)
    }

    private suspend fun syncAllLocalToCloud() {
        if (currentUserId == null || syncRepository == null || !e2eeCryptoManager.isUnlocked()) return
        val allBookmarks = dao.getAllBookmarksIncludingDeleted()
        for (bm in allBookmarks) pushBookmarkToE2eeSync(bm)
        val recentHistory = dao.getAllHistoryIncludingDeleted().take(100)
        for (h in recentHistory) pushHistoryToE2eeSync(h)
        syncPreferencesToCloud()
    }

    private suspend fun mergeRemoteDataIntoLocal() {
        if (!e2eeCryptoManager.isUnlocked()) return
        val localBookmarks = dao.getAllBookmarksIncludingDeleted().associateBy { it.id }
        for (remote in latestRemoteBookmarks) {
            val plain = e2eeCryptoManager.decryptBookmark(remote.ciphertext) ?: continue
            val local = localBookmarks[plain.id]
            if (local == null || plain.updatedAt > local.updatedAt) {
                dao.upsertBookmark(
                    BookmarkEntity(
                        id = plain.id,
                        title = plain.title,
                        url = plain.url,
                        folder = plain.folder,
                        createdAt = plain.createdAt,
                        updatedAt = plain.updatedAt,
                        deleted = plain.deleted
                    )
                )
            }
        }

        val localHistory = dao.getAllHistoryIncludingDeleted().associateBy { it.id }
        for (remote in latestRemoteHistory) {
            val plain = e2eeCryptoManager.decryptHistory(remote.ciphertext) ?: continue
            val local = localHistory[plain.id]
            if (local == null || plain.visitedAt > local.visitedAt) {
                dao.upsertHistory(
                    HistoryEntity(
                        id = plain.id,
                        title = plain.title,
                        url = plain.url,
                        visitedAt = plain.visitedAt,
                        visitCount = plain.visitCount,
                        deleted = plain.deleted
                    )
                )
            }
        }
    }

    // --- Unpacked Extensions ---

    fun importExtensionFolder(uri: Uri) {
        viewModelScope.launch {
            when (val res = extensionManager.importUnpackedFolder(uri)) {
                is ExtensionImportResult.Success -> {
                    if (res.requiresPermissionApproval) {
                        _pendingExtensionConsent.value = res.extension
                    } else {
                        _statusBanner.value = "Extension « ${res.extension.name} » importée."
                    }
                }
                is ExtensionImportResult.Error -> _statusBanner.value = res.message
            }
        }
    }

    fun importExtensionArchive(uri: Uri) {
        viewModelScope.launch {
            when (val res = extensionManager.importExtensionArchive(uri)) {
                is ExtensionImportResult.Success -> {
                    if (res.requiresPermissionApproval) {
                        _pendingExtensionConsent.value = res.extension
                    } else {
                        _statusBanner.value = "Extension « ${res.extension.name} » importée."
                    }
                }
                is ExtensionImportResult.Error -> _statusBanner.value = res.message
            }
        }
    }

    fun installExtensionFromChromeStore(inputOrUrl: String) {
        if (_isInstallingExtension.value) return
        viewModelScope.launch {
            _isInstallingExtension.value = true
            _statusBanner.value = "Téléchargement de l'extension depuis Chrome Web Store…"
            try {
                when (val res = extensionManager.installFromChromeWebStoreOrUrl(inputOrUrl)) {
                    is ExtensionImportResult.Success -> {
                        if (res.requiresPermissionApproval) {
                            _pendingExtensionConsent.value = res.extension
                        } else {
                            _statusBanner.value = "Extension « ${res.extension.name} » installée."
                        }
                    }
                    is ExtensionImportResult.Error -> _statusBanner.value = res.message
                }
            } finally {
                _isInstallingExtension.value = false
            }
        }
    }

    fun createCustomExtension(
        name: String,
        version: String,
        description: String,
        matchPattern: String,
        jsCode: String,
        cssCode: String
    ) {
        viewModelScope.launch {
            when (
                val res = extensionManager.createCustomUnpackedExtension(
                    name = name,
                    version = version,
                    description = description,
                    matchPattern = matchPattern,
                    contentScriptJs = jsCode,
                    contentStyleCss = cssCode
                )
            ) {
                is ExtensionImportResult.Success -> _statusBanner.value = "Extension « ${res.extension.name} » créée."
                is ExtensionImportResult.Error -> _statusBanner.value = res.message
            }
        }
    }

    fun installDefaultIframeMediaExtension(openPanelImmediately: Boolean = true) {
        viewModelScope.launch {
            when (val res = extensionManager.installDefaultIframeMediaExtension()) {
                is ExtensionImportResult.Success -> {
                    if (openPanelImmediately) {
                        openExtensionSidePanel(res.extension)
                        _statusBanner.value = "Extension « ${res.extension.name} » activée dans le panneau latéral."
                    } else {
                        _statusBanner.value = "Extension « ${res.extension.name} » prête."
                    }
                }
                is ExtensionImportResult.Error -> _statusBanner.value = res.message
            }
        }
    }

    fun installBuiltinPrSocialExtension(openPanelImmediately: Boolean = true) {
        viewModelScope.launch {
            when (val res = extensionManager.installBuiltinPrSocialExtension()) {
                is ExtensionImportResult.Success -> {
                    extensionManager.syncBackgroundWorkers()
                    KestrelBotRuntime.refreshSnapshotFromStorage(appContext, extensionManager)
                    if (openPanelImmediately) {
                        openExtensionSidePanel(res.extension)
                        _statusBanner.value = "Extension « ${res.extension.name} » prête."
                    } else {
                        _statusBanner.value = "Extension « ${res.extension.name} » installée."
                    }
                }
                is ExtensionImportResult.Error -> _statusBanner.value = res.message
            }
        }
    }

    fun openAndoBotFromExternal() {
        viewModelScope.launch {
            val res = extensionManager.installBuiltinPrSocialExtension()
            if (res is ExtensionImportResult.Success) {
                extensionManager.syncBackgroundWorkers()
                KestrelBotRuntime.refreshSnapshotFromStorage(appContext, extensionManager)
            }
            _currentDestination.value = BrowserDestination.EXTENSIONS
            _pendingOpenAndoBotPopup.value = true
        }
    }

    fun consumeOpenAndoBotPopup() {
        _pendingOpenAndoBotPopup.value = false
    }

    fun setAndoBotNotifMode(enabled: Boolean) {
        KestrelBotRuntime.setNotifModeEnabled(appContext, enabled)
        _statusBanner.value = if (enabled) {
            "Mode notification Ando BOT activé (logs + panel intégré)."
        } else {
            "Mode notification Ando BOT masqué."
        }
    }

    fun pinAndoBotWidget() {
        val supported = AndoBotWidgetProvider.requestPinWidget(appContext)
        _statusBanner.value = if (supported) {
            "Confirmation d’ajout du Widget Ando BOT envoyée."
        } else {
            "Ajoutez le widget « Ando BOT • Logs & Panel » depuis l’écran d’accueil."
        }
    }

    fun toggleExtension(extension: ExtensionEntity, enabled: Boolean) {
        viewModelScope.launch {
            dao.setExtensionEnabled(extension.id, enabled)
            extensionManager.syncDnrRulesForAllEnabledExtensions()
            extensionManager.syncBackgroundWorkers()
            if (!enabled && _activeSidePanelExtension.value?.id == extension.id) {
                _activeSidePanelExtension.value = null
            }
        }
    }

    fun deleteExtension(extension: ExtensionEntity) {
        viewModelScope.launch {
            if (_activeSidePanelExtension.value?.id == extension.id) {
                _activeSidePanelExtension.value = null
            }
            extensionManager.deleteExtension(extension)
            _statusBanner.value = "Extension supprimée."
        }
    }

    suspend fun loadExtensionFiles(extension: ExtensionEntity): List<ExtensionFileEntry> =
        extensionManager.listExtensionFiles(extension)

    suspend fun readExtensionFile(extension: ExtensionEntity, path: String): String =
        extensionManager.readExtensionFile(extension, path)

    suspend fun saveExtensionFile(
        extension: ExtensionEntity,
        path: String,
        content: String
    ): Result<Unit> = extensionManager.saveExtensionFile(extension, path, content)

    suspend fun loadExtensionPopupHtml(
        extension: ExtensionEntity,
        preferSidePanel: Boolean = false
    ): String = extensionManager.loadPopupHtml(extension, preferSidePanel)

    // --- Offline Pages (#75 MHTML & #78 Wi-Fi Prefetch) ---

    fun saveCurrentPageOffline() {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        if (!tab.url.startsWith("http://") && !tab.url.startsWith("https://")) {
            _statusBanner.value = "Aucune page web active à sauvegarder."
            return
        }
        tabManager.evaluateSnapshotHtml(tab.id) { html ->
            if (html.isNullOrBlank()) {
                _statusBanner.value = "Impossible de capturer le contenu de cette page."
                return@evaluateSnapshotHtml
            }
            viewModelScope.launch {
                val res = offlineSnapshotManager.saveSnapshot(tab.title, tab.url, html)
                _statusBanner.value = if (res.isSuccess) {
                    "Page enregistrée dans le coffre hors ligne."
                } else {
                    "Échec de la sauvegarde hors ligne."
                }
            }
        }
    }

    fun saveCurrentPageAsMhtml() {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        if (!tab.url.startsWith("http://") && !tab.url.startsWith("https://")) {
            _statusBanner.value = "Ouvrez une page web pour créer une archive MHTML complète."
            return
        }
        val (id, destFile) = offlineSnapshotManager.newMhtmlDestinationFile()
        tabManager.saveWebArchive(tab.id, destFile) { ok ->
            if (!ok) {
                _statusBanner.value = "Échec de l'enregistrement de l'archive MHTML."
                return@saveWebArchive
            }
            viewModelScope.launch {
                val res = offlineSnapshotManager.registerSavedMhtml(id, tab.title, tab.url, destFile)
                _statusBanner.value = if (res.isSuccess) {
                    "Archive MHTML complète enregistrée hors ligne."
                } else {
                    "Archive MHTML vide ou inaccessible."
                }
            }
        }
    }

    fun prefetchUrlOffline(rawUrl: String) {
        val resolved = resolveOmniboxInput(rawUrl.trim(), settings.value)
        if (!resolved.startsWith("http")) {
            _statusBanner.value = "Entrez une URL valide pour précharger hors ligne."
            return
        }
        viewModelScope.launch {
            val res = offlineSnapshotManager.prefetchUrlIfWifi(
                title = Uri.parse(resolved).host ?: resolved,
                url = resolved,
                requireWifi = settings.value.wifiOnlyPrefetchOffline
            )
            _statusBanner.value = if (res.isSuccess) {
                "Page préchargée pour lecture hors ligne."
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Échec du préchargement."
            }
        }
    }

    fun openOfflinePage(page: OfflinePageEntity) {
        viewModelScope.launch {
            val raw = offlineSnapshotManager.loadSnapshotHtml(page)
            if (raw == null) {
                _statusBanner.value = "Fichier hors ligne introuvable."
                return@launch
            }
            val mimeType = if (page.format.equals("MHTML", ignoreCase = true)) {
                "multipart/related"
            } else {
                "text/html"
            }
            val tabId = _activeTabId.value
            _tabs.update { list ->
                list.map {
                    if (it.id == tabId) {
                        it.copy(
                            url = page.url,
                            title = page.title,
                            isHibernated = false,
                            offlineHtmlOverride = raw,
                            lastActiveAt = System.currentTimeMillis()
                        )
                    } else it
                }
            }
            tabManager.getWebViewIfAlive(tabId)?.loadDataWithBaseURL(
                "https://offline.kestrel.local/",
                raw,
                mimeType,
                "UTF-8",
                page.url
            )
            _currentDestination.value = BrowserDestination.BROWSER
        }
    }

    fun deleteOfflinePage(page: OfflinePageEntity) {
        viewModelScope.launch {
            offlineSnapshotManager.deleteSnapshot(page)
            _statusBanner.value = "Page hors ligne supprimée."
        }
    }

    // --- App Update Checker & Updater ---

    fun openAppUpdateDialog(autoCheckIfIdle: Boolean = true) {
        _showUpdateDialog.value = true
        if (autoCheckIfIdle && _otaSyncState.value is OtaSyncState.Idle) {
            syncInternalOtaNow(
                manifestUrl = settings.value.updateManifestUrl,
                forceFilters = false,
                silent = true
            )
        }
        if (autoCheckIfIdle && _updateCheckState.value is AppUpdateCheckState.Idle) {
            checkForAppUpdates(settings.value.updateManifestUrl)
        }
    }

    fun closeAppUpdateDialog() {
        _showUpdateDialog.value = false
        _otaPreviewState.value = OtaPreviewState.Idle
    }

    fun previewInternalOtaNow(manifestUrl: String = settings.value.updateManifestUrl) {
        viewModelScope.launch {
            val currentSettings = settings.value
            _otaPreviewState.value = OtaPreviewState.Loading
            _otaPreviewState.value = appUpdateManager.previewInternalOta(
                manifestUrl = manifestUrl,
                currentContentVersion = currentSettings.otaContentVersion,
                currentVersionName = currentSettings.otaContentVersionName
            )
        }
    }

    fun setUpdateManifestUrl(url: String) {
        val normalized = AppUpdateManager.normalizeManifestUrl(url)
        viewModelScope.launch { settingsStore.setUpdateManifestUrl(normalized) }
    }

    fun setOtaAutoSyncEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setOtaAutoSyncEnabled(enabled) }
    }

    fun syncInternalOtaNow(
        manifestUrl: String = settings.value.updateManifestUrl,
        forceFilters: Boolean = true,
        silent: Boolean = false
    ) {
        viewModelScope.launch {
            val currentSettings = settings.value
            _otaSyncState.value = OtaSyncState.Syncing
            val result = appUpdateManager.syncInternalElementsOta(
                manifestUrl = manifestUrl,
                currentContentVersion = currentSettings.otaContentVersion,
                currentVersionName = currentSettings.otaContentVersionName,
                forceSyncFiltersAndAssets = forceFilters,
                adBlockEngine = adBlockEngine,
                extensionManager = extensionManager,
                dao = dao,
                settingsStore = settingsStore
            )
            _otaSyncState.value = result
            _remoteAdBlockRuleCount.value = adBlockEngine.remoteRuleCount
            when (result) {
                is OtaSyncState.Updated -> {
                    _statusBanner.value = "Mise à jour interne installée (v${result.versionName}) : ${result.summary}"
                }
                is OtaSyncState.AlreadyUpToDate -> {
                    if (!silent) {
                        _statusBanner.value = "Fichiers et extensions à jour dans l'application."
                    }
                }
                is OtaSyncState.Error -> {
                    if (!silent) {
                        _statusBanner.value = result.message
                    }
                }
                else -> Unit
            }
        }
    }

    fun checkForAppUpdates(manifestUrl: String = settings.value.updateManifestUrl) {
        viewModelScope.launch {
            _updateCheckState.value = AppUpdateCheckState.Checking
            _updateCheckState.value = appUpdateManager.checkForUpdates(manifestUrl)
        }
    }

    fun launchAppUpdate(metadata: AppUpdateMetadata, preferStore: Boolean) {
        if (!preferStore && metadata.apkDownloadUrl.isNotBlank()) {
            enqueueDownload(
                DownloadRequestInfo(
                    url = metadata.apkDownloadUrl,
                    userAgent = "KestrelBrowser/${appUpdateManager.currentVersionName()} (Android)",
                    contentDisposition = "attachment; filename=\"Kestrel-v${metadata.latestVersionName}.apk\"",
                    mimeType = "application/vnd.android.package-archive",
                    contentLength = -1L
                )
            )
            _showUpdateDialog.value = false
            _currentDestination.value = BrowserDestination.DOWNLOADS
            _statusBanner.value = "Téléchargement de Kestrel v${metadata.latestVersionName} (.apk) lancé."
            return
        }
        val launched = appUpdateManager.openUpdateDestination(metadata, preferStore = preferStore)
        if (!launched) {
            _statusBanner.value = "Impossible d'ouvrir le lien de mise à jour."
        }
    }

    // --- Settings & AdBlock Rules (#22, #24, #27, #48, #51, #58, #59, #62, #76, #78, #79) ---

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsStore.setThemeMode(mode) }
    fun setAccentTheme(accent: AccentTheme) = viewModelScope.launch { settingsStore.setAccentTheme(accent) }
    fun setAddressBarPosition(pos: AddressBarPosition) = viewModelScope.launch { settingsStore.setAddressBarPosition(pos) }
    fun setTabLayoutStyle(style: TabLayoutStyle) = viewModelScope.launch { settingsStore.setTabLayoutStyle(style) }
    fun setUiDensity(density: UiDensity) = viewModelScope.launch { settingsStore.setUiDensity(density) }
    fun setWallpaperPreset(preset: WallpaperPreset) = viewModelScope.launch { settingsStore.setWallpaperPreset(preset) }

    fun pickCustomWallpaper(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val dest = File(appContext.filesDir, "kestrel_custom_wallpaper.jpg")
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { out -> input.copyTo(out) }
                } ?: throw IllegalStateException("Image illisible.")
                val dominantArgb = extractDominantAccentArgb(dest)
                settingsStore.setCustomWallpaperPath(dest.absolutePath)
                settingsStore.setWallpaperAccentColorArgb(dominantArgb)
                settingsStore.setWallpaperPreset(WallpaperPreset.CUSTOM_PHOTO)
                dominantArgb
            }.onSuccess { argb ->
                _statusBanner.value = if (argb != 0) {
                    "Fond d'écran et palette de couleurs appliqués."
                } else {
                    "Fond d'écran personnalisé appliqué."
                }
            }.onFailure {
                _statusBanner.value = "Impossible de charger la photo sélectionnée."
            }
        }
    }

    private fun extractDominantAccentArgb(file: File): Int {
        return runCatching {
            val boundsOpts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
            val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
            val sample = (maxDim / 48).coerceAtLeast(1)
            val decodeOpts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = android.graphics.BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return@runCatching 0
            var bestScore = -1f
            var bestPixel = 0
            val hsl = FloatArray(3)
            for (y in 0 until bmp.height step 2) {
                for (x in 0 until bmp.width step 2) {
                    val px = bmp.getPixel(x, y)
                    androidx.core.graphics.ColorUtils.colorToHSL(px, hsl)
                    val sat = hsl[1]
                    val lum = hsl[2]
                    if (lum in 0.15f..0.82f) {
                        val score = sat * (1f - kotlin.math.abs(lum - 0.5f))
                        if (score > bestScore) {
                            bestScore = score
                            bestPixel = px
                        }
                    }
                }
            }
            bmp.recycle()
            if (bestScore >= 0.14f) bestPixel else 0
        }.getOrDefault(0)
    }

    fun setToolbarActionsOrderCsv(csv: String) = viewModelScope.launch {
        settingsStore.setToolbarActionsOrderCsv(csv)
        syncPreferencesToCloud()
    }

    fun setSearchEngine(engine: SearchEngineOption) = viewModelScope.launch {
        settingsStore.setSearchEngine(engine)
        syncPreferencesToCloud()
    }

    fun setAdBlockEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setAdBlockEnabled(enabled) }
    fun setHttpsOnlyEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setHttpsOnlyEnabled(enabled) }
    fun setAntiPhishingEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setAntiPhishingEnabled(enabled) }
    fun setBlockPopupsEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setBlockPopupsEnabled(enabled) }
    fun setOfflineStrictMode(enabled: Boolean) = viewModelScope.launch { settingsStore.setOfflineStrictMode(enabled) }
    fun setJavaScriptEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setJavaScriptEnabled(enabled) }
    fun setDoNotTrackEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setDoNotTrackEnabled(enabled) }
    fun setAutoSavePasswords(enabled: Boolean) = viewModelScope.launch { settingsStore.setAutoSavePasswords(enabled) }
    fun setAutoConnectGoogleWeb(enabled: Boolean) = viewModelScope.launch { settingsStore.setAutoConnectGoogleWeb(enabled) }
    fun setLiveSearchSuggestions(enabled: Boolean) = viewModelScope.launch { settingsStore.setLiveSearchSuggestionsEnabled(enabled) }
    fun setBackgroundAudioEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setBackgroundAudioEnabled(enabled) }
    fun setForceDarkWeb(enabled: Boolean) = viewModelScope.launch { settingsStore.setForceDarkWeb(enabled) }
    fun setDataSaverNoImages(enabled: Boolean) = viewModelScope.launch { settingsStore.setDataSaverNoImages(enabled) }
    fun setStripTrackingParams(enabled: Boolean) = viewModelScope.launch { settingsStore.setStripTrackingParams(enabled) }
    fun setAntiFingerprintEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setAntiFingerprintEnabled(enabled) }
    fun setUserAgentPreset(preset: UserAgentPreset) = viewModelScope.launch { settingsStore.setUserAgentPreset(preset) }
    fun setCustomUserAgent(ua: String) = viewModelScope.launch { settingsStore.setCustomUserAgent(ua) }
    fun setMaxActiveTabsInMemory(count: Int) = viewModelScope.launch { settingsStore.setMaxActiveTabsInMemory(count) }
    fun setAutoHibernationMinutes(mins: Int) = viewModelScope.launch { settingsStore.setAutoHibernationMinutes(mins) }
    fun setDownloadSafFolderUri(uri: String) = viewModelScope.launch { settingsStore.setDownloadSafFolderUri(uri) }
    fun setDownloadSpeedLimitKbps(kbps: Int) = viewModelScope.launch { settingsStore.setDownloadSpeedLimitKbps(kbps) }
    fun setWifiOnlyPrefetch(wifiOnly: Boolean) = viewModelScope.launch { settingsStore.setWifiOnlyPrefetchOffline(wifiOnly) }

    fun setReaderFontChoice(choice: ReaderFontChoice) = viewModelScope.launch { settingsStore.setReaderFontChoice(choice) }
    fun setReaderLineHeight(scale: Float) = viewModelScope.launch { settingsStore.setReaderLineHeightScale(scale) }
    fun setReaderColumnMaxDp(dp: Int) = viewModelScope.launch { settingsStore.setReaderColumnMaxDp(dp) }

    fun setBiometricLockPrivateTabs(enabled: Boolean) = viewModelScope.launch { settingsStore.setBiometricLockPrivateTabs(enabled) }
    fun setBiometricLockPasswords(enabled: Boolean) = viewModelScope.launch { settingsStore.setBiometricLockPasswords(enabled) }
    fun setBiometricLockSensitiveDownloads(enabled: Boolean) = viewModelScope.launch { settingsStore.setBiometricLockSensitiveDownloads(enabled) }
    fun setAddressBarSwipeTabsEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setAddressBarSwipeTabsEnabled(enabled) }
    fun setAutoDismissCookieBanners(enabled: Boolean) = viewModelScope.launch { settingsStore.setAutoDismissCookieBanners(enabled) }
    fun setAutoRedirectAmpToCanonical(enabled: Boolean) = viewModelScope.launch { settingsStore.setAutoRedirectAmpToCanonical(enabled) }
    fun setAutoCloseInactiveTabDays(days: Int) = viewModelScope.launch { settingsStore.setAutoCloseInactiveTabDays(days) }
    fun setAutoArchiveInactiveTabs(archive: Boolean) = viewModelScope.launch { settingsStore.setAutoArchiveInactiveTabs(archive) }
    fun setDynamicColorEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setDynamicColorEnabled(enabled) }
    fun setCornerStyle(style: CornerStyle) = viewModelScope.launch { settingsStore.setCornerStyle(style) }
    fun setDynamicSiteTintEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setDynamicSiteTintEnabled(enabled) }
    fun setGlassBarsEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setGlassBarsEnabled(enabled) }
    fun setWallpaperBlurDp(blurDp: Int) = viewModelScope.launch { settingsStore.setWallpaperBlurDp(blurDp) }
    fun setWallpaperDimAlpha(alpha: Float) = viewModelScope.launch { settingsStore.setWallpaperDimAlpha(alpha) }
    fun clearWallpaperAccentSeed() = viewModelScope.launch { settingsStore.setWallpaperAccentColorArgb(0) }
    fun setAutoPipOnVideoEnabled(enabled: Boolean) = viewModelScope.launch { settingsStore.setAutoPipOnVideoEnabled(enabled) }
    fun setBotMinBatteryPercent(pct: Int) = viewModelScope.launch { settingsStore.setBotMinBatteryPercent(pct) }
    fun setBotWifiOnly(wifiOnly: Boolean) = viewModelScope.launch { settingsStore.setBotWifiOnly(wifiOnly) }
    fun setBotHourlyLimit(limit: Int) = viewModelScope.launch { settingsStore.setBotHourlyLimit(limit) }

    fun toggleDarkWebBypassForHost(host: String) {
        val clean = host.trim().lowercase()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val list = settings.value.darkWebBypassHostsCsv
                .split(',')
                .map { it.trim().lowercase() }
                .filter { it.isNotBlank() }
                .toMutableSet()
            val nowBypassed = if (clean in list) {
                list.remove(clean)
                false
            } else {
                list.add(clean)
                true
            }
            settingsStore.setDarkWebBypassHostsCsv(list.sorted().joinToString(","))
            _statusBanner.value = if (nowBypassed) {
                "Mode sombre désactivé pour $clean"
            } else {
                "Mode sombre réactivé pour $clean"
            }
        }
    }

    // --- 1. Biometric Session Gate ---

    fun unlockBiometricSession() {
        _biometricUnlocked.value = true
    }

    fun lockBiometricSession() {
        _biometricUnlocked.value = false
    }

    // --- 2. Userscripts (.user.js) ---

    fun importUserscriptFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val raw = appContext.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.readText()
                    ?: throw IllegalStateException("Fichier .user.js illisible.")
                val entity = UserscriptCodec.parse(raw)
                dao.upsertUserscript(entity)
                entity
            }.onSuccess { entity ->
                _statusBanner.value = "Userscript « ${entity.name} » installé."
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Échec d'import du userscript."
            }
        }
    }

    fun saveUserscriptRaw(source: String, existingId: String? = null) {
        if (source.isBlank()) return
        viewModelScope.launch {
            val parsed = UserscriptCodec.parse(source, existingId = existingId)
            dao.upsertUserscript(parsed)
            _statusBanner.value = "Userscript « ${parsed.name} » enregistré."
        }
    }

    fun toggleUserscript(script: UserscriptEntity, enabled: Boolean) {
        viewModelScope.launch { dao.setUserscriptEnabled(script.id, enabled) }
    }

    fun deleteUserscript(script: UserscriptEntity) {
        viewModelScope.launch {
            dao.deleteUserscriptById(script.id)
            _statusBanner.value = "Userscript supprimé."
        }
    }

    // --- 3 & 5 & 10. Tab Groups, Swipe Tab Switch, Saved Sessions & Inactive Archive ---

    fun assignTabToGroup(tabId: String, groupName: String, color: TabGroupColor) {
        val cleanName = groupName.trim().ifBlank { "Groupe" }
        val existingGroupId = _tabs.value.firstOrNull { it.groupName.equals(cleanName, ignoreCase = true) }?.groupId
            ?: "grp_${cleanName.lowercase().hashCode()}"
        _tabs.update { list ->
            list.map {
                if (it.id == tabId) it.copy(groupId = existingGroupId, groupName = cleanName, groupColor = color)
                else it
            }
        }
        _statusBanner.value = "Onglet ajouté au groupe « $cleanName »."
    }

    fun removeTabFromGroup(tabId: String) {
        _tabs.update { list ->
            list.map {
                if (it.id == tabId) it.copy(groupId = null, groupName = null, groupColor = null)
                else it
            }
        }
    }

    fun switchToAdjacentTab(delta: Int) {
        val list = _tabs.value.filterNot { it.isBackgroundWorkerTab }
        if (list.size <= 1) return
        val idx = list.indexOfFirst { it.id == _activeTabId.value }.coerceAtLeast(0)
        val nextIdx = (idx + delta + list.size) % list.size
        switchToTab(list[nextIdx].id)
    }

    fun saveCurrentTabsAsSession(sessionName: String) {
        val saveable = _tabs.value.filter { !it.isPrivate && !it.isBackgroundWorkerTab }
        if (saveable.isEmpty()) {
            _statusBanner.value = "Aucun onglet standard à sauvegarder."
            return
        }
        val cleanName = sessionName.trim().ifBlank {
            "Session (${saveable.size} onglets)"
        }
        viewModelScope.launch {
            dao.upsertSavedTabSession(
                SavedTabSessionEntity(
                    id = "sess_${UUID.randomUUID().toString().take(8)}",
                    name = cleanName,
                    tabsJson = TabSessionCodec.encode(saveable),
                    tabCount = saveable.size,
                    isAutoArchive = false
                )
            )
            _statusBanner.value = "Session « $cleanName » sauvegardée."
        }
    }

    fun restoreTabSession(session: SavedTabSessionEntity) {
        val snapshots = TabSessionCodec.decode(session.tabsJson)
        if (snapshots.isEmpty()) {
            _statusBanner.value = "Session vide."
            return
        }
        val restored = snapshots.map { snap ->
            BrowserTabState(
                url = snap.url,
                title = snap.title,
                isPinned = snap.isPinned,
                groupId = snap.groupId,
                groupName = snap.groupName,
                groupColor = TabGroupColor.fromId(snap.groupColorId)
            )
        }
        _tabs.update { current ->
            val combined = current + restored
            combined
        }
        val firstRestored = restored.first()
        _activeTabId.value = firstRestored.id
        if (firstRestored.url != "kestrel://start") {
            tabManager.getOrCreateWebView(firstRestored)
        }
        tabManager.enforceMemoryBudget(_tabs.value, _activeTabId.value)
        refreshResourceSnapshot()
        _currentDestination.value = BrowserDestination.BROWSER
        _statusBanner.value = "${restored.size} onglet(s) restauré(s) depuis « ${session.name} »."
    }

    fun deleteTabSession(session: SavedTabSessionEntity) {
        viewModelScope.launch { dao.deleteSavedTabSessionById(session.id) }
    }

    fun archiveInactiveTabsNow(daysThreshold: Int = 0) {
        val effectiveThresholdMs = if (daysThreshold <= 0) 0L else daysThreshold * 86_400_000L
        viewModelScope.launch {
            val count = sweepInactiveTabs(
                daysThreshold = if (effectiveThresholdMs == 0L) 0 else daysThreshold,
                archiveInsteadOfDiscard = true,
                forceIdleAllBackground = (daysThreshold <= 0)
            )
            _statusBanner.value = if (count > 0) {
                "$count onglet(s) inactif(s) archivé(s)."
            } else {
                "Aucun onglet inactif à archiver."
            }
        }
    }

    private suspend fun sweepInactiveTabs(
        daysThreshold: Int,
        archiveInsteadOfDiscard: Boolean,
        forceIdleAllBackground: Boolean = false
    ): Int {
        val now = System.currentTimeMillis()
        val activeId = _activeTabId.value
        val thresholdMs = daysThreshold.coerceAtLeast(1) * 86_400_000L
        val candidates = _tabs.value.filter { tab ->
            tab.id != activeId &&
                !tab.isPinned &&
                !tab.isBackgroundWorkerTab &&
                tab.url != "kestrel://start" &&
                (forceIdleAllBackground || (now - tab.lastActiveAt) > thresholdMs)
        }
        if (candidates.isEmpty()) return 0

        if (archiveInsteadOfDiscard) {
            val nonPrivate = candidates.filterNot { it.isPrivate }
            if (nonPrivate.isNotEmpty()) {
                dao.upsertSavedTabSession(
                    SavedTabSessionEntity(
                        id = "arch_${UUID.randomUUID().toString().take(8)}",
                        name = "Archive auto (${nonPrivate.size})",
                        tabsJson = TabSessionCodec.encode(nonPrivate),
                        tabCount = nonPrivate.size,
                        isAutoArchive = true
                    )
                )
            }
        }
        candidates.forEach { tab ->
            tabManager.destroyTab(tab.id, tab.isPrivate)
        }
        _tabs.update { list -> list.filterNot { c -> candidates.any { it.id == c.id } } }
        refreshResourceSnapshot()
        return candidates.size
    }

    // --- 4. RSS / Atom Reader ---

    fun subscribeRssFeed(rawUrl: String) {
        val cleanUrl = rawUrl.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            _statusBanner.value = "URL de flux RSS/Atom invalide."
            return
        }
        viewModelScope.launch {
            _statusBanner.value = "Analyse du flux RSS/Atom…"
            val res = RssFeedEngine.fetchAndParseFeed(cleanUrl)
            res.onSuccess { parsed ->
                val existing = dao.findRssFeedByUrl(parsed.feedUrl)
                val feedId = existing?.id ?: "rss_${UUID.randomUUID().toString().take(8)}"
                dao.upsertRssFeed(
                    RssFeedEntity(
                        id = feedId,
                        title = parsed.title,
                        feedUrl = parsed.feedUrl,
                        siteUrl = parsed.siteUrl,
                        lastFetchedAt = System.currentTimeMillis()
                    )
                )
                val now = System.currentTimeMillis()
                val articles = parsed.items.mapIndexed { index, item ->
                    RssArticleEntity(
                        id = "art_${UUID.randomUUID().toString().take(10)}",
                        feedId = feedId,
                        title = item.title,
                        link = item.link,
                        summary = item.summary,
                        publishedLabel = item.publishedLabel,
                        publishedAt = now - index * 1000L
                    )
                }
                dao.insertRssArticlesIgnore(articles)
                _statusBanner.value = "Abonné à « ${parsed.title} » (${articles.size} article(s))."
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Impossible de lire ce flux RSS."
            }
        }
    }

    fun refreshAllRssFeeds() {
        viewModelScope.launch {
            val feeds = withContext(Dispatchers.IO) { dao.getAllRssFeeds() }
            if (feeds.isEmpty()) {
                _statusBanner.value = "Aucun abonnement RSS configuré."
                return@launch
            }
            var updated = 0
            feeds.forEach { feed ->
                val res = RssFeedEngine.fetchAndParseFeed(feed.feedUrl)
                res.onSuccess { parsed ->
                    updated++
                    dao.upsertRssFeed(feed.copy(title = parsed.title, lastFetchedAt = System.currentTimeMillis()))
                    val now = System.currentTimeMillis()
                    val articles = parsed.items.mapIndexed { index, item ->
                        RssArticleEntity(
                            id = "art_${UUID.randomUUID().toString().take(10)}",
                            feedId = feed.id,
                            title = item.title,
                            link = item.link,
                            summary = item.summary,
                            publishedLabel = item.publishedLabel,
                            publishedAt = now - index * 1000L
                        )
                    }
                    dao.insertRssArticlesIgnore(articles)
                }
            }
            _statusBanner.value = "$updated flux RSS actualisé(s)."
        }
    }

    fun markRssArticleRead(article: RssArticleEntity, isRead: Boolean) {
        viewModelScope.launch { dao.setRssArticleRead(article.id, isRead) }
    }

    fun markAllFeedArticlesRead(feedId: String) {
        viewModelScope.launch { dao.markAllFeedArticlesRead(feedId) }
    }

    fun deleteRssFeed(feed: RssFeedEntity) {
        viewModelScope.launch {
            dao.deleteRssArticlesForFeed(feed.id)
            dao.deleteRssFeedById(feed.id)
            _statusBanner.value = "Flux « ${feed.title} » supprimé."
        }
    }

    // --- 6. Third-Party Domain Firewall ---

    fun setDomainFirewallRule(host: String, scopeHost: String = "*", action: String) {
        val cleanHost = host.trim().lowercase()
        val cleanScope = scopeHost.trim().lowercase().ifBlank { "*" }
        if (cleanHost.isBlank()) return
        viewModelScope.launch {
            dao.upsertDomainFirewallRule(
                DomainFirewallRuleEntity(
                    host = cleanHost,
                    scopeHost = cleanScope,
                    action = action.uppercase()
                )
            )
            _statusBanner.value = if (action.equals("BLOCK", ignoreCase = true)) {
                "Domaine tiers bloqué : $cleanHost"
            } else {
                "Domaine tiers autorisé : $cleanHost"
            }
        }
    }

    fun removeDomainFirewallRule(rule: DomainFirewallRuleEntity) {
        viewModelScope.launch {
            dao.deleteDomainFirewallRule(rule.host, rule.scopeHost)
        }
    }

    fun clearDomainFirewallRules() {
        viewModelScope.launch {
            dao.clearDomainFirewallRules()
            _statusBanner.value = "Règles pare-feu réinitialisées."
        }
    }

    // --- 7. Reading List (À lire plus tard) ---

    fun addCurrentTabToReadingList() {
        val tab = _tabs.value.find { it.id == _activeTabId.value } ?: return
        if (!tab.url.startsWith("http://") && !tab.url.startsWith("https://")) {
            _statusBanner.value = "Ouvrez une page web avant de l'ajouter à la liste de lecture."
            return
        }
        viewModelScope.launch {
            val existing = dao.findReadingListByUrl(tab.url)
            if (existing != null) {
                _statusBanner.value = "Déjà présent dans « À lire plus tard »."
                return@launch
            }
            tabManager.evaluateSnapshotHtml(tab.id) { rawHtml ->
                viewModelScope.launch {
                    var offlinePath = ""
                    var excerpt = ""
                    var mins = 3
                    if (!rawHtml.isNullOrBlank()) {
                        val safeTitle = tab.title.ifBlank { tab.url }
                        val saved = offlineSnapshotManager.saveSnapshot(safeTitle, tab.url, rawHtml)
                        offlinePath = saved.getOrNull()?.filePath.orEmpty()
                        val plain = rawHtml.replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
                            .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
                            .replace(Regex("<[^>]+>"), " ")
                            .replace(Regex("\\s+"), " ")
                            .trim()
                        val words = plain.split(' ').count { it.isNotBlank() }
                        mins = (words / 200).coerceAtLeast(1)
                        excerpt = plain.take(160)
                    }
                    dao.upsertReadingListItem(
                        ReadingListEntity(
                            id = "rl_${UUID.randomUUID().toString().take(8)}",
                            url = tab.url,
                            title = tab.title.ifBlank { tab.url },
                            excerpt = excerpt,
                            estimatedMinutes = mins,
                            isRead = false,
                            offlineFilePath = offlinePath
                        )
                    )
                    _statusBanner.value = "Ajouté à « À lire plus tard » (sauvegarde hors ligne prête)."
                }
            }
        }
    }

    fun toggleReadingListRead(item: ReadingListEntity) {
        viewModelScope.launch { dao.setReadingListItemRead(item.id, !item.isRead) }
    }

    fun deleteReadingListItem(item: ReadingListEntity) {
        viewModelScope.launch { dao.deleteReadingListItemById(item.id) }
    }

    fun openReadingListItem(item: ReadingListEntity) {
        viewModelScope.launch {
            val offlineHtml = if (settings.value.offlineStrictMode && item.offlineFilePath.isNotBlank()) {
                offlineSnapshotManager.loadSnapshotHtml(
                    OfflinePageEntity(
                        id = item.id,
                        title = item.title,
                        url = item.url,
                        filePath = item.offlineFilePath,
                        sizeBytes = 0L,
                        format = "HTML"
                    )
                )
            } else null
            if (!offlineHtml.isNullOrBlank()) {
                val tabId = _activeTabId.value
                _tabs.update { list ->
                    list.map {
                        if (it.id == tabId) it.copy(url = item.url, title = item.title, offlineHtmlOverride = offlineHtml, isHibernated = false)
                        else it
                    }
                }
                tabManager.getWebViewIfAlive(tabId)?.loadDataWithBaseURL("https://offline.kestrel.local/", offlineHtml, "text/html", "UTF-8", item.url)
                _currentDestination.value = BrowserDestination.BROWSER
            } else {
                openUrlInActiveTab(item.url)
            }
            dao.setReadingListItemRead(item.id, true)
        }
    }

    // --- 9. Extension Debug Console ---

    fun clearExtensionDebugLogs() {
        extensionManager.clearDebugLogs()
    }

    fun refreshEasyListFilters() {
        viewModelScope.launch {
            _statusBanner.value = "Téléchargement des listes EasyList & EasyPrivacy…"
            val res = adBlockEngine.refreshRemoteFilterLists(appContext)
            if (res.isSuccess) {
                val count = res.getOrThrow()
                _remoteAdBlockRuleCount.value = count
                _statusBanner.value = "Listes EasyList mises à jour : $count règles actives."
            } else {
                _statusBanner.value = res.exceptionOrNull()?.localizedMessage ?: "Échec de mise à jour EasyList."
            }
        }
    }

    fun addAdBlockRule(pattern: String, isAllowlist: Boolean) {
        val clean = pattern.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            dao.insertAdBlockRule(AdBlockRuleEntity(pattern = clean, isAllowlist = isAllowlist))
        }
    }

    fun toggleAdBlockRule(rule: AdBlockRuleEntity, enabled: Boolean) {
        viewModelScope.launch { dao.setAdBlockRuleEnabled(rule.id, enabled) }
    }

    fun deleteAdBlockRule(rule: AdBlockRuleEntity) {
        viewModelScope.launch { dao.deleteAdBlockRule(rule.id) }
    }

    fun clearBrowserCacheAndCookies() {
        tabManager.getWebViewIfAlive(_activeTabId.value)?.clearCache(true)
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        refreshCacheSize()
        _statusBanner.value = "Cache et cookies Chromium vidés."
    }

    private fun copyToClipboard(label: String, text: String) {
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun resolveOmniboxInput(input: String, currentSettings: BrowserSettings): String {
        if (input == "kestrel://start") return input
        if (input.startsWith("http://") || input.startsWith("https://")) {
            return if (currentSettings.httpsOnlyEnabled && input.startsWith("http://")) {
                "https://" + input.removePrefix("http://")
            } else input
        }
        val looksLikeDomain = !input.contains(' ') &&
            input.contains('.') &&
            !input.startsWith(".") &&
            !input.endsWith(".")
        return if (looksLikeDomain) {
            val scheme = if (currentSettings.httpsOnlyEnabled) "https" else "http"
            "$scheme://$input"
        } else {
            val encoded = URLEncoder.encode(input, "UTF-8")
            currentSettings.searchEngine.searchUrlTemplate.replace("%s", encoded)
        }
    }

    override fun onCleared() {
        super.onCleared()
        pomodoroJob?.cancel()
        ttsController.release()
        runtimeHostInstance?.let { KestrelBotRuntime.detachUiHost(appContext, it) }
        if (!KestrelBotRuntime.shouldSurviveActivityClose()) {
            extensionManager.stopAllBackgroundWorkers()
        }
        tabManager.destroyAll()
    }

    private companion object {
        const val TAG = "BrowserVM"
        const val COSMETIC_RULE_PREFIX = "kestrel-hide://"
    }
}
