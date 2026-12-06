package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.speech.RecognizerIntent
import android.util.Rational
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.HideSource
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.local.AddressBarPosition
import com.example.data.local.BookmarkEntity
import com.example.data.local.BrowserSettings
import com.example.data.local.ExtensionEntity
import com.example.data.local.OfflinePageEntity
import com.example.data.local.SavedCredentialEntity
import com.example.engine.BrowserTabState
import com.example.engine.ExtensionManager
import com.example.engine.FindInPageState
import com.example.engine.PendingCredentialSave
import com.example.engine.SystemResourceSnapshot
import com.example.ui.BrowserDestination
import com.example.ui.BrowserViewModel
import com.example.ui.SearchSuggestion
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.buildStealthPrivateColorScheme

@Composable
fun BrowserMainShell(
    viewModel: BrowserViewModel,
    tabs: List<BrowserTabState>,
    activeTab: BrowserTabState,
    destination: BrowserDestination,
    settings: BrowserSettings,
    bookmarks: List<BookmarkEntity>,
    extensions: List<ExtensionEntity>,
    offlinePages: List<OfflinePageEntity>,
    savedCredentials: List<SavedCredentialEntity>,
    resourceSnapshot: SystemResourceSnapshot,
    statusBanner: String?,
    isInPipMode: Boolean = false,
    triggerVoiceSearch: Boolean = false,
    onConsumeVoiceTrigger: () -> Unit = {},
    onOpenAuthForSync: () -> Unit,
    onSignOut: () -> Unit,
    contentForSecondaryDestination: @Composable (BrowserDestination) -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusBanner) {
        if (statusBanner != null) {
            snackbarHostState.showSnackbar(statusBanner)
            viewModel.clearStatusBanner()
        }
    }

    val isImmersiveFullscreen by viewModel.isImmersiveFullscreen.collectAsStateWithLifecycle()
    val updateCheckState by viewModel.updateCheckState.collectAsStateWithLifecycle()
    val otaSyncState by viewModel.otaSyncState.collectAsStateWithLifecycle()
    val otaPreviewState by viewModel.otaPreviewState.collectAsStateWithLifecycle()
    val showUpdateDialog by viewModel.showUpdateDialog.collectAsStateWithLifecycle()
    val backgroundWorkerViews by viewModel.extensionManager.backgroundWebViewsFlow.collectAsStateWithLifecycle()
    val backgroundWorkerTabs = remember(tabs, activeTab.id) {
        tabs.filter { it.isBackgroundWorkerTab && it.id != activeTab.id }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Attached invisible host for MV3 extension background service worker WebViews
        AndroidView(
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    visibility = android.view.View.INVISIBLE
                }
            },
            update = { container ->
                val targetSet = backgroundWorkerViews.toSet()
                for (i in container.childCount - 1 downTo 0) {
                    val child = container.getChildAt(i)
                    if (child !in targetSet) container.removeViewAt(i)
                }
                backgroundWorkerViews.forEach { wv ->
                    if (wv.parent !== container) {
                        (wv.parent as? ViewGroup)?.removeView(wv)
                        container.addView(
                            wv,
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        )
                    }
                    wv.onResume()
                }
            },
            modifier = Modifier.size(1.dp)
        )

        // Attached invisible mobile-viewport host for active extension background tabs (enables DOM layout / offsetParent)
        if (backgroundWorkerTabs.isNotEmpty()) {
            AndroidView(
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        visibility = android.view.View.INVISIBLE
                    }
                },
                update = { container ->
                    val desiredWebViews = backgroundWorkerTabs.map { bgTab ->
                        viewModel.tabManager.getOrCreateWebView(bgTab)
                    }
                    val desiredSet = desiredWebViews.toSet()
                    for (i in container.childCount - 1 downTo 0) {
                        val child = container.getChildAt(i)
                        if (child !in desiredSet) container.removeViewAt(i)
                    }
                    desiredWebViews.forEach { wv ->
                        if (wv.parent !== container) {
                            (wv.parent as? ViewGroup)?.removeView(wv)
                            container.addView(
                                wv,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            )
                        }
                        wv.onResume()
                    }
                },
                modifier = Modifier.size(width = 390.dp, height = 780.dp)
            )
        }

        val isExpanded = maxWidth >= 840.dp
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.navigationBarsPadding()
                )
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (isExpanded && !isImmersiveFullscreen && !isInPipMode) {
                    BrowserNavigationRail(
                        destination = destination,
                        tabsCount = tabs.size,
                        extensionsCount = extensions.count { it.enabled },
                        onSelect = { viewModel.navigateToDestination(it) }
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    // #21 AnimatedContent transitions between browser viewport & secondary panels
                    AnimatedContent(
                        targetState = destination,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "browser_destination_transition"
                    ) { targetDest ->
                        if (targetDest == BrowserDestination.BROWSER) {
                            BrowserViewport(
                                viewModel = viewModel,
                                activeTab = activeTab,
                                tabsCount = tabs.size,
                                settings = settings,
                                bookmarks = bookmarks,
                                extensions = extensions,
                                offlinePages = offlinePages,
                                savedCredentials = savedCredentials,
                                resourceSnapshot = resourceSnapshot,
                                isImmersiveFullscreen = isImmersiveFullscreen,
                                isInPipMode = isInPipMode,
                                applyBottomNavPadding = !isExpanded || settings.addressBarPosition == AddressBarPosition.BOTTOM,
                                triggerVoiceSearch = triggerVoiceSearch,
                                onConsumeVoiceTrigger = onConsumeVoiceTrigger,
                                onOpenAuthForSync = onOpenAuthForSync
                            )
                        } else {
                            contentForSecondaryDestination(targetDest)
                        }
                    }
                }
            }
        }
    }

    if (showUpdateDialog) {
        AppUpdateDialog(
            currentVersionName = BuildConfig.VERSION_NAME,
            currentVersionCode = BuildConfig.VERSION_CODE,
            otaContentVersion = settings.otaContentVersion,
            otaContentVersionName = settings.otaContentVersionName,
            otaLastSyncSummary = settings.otaLastSyncSummary,
            otaAutoSyncEnabled = settings.otaAutoSyncEnabled,
            otaSyncState = otaSyncState,
            otaPreviewState = otaPreviewState,
            updateState = updateCheckState,
            manifestUrl = settings.updateManifestUrl,
            onSaveManifestUrl = { viewModel.setUpdateManifestUrl(it) },
            onToggleOtaAutoSync = { viewModel.setOtaAutoSyncEnabled(it) },
            onPreviewOtaNow = { url -> viewModel.previewInternalOtaNow(url) },
            onSyncOtaNow = { url -> viewModel.syncInternalOtaNow(url, forceFilters = true, silent = false) },
            onCheckNow = { url -> viewModel.checkForAppUpdates(url) },
            onOpenStoreUpdate = { meta -> viewModel.launchAppUpdate(meta, preferStore = false) },
            onOpenReleasePage = { meta -> viewModel.launchAppUpdate(meta.copy(apkDownloadUrl = ""), preferStore = false) },
            onDismiss = { viewModel.closeAppUpdateDialog() }
        )
    }
}

