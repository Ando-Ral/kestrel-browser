package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesomeMotion
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HideImage
import androidx.compose.material.icons.filled.HideSource
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.BrowserSettings
import com.example.data.local.SearchEngineOption
import com.example.engine.BrowserTabState
import com.example.engine.KESTREL_50_FEATURES_CATALOG
import com.example.engine.PomodoroState
import com.example.engine.SeoAuditResult
import com.example.engine.StrongPasswordGenerator
import com.example.engine.SystemResourceSnapshot
import com.example.engine.UserAgentPreset
import com.example.ui.theme.JetBrainsMonoFamily

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BrowserToolboxSheet(
    activeTab: BrowserTabState,
    tabsCount: Int,
    settings: BrowserSettings,
    pomodoroState: PomodoroState,
    seoAudit: SeoAuditResult,
    resourceSnapshot: SystemResourceSnapshot,
    savedPasswordsCount: Int,
    extensionsCount: Int,
    onDismiss: () -> Unit,
    onExecuteCatalogAction: (String) -> Unit,
    onToggleDesktopMode: () -> Unit,
    onSelectUaPreset: (UserAgentPreset) -> Unit,
    onAdjustZoom: (Int) -> Unit,
    onOpenReader: (Boolean) -> Unit,
    onToggleFindInPage: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onEnterPictureInPicture: () -> Unit,
    onToggleBackgroundAudio: (Boolean) -> Unit,
    onStartElementPicker: () -> Unit,
    onCaptureFullPagePng: () -> Unit,
    onStartEyedropper: () -> Unit,
    onSaveMhtmlArchive: () -> Unit,
    onSendTabToDevices: () -> Unit,
    onSetForceDarkWeb: (Boolean) -> Unit,
    onToggleDarkWebBypassHost: (String) -> Unit = {},
    onSetDataSaverNoImages: (Boolean) -> Unit,
    onToggleMute: () -> Unit,
    onScrollTop: () -> Unit,
    onScrollBottom: () -> Unit,
    onTranslatePage: () -> Unit,
    onToggleDesignMode: () -> Unit,
    onPinTab: () -> Unit,
    onDuplicateTab: () -> Unit,
    onReopenClosedTab: () -> Unit,
    onCloseOtherTabs: () -> Unit,
    onClosePrivateTabs: () -> Unit,
    onInspectSsl: () -> Unit,
    onSetAntiFingerprint: (Boolean) -> Unit,
    onSetStripTrackers: (Boolean) -> Unit,
    onClearSiteCookies: () -> Unit,
    onExportPdf: () -> Unit,
    onSharePage: () -> Unit,
    onCopyCleanLink: () -> Unit,
    onRefreshSeoAudit: () -> Unit,
    onHighlightA11y: () -> Unit,
    onInjectCustomCss: (String) -> Unit,
    onExportDevToolsJson: () -> Unit,
    onOpenDevTools: () -> Unit,
    onOpenDownloads: () -> Unit,
    onTogglePomodoro: () -> Unit,
    onResetPomodoro: (Boolean) -> Unit,
    onUpdateScratchpad: (String) -> Unit,
    onSelectSearchEngine: (SearchEngineOption) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabLabels = listOf("Page", "Onglets & Séc.", "Dev & CSS", "Utilitaires", "50+ Outils")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("browser_toolbox_sheet")
    ) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(min = 420.dp, max = 640.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Build, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Boîte à outils Kestrel",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Fermer")
                }
            }

            PrimaryScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
                tabLabels.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(label) }
                    )
                }
            }

            when (selectedTab) {
                0 -> PageToolsTab(
                    activeTab = activeTab,
                    settings = settings,
                    onToggleDesktopMode = onToggleDesktopMode,
                    onSelectUaPreset = onSelectUaPreset,
                    onAdjustZoom = onAdjustZoom,
                    onOpenReader = onOpenReader,
                    onToggleFindInPage = onToggleFindInPage,
                    onToggleFullscreen = onToggleFullscreen,
                    onEnterPictureInPicture = onEnterPictureInPicture,
                    onToggleBackgroundAudio = onToggleBackgroundAudio,
                    onStartElementPicker = onStartElementPicker,
                    onCaptureFullPagePng = onCaptureFullPagePng,
                    onStartEyedropper = onStartEyedropper,
                    onSetForceDarkWeb = onSetForceDarkWeb,
                    onToggleDarkWebBypassHost = onToggleDarkWebBypassHost,
                    onSetDataSaverNoImages = onSetDataSaverNoImages,
                    onToggleMute = onToggleMute,
                    onScrollTop = onScrollTop,
                    onScrollBottom = onScrollBottom,
                    onTranslatePage = onTranslatePage,
                    onToggleDesignMode = onToggleDesignMode
                )

                1 -> TabsAndSecurityTab(
                    activeTab = activeTab,
                    tabsCount = tabsCount,
                    settings = settings,
                    onPinTab = onPinTab,
                    onDuplicateTab = onDuplicateTab,
                    onReopenClosedTab = onReopenClosedTab,
                    onCloseOtherTabs = onCloseOtherTabs,
                    onClosePrivateTabs = onClosePrivateTabs,
                    onInspectSsl = onInspectSsl,
                    onSetAntiFingerprint = onSetAntiFingerprint,
                    onSetStripTrackers = onSetStripTrackers,
                    onClearSiteCookies = onClearSiteCookies,
                    onExportPdf = onExportPdf,
                    onSaveMhtmlArchive = onSaveMhtmlArchive,
                    onSendTabToDevices = onSendTabToDevices,
                    onSharePage = onSharePage,
                    onCopyCleanLink = onCopyCleanLink,
                    onOpenDownloads = onOpenDownloads
                )

                2 -> DevAndCssToolsTab(
                    seoAudit = seoAudit,
                    onRefreshSeoAudit = onRefreshSeoAudit,
                    onHighlightA11y = onHighlightA11y,
                    onInjectCustomCss = onInjectCustomCss,
                    onExportDevToolsJson = onExportDevToolsJson,
                    onOpenDevTools = onOpenDevTools
                )

                3 -> UtilitiesDashboardTab(
                    settings = settings,
                    pomodoroState = pomodoroState,
                    resourceSnapshot = resourceSnapshot,
                    savedPasswordsCount = savedPasswordsCount,
                    extensionsCount = extensionsCount,
                    onTogglePomodoro = onTogglePomodoro,
                    onResetPomodoro = onResetPomodoro,
                    onUpdateScratchpad = onUpdateScratchpad,
                    onSelectSearchEngine = onSelectSearchEngine,
                    onShowMessage = onShowMessage
                )

                4 -> All50FeaturesCatalogTab(
                    onLaunchAction = onExecuteCatalogAction
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PageToolsTab(
    activeTab: BrowserTabState,
    settings: BrowserSettings,
    onToggleDesktopMode: () -> Unit,
    onSelectUaPreset: (UserAgentPreset) -> Unit,
    onAdjustZoom: (Int) -> Unit,
    onOpenReader: (Boolean) -> Unit,
    onToggleFindInPage: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onEnterPictureInPicture: () -> Unit,
    onToggleBackgroundAudio: (Boolean) -> Unit,
    onStartElementPicker: () -> Unit,
    onCaptureFullPagePng: () -> Unit,
    onStartEyedropper: () -> Unit,
    onSetForceDarkWeb: (Boolean) -> Unit,
    onToggleDarkWebBypassHost: (String) -> Unit,
    onSetDataSaverNoImages: (Boolean) -> Unit,
    onToggleMute: () -> Unit,
    onScrollTop: () -> Unit,
    onScrollBottom: () -> Unit,
    onTranslatePage: () -> Unit,
    onToggleDesignMode: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = activeTab.isDesktopMode,
                    onClick = onToggleDesktopMode,
                    leadingIcon = { Icon(Icons.Filled.DesktopWindows, null, Modifier.size(16.dp)) },
                    label = { Text("Mode Bureau") }
                )
                AssistChip(
                    onClick = { onOpenReader(false) },
                    leadingIcon = { Icon(Icons.Filled.MenuBook, null, Modifier.size(16.dp)) },
                    label = { Text("Mode Lecture") }
                )
                AssistChip(
                    onClick = { onOpenReader(true) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.VolumeUp, null, Modifier.size(16.dp)) },
                    label = { Text("Lire audio (TTS)") }
                )
                AssistChip(
                    onClick = onToggleFindInPage,
                    leadingIcon = { Icon(Icons.Filled.FindInPage, null, Modifier.size(16.dp)) },
                    label = { Text("Chercher dans la page") }
                )
                AssistChip(
                    onClick = onEnterPictureInPicture,
                    leadingIcon = { Icon(Icons.Filled.PictureInPictureAlt, null, Modifier.size(16.dp)) },
                    label = { Text("Mode PiP") }
                )
                AssistChip(
                    onClick = onToggleFullscreen,
                    leadingIcon = { Icon(Icons.Filled.Fullscreen, null, Modifier.size(16.dp)) },
                    label = { Text("Plein écran") }
                )
                FilterChip(
                    selected = activeTab.isMuted,
                    onClick = onToggleMute,
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.VolumeOff, null, Modifier.size(16.dp)) },
                    label = { Text(if (activeTab.isMuted) "Son coupé" else "Couper son") }
                )
                FilterChip(
                    selected = settings.backgroundAudioEnabled,
                    onClick = { onToggleBackgroundAudio(!settings.backgroundAudioEnabled) },
                    leadingIcon = { Icon(Icons.Filled.Headphones, null, Modifier.size(16.dp)) },
                    label = { Text(if (settings.backgroundAudioEnabled) "Vidéo écran éteint : ON" else "Vidéo écran éteint") }
                )
                AssistChip(
                    onClick = onTranslatePage,
                    leadingIcon = { Icon(Icons.Filled.Translate, null, Modifier.size(16.dp)) },
                    label = { Text("Traduire (FR)") }
                )
                AssistChip(
                    onClick = onStartElementPicker,
                    leadingIcon = { Icon(Icons.Filled.HideSource, null, Modifier.size(16.dp)) },
                    label = { Text("Masquer élément") }
                )
                AssistChip(
                    onClick = onCaptureFullPagePng,
                    leadingIcon = { Icon(Icons.Filled.CameraAlt, null, Modifier.size(16.dp)) },
                    label = { Text("Capture PNG") }
                )
                AssistChip(
                    onClick = onStartEyedropper,
                    leadingIcon = { Icon(Icons.Filled.Colorize, null, Modifier.size(16.dp)) },
                    label = { Text("Pipette") }
                )
                FilterChip(
                    selected = activeTab.isDesignMode,
                    onClick = onToggleDesignMode,
                    leadingIcon = { Icon(Icons.Filled.Edit, null, Modifier.size(16.dp)) },
                    label = { Text("Éditeur live") }
                )
                AssistChip(
                    onClick = onScrollTop,
                    leadingIcon = { Icon(Icons.Filled.ArrowUpward, null, Modifier.size(16.dp)) },
                    label = { Text("Haut") }
                )
                AssistChip(
                    onClick = onScrollBottom,
                    leadingIcon = { Icon(Icons.Filled.ArrowDownward, null, Modifier.size(16.dp)) },
                    label = { Text("Bas") }
                )
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Zoom texte : ${activeTab.textZoomPercent}%", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { onAdjustZoom(-15) }) {
                            Icon(Icons.Filled.ZoomOut, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("-15%")
                        }
                        OutlinedButton(onClick = { onAdjustZoom(0) }) { Text("100%") }
                        OutlinedButton(onClick = { onAdjustZoom(+15) }) {
                            Icon(Icons.Filled.ZoomIn, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("+15%")
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Identité User-Agent", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        UserAgentPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = settings.userAgentPreset == preset,
                                onClick = { onSelectUaPreset(preset) },
                                label = { Text(preset.labelFr) }
                            )
                        }
                    }
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.DarkMode, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Mode sombre forcé Web", style = MaterialTheme.typography.bodyMedium)
                            Text("Assombrit automatiquement tous les sites", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.forceDarkWeb, onCheckedChange = onSetForceDarkWeb)
                    }
                    val activeHost = remember(activeTab.url) {
                        if (activeTab.url.startsWith("http://") || activeTab.url.startsWith("https://")) {
                            runCatching { android.net.Uri.parse(activeTab.url).host?.lowercase().orEmpty() }.getOrDefault("")
                        } else ""
                    }
                    if (activeHost.isNotBlank()) {
                        val isHostBypassed = settings.darkWebBypassHostsCsv
                            .split(',')
                            .any { it.trim().equals(activeHost, ignoreCase = true) }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(start = 34.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Assombrir ce site ($activeHost)", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                Text(
                                    if (!settings.forceDarkWeb) "Activez d'abord le mode sombre forcé" else if (isHostBypassed) "Site exclu du mode sombre" else "Mode sombre actif sur ce domaine",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.forceDarkWeb && !isHostBypassed,
                                enabled = settings.forceDarkWeb,
                                onCheckedChange = { onToggleDarkWebBypassHost(activeHost) },
                                modifier = Modifier.testTag("toolbox_site_dark_switch")
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.HideImage, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Économiseur de données (Sans images)", style = MaterialTheme.typography.bodyMedium)
                            Text("Bloque les images sur réseau lent", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.dataSaverNoImages, onCheckedChange = onSetDataSaverNoImages)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TabsAndSecurityTab(
    activeTab: BrowserTabState,
    tabsCount: Int,
    settings: BrowserSettings,
    onPinTab: () -> Unit,
    onDuplicateTab: () -> Unit,
    onReopenClosedTab: () -> Unit,
    onCloseOtherTabs: () -> Unit,
    onClosePrivateTabs: () -> Unit,
    onInspectSsl: () -> Unit,
    onSetAntiFingerprint: (Boolean) -> Unit,
    onSetStripTrackers: (Boolean) -> Unit,
    onClearSiteCookies: () -> Unit,
    onExportPdf: () -> Unit,
    onSaveMhtmlArchive: () -> Unit,
    onSendTabToDevices: () -> Unit,
    onSharePage: () -> Unit,
    onCopyCleanLink: () -> Unit,
    onOpenDownloads: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Actions sur les onglets ($tabsCount ouvert(s))", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = activeTab.isPinned,
                    onClick = onPinTab,
                    leadingIcon = { Icon(Icons.Filled.PushPin, null, Modifier.size(16.dp)) },
                    label = { Text(if (activeTab.isPinned) "Désépingler" else "Épingler") }
                )
                AssistChip(
                    onClick = onDuplicateTab,
                    leadingIcon = { Icon(Icons.Filled.AutoAwesomeMotion, null, Modifier.size(16.dp)) },
                    label = { Text("Dupliquer") }
                )
                AssistChip(
                    onClick = onSendTabToDevices,
                    leadingIcon = { Icon(Icons.Filled.Devices, null, Modifier.size(16.dp)) },
                    label = { Text("Envoyer l'onglet (E2EE)") }
                )
                AssistChip(
                    onClick = onReopenClosedTab,
                    leadingIcon = { Icon(Icons.Filled.Refresh, null, Modifier.size(16.dp)) },
                    label = { Text("Rouvrir fermé") }
                )
                AssistChip(onClick = onCloseOtherTabs, label = { Text("Fermer autres") })
                AssistChip(onClick = onClosePrivateTabs, label = { Text("Fermer privés") })
            }
        }

        item {
            Text("Partage, Export & Téléchargements", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = onExportPdf,
                    leadingIcon = { Icon(Icons.Filled.PictureAsPdf, null, Modifier.size(16.dp)) },
                    label = { Text("Exporter en PDF") }
                )
                AssistChip(
                    onClick = onSaveMhtmlArchive,
                    leadingIcon = { Icon(Icons.Filled.Archive, null, Modifier.size(16.dp)) },
                    label = { Text("Archive MHTML") }
                )
                AssistChip(
                    onClick = onSharePage,
                    leadingIcon = { Icon(Icons.Filled.Share, null, Modifier.size(16.dp)) },
                    label = { Text("Partager") }
                )
                AssistChip(
                    onClick = onCopyCleanLink,
                    leadingIcon = { Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp)) },
                    label = { Text("Copier lien propre") }
                )
                AssistChip(
                    onClick = onOpenDownloads,
                    leadingIcon = { Icon(Icons.Filled.Download, null, Modifier.size(16.dp)) },
                    label = { Text("Téléchargements") }
                )
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Shield, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Supprimer traqueurs d'URL", style = MaterialTheme.typography.bodyMedium)
                            Text("Retire utm_*, fbclid, gclid automatiquement", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.stripTrackingParams, onCheckedChange = onSetStripTrackers)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Fingerprint, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Bouclier anti-empreinte Canvas", style = MaterialTheme.typography.bodyMedium)
                            Text("Bruite le fingerprinting navigateur", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.antiFingerprintEnabled, onCheckedChange = onSetAntiFingerprint)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onInspectSsl, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Lock, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Certificat SSL")
                        }
                        OutlinedButton(onClick = onClearSiteCookies, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.CleaningServices, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Nettoyer site")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DevAndCssToolsTab(
    seoAudit: SeoAuditResult,
    onRefreshSeoAudit: () -> Unit,
    onHighlightA11y: () -> Unit,
    onInjectCustomCss: (String) -> Unit,
    onExportDevToolsJson: () -> Unit,
    onOpenDevTools: () -> Unit
) {
    var customCss by remember { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Audit SEO & Accessibilité : ${seoAudit.scorePercent}/100", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        IconButton(onClick = onRefreshSeoAudit) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Analyser")
                        }
                    }
                    LinearProgressIndicator(progress = { seoAudit.scorePercent / 100f }, modifier = Modifier.fillMaxWidth())
                    Text(
                        text = "Mots : ${seoAudit.wordCount} (~${seoAudit.readingMinutes} min) • H1 : ${seoAudit.h1Count} • Images sans alt : ${seoAudit.imagesMissingAltCount}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = onHighlightA11y, label = { Text("Surligner erreurs a11y") })
                        AssistChip(onClick = onExportDevToolsJson, label = { Text("Copier Audit JSON") })
                        AssistChip(
                            onClick = onOpenDevTools,
                            leadingIcon = { Icon(Icons.Filled.Code, null, Modifier.size(16.dp)) },
                            label = { Text("Ouvrir DevTools") }
                        )
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Injecteur CSS en direct", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AssistChip(onClick = { customCss = "body { font-family: Georgia, serif !important; line-height: 1.75 !important; }" }, label = { Text("Police Serif") })
                        AssistChip(onClick = { customCss = "* { animation: none !important; transition: none !important; }" }, label = { Text("Sans animations") })
                        AssistChip(onClick = { customCss = "body { filter: grayscale(100%) !important; }" }, label = { Text("Niveaux de gris") })
                    }
                    OutlinedTextField(
                        value = customCss,
                        onValueChange = { customCss = it },
                        placeholder = { Text("ex: body { max-width: 800px; margin: auto; }") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onInjectCustomCss(customCss) }, modifier = Modifier.weight(1f)) {
                            Text("Appliquer CSS")
                        }
                        OutlinedButton(onClick = { customCss = ""; onInjectCustomCss("") }) {
                            Text("Réinitialiser")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UtilitiesDashboardTab(
    settings: BrowserSettings,
    pomodoroState: PomodoroState,
    resourceSnapshot: SystemResourceSnapshot,
    savedPasswordsCount: Int,
    extensionsCount: Int,
    onTogglePomodoro: () -> Unit,
    onResetPomodoro: (Boolean) -> Unit,
    onUpdateScratchpad: (String) -> Unit,
    onSelectSearchEngine: (SearchEngineOption) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var scratchText by remember(settings.scratchpadNote) { mutableStateOf(settings.scratchpadNote) }
    var genPassword by remember { mutableStateOf(StrongPasswordGenerator.generate(16)) }
    val (strengthLabel, strengthScore) = remember(genPassword) { StrongPasswordGenerator.evaluateStrength(genPassword) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Privacy & Resource Dashboard
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Tableau de bord Confidentialité & RAM", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "${settings.totalAdsBlocked} pubs bloquées • ${settings.totalTrackersStripped} traqueurs URL retirés • ${settings.totalPagesVisited} pages visitées",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "RAM : ${resourceSnapshot.appUsedMemoryMb} Mo • Extensions : $extensionsCount • Mots de passe : $savedPasswordsCount",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Pomodoro Focus Timer
        item {
            val mins = pomodoroState.remainingSeconds / 60
            val secs = pomodoroState.remainingSeconds % 60
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Timer, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (pomodoroState.isBreakMode) "Pause Focus" else "Minuteur Pomodoro",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "%02d:%02d".format(mins, secs),
                            style = MaterialTheme.typography.titleLarge,
                            fontFamily = JetBrainsMonoFamily,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onTogglePomodoro, modifier = Modifier.weight(1f)) {
                            Text(if (pomodoroState.isRunning) "Pause" else "Démarrer")
                        }
                        OutlinedButton(onClick = { onResetPomodoro(false) }) { Text("25m") }
                        OutlinedButton(onClick = { onResetPomodoro(true) }) { Text("5m") }
                    }
                }
            }
        }

        // Strong Password Generator
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Key, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Générateur de mot de passe ($strengthLabel)", style = MaterialTheme.typography.labelLarge)
                    }
                    LinearProgressIndicator(progress = { strengthScore }, modifier = Modifier.fillMaxWidth())
                    Text(
                        text = genPassword,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = JetBrainsMonoFamily
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { genPassword = StrongPasswordGenerator.generate(18) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Refresh, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Régénérer")
                        }
                        Button(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Mot de passe fort", genPassword))
                                onShowMessage("Mot de passe généré copié.")
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copier")
                        }
                    }
                }
            }
        }

        // Persistent Scratchpad
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.ContentPaste, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Bloc-notes persistant", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedTextField(
                        value = scratchText,
                        onValueChange = {
                            scratchText = it
                            onUpdateScratchpad(it)
                        },
                        placeholder = { Text("Notez des liens, idées ou extraits pendant votre navigation…") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Quick Search Engine switcher
        item {
            Text("Moteur de recherche rapide", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SearchEngineOption.entries.forEach { engine ->
                    FilterChip(
                        selected = settings.searchEngine == engine,
                        onClick = { onSelectSearchEngine(engine) },
                        label = { Text(engine.label) }
                    )
                }
            }
        }
    }
}

@Composable
private fun All50FeaturesCatalogTab(
    onLaunchAction: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) KESTREL_50_FEATURES_CATALOG
        else KESTREL_50_FEATURES_CATALOG.filter {
            it.title.lowercase().contains(q) ||
                it.category.lowercase().contains(q) ||
                it.description.lowercase().contains(q)
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Rechercher parmi les 50 outils Kestrel…") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        )
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.number }) { item ->
                Card(
                    onClick = { onLaunchAction(item.actionId) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "#${item.number}",
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = JetBrainsMonoFamily,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("${item.category} • ${item.description}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Lancer", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
