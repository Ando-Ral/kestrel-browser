package com.example

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.local.BrowserDatabase
import com.example.data.local.BrowserSettings
import com.example.data.local.PasswordVaultManager
import com.example.data.local.SettingsDataStore
import com.example.data.sync.E2eeCryptoManager
import com.example.data.sync.EncryptedSyncRepository
import com.example.engine.AdBlockEngine
import com.example.engine.AppUpdateManager
import com.example.engine.EncryptionBackupManager
import com.example.engine.ExtensionManager
import com.example.engine.FaviconAndSearchService
import com.example.engine.KestrelBotRuntime
import com.example.engine.KestrelDownloadEngine
import com.example.engine.MediaPlaybackService
import com.example.engine.OfflineSnapshotManager
import com.example.ui.BrowserDestination
import com.example.ui.BrowserViewModel
import com.example.ui.attemptAutoSignIn
import com.example.ui.safeFirebaseAuthOrNull
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AuthAndWelcomeScreen
import com.example.ui.screens.BiometricLockOverlay
import com.example.ui.screens.BookmarksHistoryScreen
import com.example.ui.screens.BrowserMainShell
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.ExtensionsScreen
import com.example.ui.screens.OfflineVaultScreen
import com.example.ui.screens.PasswordsScreen
import com.example.ui.screens.RssReaderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TabSwitcherScreen
import com.example.ui.signOutGoogle
import com.example.ui.theme.KestrelTheme
import com.example.widget.KestrelSearchWidgetProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private var pendingWidgetAction by mutableStateOf<String?>(null)
    private var pendingExternalUrl by mutableStateOf<String?>(null)
    private var activeVideoFullscreen = false
    private var autoPipVideoActive = false
    private var isInPipMode by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntentExtras(intent)
        setContent {
            KestrelAppRoot(
                pendingWidgetAction = pendingWidgetAction,
                pendingExternalUrl = pendingExternalUrl,
                isInPipMode = isInPipMode,
                onConsumeWidgetAction = { pendingWidgetAction = null },
                onConsumeExternalUrl = { pendingExternalUrl = null },
                onVideoFullscreenChanged = { activeVideoFullscreen = it },
                onAutoPipVideoChanged = { autoPipVideoActive = it }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntentExtras(intent)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: android.content.res.Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if ((activeVideoFullscreen || autoPipVideoActive) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val params = android.app.PictureInPictureParams.Builder()
                    .setAspectRatio(android.util.Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }

    private fun consumeIntentExtras(intent: Intent?) {
        if (intent == null) return
        val widgetAction = intent.getStringExtra(KestrelSearchWidgetProvider.EXTRA_WIDGET_ACTION)
        if (!widgetAction.isNullOrBlank()) {
            pendingWidgetAction = widgetAction
            intent.removeExtra(KestrelSearchWidgetProvider.EXTRA_WIDGET_ACTION)
        }
        if (intent.action == Intent.ACTION_VIEW) {
            val dataUrl = intent.dataString
            if (!dataUrl.isNullOrBlank() && (dataUrl.startsWith("http://") || dataUrl.startsWith("https://"))) {
                pendingExternalUrl = dataUrl
            }
        }
    }
}

@Composable
fun KestrelAppRoot(
    pendingWidgetAction: String?,
    pendingExternalUrl: String?,
    isInPipMode: Boolean = false,
    onConsumeWidgetAction: () -> Unit,
    onConsumeExternalUrl: () -> Unit,
    onVideoFullscreenChanged: (Boolean) -> Unit,
    onAutoPipVideoChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsStore = remember(context) { KestrelBotRuntime.settingsStore(context) }
    val appSettings by settingsStore.settingsFlow.collectAsStateWithLifecycle(initialValue = BrowserSettings())

    val firebaseAuth = remember { safeFirebaseAuthOrNull() }
    var currentUser by remember { mutableStateOf(firebaseAuth?.currentUser) }
    var offlineLocalChosen by rememberSaveable { mutableStateOf(firebaseAuth == null) }

    DisposableEffect(firebaseAuth) {
        if (firebaseAuth == null) {
            onDispose { }
        } else {
            val listener = FirebaseAuth.AuthStateListener { auth ->
                currentUser = auth.currentUser
            }
            firebaseAuth.addAuthStateListener(listener)
            onDispose { firebaseAuth.removeAuthStateListener(listener) }
        }
    }

    LaunchedEffect(firebaseAuth) {
        if (firebaseAuth != null && currentUser == null && !offlineLocalChosen) {
            withFrameNanos { }
            delay(300L)
            attemptAutoSignIn(
                context = context,
                credentialManager = CredentialManager.create(context),
                onAuthSuccess = { currentUser = firebaseAuth.currentUser },
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    KestrelTheme(
        themeMode = appSettings.themeMode,
        accentTheme = appSettings.accentTheme,
        dynamicColorEnabled = appSettings.dynamicColorEnabled,
        cornerStyle = appSettings.cornerStyle,
        wallpaperSeedArgb = appSettings.wallpaperAccentColorArgb
    ) {
        val activeUser = currentUser
        if (activeUser == null && !offlineLocalChosen) {
            AuthAndWelcomeScreen(
                onAuthSuccess = { currentUser = firebaseAuth?.currentUser },
                onContinueOfflineOnly = { offlineLocalChosen = true }
            )
        } else {
            val sessionKey = activeUser?.uid ?: "offline_local"
            key(sessionKey) {
                AuthenticatedOrOfflineBrowser(
                    currentUserId = activeUser?.uid,
                    currentUserEmail = activeUser?.email,
                    currentUserName = activeUser?.displayName,
                    pendingWidgetAction = pendingWidgetAction,
                    pendingExternalUrl = pendingExternalUrl,
                    isInPipMode = isInPipMode,
                    onConsumeWidgetAction = onConsumeWidgetAction,
                    onConsumeExternalUrl = onConsumeExternalUrl,
                    onVideoFullscreenChanged = onVideoFullscreenChanged,
                    onAutoPipVideoChanged = onAutoPipVideoChanged,
                    onRequestAuthScreen = { offlineLocalChosen = false },
                    onRefreshAuthState = { currentUser = firebaseAuth?.currentUser },
                    onSignOutComplete = {
                        offlineLocalChosen = false
                        currentUser = null
                    }
                )
            }
        }
    }
}

@Composable
private fun AuthenticatedOrOfflineBrowser(
    currentUserId: String?,
    currentUserEmail: String?,
    currentUserName: String?,
    pendingWidgetAction: String?,
    pendingExternalUrl: String?,
    isInPipMode: Boolean,
    onConsumeWidgetAction: () -> Unit,
    onConsumeExternalUrl: () -> Unit,
    onVideoFullscreenChanged: (Boolean) -> Unit,
    onAutoPipVideoChanged: (Boolean) -> Unit,
    onRequestAuthScreen: () -> Unit,
    onRefreshAuthState: () -> Unit,
    onSignOutComplete: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val sessionKey = currentUserId ?: "offline_local"

    val viewModel: BrowserViewModel = viewModel(
        key = sessionKey,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                KestrelBotRuntime.ensureInitialized(app)
                val dao = KestrelBotRuntime.dao(app)
                val settingsStore = KestrelBotRuntime.settingsStore(app)
                val adBlockEngine = KestrelBotRuntime.adBlockEngine
                val extensionManager = KestrelBotRuntime.extensionManager(app)
                val offlineSnapshotManager = OfflineSnapshotManager(app, dao)
                val passwordVaultManager = PasswordVaultManager()
                val e2eeCryptoManager = E2eeCryptoManager(app)
                val downloadEngine = KestrelBotRuntime.downloadEngine(app)
                val appUpdateManager = AppUpdateManager(app)
                val faviconService = FaviconAndSearchService(app)
                val backupManager = EncryptionBackupManager(app, dao, passwordVaultManager)
                val syncRepository = if (currentUserId != null) {
                    val databaseId = app.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(databaseId)
                    EncryptedSyncRepository(db)
                } else {
                    null
                }
                BrowserViewModel(
                    appContext = app.applicationContext,
                    dao = dao,
                    settingsStore = settingsStore,
                    adBlockEngine = adBlockEngine,
                    extensionManager = extensionManager,
                    offlineSnapshotManager = offlineSnapshotManager,
                    passwordVaultManager = passwordVaultManager,
                    e2eeCryptoManager = e2eeCryptoManager,
                    syncRepository = syncRepository,
                    downloadEngine = downloadEngine,
                    appUpdateManager = appUpdateManager,
                    faviconService = faviconService,
                    backupManager = backupManager,
                    currentUserId = currentUserId,
                    currentUserEmail = currentUserEmail,
                    currentUserName = currentUserName
                )
            }
        }
    )

    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeTabId by viewModel.activeTabId.collectAsStateWithLifecycle()
    val recentlyClosedTabs by viewModel.recentlyClosedTabs.collectAsStateWithLifecycle()
    val destination by viewModel.currentDestination.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val extensions by viewModel.extensions.collectAsStateWithLifecycle()
    val offlinePages by viewModel.offlinePages.collectAsStateWithLifecycle()
    val adBlockRules by viewModel.adBlockRules.collectAsStateWithLifecycle()
    val savedCredentials by viewModel.savedCredentials.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val contextMenus by viewModel.contextMenus.collectAsStateWithLifecycle()
    val pendingExtensionConsent by viewModel.pendingExtensionConsent.collectAsStateWithLifecycle()
    val appCacheMb by viewModel.appCacheMb.collectAsStateWithLifecycle()
    val remoteAdBlockRuleCount by viewModel.remoteAdBlockRuleCount.collectAsStateWithLifecycle()
    val updateCheckState by viewModel.updateCheckState.collectAsStateWithLifecycle()
    val otaSyncState by viewModel.otaSyncState.collectAsStateWithLifecycle()
    val resourceSnapshot by viewModel.resourceSnapshot.collectAsStateWithLifecycle()
    val syncState by viewModel.e2eeSyncState.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val isInstallingExtension by viewModel.isInstallingExtension.collectAsStateWithLifecycle()
    val fullscreenVideoView by viewModel.fullscreenVideoView.collectAsStateWithLifecycle()
    val userscripts by viewModel.userscripts.collectAsStateWithLifecycle()
    val savedTabSessions by viewModel.savedTabSessions.collectAsStateWithLifecycle()
    val rssFeeds by viewModel.rssFeeds.collectAsStateWithLifecycle()
    val rssArticles by viewModel.rssArticles.collectAsStateWithLifecycle()
    val readingList by viewModel.readingList.collectAsStateWithLifecycle()
    val extensionDebugLogs by viewModel.extensionDebugLogs.collectAsStateWithLifecycle()
    val biometricUnlocked by viewModel.biometricUnlocked.collectAsStateWithLifecycle()
    val botSnapshot by viewModel.botSnapshot.collectAsStateWithLifecycle()
    val notifPanelPinned by viewModel.notifPanelPinned.collectAsStateWithLifecycle()
    val pendingOpenAndoBotPopup by viewModel.pendingOpenAndoBotPopup.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.lockBiometricSession()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var triggerVoiceSearch by remember { mutableStateOf(false) }

    val mediaStatus by MediaPlaybackService.status.collectAsStateWithLifecycle()

    LaunchedEffect(fullscreenVideoView, settings.autoPipOnVideoEnabled, mediaStatus, destination) {
        onVideoFullscreenChanged(fullscreenVideoView != null)
        onAutoPipVideoChanged(
            fullscreenVideoView != null ||
                (settings.autoPipOnVideoEnabled &&
                    mediaStatus.isActive &&
                    !mediaStatus.isPaused &&
                    destination == BrowserDestination.BROWSER)
        )
    }

    LaunchedEffect(pendingWidgetAction) {
        when (pendingWidgetAction) {
            KestrelSearchWidgetProvider.ACTION_PRIVATE -> {
                viewModel.createNewTab(isPrivate = true)
                onConsumeWidgetAction()
            }
            KestrelSearchWidgetProvider.ACTION_BOOKMARKS -> {
                viewModel.navigateToDestination(BrowserDestination.BOOKMARKS_HISTORY)
                onConsumeWidgetAction()
            }
            KestrelSearchWidgetProvider.ACTION_SEARCH -> {
                viewModel.openUrlInActiveTab("kestrel://start")
                onConsumeWidgetAction()
            }
            KestrelSearchWidgetProvider.ACTION_VOICE -> {
                viewModel.openUrlInActiveTab("kestrel://start")
                triggerVoiceSearch = true
                onConsumeWidgetAction()
            }
            KestrelSearchWidgetProvider.ACTION_OPEN_ANDO_BOT -> {
                viewModel.openAndoBotFromExternal()
                onConsumeWidgetAction()
            }
            else -> Unit
        }
    }

    LaunchedEffect(pendingExternalUrl) {
        if (!pendingExternalUrl.isNullOrBlank()) {
            viewModel.createNewTab(isPrivate = false, initialUrl = pendingExternalUrl)
            onConsumeExternalUrl()
        }
    }

    val activeTab = tabs.find { it.id == activeTabId } ?: tabs.first()

    BackHandler(enabled = destination == BrowserDestination.BROWSER && activeTab.canGoBack) {
        viewModel.goBack()
    }

    val performSignOut: () -> Unit = {
        viewModel.lockLocalE2eeKey()
        signOutGoogle(
            credentialManager = credentialManager,
            scope = scope,
            onSignOutComplete = onSignOutComplete
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BrowserMainShell(
            viewModel = viewModel,
            tabs = tabs,
            activeTab = activeTab,
            destination = destination,
            settings = settings,
            bookmarks = bookmarks,
            extensions = extensions,
            offlinePages = offlinePages,
            savedCredentials = savedCredentials,
            resourceSnapshot = resourceSnapshot,
            statusBanner = statusBanner,
            isInPipMode = isInPipMode,
            triggerVoiceSearch = triggerVoiceSearch,
            onConsumeVoiceTrigger = { triggerVoiceSearch = false },
            onOpenAuthForSync = onRequestAuthScreen,
            onSignOut = performSignOut
        ) { secondary ->
            when (secondary) {
                BrowserDestination.TABS -> TabSwitcherScreen(
                    tabs = tabs,
                    activeTabId = activeTabId,
                    recentlyClosedCount = recentlyClosedTabs.size,
                    layoutStyle = settings.tabLayoutStyle,
                    resourceSnapshot = resourceSnapshot,
                    faviconService = viewModel.faviconService,
                    autoHibernationMinutes = settings.autoHibernationMinutes,
                    savedSessions = savedTabSessions,
                    onSelectTab = { viewModel.switchToTab(it) },
                    onCloseTab = { viewModel.closeTab(it) },
                    onPinTab = { viewModel.togglePinTab(it) },
                    onDuplicateTab = { viewModel.duplicateTab(it) },
                    onAssignTabGroup = { tabId, groupName, color -> viewModel.assignTabToGroup(tabId, groupName, color) },
                    onRemoveTabGroup = { tabId -> viewModel.removeTabFromGroup(tabId) },
                    onSaveSession = { name -> viewModel.saveCurrentTabsAsSession(name) },
                    onRestoreSession = { session -> viewModel.restoreTabSession(session) },
                    onDeleteSession = { session -> viewModel.deleteTabSession(session) },
                    onArchiveInactiveNow = { viewModel.archiveInactiveTabsNow(0) },
                    onReopenClosedTab = { viewModel.reopenLastClosedTab() },
                    onCloseOtherTabs = { viewModel.closeOtherTabs() },
                    onClosePrivateTabs = { viewModel.closeAllPrivateTabs() },
                    onNewTab = { isPriv -> viewModel.createNewTab(isPrivate = isPriv) },
                    onHibernateBackground = { viewModel.hibernateBackgroundTabs() },
                    onBack = { viewModel.navigateToDestination(BrowserDestination.BROWSER) }
                )

                BrowserDestination.EXTENSIONS -> ExtensionsScreen(
                    extensions = extensions,
                    userscripts = userscripts,
                    debugLogs = extensionDebugLogs,
                    extensionManager = viewModel.extensionManager,
                    activeTabId = activeTab.id,
                    activeTabUrl = activeTab.url,
                    activeTabTitle = activeTab.title,
                    contextMenus = contextMenus,
                    pendingConsentExtension = pendingExtensionConsent,
                    onConfirmExtensionConsent = { ext, approved -> viewModel.confirmExtensionConsent(ext, approved) },
                    onImportFolder = { viewModel.importExtensionFolder(it) },
                    onImportArchive = { viewModel.importExtensionArchive(it) },
                    onExportExtensionZip = { ext, uri -> viewModel.exportExtensionZip(ext, uri) },
                    onCreateCustomExtension = { name, ver, desc, match, js, css ->
                        viewModel.createCustomExtension(name, ver, desc, match, js, css)
                    },
                    onToggleExtension = { ext, en -> viewModel.toggleExtension(ext, en) },
                    onDeleteExtension = { viewModel.deleteExtension(it) },
                    onImportUserscriptUri = { uri -> viewModel.importUserscriptFromUri(uri) },
                    onSaveUserscriptRaw = { code, existingId -> viewModel.saveUserscriptRaw(code, existingId) },
                    onToggleUserscript = { script, en -> viewModel.toggleUserscript(script, en) },
                    onDeleteUserscript = { script -> viewModel.deleteUserscript(script) },
                    onClearDebugLogs = { viewModel.clearExtensionDebugLogs() },
                    onLoadFiles = { viewModel.loadExtensionFiles(it) },
                    onReadFile = { ext, path -> viewModel.readExtensionFile(ext, path) },
                    onSaveFile = { ext, path, text -> viewModel.saveExtensionFile(ext, path, text) },
                    onLoadPopupHtml = { viewModel.loadExtensionPopupHtml(it, preferSidePanel = false) },
                    onOpenSidePanel = { viewModel.openExtensionSidePanel(it) },
                    onRelayMessageToActiveTab = { extId, payload ->
                        viewModel.relayExtensionMessageToActiveTab(extId, payload)
                    },
                    onExecuteFilesInActiveTab = { extId, files ->
                        viewModel.executeExtensionFilesInActiveTab(extId, files)
                    },
                    onTriggerContextMenu = { item -> viewModel.triggerExtensionContextMenu(item) },
                    onOpenTabUrl = { viewModel.openUrlInActiveTab(it) },
                    onDownloadUrl = { url, filename -> viewModel.downloadFromExtensionPanel(url, filename) },
                    onDownloadMediaWithMode = { url, filename, mode ->
                        viewModel.downloadFromExtensionPanelWithMode(url, filename, mode)
                    },
                    onInspectM3u8VariantsJson = { m3u8Url -> viewModel.inspectM3u8VariantsJson(m3u8Url) },
                    onInstallIframeMediaExt = { viewModel.installDefaultIframeMediaExtension(openPanelImmediately = true) },
                    onInstallPrSocialExt = { viewModel.installBuiltinPrSocialExtension(openPanelImmediately = true) },
                    botSnapshot = botSnapshot,
                    notifPanelPinned = notifPanelPinned,
                    openAndoBotSignal = pendingOpenAndoBotPopup,
                    onConsumeOpenAndoBotSignal = { viewModel.consumeOpenAndoBotPopup() },
                    onToggleAndoBotNotifMode = { viewModel.setAndoBotNotifMode(it) },
                    onPinAndoBotWidget = { viewModel.pinAndoBotWidget() },
                    isInstallingChromeExt = isInstallingExtension,
                    onInstallFromChromeWebStore = { viewModel.installExtensionFromChromeStore(it) },
                    onOpenChromeWebStoreBrowser = {
                        viewModel.openUrlInActiveTab(ExtensionManager.CHROME_WEB_STORE_HOME_URL)
                    },
                    onShowMessage = { viewModel.showStatus(it) },
                    onBack = { viewModel.navigateToDestination(BrowserDestination.BROWSER) }
                )

                BrowserDestination.BOOKMARKS_HISTORY -> BookmarksHistoryScreen(
                    bookmarks = bookmarks,
                    readingList = readingList,
                    history = history,
                    syncState = syncState,
                    onOpenUrl = { viewModel.openUrlInActiveTab(it) },
                    onAddBookmark = { title, url, folder -> viewModel.addBookmark(title, url, folder) },
                    onDeleteBookmark = { viewModel.deleteBookmark(it) },
                    onAddCurrentToReadingList = { viewModel.addCurrentTabToReadingList() },
                    onOpenReadingListItem = { viewModel.openReadingListItem(it) },
                    onToggleReadingListRead = { viewModel.toggleReadingListRead(it) },
                    onDeleteReadingListItem = { viewModel.deleteReadingListItem(it) },
                    onImportBookmarksHtml = { viewModel.importBookmarksFromHtmlUri(it) },
                    onExportBookmarksHtml = { viewModel.exportBookmarksAsHtmlUri(it) },
                    onDeleteHistory = { viewModel.deleteHistoryEntry(it) },
                    onClearHistory = { viewModel.clearAllHistory() },
                    onCreateE2eeVault = { viewModel.createE2eeVault(it) },
                    onUnlockE2eeVault = { pass, meta -> viewModel.unlockE2eeVault(pass, meta) },
                    onSyncNow = { viewModel.syncNow() },
                    onLockKey = { viewModel.lockLocalE2eeKey() },
                    onGoogleSignInSuccess = onRefreshAuthState,
                    onBack = { viewModel.navigateToDestination(BrowserDestination.BROWSER) }
                )

                BrowserDestination.RSS_READER -> RssReaderScreen(
                    feeds = rssFeeds,
                    articles = rssArticles,
                    suggestedFeedUrl = activeTab.discoveredRssFeedUrl,
                    onSubscribeFeed = { viewModel.subscribeRssFeed(it) },
                    onRefreshAll = { viewModel.refreshAllRssFeeds() },
                    onDeleteFeed = { viewModel.deleteRssFeed(it) },
                    onToggleArticleRead = { article, read -> viewModel.markRssArticleRead(article, read) },
                    onMarkFeedAllRead = { feedId -> viewModel.markAllFeedArticlesRead(feedId) },
                    onOpenArticleUrl = { url -> viewModel.openUrlInActiveTab(url) },
                    onBack = { viewModel.navigateToDestination(BrowserDestination.BROWSER) }
                )

                BrowserDestination.OFFLINE_VAULT -> OfflineVaultScreen(
                    offlinePages = offlinePages,
                    offlineStrictMode = settings.offlineStrictMode,
                    wifiOnlyPrefetchOffline = settings.wifiOnlyPrefetchOffline,
                    onToggleOfflineStrictMode = { viewModel.setOfflineStrictMode(it) },
                    onToggleWifiOnlyPrefetch = { viewModel.setWifiOnlyPrefetch(it) },
                    onPrefetchUrlOffline = { viewModel.prefetchUrlOffline(it) },
                    onOpenOfflinePage = { viewModel.openOfflinePage(it) },
                    onDeleteOfflinePage = { viewModel.deleteOfflinePage(it) },
                    onBack = { viewModel.navigateToDestination(BrowserDestination.BROWSER) }
                )

                BrowserDestination.PASSWORDS -> {
                    if (settings.biometricLockPasswords && !biometricUnlocked) {
                        BiometricLockOverlay(
                            scopeLabel = "Authentifiez-vous pour accéder aux mots de passe enregistrés",
                            onUnlocked = { viewModel.unlockBiometricSession() },
                            onBack = { viewModel.navigateToDestination(BrowserDestination.BROWSER) }
                        )
                    } else {
                        PasswordsScreen(
                            credentials = savedCredentials,
                            onDecryptPassword = { viewModel.decryptCredentialPassword(it) },
                            onDecryptTotpSecret = { viewModel.decryptCredentialTotp(it) },
                            onAddCredential = { host, user, pass, totp -> viewModel.addManualCredential(host, user, pass, totp) },
                            onUpdateCredential = { existing, host, user, pass, totp -> viewModel.updateCredential(existing, host, user, pass, totp) },
                            onDeleteCredential = { viewModel.deleteCredential(it) },
                            onOpenSite = { viewModel.openUrlInActiveTab(it) },
                            onShowMessage = { viewModel.showStatus(it) },
                            onBack = { viewModel.navigateToDestination(BrowserDestination.BROWSER) }
                        )
                    }
                }

                BrowserDestination.DOWNLOADS -> {
                    if (settings.biometricLockSensitiveDownloads && !biometricUnlocked) {
                        BiometricLockOverlay(
                            scopeLabel = "Authentifiez-vous pour accéder aux téléchargements",
                            onUnlocked = { viewModel.unlockBiometricSession() },
                            onBack = { viewModel.navigateToDestination(BrowserDestination.BROWSER) }
                        )
                    } else {
                        DownloadsScreen(
                            downloads = downloads,
                            safFolderUri = settings.downloadSafFolderUri,
                            speedLimitKbps = settings.downloadSpeedLimitKbps,
                            onSelectSafFolder = { viewModel.setDownloadSafFolderUri(it) },
                            onChangeSpeedLimitKbps = { viewModel.setDownloadSpeedLimitKbps(it) },
                            onPauseDownload = { viewModel.pauseDownload(it) },
                            onResumeDownload = { viewModel.resumeDownload(it) },
                            onCancelDownload = { viewModel.cancelDownload(it) },
                            onDeleteDownload = { viewModel.deleteDownloadRecord(it) },
                            onClearAll = { viewModel.clearAllDownloads() },
                            onOpenUrl = { viewModel.openUrlInActiveTab(it) },
                            onShowMessage = { viewModel.showStatus(it) },
                            onBack = { viewModel.navigateToDestination(BrowserDestination.BROWSER) }
                        )
                    }
                }

                BrowserDestination.SETTINGS -> SettingsScreen(
                    settings = settings,
                    builtInAdBlockRulesCount = viewModel.adBlockEngine.builtInRuleCount,
                    remoteAdBlockRuleCount = remoteAdBlockRuleCount,
                    customRules = adBlockRules,
                    profiles = profiles,
                    appCacheMb = appCacheMb,
                    updateCheckState = updateCheckState,
                    otaSyncState = otaSyncState,
                    resourceSnapshot = resourceSnapshot,
                    currentUserEmail = currentUserEmail,
                    savedPasswordsCount = savedCredentials.size,
                    e2eeSyncState = syncState,
                    onSetThemeMode = { viewModel.setThemeMode(it) },
                    onSetAccentTheme = { viewModel.setAccentTheme(it) },
                    onSetDynamicColorEnabled = { viewModel.setDynamicColorEnabled(it) },
                    onSetCornerStyle = { viewModel.setCornerStyle(it) },
                    onSetDynamicSiteTintEnabled = { viewModel.setDynamicSiteTintEnabled(it) },
                    onSetGlassBarsEnabled = { viewModel.setGlassBarsEnabled(it) },
                    onSetWallpaperBlurDp = { viewModel.setWallpaperBlurDp(it) },
                    onSetWallpaperDimAlpha = { viewModel.setWallpaperDimAlpha(it) },
                    onClearWallpaperAccentSeed = { viewModel.clearWallpaperAccentSeed() },
                    onSetAddressBarPosition = { viewModel.setAddressBarPosition(it) },
                    onSetAddressBarSwipeTabsEnabled = { viewModel.setAddressBarSwipeTabsEnabled(it) },
                    onSetTabLayoutStyle = { viewModel.setTabLayoutStyle(it) },
                    onSetUiDensity = { viewModel.setUiDensity(it) },
                    onSetWallpaperPreset = { viewModel.setWallpaperPreset(it) },
                    onPickCustomWallpaper = { viewModel.pickCustomWallpaper(it) },
                    onSetToolbarActionsOrderCsv = { viewModel.setToolbarActionsOrderCsv(it) },
                    onSetSearchEngine = { viewModel.setSearchEngine(it) },
                    onSetAdBlockEnabled = { viewModel.setAdBlockEnabled(it) },
                    onSetAutoDismissCookieBanners = { viewModel.setAutoDismissCookieBanners(it) },
                    onSetAutoRedirectAmpToCanonical = { viewModel.setAutoRedirectAmpToCanonical(it) },
                    onRefreshEasyList = { viewModel.refreshEasyListFilters() },
                    onSetHttpsOnlyEnabled = { viewModel.setHttpsOnlyEnabled(it) },
                    onSetAntiPhishingEnabled = { viewModel.setAntiPhishingEnabled(it) },
                    onSetBlockPopupsEnabled = { viewModel.setBlockPopupsEnabled(it) },
                    onSetJavaScriptEnabled = { viewModel.setJavaScriptEnabled(it) },
                    onSetDoNotTrackEnabled = { viewModel.setDoNotTrackEnabled(it) },
                    onSetAutoSavePasswords = { viewModel.setAutoSavePasswords(it) },
                    onSetBiometricLockPrivateTabs = { viewModel.setBiometricLockPrivateTabs(it) },
                    onSetBiometricLockPasswords = { viewModel.setBiometricLockPasswords(it) },
                    onSetBiometricLockSensitiveDownloads = { viewModel.setBiometricLockSensitiveDownloads(it) },
                    onSetAutoConnectGoogleWeb = { viewModel.setAutoConnectGoogleWeb(it) },
                    onSetLiveSearchSuggestions = { viewModel.setLiveSearchSuggestions(it) },
                    onSetBackgroundAudioEnabled = { viewModel.setBackgroundAudioEnabled(it) },
                    onSetAutoPipOnVideoEnabled = { viewModel.setAutoPipOnVideoEnabled(it) },
                    onToggleDarkWebBypassHost = { viewModel.toggleDarkWebBypassForHost(it) },
                    onSetBotMinBatteryPercent = { viewModel.setBotMinBatteryPercent(it) },
                    onSetBotWifiOnly = { viewModel.setBotWifiOnly(it) },
                    onSetBotHourlyLimit = { viewModel.setBotHourlyLimit(it) },
                    onSetCustomUserAgent = { viewModel.setCustomUserAgent(it) },
                    onSetMaxActiveTabs = { viewModel.setMaxActiveTabsInMemory(it) },
                    onSetAutoHibernationMinutes = { viewModel.setAutoHibernationMinutes(it) },
                    onSetAutoCloseInactiveTabDays = { viewModel.setAutoCloseInactiveTabDays(it) },
                    onSetAutoArchiveInactiveTabs = { viewModel.setAutoArchiveInactiveTabs(it) },
                    onSetDownloadSafFolderUri = { viewModel.setDownloadSafFolderUri(it) },
                    onSetDownloadSpeedLimitKbps = { viewModel.setDownloadSpeedLimitKbps(it) },
                    onSetWifiOnlyPrefetch = { viewModel.setWifiOnlyPrefetch(it) },
                    onAddAdBlockRule = { pattern, allow -> viewModel.addAdBlockRule(pattern, allow) },
                    onToggleAdBlockRule = { rule, en -> viewModel.toggleAdBlockRule(rule, en) },
                    onDeleteAdBlockRule = { viewModel.deleteAdBlockRule(it) },
                    onCreateProfile = { name, emoji -> viewModel.createProfile(name, emoji) },
                    onSelectProfile = { viewModel.selectProfile(it) },
                    onDeleteProfile = { viewModel.deleteProfile(it) },
                    onExportEncryptedBackup = { pass, uri -> viewModel.exportEncryptedBackup(pass, uri) },
                    onImportEncryptedBackup = { pass, uri -> viewModel.importEncryptedBackup(pass, uri) },
                    onTrimAppCache = { viewModel.trimAppCache() },
                    onClearCache = { viewModel.clearBrowserCacheAndCookies() },
                    onOpenPasswords = { viewModel.navigateToDestination(BrowserDestination.PASSWORDS) },
                    onOpenAbout = { viewModel.navigateToDestination(BrowserDestination.ABOUT) },
                    onOpenUpdateDialog = { viewModel.openAppUpdateDialog() },
                    onToggleOtaAutoSync = { viewModel.setOtaAutoSyncEnabled(it) },
                    onSyncOtaNow = { viewModel.syncInternalOtaNow(forceFilters = true, silent = false) },
                    onGoogleSignInSuccess = onRefreshAuthState,
                    onSignOut = performSignOut,
                    onBack = { viewModel.navigateToDestination(BrowserDestination.BROWSER) }
                )

                BrowserDestination.ABOUT -> AboutScreen(
                    currentUserName = currentUserName,
                    currentUserEmail = currentUserEmail,
                    resourceSnapshot = resourceSnapshot,
                    totalAdsBlocked = settings.totalAdsBlocked,
                    updateCheckState = updateCheckState,
                    otaSyncState = otaSyncState,
                    otaContentVersionName = settings.otaContentVersionName,
                    onCheckForUpdates = { viewModel.checkForAppUpdates() },
                    onSyncOtaNow = { viewModel.syncInternalOtaNow(forceFilters = true, silent = false) },
                    onOpenUpdateDialog = { viewModel.openAppUpdateDialog() },
                    onBack = { viewModel.navigateToDestination(BrowserDestination.BROWSER) }
                )

                BrowserDestination.BROWSER -> Unit
            }
        }

        if (destination == BrowserDestination.BROWSER &&
            activeTab.isPrivate &&
            settings.biometricLockPrivateTabs &&
            !biometricUnlocked
        ) {
            BiometricLockOverlay(
                scopeLabel = "Authentifiez-vous pour accéder à vos onglets privés",
                onUnlocked = { viewModel.unlockBiometricSession() },
                onBack = {
                    val publicTab = tabs.firstOrNull { !it.isPrivate && !it.isBackgroundWorkerTab }
                    if (publicTab != null) {
                        viewModel.switchToTab(publicTab.id)
                    } else {
                        viewModel.createNewTab(isPrivate = false)
                    }
                }
            )
        }
    }
}