@Composable
private fun BrowserNavigationRail(
    destination: BrowserDestination,
    tabsCount: Int,
    extensionsCount: Int,
    onSelect: (BrowserDestination) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    NavigationRail(
        modifier = Modifier.statusBarsPadding().navigationBarsPadding(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Spacer(modifier = Modifier.height(6.dp))
        NavigationRailItem(
            selected = destination == BrowserDestination.BROWSER,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(BrowserDestination.BROWSER)
            },
            icon = { Icon(if (destination == BrowserDestination.BROWSER) Icons.Filled.Public else Icons.Outlined.Public, "Navigateur") },
            label = { Text("Web") },
            modifier = Modifier.testTag("rail_browser")
        )
        NavigationRailItem(
            selected = destination == BrowserDestination.TABS,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(BrowserDestination.TABS)
            },
            icon = {
                BadgedBox(badge = { Badge { Text("$tabsCount") } }) {
                    Icon(if (destination == BrowserDestination.TABS) Icons.Filled.Tab else Icons.Outlined.Tab, "Onglets")
                }
            },
            label = { Text("Onglets") },
            modifier = Modifier.testTag("rail_tabs")
        )
        NavigationRailItem(
            selected = destination == BrowserDestination.EXTENSIONS,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(BrowserDestination.EXTENSIONS)
            },
            icon = {
                BadgedBox(badge = { if (extensionsCount > 0) Badge { Text("$extensionsCount") } }) {
                    Icon(if (destination == BrowserDestination.EXTENSIONS) Icons.Filled.Extension else Icons.Outlined.Extension, "Extensions")
                }
            },
            label = { Text("Ext.") },
            modifier = Modifier.testTag("rail_extensions")
        )
        NavigationRailItem(
            selected = destination == BrowserDestination.BOOKMARKS_HISTORY,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(BrowserDestination.BOOKMARKS_HISTORY)
            },
            icon = { Icon(if (destination == BrowserDestination.BOOKMARKS_HISTORY) Icons.Filled.Bookmarks else Icons.Outlined.Bookmarks, "Favoris") },
            label = { Text("Favoris") },
            modifier = Modifier.testTag("rail_bookmarks")
        )
        NavigationRailItem(
            selected = destination == BrowserDestination.PASSWORDS,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(BrowserDestination.PASSWORDS)
            },
            icon = { Icon(if (destination == BrowserDestination.PASSWORDS) Icons.Filled.Key else Icons.Outlined.Key, "Mots de passe") },
            label = { Text("Clés") },
            modifier = Modifier.testTag("rail_passwords")
        )
        NavigationRailItem(
            selected = destination == BrowserDestination.DOWNLOADS,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(BrowserDestination.DOWNLOADS)
            },
            icon = { Icon(if (destination == BrowserDestination.DOWNLOADS) Icons.Filled.Download else Icons.Outlined.Download, "Téléchargements") },
            label = { Text("Fichiers") },
            modifier = Modifier.testTag("rail_downloads")
        )
        NavigationRailItem(
            selected = destination == BrowserDestination.OFFLINE_VAULT,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(BrowserDestination.OFFLINE_VAULT)
            },
            icon = { Icon(if (destination == BrowserDestination.OFFLINE_VAULT) Icons.Filled.CloudOff else Icons.Outlined.CloudOff, "Hors ligne") },
            label = { Text("Hors ligne") },
            modifier = Modifier.testTag("rail_offline")
        )
        NavigationRailItem(
            selected = destination == BrowserDestination.RSS_READER,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(BrowserDestination.RSS_READER)
            },
            icon = { Icon(Icons.Filled.RssFeed, "Flux RSS") },
            label = { Text("RSS") },
            modifier = Modifier.testTag("rail_rss")
        )
        NavigationRailItem(
            selected = destination == BrowserDestination.SETTINGS,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(BrowserDestination.SETTINGS)
            },
            icon = { Icon(if (destination == BrowserDestination.SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings, "Paramètres") },
            label = { Text("Réglages") },
            modifier = Modifier.testTag("rail_settings")
        )
        NavigationRailItem(
            selected = destination == BrowserDestination.ABOUT,
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(BrowserDestination.ABOUT)
            },
            icon = { Icon(if (destination == BrowserDestination.ABOUT) Icons.Filled.Info else Icons.Outlined.Info, "À propos") },
            label = { Text("À propos") },
            modifier = Modifier.testTag("rail_about")
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrowserViewport(
    viewModel: BrowserViewModel,
    activeTab: BrowserTabState,
    tabsCount: Int,
    settings: BrowserSettings,
    bookmarks: List<BookmarkEntity>,
    extensions: List<ExtensionEntity>,
    offlinePages: List<OfflinePageEntity>,
    savedCredentials: List<SavedCredentialEntity>,
    resourceSnapshot: SystemResourceSnapshot,
    isImmersiveFullscreen: Boolean,
    isInPipMode: Boolean = false,
    applyBottomNavPadding: Boolean,
    triggerVoiceSearch: Boolean,
    onConsumeVoiceTrigger: () -> Unit,
    onOpenAuthForSync: () -> Unit
) {
    val hideChrome = isImmersiveFullscreen || isInPipMode
    val context = LocalContext.current
    val activity = context as? Activity
    val haptics = LocalHapticFeedback.current

    val activeSidePanelExt by viewModel.activeSidePanelExtension.collectAsStateWithLifecycle()
    val devToolsVisible by viewModel.devToolsVisible.collectAsStateWithLifecycle()
    val networkLogs by viewModel.networkLogs.collectAsStateWithLifecycle()
    val consoleLogs by viewModel.consoleLogs.collectAsStateWithLifecycle()
    val domAnalysis by viewModel.domAnalysis.collectAsStateWithLifecycle()
    val cssThemeAnalysis by viewModel.cssThemeAnalysis.collectAsStateWithLifecycle()
    val storageAnalysis by viewModel.storageAnalysis.collectAsStateWithLifecycle()
    val seoAudit by viewModel.seoAudit.collectAsStateWithLifecycle()
    val linksMedia by viewModel.linksMedia.collectAsStateWithLifecycle()
    val domOutlinesEnabled by viewModel.domOutlinesEnabled.collectAsStateWithLifecycle()
    val networkThrottleProfile by viewModel.networkThrottleProfile.collectAsStateWithLifecycle()
    val selectedDomNode by viewModel.selectedDomNode.collectAsStateWithLifecycle()
    val webVitalsReport by viewModel.webVitalsReport.collectAsStateWithLifecycle()
    val pendingSaveCredential by viewModel.pendingSaveCredential.collectAsStateWithLifecycle()
    val findInPageState by viewModel.findInPageState.collectAsStateWithLifecycle()
    val readerArticle by viewModel.readerArticle.collectAsStateWithLifecycle()
    val allReaderHighlights by viewModel.allReaderHighlights.collectAsStateWithLifecycle()
    val toolboxVisible by viewModel.toolboxVisible.collectAsStateWithLifecycle()
    val sslInspection by viewModel.sslInspection.collectAsStateWithLifecycle()
    val eyedropperBitmap by viewModel.eyedropperBitmap.collectAsStateWithLifecycle()
    val pomodoroState by viewModel.pomodoroState.collectAsStateWithLifecycle()
    val fullscreenVideoView by viewModel.fullscreenVideoView.collectAsStateWithLifecycle()
    val isInstallingExtension by viewModel.isInstallingExtension.collectAsStateWithLifecycle()
    val pendingExtensionConsent by viewModel.pendingExtensionConsent.collectAsStateWithLifecycle()
    val pendingDuplicateDownload by viewModel.pendingDuplicateDownload.collectAsStateWithLifecycle()
    val elementPickerActive by viewModel.elementPickerActive.collectAsStateWithLifecycle()
    val showQrScanner by viewModel.showQrScanner.collectAsStateWithLifecycle()
    val liveSearchSuggestions by viewModel.liveSearchSuggestions.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val contextMenus by viewModel.contextMenus.collectAsStateWithLifecycle()
    val incomingSharedTabs by viewModel.incomingSharedTabs.collectAsStateWithLifecycle()
    val domainFirewallRules by viewModel.domainFirewallRules.collectAsStateWithLifecycle()
    val rssFeeds by viewModel.rssFeeds.collectAsStateWithLifecycle()

    // #32 Voice Search Launcher
    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                viewModel.openUrlInActiveTab(spoken)
            }
        }
    }

    val launchVoiceInput: () -> Unit = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Recherche vocale Kestrel")
        }
        val launched = runCatching { voiceLauncher.launch(intent) }.isSuccess
        if (!launched) {
            viewModel.showStatus("Reconnaissance vocale indisponible sur cet appareil.")
        }
    }

    LaunchedEffect(triggerVoiceSearch) {
        if (triggerVoiceSearch) {
            onConsumeVoiceTrigger()
            launchVoiceInput()
        }
    }

    // #19 POST_NOTIFICATIONS runtime flow on Android 13+ for Foreground Audio Playback
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setBackgroundAudioEnabled(true)
            viewModel.startBackgroundAudioForActiveTab()
        } else {
            viewModel.showStatus("Permission de notification refusée pour le lecteur audio.")
        }
    }

    val requestBackgroundAudioWithPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (permGranted) {
                viewModel.setBackgroundAudioEnabled(true)
                viewModel.startBackgroundAudioForActiveTab()
            } else {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            viewModel.setBackgroundAudioEnabled(true)
            viewModel.startBackgroundAudioForActiveTab()
        }
    }

    val chromeStoreExtId = remember(activeTab.url) {
        ExtensionManager.extractChromeStoreExtensionId(activeTab.url)
    }
    val installedChromeStoreExt = remember(chromeStoreExtId, extensions) {
        if (chromeStoreExtId == null) null
        else extensions.firstOrNull { it.id == chromeStoreExtId }
    }

    val isBookmarked = remember(activeTab.url, bookmarks) {
        bookmarks.any { it.url == activeTab.url }
    }
    val enabledExtensions = remember(extensions) { extensions.filter { it.enabled } }
    var popupExtension by remember { mutableStateOf<ExtensionEntity?>(null) }

    val currentHost = remember(activeTab.url) {
        runCatching { Uri.parse(activeTab.url).host?.lowercase() ?: "" }.getOrDefault("")
    }
    val matchingCreds = remember(currentHost, savedCredentials) {
        if (currentHost.isBlank()) emptyList()
        else savedCredentials.filter {
            !it.neverSave && (currentHost == it.host || currentHost.endsWith(".${it.host}"))
        }
    }
    val isGoogleAuthHost = remember(currentHost, settings.autoConnectGoogleWeb, viewModel.currentUserEmail) {
        settings.autoConnectGoogleWeb &&
            !viewModel.currentUserEmail.isNullOrBlank() &&
            (currentHost.contains("accounts.google.") || currentHost.contains("mail.google."))
    }
    var dismissedAutofillForKey by remember(activeTab.id, currentHost) { mutableStateOf(false) }

    val omniboxBar: @Composable () -> Unit = {
        OmniboxToolbar(
            activeTab = activeTab,
            tabsCount = tabsCount,
            enabledExtensionsCount = enabledExtensions.size,
            savedPasswordsCount = savedCredentials.size,
            isBookmarked = isBookmarked,
            devToolsVisible = devToolsVisible,
            settings = settings,
            extensions = enabledExtensions,
            liveSuggestionsTrigger = liveSearchSuggestions,
            buildSuggestions = { viewModel.buildSearchSuggestions(it) },
            onQueryTextChanged = { viewModel.refreshLiveSearchSuggestions(it) },
            onVoiceSearch = launchVoiceInput,
            onOpenQrScanner = { viewModel.openQrScanner() },
            onSubmitUrl = { viewModel.openUrlInActiveTab(it) },
            onGoogleCategorySearch = { q, tbm -> viewModel.openGoogleSearch(q, tbm) },
            onInspectSsl = { viewModel.inspectCurrentSslCertificate() },
            onBack = { viewModel.goBack() },
            onForward = { viewModel.goForward() },
            onReloadOrStop = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.reloadOrStop()
            },
            onHome = { viewModel.openUrlInActiveTab("kestrel://start") },
            onOpenTabs = { viewModel.navigateToDestination(BrowserDestination.TABS) },
            onOpenExtensions = { viewModel.navigateToDestination(BrowserDestination.EXTENSIONS) },
            onOpenToolbox = { viewModel.openToolbox() },
            onOpenReader = { viewModel.openReaderMode(false) },
            onToggleDesktopMode = { viewModel.toggleDesktopModeForActiveTab() },
            onToggleFindInPage = { viewModel.toggleFindInPage() },
            onExportPdf = { activity?.let { viewModel.exportActivePageToPdf(it) } },
            onSharePage = { viewModel.shareCurrentPage(context) },
            onOpenDownloads = { viewModel.navigateToDestination(BrowserDestination.DOWNLOADS) },
            onToggleBookmark = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.toggleBookmarkForCurrentTab()
            },
            onSaveOffline = { viewModel.saveCurrentPageOffline() },
            onToggleAdBlock = { viewModel.setAdBlockEnabled(!settings.adBlockEnabled) },
            onToggleOfflineMode = { viewModel.setOfflineStrictMode(!settings.offlineStrictMode) },
            onToggleDevTools = { viewModel.toggleDevTools() },
            onOpenUpdateDialog = { viewModel.openAppUpdateDialog() },
            onNewTab = { viewModel.createNewTab(isPrivate = false) },
            onNewPrivateTab = { viewModel.createNewTab(isPrivate = true) },
            onOpenBookmarksHistory = { viewModel.navigateToDestination(BrowserDestination.BOOKMARKS_HISTORY) },
            onAddToReadingList = { viewModel.addCurrentTabToReadingList() },
            onOpenRssReader = { viewModel.navigateToDestination(BrowserDestination.RSS_READER) },
            onSwitchAdjacentTab = { delta -> viewModel.switchToAdjacentTab(delta) },
            onOpenOfflineVault = { viewModel.navigateToDestination(BrowserDestination.OFFLINE_VAULT) },
            onOpenPasswords = { viewModel.navigateToDestination(BrowserDestination.PASSWORDS) },
            onOpenSettings = { viewModel.navigateToDestination(BrowserDestination.SETTINGS) },
            onOpenAbout = { viewModel.navigateToDestination(BrowserDestination.ABOUT) },
            onTriggerExtensionPopup = { ext -> popupExtension = ext },
            onOpenExtensionSidePanel = { ext -> viewModel.openExtensionSidePanel(ext) }
        )
    }

    val extensionQuickStrip: @Composable () -> Unit = {
        if ((enabledExtensions.isNotEmpty() || contextMenus.isNotEmpty()) && activeTab.url != "kestrel://start") {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (settings.glassBarsEnabled) {
                            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.86f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        }
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(enabledExtensions, key = { it.id }) { ext ->
                    val isDocked = activeSidePanelExt?.id == ext.id
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isDocked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { popupExtension = ext }.padding(vertical = 4.dp, horizontal = 2.dp)
                            ) {
                                Icon(Icons.Filled.Extension, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(ext.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(
                                onClick = {
                                    if (isDocked) viewModel.closeExtensionSidePanel() else viewModel.openExtensionSidePanel(ext)
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Filled.ViewSidebar,
                                    contentDescription = "Panneau latéral ${ext.name}",
                                    modifier = Modifier.size(15.dp),
                                    tint = if (isDocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                // #3 Context Menus actions registered by installed MV3 extensions
                items(contextMenus, key = { "${it.extensionId}:${it.menuId}" }) { menu ->
                    AssistChip(
                        onClick = { viewModel.triggerExtensionContextMenu(menu) },
                        label = { Text(menu.title, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                        modifier = Modifier.testTag("ext_ctx_chip_${menu.menuId}")
                    )
                }
            }
        }
    }

    val viewportContent: @Composable () -> Unit = {
        val baseBarColor = MaterialTheme.colorScheme.background
        val tintedTarget = if (
            settings.dynamicSiteTintEnabled &&
            !activeTab.isPrivate &&
            activeTab.themeColorArgb != null &&
            activeTab.url != "kestrel://start"
        ) {
            lerp(baseBarColor, Color(activeTab.themeColorArgb), 0.18f)
        } else {
            baseBarColor
        }
        val chromeBgColor = if (settings.glassBarsEnabled) tintedTarget.copy(alpha = 0.88f) else tintedTarget

        Column(modifier = Modifier.fillMaxSize()) {
            if (!hideChrome) {
                if (settings.addressBarPosition == AddressBarPosition.TOP) {
                    Surface(
                        tonalElevation = 0.dp,
                        color = chromeBgColor,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.statusBarsPadding()) {
                            omniboxBar()
                            extensionQuickStrip()
                            AnimatedVisibility(visible = activeTab.isLoading) {
                                LinearProgressIndicator(
                                    progress = { (activeTab.progress.coerceIn(5, 100)) / 100f },
                                    trackColor = Color.Transparent,
                                    modifier = Modifier.fillMaxWidth().height(2.dp)
                                )
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.statusBarsPadding())
                }
            }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val hasSplitPanel = activeSidePanelExt != null || devToolsVisible

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val sideBySide = maxWidth >= 700.dp

                val mainWebContent: @Composable (Modifier) -> Unit = { mod ->
                    Box(modifier = mod) {
                        if (activeTab.url == "kestrel://start" && activeTab.offlineHtmlOverride == null) {
                            StartPageContent(
                                settings = settings,
                                bookmarks = bookmarks,
                                offlinePages = offlinePages,
                                profiles = profiles,
                                activeProfileId = settings.activeProfileId,
                                faviconService = viewModel.faviconService,
                                extensionsCount = enabledExtensions.size,
                                savedPasswordsCount = savedCredentials.size,
                                resourceSnapshot = resourceSnapshot,
                                isPrivateTab = activeTab.isPrivate,
                                currentUserEmail = viewModel.currentUserEmail,
                                currentUserName = viewModel.currentUserName,
                                onSelectProfile = { viewModel.selectProfile(it) },
                                onSearchOrNavigate = { viewModel.openUrlInActiveTab(it) },
                                onAddSpeedDial = { t, u -> viewModel.addSpeedDialShortcut(t, u) },
                                onRemoveSpeedDial = { viewModel.removeSpeedDialShortcut(it) },
                                onOpenToolbox = { viewModel.openToolbox() },
                                onOpenExtensions = { viewModel.navigateToDestination(BrowserDestination.EXTENSIONS) },
                                onOpenOfflineVault = { viewModel.navigateToDestination(BrowserDestination.OFFLINE_VAULT) },
                                onOpenOfflinePage = { viewModel.openOfflinePage(it) },
                                onOpenBookmarks = { viewModel.navigateToDestination(BrowserDestination.BOOKMARKS_HISTORY) },
                                onOpenPasswords = { viewModel.navigateToDestination(BrowserDestination.PASSWORDS) },
                                onOpenDownloads = { viewModel.navigateToDestination(BrowserDestination.DOWNLOADS) },
                                onOpenDevTools = { viewModel.toggleDevTools() },
                                onOpenAbout = { viewModel.navigateToDestination(BrowserDestination.ABOUT) },
                                onOpenAuthForSync = onOpenAuthForSync
                            )
                        } else {
                            // #29 Pull-to-Refresh wrapper around WebView
                            PullToRefreshBox(
                                isRefreshing = activeTab.isLoading,
                                onRefresh = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.reloadOrStop()
                                },
                                modifier = Modifier.fillMaxSize()
                            ) {
                                key(activeTab.id) {
                                    AndroidView(
                                        factory = { _ ->
                                            val wv = viewModel.tabManager.getOrCreateWebView(activeTab)
                                            val container = FrameLayout(wv.context)
                                            (wv.parent as? ViewGroup)?.removeView(wv)
                                            container.addView(
                                                wv,
                                                FrameLayout.LayoutParams(
                                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                                    ViewGroup.LayoutParams.MATCH_PARENT
                                                )
                                            )
                                            container
                                        },
                                        update = { container ->
                                            val wv = viewModel.tabManager.getOrCreateWebView(activeTab)
                                            if (wv.parent !== container) {
                                                (wv.parent as? ViewGroup)?.removeView(wv)
                                                container.removeAllViews()
                                                container.addView(
                                                    wv,
                                                    FrameLayout.LayoutParams(
                                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                                        ViewGroup.LayoutParams.MATCH_PARENT
                                                    )
                                                )
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }

                        // Stacked non-blocking top status banners inside the web viewport
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // #58 Anti-phishing alert banner
                            val phishing = activeTab.phishingWarning
                            if (!hideChrome && phishing != null && phishing.isSuspicious) {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("phishing_warning_banner")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = phishing.reasonFr,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        TextButton(onClick = { viewModel.inspectCurrentSslCertificate() }) {
                                            Text("Détails")
                                        }
                                    }
                                }
                            }

                            // #52 Element Picker active banner
                            if (elementPickerActive) {
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("element_picker_banner")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Filled.HideSource, null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = "Sélecteur actif — touchez une pub/élément à masquer",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = { viewModel.cancelElementPicker() }) {
                                            Text("Annuler")
                                        }
                                    }
                                }
                            }

                            // #40 French in-page translation banner
                            if (!hideChrome && activeTab.isTranslatedToFrench) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("translation_active_banner")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Filled.Translate, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = "Page traduite en français",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = { viewModel.restoreOriginalPageLanguage() }) {
                                            Text("Original")
                                        }
                                    }
                                }
                            }

                            // #88 Incoming cross-device shared tab banner
                            val firstShared = incomingSharedTabs.firstOrNull()
                            if (!hideChrome && firstShared != null) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("incoming_shared_tab_banner")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Filled.Devices, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = "${firstShared.senderDevice} : ${firstShared.title}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = { viewModel.openSharedTab(firstShared) }) {
                                            Text("Ouvrir")
                                        }
                                        IconButton(onClick = { viewModel.dismissSharedTab(firstShared) }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Filled.Close, "Ignorer", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }

                            // #4 Discovered RSS/Atom feed subscription banner
                            val discoveredFeedUrl = activeTab.discoveredRssFeedUrl
                            val alreadySubscribedRss = !discoveredFeedUrl.isNullOrBlank() &&
                                rssFeeds.any { it.feedUrl.equals(discoveredFeedUrl, ignoreCase = true) }
                            if (!hideChrome && !discoveredFeedUrl.isNullOrBlank() && !alreadySubscribedRss) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("discovered_rss_banner")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Filled.RssFeed, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = "Flux RSS/Atom détecté sur ce site",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = { viewModel.subscribeRssFeed(discoveredFeedUrl) },
                                            modifier = Modifier.testTag("rss_banner_subscribe_btn")
                                        ) {
                                            Text("S'abonner")
                                        }
                                        TextButton(
                                            onClick = { viewModel.navigateToDestination(BrowserDestination.RSS_READER) },
                                            modifier = Modifier.testTag("rss_banner_open_btn")
                                        ) {
                                            Text("Lecteur")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val secondarySplitContent: @Composable (Modifier) -> Unit = { mod ->
                    val dockedExt = activeSidePanelExt
                    if (dockedExt != null) {
                        DockedExtensionSidePanel(
                            extension = dockedExt,
                            extensionManager = viewModel.extensionManager,
                            activeTabId = activeTab.id,
                            activeTabUrl = activeTab.url,
                            activeTabTitle = activeTab.title,
                            loadHtml = { viewModel.loadExtensionPopupHtml(dockedExt, preferSidePanel = true) },
                            onRelayMessageToActiveTab = { extId, payload -> viewModel.relayExtensionMessageToActiveTab(extId, payload) },
                            onExecuteFilesInActiveTab = { extId, files -> viewModel.executeExtensionFilesInActiveTab(extId, files) },
                            onOpenTabUrl = { viewModel.openUrlInActiveTab(it) },
                            onDownloadUrl = { url, filename -> viewModel.downloadFromExtensionPanel(url, filename) },
                            onDownloadMediaWithMode = { url, filename, mode ->
                                viewModel.downloadFromExtensionPanelWithMode(url, filename, mode)
                            },
                            onInspectM3u8VariantsJson = { m3u8Url -> viewModel.inspectM3u8VariantsJson(m3u8Url) },
                            onPopOut = {
                                viewModel.closeExtensionSidePanel()
                                popupExtension = dockedExt
                            },
                            onClose = { viewModel.closeExtensionSidePanel() },
                            modifier = mod
                        )
                    } else if (devToolsVisible) {
                        DevToolsPanel(
                            domAnalysis = domAnalysis,
                            cssThemeAnalysis = cssThemeAnalysis,
                            storageAnalysis = storageAnalysis,
                            seoAudit = seoAudit,
                            linksMedia = linksMedia,
                            networkLogs = networkLogs,
                            consoleLogs = consoleLogs,
                            domOutlinesEnabled = domOutlinesEnabled,
                            isDesignMode = activeTab.isDesignMode,
                            networkThrottleProfile = networkThrottleProfile,
                            selectedDomNode = selectedDomNode,
                            webVitals = webVitalsReport,
                            onRefresh = { viewModel.refreshDevToolsAnalysis() },
                            onToggleOutlines = { viewModel.toggleDomOutlines() },
                            onRunConsoleJs = { viewModel.runDevToolsConsole(it) },
                            onClearLogs = { viewModel.clearDevToolsLogs() },
                            onRemoveStorageKey = { kind, key -> viewModel.removeWebStorageEntry(kind, key) },
                            onToggleDesignMode = { viewModel.toggleDesignModeActiveTab() },
                            onHighlightA11y = { viewModel.highlightAccessibilityIssues() },
                            onInjectCustomCss = { viewModel.injectLiveCustomCss(it) },
                            onExportAuditJson = { viewModel.exportDevToolsAuditJson() },
                            onSetNetworkThrottle = { viewModel.setNetworkThrottleProfile(it) },
                            onExportHar = { viewModel.exportHarToUri(it) },
                            onStartNodeInspector = { viewModel.startDomNodeInspector() },
                            onMutateInspectedNode = { css, txt, rm -> viewModel.mutateInspectedDomNode(css, txt, rm) },
                            onSetCookie = { name, value -> viewModel.setActiveSiteCookie(name, value) },
                            onCaptureFullPagePng = { viewModel.captureFullPagePng() },
                            onStartEyedropper = { viewModel.startEyedropperActiveTab() },
                            onRefreshWebVitals = { viewModel.refreshWebVitals() },
                            onOpenUrl = { viewModel.openUrlInActiveTab(it) },
                            onShowMessage = { viewModel.showStatus(it) },
                            onClose = { viewModel.closeDevTools() },
                            modifier = mod
                        )
                    }
                }

                if (!hasSplitPanel) {
                    mainWebContent(Modifier.fillMaxSize())
                } else if (sideBySide) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        mainWebContent(Modifier.weight(0.58f).fillMaxHeight())
                        HorizontalDivider(modifier = Modifier.width(1.dp).fillMaxHeight())
                        secondarySplitContent(Modifier.weight(0.42f).fillMaxHeight())
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        mainWebContent(Modifier.weight(0.52f).fillMaxWidth())
                        HorizontalDivider(thickness = 1.dp)
                        secondarySplitContent(Modifier.weight(0.48f).fillMaxWidth())
                    }
                }
            }

            // Find-in-Page Floating Bar
            if (findInPageState.visible) {
                FindInPageOverlayBar(
                    state = findInPageState,
                    onQueryChange = { viewModel.updateFindQuery(it) },
                    onPrev = { viewModel.findNextMatch(false) },
                    onNext = { viewModel.findNextMatch(true) },
                    onClose = { viewModel.closeFindInPage() },
                    modifier = Modifier.align(Alignment.TopCenter).padding(10.dp)
                )
            }

            // Floating Autofill & Gmail Continuity Bar
            if (!hideChrome && !dismissedAutofillForKey && activeTab.url.startsWith("http") && (matchingCreds.isNotEmpty() || isGoogleAuthHost)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f))
                        .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                ) {
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isGoogleAuthHost) {
                            item {
                                AssistChip(
                                    onClick = { viewModel.autofillConnectedGoogleEmail() },
                                    leadingIcon = { Icon(Icons.Filled.Email, null, Modifier.size(16.dp)) },
                                    label = { Text("Continuer avec ${viewModel.currentUserEmail}") },
                                    modifier = Modifier.testTag("gmail_autofill_chip")
                                )
                            }
                        }
                        items(matchingCreds, key = { it.id }) { cred ->
                            AssistChip(
                                onClick = { viewModel.autofillCredential(cred) },
                                leadingIcon = { Icon(Icons.Filled.Key, null, Modifier.size(16.dp)) },
                                label = { Text("Remplir : ${cred.username}") },
                                modifier = Modifier.testTag("autofill_cred_chip_${cred.id}")
                            )
                        }
                    }
                    IconButton(
                        onClick = { dismissedAutofillForKey = true },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("dismiss_autofill_banner_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Masquer la suggestion de mot de passe",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Floating 1-Tap Chrome Web Store Install Bar
            if (!hideChrome && chromeStoreExtId != null) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .testTag("chrome_web_store_install_bar")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Extension,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = installedChromeStoreExt?.name ?: "Extension Chrome Web Store",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (installedChromeStoreExt != null) {
                                    "Installée v${installedChromeStoreExt.version} • Prête"
                                } else {
                                    "ID : ${chromeStoreExtId.take(12)}…"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (installedChromeStoreExt != null) {
                            Button(
                                onClick = { viewModel.openExtensionSidePanel(installedChromeStoreExt) },
                                modifier = Modifier.testTag("cws_open_panel_btn")
                            ) {
                                Text("Ouvrir panneau")
                            }
                        } else {
                            Button(
                                onClick = { viewModel.installExtensionFromChromeStore(activeTab.url) },
                                enabled = !isInstallingExtension,
                                modifier = Modifier.testTag("cws_one_tap_install_btn")
                            ) {
                                if (isInstallingExtension) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Installation…")
                                } else {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Installer")
                                }
                            }
                        }
                    }
                }
            }

            // Password Save Prompt Card
            pendingSaveCredential?.let { pending ->
                PasswordSavePromptCard(
                    pending = pending,
                    onSave = { viewModel.confirmSaveCredential(save = true) },
                    onNever = { viewModel.confirmSaveCredential(save = false, neverForThisSite = true) },
                    onLater = { viewModel.confirmSaveCredential(save = false) },
                    modifier = Modifier.align(Alignment.TopCenter).padding(12.dp)
                )
            }

            // Immersive Fullscreen Exit FAB
            if (isImmersiveFullscreen && !isInPipMode) {
                BackHandler { viewModel.toggleImmersiveFullscreen() }
                FloatingActionButton(
                    onClick = { viewModel.toggleImmersiveFullscreen() },
                    modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp).testTag("exit_fullscreen_fab")
                ) {
                    Icon(Icons.Filled.FullscreenExit, contentDescription = "Quitter le plein écran")
                }
            }
        }

        if (!hideChrome) {
            if (settings.addressBarPosition == AddressBarPosition.BOTTOM) {
                Surface(tonalElevation = 0.dp, color = chromeBgColor, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = if (applyBottomNavPadding) Modifier.navigationBarsPadding() else Modifier) {
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        AnimatedVisibility(visible = activeTab.isLoading) {
                            LinearProgressIndicator(
                                progress = { (activeTab.progress.coerceIn(5, 100)) / 100f },
                                trackColor = Color.Transparent,
                                modifier = Modifier.fillMaxWidth().height(2.dp)
                            )
                        }
                        extensionQuickStrip()
                        omniboxBar()
                    }
                }
            } else if (applyBottomNavPadding) {
                BottomBrowserBar(
                    actionsOrderCsv = settings.toolbarActionsOrderCsv,
                    canGoBack = activeTab.canGoBack,
                    canGoForward = activeTab.canGoForward,
                    tabsCount = tabsCount,
                    enabledExtensionsCount = enabledExtensions.size,
                    containerColor = chromeBgColor,
                    onBack = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.goBack()
                    },
                    onForward = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.goForward()
                    },
                    onHome = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.openUrlInActiveTab("kestrel://start")
                    },
                    onOpenToolbox = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.openToolbox()
                    },
                    onOpenTabs = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.navigateToDestination(BrowserDestination.TABS)
                    },
                    onOpenExtensions = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.navigateToDestination(BrowserDestination.EXTENSIONS)
                    }
                )
            }
        }
    }
    }

    if (activeTab.isPrivate) {
        MaterialTheme(
            colorScheme = buildStealthPrivateColorScheme(),
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes,
            content = viewportContent
        )
    } else {
        viewportContent()
    }

    // #20 HTML5 Video Fullscreen Overlay with Double-Tap Seek & Brightness/Volume Vertical Gestures
    fullscreenVideoView?.let { customView ->
        BackHandler { viewModel.exitVideoFullscreen() }
        var gestureHint by remember { mutableStateOf<String?>(null) }
        var currentBrightness by remember {
            val initial = activity?.window?.attributes?.screenBrightness ?: -1f
            mutableFloatStateOf(if (initial in 0.05f..1f) initial else 0.5f)
        }
        val audioManager = remember(context) {
            context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        }

        LaunchedEffect(gestureHint) {
            if (gestureHint != null) {
                kotlinx.coroutines.delay(1100L)
                gestureHint = null
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { offset ->
                            if (offset.x < size.width / 2f) {
                                viewModel.seekActiveVideo(-10)
                                gestureHint = "-10 sec"
                            } else {
                                viewModel.seekActiveVideo(10)
                                gestureHint = "+10 sec"
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, dragAmount ->
                        change.consume()
                        val h = size.height.coerceAtLeast(1).toFloat()
                        val deltaRatio = -dragAmount / h
                        if (change.position.x < size.width / 2f) {
                            currentBrightness = (currentBrightness + deltaRatio).coerceIn(0.05f, 1.0f)
                            activity?.window?.let { win ->
                                val attrs = win.attributes
                                attrs.screenBrightness = currentBrightness
                                win.attributes = attrs
                            }
                            gestureHint = "Luminosité ${(currentBrightness * 100).toInt()}%"
                        } else if (audioManager != null) {
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            if (dragAmount < -18f && curVol < maxVol) {
                                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
                            } else if (dragAmount > 18f && curVol > 0) {
                                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
                            }
                            val updatedVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            gestureHint = "Volume ${(updatedVol * 100 / maxVol)}%"
                        }
                    }
                }
        ) {
            AndroidView(
                factory = {
                    (customView.parent as? ViewGroup)?.removeView(customView)
                    customView
                },
                modifier = Modifier.fillMaxSize()
            )
            gestureHint?.let { hint ->
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Text(
                        text = hint,
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
            }
            IconButton(
                onClick = { viewModel.exitVideoFullscreen() },
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp)
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Quitter la vidéo plein écran", tint = Color.White)
            }
        }
    }

    // Reader Mode Dialog + TTS Audio + Typography & Highlights (#61, #62)
    readerArticle?.let { article ->
        ReaderModeFullScreenDialog(
            article = article,
            ttsController = viewModel.ttsController,
            initialFontChoice = settings.readerFontChoice,
            initialLineHeightScale = settings.readerLineHeightScale,
            initialColumnMaxDp = settings.readerColumnMaxDp,
            highlights = allReaderHighlights.filter { it.url == article.url },
            onChangeFontChoice = { viewModel.setReaderFontChoice(it) },
            onChangeLineHeight = { viewModel.setReaderLineHeight(it) },
            onChangeColumnMaxDp = { viewModel.setReaderColumnMaxDp(it) },
            onToggleHighlight = { viewModel.toggleReaderHighlight(it) },
            onDismiss = { viewModel.closeReaderMode() }
        )
    }

    // #38 SSL + #58 Phishing + #59 Per-Site Permissions + #52 Visual Element Rules
    sslInspection?.let { ssl ->
        val hostForSheet = runCatching { Uri.parse(ssl.url).host?.lowercase().orEmpty() }.getOrDefault("")
        val permForHost = viewModel.getSitePermissionForHost(hostForSheet)
        val hiddenCount = viewModel.countHiddenElementsForHost(hostForSheet)
        val observedThirdPartyHosts = remember(networkLogs, activeTab.id, hostForSheet) {
            networkLogs
                .filter { it.tabId == activeTab.id && it.host.isNotBlank() && it.host.lowercase() != hostForSheet }
                .map { it.host.lowercase() }
                .distinct()
        }
        SiteSecuritySheetDialog(
            ssl = ssl,
            host = hostForSheet,
            sitePermission = permForHost,
            phishingWarning = activeTab.phishingWarning,
            hiddenElementsCount = hiddenCount,
            observedThirdPartyHosts = observedThirdPartyHosts,
            firewallRules = domainFirewallRules,
            onSetFirewallRule = { thirdHost, scope, action ->
                viewModel.setDomainFirewallRule(thirdHost, scope, action)
            },
            onRemoveFirewallRule = { rule -> viewModel.removeDomainFirewallRule(rule) },
            onUpdatePermission = { viewModel.updateSitePermission(it) },
            onStartElementPicker = { viewModel.startElementPickerActiveTab() },
            onResetHiddenElements = { viewModel.resetHiddenElementsForHost(hostForSheet) },
            onClearSiteData = { viewModel.clearActiveSiteCookiesAndStorage() },
            onDismiss = { viewModel.closeSslInspection() }
        )
    }

    // #68 Eyedropper Color Picker Overlay
    eyedropperBitmap?.let { bmp ->
        EyedropperOverlayDialog(
            bitmap = bmp,
            onCopyHex = { hex -> viewModel.copyEyedropperColor(hex) },
            onDismiss = { viewModel.closeEyedropper() }
        )
    }

    // #33 Live Camera QR Code Scanner
    if (showQrScanner) {
        QrScannerDialog(
            onScanned = { scanned -> viewModel.handleQrScanned(scanned) },
            onDismiss = { viewModel.closeQrScanner() }
        )
    }

    // Extension Permission Consent Dialog
    pendingExtensionConsent?.let { ext ->
        ExtensionPermissionConsentDialog(
            extension = ext,
            onConfirm = { approved -> viewModel.confirmExtensionConsent(ext, approved) }
        )
    }

    // #72 Duplicate Download Resolution Dialog
    pendingDuplicateDownload?.let { dup ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissDuplicateDownload() },
            title = { Text("Fichier déjà téléchargé") },
            text = {
                Text(
                    "Un fichier nommé « ${dup.fileName} » existe déjà dans votre historique. Que souhaitez-vous faire ?"
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.resolveDuplicateDownload(overwrite = false) },
                    modifier = Modifier.testTag("dup_keep_both_btn")
                ) {
                    Text("Garder les deux")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { viewModel.resolveDuplicateDownload(overwrite = true) },
                        modifier = Modifier.testTag("dup_overwrite_btn")
                    ) {
                        Text("Écraser")
                    }
                    TextButton(onClick = { viewModel.dismissDuplicateDownload() }) {
                        Text("Annuler")
                    }
                }
            }
        )
    }

    // 50+ Features Browser Toolbox Sheet
    if (toolboxVisible) {
        BrowserToolboxSheet(
            activeTab = activeTab,
            tabsCount = tabsCount,
            settings = settings,
            pomodoroState = pomodoroState,
            seoAudit = seoAudit,
            resourceSnapshot = resourceSnapshot,
            savedPasswordsCount = savedCredentials.size,
            extensionsCount = enabledExtensions.size,
            onDismiss = { viewModel.closeToolbox() },
            onExecuteCatalogAction = { actionId ->
                when (actionId) {
                    "toggle_desktop" -> viewModel.toggleDesktopModeForActiveTab()
                    "open_reader" -> { viewModel.closeToolbox(); viewModel.openReaderMode(false) }
                    "open_reader_tts" -> { viewModel.closeToolbox(); viewModel.openReaderMode(true) }
                    "find_in_page" -> { viewModel.closeToolbox(); viewModel.toggleFindInPage() }
                    "toggle_fullscreen" -> { viewModel.closeToolbox(); viewModel.toggleImmersiveFullscreen() }
                    "enter_pip" -> {
                        viewModel.closeToolbox()
                        enterPipMode(activity) { viewModel.showStatus(it) }
                    }
                    "background_audio" -> requestBackgroundAudioWithPermission()
                    "element_picker" -> viewModel.startElementPickerActiveTab()
                    "capture_png" -> { viewModel.closeToolbox(); viewModel.captureFullPagePng() }
                    "eyedropper" -> viewModel.startEyedropperActiveTab()
                    "save_mhtml" -> { viewModel.closeToolbox(); viewModel.saveCurrentPageAsMhtml() }
                    "send_tab" -> { viewModel.closeToolbox(); viewModel.sendActiveTabToDevices() }
                    "open_site_security" -> { viewModel.closeToolbox(); viewModel.inspectCurrentSslCertificate() }
                    "toggle_force_dark" -> viewModel.setForceDarkWeb(!settings.forceDarkWeb)
                    "toggle_data_saver" -> viewModel.setDataSaverNoImages(!settings.dataSaverNoImages)
                    "toggle_strip_trackers" -> viewModel.setStripTrackingParams(!settings.stripTrackingParams)
                    "copy_clean_url" -> viewModel.copyCleanActiveUrl()
                    "share_page" -> viewModel.shareCurrentPage(context)
                    "translate_page" -> viewModel.translateCurrentPageToFrench()
                    "export_pdf" -> { viewModel.closeToolbox(); activity?.let { viewModel.exportActivePageToPdf(it) } }
                    "open_downloads" -> viewModel.navigateToDestination(BrowserDestination.DOWNLOADS)
                    "save_offline" -> { viewModel.closeToolbox(); viewModel.saveCurrentPageOffline() }
                    "toggle_mute" -> viewModel.toggleMuteActiveTab()
                    "scroll_top" -> { viewModel.closeToolbox(); viewModel.scrollPageTop() }
                    "scroll_bottom" -> { viewModel.closeToolbox(); viewModel.scrollPageBottom() }
                    "inspect_ssl" -> { viewModel.closeToolbox(); viewModel.inspectCurrentSslCertificate() }
                    "toggle_anti_fp" -> viewModel.setAntiFingerprintEnabled(!settings.antiFingerprintEnabled)
                    "pin_tab" -> viewModel.togglePinTab(activeTab.id)
                    "duplicate_tab" -> viewModel.duplicateTab(activeTab.id)
                    "reopen_closed_tab" -> viewModel.reopenLastClosedTab()
                    "close_other_tabs" -> viewModel.closeOtherTabs()
                    "close_private_tabs" -> viewModel.closeAllPrivateTabs()
                    "open_tabs" -> viewModel.navigateToDestination(BrowserDestination.TABS)
                    "clear_site_cookies" -> viewModel.clearActiveSiteCookiesAndStorage()
                    "open_start" -> viewModel.openUrlInActiveTab("kestrel://start")
                    "open_passwords" -> viewModel.navigateToDestination(BrowserDestination.PASSWORDS)
                    "open_bookmarks" -> viewModel.navigateToDestination(BrowserDestination.BOOKMARKS_HISTORY)
                    "open_devtools", "open_devtools_seo" -> { viewModel.closeToolbox(); viewModel.toggleDevTools() }
                    "highlight_a11y" -> { viewModel.closeToolbox(); viewModel.highlightAccessibilityIssues() }
                    "toggle_design_mode" -> { viewModel.closeToolbox(); viewModel.toggleDesignModeActiveTab() }
                    "export_devtools_json" -> viewModel.exportDevToolsAuditJson()
                    "open_about" -> viewModel.navigateToDestination(BrowserDestination.ABOUT)
                    else -> viewModel.showStatus("Outil prêt dans la Boîte à outils.")
                }
            },
            onToggleDesktopMode = { viewModel.toggleDesktopModeForActiveTab() },
            onSelectUaPreset = { viewModel.setUserAgentPreset(it) },
            onAdjustZoom = { viewModel.adjustActiveTabZoom(it) },
            onOpenReader = { autoSpeak -> viewModel.closeToolbox(); viewModel.openReaderMode(autoSpeak) },
            onToggleFindInPage = { viewModel.closeToolbox(); viewModel.toggleFindInPage() },
            onToggleFullscreen = { viewModel.closeToolbox(); viewModel.toggleImmersiveFullscreen() },
            onEnterPictureInPicture = {
                viewModel.closeToolbox()
                enterPipMode(activity) { viewModel.showStatus(it) }
            },
            onToggleBackgroundAudio = { enable ->
                if (enable) {
                    requestBackgroundAudioWithPermission()
                } else {
                    viewModel.setBackgroundAudioEnabled(false)
                    viewModel.stopBackgroundAudio()
                }
            },
            onStartElementPicker = { viewModel.startElementPickerActiveTab() },
            onCaptureFullPagePng = { viewModel.closeToolbox(); viewModel.captureFullPagePng() },
            onStartEyedropper = { viewModel.startEyedropperActiveTab() },
            onSaveMhtmlArchive = { viewModel.closeToolbox(); viewModel.saveCurrentPageAsMhtml() },
            onSendTabToDevices = { viewModel.closeToolbox(); viewModel.sendActiveTabToDevices() },
            onSetForceDarkWeb = { viewModel.setForceDarkWeb(it) },
            onToggleDarkWebBypassHost = { viewModel.toggleDarkWebBypassForHost(it) },
            onSetDataSaverNoImages = { viewModel.setDataSaverNoImages(it) },
            onToggleMute = { viewModel.toggleMuteActiveTab() },
            onScrollTop = { viewModel.closeToolbox(); viewModel.scrollPageTop() },
            onScrollBottom = { viewModel.closeToolbox(); viewModel.scrollPageBottom() },
            onTranslatePage = { viewModel.translateCurrentPageToFrench() },
            onToggleDesignMode = { viewModel.closeToolbox(); viewModel.toggleDesignModeActiveTab() },
            onPinTab = { viewModel.togglePinTab(activeTab.id) },
            onDuplicateTab = { viewModel.duplicateTab(activeTab.id) },
            onReopenClosedTab = { viewModel.reopenLastClosedTab() },
            onCloseOtherTabs = { viewModel.closeOtherTabs() },
            onClosePrivateTabs = { viewModel.closeAllPrivateTabs() },
            onInspectSsl = { viewModel.closeToolbox(); viewModel.inspectCurrentSslCertificate() },
            onSetAntiFingerprint = { viewModel.setAntiFingerprintEnabled(it) },
            onSetStripTrackers = { viewModel.setStripTrackingParams(it) },
            onClearSiteCookies = { viewModel.clearActiveSiteCookiesAndStorage() },
            onExportPdf = { viewModel.closeToolbox(); activity?.let { viewModel.exportActivePageToPdf(it) } },
            onSharePage = { viewModel.shareCurrentPage(context) },
            onCopyCleanLink = { viewModel.copyCleanActiveUrl() },
            onRefreshSeoAudit = { viewModel.refreshDevToolsAnalysis() },
            onHighlightA11y = { viewModel.closeToolbox(); viewModel.highlightAccessibilityIssues() },
            onInjectCustomCss = { viewModel.injectLiveCustomCss(it) },
            onExportDevToolsJson = { viewModel.exportDevToolsAuditJson() },
            onOpenDevTools = { viewModel.closeToolbox(); viewModel.toggleDevTools() },
            onOpenDownloads = { viewModel.navigateToDestination(BrowserDestination.DOWNLOADS) },
            onTogglePomodoro = { viewModel.togglePomodoroTimer() },
            onResetPomodoro = { viewModel.resetPomodoroTimer(it) },
            onUpdateScratchpad = { viewModel.updateScratchpadNote(it) },
            onSelectSearchEngine = { viewModel.setSearchEngine(it) },
            onShowMessage = { viewModel.showStatus(it) }
        )
    }

    popupExtension?.let { ext ->
        ExtensionPopupDialog(
            extension = ext,
            extensionManager = viewModel.extensionManager,
            activeTabId = activeTab.id,
            activeTabUrl = activeTab.url,
            activeTabTitle = activeTab.title,
            loadPopupHtml = { viewModel.loadExtensionPopupHtml(ext, preferSidePanel = false) },
            onRelayMessageToActiveTab = { extId, payload -> viewModel.relayExtensionMessageToActiveTab(extId, payload) },
            onExecuteFilesInActiveTab = { extId, files -> viewModel.executeExtensionFilesInActiveTab(extId, files) },
            onOpenTabUrl = { viewModel.openUrlInActiveTab(it) },
            onDownloadUrl = { url, filename -> viewModel.downloadFromExtensionPanel(url, filename) },
            onDownloadMediaWithMode = { url, filename, mode ->
                viewModel.downloadFromExtensionPanelWithMode(url, filename, mode)
            },
            onInspectM3u8VariantsJson = { m3u8Url -> viewModel.inspectM3u8VariantsJson(m3u8Url) },
            onDismiss = { popupExtension = null }
        )
    }
}

private fun enterPipMode(activity: Activity?, onStatus: (String) -> Unit) {
    if (activity == null) {
        onStatus("Mode PiP indisponible.")
        return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val ok = runCatching {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            activity.enterPictureInPictureMode(params)
        }.getOrDefault(false)
        if (!ok) onStatus("Impossible d'activer Picture-in-Picture sur cet appareil.")
    } else {
        onStatus("Picture-in-Picture nécessite Android 8.0+.")
    }
}

@Composable
private fun FindInPageOverlayBar(
    state: FindInPageState,
    onQueryChange: (String) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)
    Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.widthIn(max = 520.dp).fillMaxWidth().testTag("find_in_page_bar")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChange,
                placeholder = { Text("Rechercher dans la page…") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (state.totalMatches > 0) "${state.activeMatchIndex}/${state.totalMatches}" else "0",
                style = MaterialTheme.typography.labelMedium,
                fontFamily = JetBrainsMonoFamily
            )
            IconButton(onClick = onPrev) { Icon(Icons.Filled.KeyboardArrowUp, "Précédent") }
            IconButton(onClick = onNext) { Icon(Icons.Filled.KeyboardArrowDown, "Suivant") }
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Fermer") }
        }
    }
}

@Composable
private fun DockedExtensionSidePanel(
    extension: ExtensionEntity,
    extensionManager: ExtensionManager,
    activeTabId: String,
    activeTabUrl: String,
    activeTabTitle: String,
    loadHtml: suspend () -> String,
    onRelayMessageToActiveTab: (String, String) -> Unit,
    onExecuteFilesInActiveTab: (String, List<String>) -> Unit,
    onOpenTabUrl: (String) -> Unit,
    onDownloadUrl: (String, String) -> Unit,
    onDownloadMediaWithMode: (String, String, String) -> Unit,
    onInspectM3u8VariantsJson: suspend (String) -> String,
    onPopOut: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)
    Surface(
        tonalElevation = 5.dp,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier.fillMaxSize().testTag("docked_extension_panel")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Extension, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    extension.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onPopOut) { Icon(Icons.Filled.OpenInNew, "Ouvrir en popup", modifier = Modifier.size(18.dp)) }
                IconButton(onClick = onClose, modifier = Modifier.testTag("close_extension_panel_btn")) {
                    Icon(Icons.Filled.Close, "Fermer le panneau", modifier = Modifier.size(18.dp))
                }
            }
            ExtensionPanelWebView(
                extension = extension,
                extensionManager = extensionManager,
                activeTabId = activeTabId,
                activeTabUrl = activeTabUrl,
                activeTabTitle = activeTabTitle,
                loadHtml = loadHtml,
                onRelayMessageToActiveTab = onRelayMessageToActiveTab,
                onExecuteFilesInActiveTab = onExecuteFilesInActiveTab,
                onOpenTabUrl = onOpenTabUrl,
                onDownloadUrl = onDownloadUrl,
                onDownloadMediaWithMode = onDownloadMediaWithMode,
                onInspectM3u8VariantsJson = onInspectM3u8VariantsJson,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        }
    }
}

@Composable
private fun PasswordSavePromptCard(
    pending: PendingCredentialSave,
    onSave: () -> Unit,
    onNever: () -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.widthIn(max = 520.dp).fillMaxWidth().testTag("password_save_prompt")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Filled.Key, null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text("Enregistrer le mot de passe pour ${pending.host} ?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Identifiant : ${pending.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(
                    onClick = onLater,
                    modifier = Modifier.size(32.dp).testTag("dismiss_save_password_btn")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Fermer", modifier = Modifier.size(18.dp))
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onNever) { Text("Jamais") }
                TextButton(onClick = onLater) { Text("Plus tard") }
                Spacer(Modifier.width(4.dp))
                Button(onClick = onSave, modifier = Modifier.testTag("confirm_save_password_btn")) { Text("Oui, enregistrer") }
            }
        }
    }
}

@Composable
private fun OmniboxToolbar(
    activeTab: BrowserTabState,
    tabsCount: Int,
    enabledExtensionsCount: Int,
    savedPasswordsCount: Int,
    isBookmarked: Boolean,
    devToolsVisible: Boolean,
    settings: BrowserSettings,
    extensions: List<ExtensionEntity>,
    liveSuggestionsTrigger: List<String>,
    buildSuggestions: (String) -> List<SearchSuggestion>,
    onQueryTextChanged: (String) -> Unit,
    onVoiceSearch: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onSubmitUrl: (String) -> Unit,
    onGoogleCategorySearch: (String, String) -> Unit,
    onInspectSsl: () -> Unit,
    onBack: () -> Boolean,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onHome: () -> Unit,
    onOpenTabs: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenToolbox: () -> Unit,
    onOpenReader: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onToggleFindInPage: () -> Unit,
    onExportPdf: () -> Unit,
    onSharePage: () -> Unit,
    onOpenDownloads: () -> Unit,
    onToggleBookmark: () -> Unit,
    onSaveOffline: () -> Unit,
    onToggleAdBlock: () -> Unit,
    onToggleOfflineMode: () -> Unit,
    onToggleDevTools: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onNewTab: () -> Unit,
    onNewPrivateTab: () -> Unit,
    onOpenBookmarksHistory: () -> Unit,
    onAddToReadingList: () -> Unit,
    onOpenRssReader: () -> Unit,
    onSwitchAdjacentTab: (Int) -> Unit,
    onOpenOfflineVault: () -> Unit,
    onOpenPasswords: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onTriggerExtensionPopup: (ExtensionEntity) -> Unit,
    onOpenExtensionSidePanel: (ExtensionEntity) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val haptics = LocalHapticFeedback.current
    var urlInput by remember(activeTab.id, activeTab.url) {
        mutableStateOf(if (activeTab.url == "kestrel://start") "" else activeTab.url)
    }
    var omniboxFocused by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }

    val suggestions = remember(urlInput, omniboxFocused, liveSuggestionsTrigger) {
        if (omniboxFocused && urlInput.isNotBlank()) buildSuggestions(urlInput) else emptyList()
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(settings.cornerStyle.omniboxDp.dp),
                border = BorderStroke(
                    width = if (omniboxFocused) 1.5.dp else 1.dp,
                    color = if (omniboxFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                ),
                color = if (settings.glassBarsEnabled) {
                    MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.86f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .pointerInput(settings.addressBarSwipeTabsEnabled, omniboxFocused) {
                        if (!omniboxFocused) {
                            var dragX = 0f
                            var dragY = 0f
                            var triggered = false
                            detectDragGestures(
                                onDragStart = {
                                    dragX = 0f
                                    dragY = 0f
                                    triggered = false
                                },
                                onDrag = { change, dragAmount ->
                                    dragX += dragAmount.x
                                    dragY += dragAmount.y
                                    if (!triggered) {
                                        val absX = kotlin.math.abs(dragX)
                                        val absY = kotlin.math.abs(dragY)
                                        if (settings.addressBarSwipeTabsEnabled && absX >= 75f && absX > absY * 1.25f) {
                                            triggered = true
                                            change.consume()
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSwitchAdjacentTab(if (dragX > 0f) -1 else 1)
                                        } else if (absY >= 46f && absY > absX * 1.3f) {
                                            triggered = true
                                            change.consume()
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onOpenTabs()
                                        }
                                    }
                                }
                            )
                        }
                    }
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onInspectSsl, modifier = Modifier.size(30.dp).testTag("omnibox_ssl_btn")) {
                        Icon(
                            imageVector = when {
                                activeTab.phishingWarning?.isSuspicious == true -> Icons.Filled.Warning
                                activeTab.isPrivate -> Icons.Filled.VisibilityOff
                                settings.offlineStrictMode -> Icons.Filled.CloudOff
                                activeTab.isSecureHttps -> Icons.Filled.Lock
                                else -> Icons.Filled.Shield
                            },
                            contentDescription = "Inspecter la sécurité et les permissions du site",
                            tint = when {
                                activeTab.phishingWarning?.isSuspicious == true -> MaterialTheme.colorScheme.error
                                settings.offlineStrictMode -> MaterialTheme.colorScheme.tertiary
                                activeTab.isSecureHttps -> MaterialTheme.colorScheme.secondary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (urlInput.isEmpty()) {
                            Text(
                                text = if (settings.offlineStrictMode) "Mode hors ligne strict…" else "Rechercher, calculer ou URL…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = urlInput,
                            onValueChange = { next ->
                                urlInput = next
                                onQueryTextChanged(next)
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = JetBrainsMonoFamily,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    omniboxFocused = false
                                    focusManager.clearFocus()
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSubmitUrl(urlInput)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .onFocusChanged { omniboxFocused = it.isFocused }
                                .testTag("omnibox_input")
                        )
                    }

                    if (urlInput.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                urlInput = ""
                                onQueryTextChanged("")
                                focusRequester.requestFocus()
                            },
                            modifier = Modifier.size(30.dp).testTag("omnibox_clear_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Effacer le lien",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    if (activeTab.adsBlockedInTab > 0) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.padding(end = 2.dp)
                        ) {
                            Text(
                                text = "${activeTab.adsBlockedInTab}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    // #32 Voice search & #33 QR scanner quick icons in Omnibox
                    if ((omniboxFocused || activeTab.url == "kestrel://start") && urlInput.isEmpty()) {
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onVoiceSearch()
                            },
                            modifier = Modifier.size(34.dp).testTag("omnibox_voice_btn")
                        ) {
                            Icon(Icons.Filled.Mic, contentDescription = "Recherche vocale", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenQrScanner()
                            },
                            modifier = Modifier.size(34.dp).testTag("omnibox_qr_btn")
                        ) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scanner un QR Code", modifier = Modifier.size(18.dp))
                        }
                    } else if (!omniboxFocused) {
                        IconButton(onClick = onReloadOrStop, modifier = Modifier.size(34.dp).testTag("reload_button")) {
                            Icon(
                                imageVector = if (activeTab.isLoading) Icons.Filled.Close else Icons.Filled.Refresh,
                                contentDescription = if (activeTab.isLoading) "Arrêter" else "Actualiser",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (settings.addressBarPosition == AddressBarPosition.BOTTOM) {
                IconButton(onClick = onOpenTabs, modifier = Modifier.minimumInteractiveComponentSize().testTag("bottom_tabs_btn")) {
                    BadgedBox(badge = { Badge { Text("$tabsCount") } }) {
                        Icon(Icons.Filled.Tab, contentDescription = "Onglets")
                    }
                }
            }

            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.minimumInteractiveComponentSize().testTag("browser_menu_button")) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Menu du navigateur")
                }

                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Boîte à outils (100+)", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                        leadingIcon = { Icon(Icons.Filled.Build, null, tint = MaterialTheme.colorScheme.primary) },
                        onClick = { menuExpanded = false; onOpenToolbox() }
                    )
                    if (settings.addressBarPosition == AddressBarPosition.BOTTOM) {
                        DropdownMenuItem(
                            text = { Text("Précédent / Accueil") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) },
                            onClick = { menuExpanded = false; if (!onBack()) onHome() }
                        )
                    }
                    DropdownMenuItem(text = { Text("Nouvel onglet") }, leadingIcon = { Icon(Icons.Filled.Add, null) }, onClick = { menuExpanded = false; onNewTab() })
                    DropdownMenuItem(text = { Text("Nouvel onglet privé") }, leadingIcon = { Icon(Icons.Filled.VisibilityOff, null) }, onClick = { menuExpanded = false; onNewPrivateTab() })
                    DropdownMenuItem(
                        text = { Text(if (isBookmarked) "Retirer des favoris" else "Ajouter aux favoris") },
                        leadingIcon = { Icon(if (isBookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, null) },
                        onClick = { menuExpanded = false; onToggleBookmark() }
                    )
                    DropdownMenuItem(text = { Text("Scanner un QR Code") }, leadingIcon = { Icon(Icons.Filled.QrCodeScanner, null) }, onClick = { menuExpanded = false; onOpenQrScanner() })
                    DropdownMenuItem(text = { Text("Mode Lecture & Audio") }, leadingIcon = { Icon(Icons.Filled.MenuBook, null) }, onClick = { menuExpanded = false; onOpenReader() })
                    DropdownMenuItem(text = { Text(if (activeTab.isDesktopMode) "Mode Bureau : ON" else "Mode Bureau (PC)") }, leadingIcon = { Icon(Icons.Filled.DesktopWindows, null) }, onClick = { menuExpanded = false; onToggleDesktopMode() })
                    DropdownMenuItem(text = { Text("Chercher dans la page") }, leadingIcon = { Icon(Icons.Filled.FindInPage, null) }, onClick = { menuExpanded = false; onToggleFindInPage() })
                    DropdownMenuItem(text = { Text("Exporter en PDF") }, leadingIcon = { Icon(Icons.Filled.PictureAsPdf, null) }, onClick = { menuExpanded = false; onExportPdf() })
                    DropdownMenuItem(text = { Text("Partager la page") }, leadingIcon = { Icon(Icons.Filled.Share, null) }, onClick = { menuExpanded = false; onSharePage() })
                    DropdownMenuItem(text = { Text("Sauvegarder hors ligne") }, leadingIcon = { Icon(Icons.Filled.DownloadForOffline, null) }, onClick = { menuExpanded = false; onSaveOffline() })
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(if (devToolsVisible) "Fermer DevTools" else "Outils d'analyse (DevTools)") },
                        leadingIcon = { Icon(Icons.Filled.Code, null) },
                        onClick = { menuExpanded = false; onToggleDevTools() }
                    )
                    DropdownMenuItem(text = { Text("Mots de passe ($savedPasswordsCount)") }, leadingIcon = { Icon(Icons.Filled.Key, null) }, onClick = { menuExpanded = false; onOpenPasswords() })
                    DropdownMenuItem(text = { Text("Téléchargements") }, leadingIcon = { Icon(Icons.Filled.Download, null) }, onClick = { menuExpanded = false; onOpenDownloads() })
                    DropdownMenuItem(text = { Text(if (settings.adBlockEnabled) "Anti-pub : Activé" else "Anti-pub : Désactivé") }, leadingIcon = { Icon(Icons.Filled.Shield, null) }, onClick = { menuExpanded = false; onToggleAdBlock() })
                    DropdownMenuItem(text = { Text(if (settings.offlineStrictMode) "Mode hors ligne strict : ON" else "Mode hors ligne strict : OFF") }, leadingIcon = { Icon(Icons.Filled.CloudOff, null) }, onClick = { menuExpanded = false; onToggleOfflineMode() })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("Extensions Web ($enabledExtensionsCount)") }, leadingIcon = { Icon(Icons.Filled.Extension, null) }, onClick = { menuExpanded = false; onOpenExtensions() })
                    extensions.take(2).forEach { ext ->
                        DropdownMenuItem(
                            text = { Text("Panneau : ${ext.name}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(Icons.Filled.ViewSidebar, null) },
                            onClick = { menuExpanded = false; onOpenExtensionSidePanel(ext) }
                        )
                    }
                    extensions.filter { !it.popupPath.isNullOrBlank() }.take(1).forEach { ext ->
                        DropdownMenuItem(
                            text = { Text("Popup : ${ext.name}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(Icons.Filled.OpenInNew, null) },
                            onClick = { menuExpanded = false; onTriggerExtensionPopup(ext) }
                        )
                    }
                    DropdownMenuItem(text = { Text("Favoris & Historique") }, leadingIcon = { Icon(Icons.Filled.Bookmarks, null) }, onClick = { menuExpanded = false; onOpenBookmarksHistory() })
                    DropdownMenuItem(text = { Text("À lire plus tard") }, leadingIcon = { Icon(Icons.Filled.BookmarkAdded, null) }, onClick = { menuExpanded = false; onAddToReadingList() })
                    DropdownMenuItem(text = { Text("Lecteur RSS / Atom") }, leadingIcon = { Icon(Icons.Filled.RssFeed, null) }, onClick = { menuExpanded = false; onOpenRssReader() })
                    DropdownMenuItem(text = { Text("Pages hors ligne") }, leadingIcon = { Icon(Icons.Filled.DownloadForOffline, null) }, onClick = { menuExpanded = false; onOpenOfflineVault() })
                    DropdownMenuItem(text = { Text("Paramètres & Sync E2EE") }, leadingIcon = { Icon(Icons.Filled.Settings, null) }, onClick = { menuExpanded = false; onOpenSettings() })
                    DropdownMenuItem(text = { Text("Vérifier les mises à jour") }, leadingIcon = { Icon(Icons.Filled.SystemUpdate, null) }, onClick = { menuExpanded = false; onOpenUpdateDialog() })
                    DropdownMenuItem(text = { Text("À propos & Auteur") }, leadingIcon = { Icon(Icons.Filled.Info, null) }, onClick = { menuExpanded = false; onOpenAbout() })
                }
            }
        }

        AnimatedVisibility(visible = suggestions.isNotEmpty()) {
            Card(
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    suggestions.forEach { s ->
                        StartSearchSuggestionRow(suggestion = s) {
                            omniboxFocused = false
                            focusManager.clearFocus()
                            onSubmitUrl(s.targetInput)
                        }
                    }
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item {
                            AssistChip(
                                onClick = {
                                    omniboxFocused = false
                                    focusManager.clearFocus()
                                    onGoogleCategorySearch(urlInput, "")
                                },
                                label = { Text("Tout") }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = {
                                    omniboxFocused = false
                                    focusManager.clearFocus()
                                    onGoogleCategorySearch(urlInput, "isch")
                                },
                                label = { Text("Images") }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = {
                                    omniboxFocused = false
                                    focusManager.clearFocus()
                                    onGoogleCategorySearch(urlInput, "nws")
                                },
                                label = { Text("Actualités") }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = {
                                    omniboxFocused = false
                                    focusManager.clearFocus()
                                    onGoogleCategorySearch(urlInput, "vid")
                                },
                                label = { Text("Vidéos") }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomBrowserBar(
    actionsOrderCsv: String,
    canGoBack: Boolean,
    canGoForward: Boolean,
    tabsCount: Int,
    enabledExtensionsCount: Int,
    containerColor: Color = MaterialTheme.colorScheme.background,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onOpenToolbox: () -> Unit,
    onOpenTabs: () -> Unit,
    onOpenExtensions: () -> Unit
) {
    val defaultOrder = listOf("back", "forward", "home", "toolbox", "extensions", "tabs")
    val orderedActions = remember(actionsOrderCsv) {
        val parsed = actionsOrderCsv.split(',').map { it.trim() }.filter { it in defaultOrder }.distinct()
        if (parsed.size >= 3) parsed else defaultOrder
    }

    Surface(tonalElevation = 0.dp, color = containerColor, modifier = Modifier.fillMaxWidth()) {
        Column {
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().height(54.dp).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                orderedActions.forEach { key ->
                    when (key) {
                        "back" -> IconButton(
                            onClick = onBack,
                            enabled = canGoBack,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("nav_back")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Précédent")
                        }
                        "forward" -> IconButton(
                            onClick = onForward,
                            enabled = canGoForward,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("nav_forward")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Suivant")
                        }
                        "home" -> IconButton(
                            onClick = onHome,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("nav_home")
                        ) {
                            Icon(Icons.Filled.Home, contentDescription = "Accueil")
                        }
                        "toolbox" -> IconButton(
                            onClick = onOpenToolbox,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("nav_toolbox")
                        ) {
                            Icon(Icons.Filled.Build, contentDescription = "Boîte à outils", tint = MaterialTheme.colorScheme.primary)
                        }
                        "extensions" -> IconButton(
                            onClick = onOpenExtensions,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("nav_extensions")
                        ) {
                            BadgedBox(badge = { if (enabledExtensionsCount > 0) Badge { Text("$enabledExtensionsCount") } }) {
                                Icon(Icons.Filled.Extension, contentDescription = "Extensions")
                            }
                        }
                        "tabs" -> IconButton(
                            onClick = onOpenTabs,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("nav_tabs")
                        ) {
                            BadgedBox(badge = { Badge { Text("$tabsCount") } }) {
                                Icon(Icons.Filled.Tab, contentDescription = "Onglets")
                            }
                        }
                    }
                }
            }
        }
    }
}
