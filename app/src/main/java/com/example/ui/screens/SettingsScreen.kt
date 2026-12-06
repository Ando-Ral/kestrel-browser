package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.local.AdBlockRuleEntity
import com.example.data.local.AddressBarPosition
import com.example.data.local.BrowserProfileEntity
import com.example.data.local.BrowserSettings
import com.example.data.local.SearchEngineOption
import com.example.data.local.TabLayoutStyle
import com.example.data.local.UiDensity
import com.example.data.local.WallpaperPreset
import com.example.engine.AppUpdateCheckState
import com.example.engine.OtaSyncState
import com.example.engine.SystemResourceSnapshot
import com.example.ui.E2eeSyncUiState
import com.example.ui.GoogleSignInButton
import com.example.ui.theme.AccentTheme
import com.example.ui.theme.CornerStyle
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.isThemeDarkActive
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: BrowserSettings,
    builtInAdBlockRulesCount: Int,
    remoteAdBlockRuleCount: Int,
    customRules: List<AdBlockRuleEntity>,
    profiles: List<BrowserProfileEntity>,
    appCacheMb: Long,
    updateCheckState: AppUpdateCheckState,
    otaSyncState: OtaSyncState = OtaSyncState.Idle,
    resourceSnapshot: SystemResourceSnapshot,
    currentUserEmail: String?,
    savedPasswordsCount: Int,
    e2eeSyncState: E2eeSyncUiState,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAccentTheme: (AccentTheme) -> Unit,
    onSetDynamicColorEnabled: (Boolean) -> Unit = {},
    onSetCornerStyle: (CornerStyle) -> Unit = {},
    onSetDynamicSiteTintEnabled: (Boolean) -> Unit = {},
    onSetGlassBarsEnabled: (Boolean) -> Unit = {},
    onSetWallpaperBlurDp: (Int) -> Unit = {},
    onSetWallpaperDimAlpha: (Float) -> Unit = {},
    onClearWallpaperAccentSeed: () -> Unit = {},
    onSetAddressBarPosition: (AddressBarPosition) -> Unit,
    onSetAddressBarSwipeTabsEnabled: (Boolean) -> Unit,
    onSetTabLayoutStyle: (TabLayoutStyle) -> Unit,
    onSetUiDensity: (UiDensity) -> Unit,
    onSetWallpaperPreset: (WallpaperPreset) -> Unit,
    onPickCustomWallpaper: (Uri) -> Unit,
    onSetToolbarActionsOrderCsv: (String) -> Unit,
    onSetSearchEngine: (SearchEngineOption) -> Unit,
    onSetAdBlockEnabled: (Boolean) -> Unit,
    onSetAutoDismissCookieBanners: (Boolean) -> Unit,
    onSetAutoRedirectAmpToCanonical: (Boolean) -> Unit,
    onRefreshEasyList: () -> Unit,
    onSetHttpsOnlyEnabled: (Boolean) -> Unit,
    onSetAntiPhishingEnabled: (Boolean) -> Unit,
    onSetBlockPopupsEnabled: (Boolean) -> Unit,
    onSetJavaScriptEnabled: (Boolean) -> Unit,
    onSetDoNotTrackEnabled: (Boolean) -> Unit,
    onSetAutoSavePasswords: (Boolean) -> Unit,
    onSetBiometricLockPrivateTabs: (Boolean) -> Unit,
    onSetBiometricLockPasswords: (Boolean) -> Unit,
    onSetBiometricLockSensitiveDownloads: (Boolean) -> Unit,
    onSetAutoConnectGoogleWeb: (Boolean) -> Unit,
    onSetLiveSearchSuggestions: (Boolean) -> Unit,
    onSetBackgroundAudioEnabled: (Boolean) -> Unit,
    onSetAutoPipOnVideoEnabled: (Boolean) -> Unit = {},
    onToggleDarkWebBypassHost: (String) -> Unit = {},
    onSetBotMinBatteryPercent: (Int) -> Unit = {},
    onSetBotWifiOnly: (Boolean) -> Unit = {},
    onSetBotHourlyLimit: (Int) -> Unit = {},
    onSetCustomUserAgent: (String) -> Unit,
    onSetMaxActiveTabs: (Int) -> Unit,
    onSetAutoHibernationMinutes: (Int) -> Unit,
    onSetAutoCloseInactiveTabDays: (Int) -> Unit,
    onSetAutoArchiveInactiveTabs: (Boolean) -> Unit,
    onSetDownloadSafFolderUri: (String) -> Unit,
    onSetDownloadSpeedLimitKbps: (Int) -> Unit,
    onSetWifiOnlyPrefetch: (Boolean) -> Unit,
    onAddAdBlockRule: (String, Boolean) -> Unit,
    onToggleAdBlockRule: (AdBlockRuleEntity, Boolean) -> Unit,
    onDeleteAdBlockRule: (AdBlockRuleEntity) -> Unit,
    onCreateProfile: (name: String, emoji: String) -> Unit,
    onSelectProfile: (BrowserProfileEntity) -> Unit,
    onDeleteProfile: (BrowserProfileEntity) -> Unit,
    onExportEncryptedBackup: (passphrase: String, destUri: Uri) -> Unit,
    onImportEncryptedBackup: (passphrase: String, sourceUri: Uri) -> Unit,
    onTrimAppCache: () -> Unit,
    onClearCache: () -> Unit,
    onOpenPasswords: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onToggleOtaAutoSync: (Boolean) -> Unit = {},
    onSyncOtaNow: () -> Unit = onOpenUpdateDialog,
    onGoogleSignInSuccess: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    var newRulePattern by remember { mutableStateOf("") }
    var newRuleAllowlist by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var customUaDraft by remember(settings.customUserAgent) { mutableStateOf(settings.customUserAgent) }
    var newProfileName by remember { mutableStateOf("") }
    var newProfileEmoji by remember { mutableStateOf("🦊") }

    var pendingBackupUri by remember { mutableStateOf<Uri?>(null) }
    var backupDialogIsExport by remember { mutableStateOf(true) }
    var showBackupPassphraseDialog by remember { mutableStateOf(false) }

    val wallpaperPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickCustomWallpaper(uri)
    }

    val safFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            onSetDownloadSafFolderUri(uri.toString())
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            pendingBackupUri = uri
            backupDialogIsExport = true
            showBackupPassphraseDialog = true
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingBackupUri = uri
            backupDialogIsExport = false
            showBackupPassphraseDialog = true
        }
    }

    val totalSavedBytes = settings.bytesSavedByAdBlock + settings.bytesSavedByDataSaver
    val savedDataLabel = if (totalSavedBytes >= 1024L * 1024L) {
        "${totalSavedBytes / (1024L * 1024L)} Mo économisés"
    } else {
        "${totalSavedBytes / 1024L} Ko économisés"
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        topBar = {
            TopAppBar(
                title = { Text("Paramètres & Personnalisation") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    IconButton(onClick = onOpenAbout, modifier = Modifier.testTag("settings_top_about_btn")) {
                        Icon(Icons.Filled.Info, contentDescription = "À propos de Kestrel")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Appearance, Density & Wallpapers (#22, #24, #27)
            item {
                SettingsSectionCard(
                    title = "Apparence, Densité & Fond d'accueil",
                    icon = { Icon(Icons.Filled.Palette, null, tint = MaterialTheme.colorScheme.primary) }
                ) {
                    Surface(
                        shape = RoundedCornerShape(settings.cornerStyle.omniboxDp.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Filled.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Kestrel • ${settings.accentTheme.labelFr}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "https://kestrel.browser",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFamily,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Mode d'affichage", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { onSetThemeMode(mode) },
                                label = { Text(mode.labelFr) }
                            )
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SettingsSwitchRow(
                            title = "Couleurs dynamiques Material You",
                            subtitle = "Adapte la palette Kestrel aux couleurs de votre fond d'écran système",
                            checked = settings.dynamicColorEnabled,
                            onCheckedChange = onSetDynamicColorEnabled,
                            testTag = "settings_dynamic_color_switch"
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    val darkPaletteActive = isThemeDarkActive(settings.themeMode)
                    Text("Accentuation (${settings.accentTheme.labelFr})", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        AccentTheme.entries.forEach { accent ->
                            val isSelected = settings.accentTheme == accent && settings.wallpaperAccentColorArgb == 0
                            val swatchColor = if (darkPaletteActive) accent.darkPrimary else accent.lightPrimary
                            Surface(
                                onClick = {
                                    if (settings.wallpaperAccentColorArgb != 0) onClearWallpaperAccentSeed()
                                    onSetAccentTheme(accent)
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) swatchColor else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier.size(40.dp).testTag("accent_swatch_${accent.id}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Box(
                                        modifier = Modifier
                                            .size(if (isSelected) 26.dp else 22.dp)
                                            .clip(CircleShape)
                                            .background(swatchColor)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Forme des coins & boutons", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CornerStyle.entries.forEach { style ->
                            FilterChip(
                                selected = settings.cornerStyle == style,
                                onClick = { onSetCornerStyle(style) },
                                label = { Text(style.labelFr) }
                            )
                        }
                    }

                    SettingsSwitchRow(
                        title = "Barres translucides (Glassmorphism)",
                        subtitle = "Effet givré léger sur l'omnibox, la barre inférieure et les cartes d'accueil",
                        checked = settings.glassBarsEnabled,
                        onCheckedChange = onSetGlassBarsEnabled,
                        testTag = "settings_glass_bars_switch"
                    )

                    SettingsSwitchRow(
                        title = "Teinte dynamique selon le site",
                        subtitle = "Harmonise discrètement les barres avec la couleur thème du site visité",
                        checked = settings.dynamicSiteTintEnabled,
                        onCheckedChange = onSetDynamicSiteTintEnabled,
                        testTag = "settings_site_tint_switch"
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Fond de la page d'accueil", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        WallpaperPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = settings.wallpaperPreset == preset,
                                onClick = {
                                    if (preset == WallpaperPreset.CUSTOM_PHOTO) {
                                        wallpaperPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    } else {
                                        onSetWallpaperPreset(preset)
                                    }
                                },
                                leadingIcon = if (preset == WallpaperPreset.CUSTOM_PHOTO) {
                                    { Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(16.dp)) }
                                } else null,
                                label = { Text(preset.labelFr) }
                            )
                        }
                    }

                    if (settings.wallpaperPreset == WallpaperPreset.CUSTOM_PHOTO && settings.customWallpaperPath.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                Text(
                                    text = "Flou de la photo : ${settings.wallpaperBlurDp} dp",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Slider(
                                    value = settings.wallpaperBlurDp.toFloat(),
                                    onValueChange = { onSetWallpaperBlurDp(it.roundToInt()) },
                                    valueRange = 0f..24f
                                )
                            }
                            Text(
                                text = "Opacité du voile lisible : ${(settings.wallpaperDimAlpha * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Slider(
                                value = settings.wallpaperDimAlpha,
                                onValueChange = onSetWallpaperDimAlpha,
                                valueRange = 0.20f..0.90f
                            )
                            if (settings.wallpaperAccentColorArgb != 0) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(Color(settings.wallpaperAccentColorArgb))
                                    )
                                    Text(
                                        text = "Accentuation extraite de la photo active",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = onClearWallpaperAccentSeed) {
                                        Text("Réinitialiser")
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Densité de l'interface", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UiDensity.entries.forEach { density ->
                            FilterChip(
                                selected = settings.uiDensity == density,
                                onClick = { onSetUiDensity(density) },
                                label = { Text(density.labelFr) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Position de la barre d'adresse", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AddressBarPosition.entries.forEach { pos ->
                            FilterChip(
                                selected = settings.addressBarPosition == pos,
                                onClick = { onSetAddressBarPosition(pos) },
                                label = { Text(pos.labelFr) }
                            )
                        }
                    }

                    SettingsSwitchRow(
                        title = "Balayer la barre d'adresse pour changer d'onglet",
                        subtitle = "Glissez horizontalement sur la barre d'URL pour naviguer entre onglets",
                        checked = settings.addressBarSwipeTabsEnabled,
                        onCheckedChange = onSetAddressBarSwipeTabsEnabled,
                        testTag = "settings_swipe_tabs_switch"
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Disposition de la barre inférieure", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val presets = listOf(
                            "Classique" to "back,forward,home,toolbox,extensions,tabs",
                            "Une main (Droite)" to "home,toolbox,extensions,tabs,back,forward",
                            "Minimal" to "back,home,tabs"
                        )
                        presets.forEach { (label, csv) ->
                            FilterChip(
                                selected = settings.toolbarActionsOrderCsv == csv,
                                onClick = { onSetToolbarActionsOrderCsv(csv) },
                                label = { Text(label) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Affichage des onglets", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TabLayoutStyle.entries.forEach { style ->
                            FilterChip(
                                selected = settings.tabLayoutStyle == style,
                                onClick = { onSetTabLayoutStyle(style) },
                                label = { Text(style.labelFr) }
                            )
                        }
                    }
                }
            }

            // 2. Built-in AdBlocker + EasyList + Data Saved (#51, #99)
            item {
                SettingsSectionCard(
                    title = "Bloqueur de publicités & Économie de données",
                    icon = { Icon(Icons.Filled.Shield, null, tint = MaterialTheme.colorScheme.secondary) }
                ) {
                    SettingsSwitchRow(
                        title = "Bouclier anti-pub et traqueurs",
                        subtitle = "$builtInAdBlockRulesCount filtres locaux + $remoteAdBlockRuleCount règles EasyList • ${settings.totalAdsBlocked} pubs bloquées ($savedDataLabel)",
                        checked = settings.adBlockEnabled,
                        onCheckedChange = onSetAdBlockEnabled,
                        testTag = "settings_adblock_switch"
                    )
                    SettingsSwitchRow(
                        title = "Auto-rejet des bannières cookies",
                        subtitle = "Clique automatiquement sur « Refuser » pour les bandeaux RGPD courants",
                        checked = settings.autoDismissCookieBanners,
                        onCheckedChange = onSetAutoDismissCookieBanners,
                        testTag = "settings_cookie_dismiss_switch"
                    )
                    SettingsSwitchRow(
                        title = "Dé-AMP : rediriger vers la page canonique",
                        subtitle = "Remplace les pages Google AMP par le site éditeur original",
                        checked = settings.autoRedirectAmpToCanonical,
                        onCheckedChange = onSetAutoRedirectAmpToCanonical,
                        testTag = "settings_deamp_switch"
                    )

                    OutlinedButton(
                        onClick = onRefreshEasyList,
                        modifier = Modifier.fillMaxWidth().testTag("refresh_easylist_btn")
                    ) {
                        Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Mettre à jour EasyList / Peter Lowe")
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    Text("Règles personnalisées (blocage / liste blanche)", style = MaterialTheme.typography.labelLarge)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newRulePattern,
                            onValueChange = { newRulePattern = it },
                            placeholder = { Text("ex: ads.exemple.com") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                if (newRulePattern.isNotBlank()) {
                                    onAddAdBlockRule(newRulePattern, newRuleAllowlist)
                                    newRulePattern = ""
                                }
                            },
                            modifier = Modifier.testTag("add_adblock_rule_btn")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Ajouter une règle")
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = !newRuleAllowlist,
                            onClick = { newRuleAllowlist = false },
                            label = { Text("Bloquer") }
                        )
                        FilterChip(
                            selected = newRuleAllowlist,
                            onClick = { newRuleAllowlist = true },
                            label = { Text("Autoriser (@@)") }
                        )
                    }

                    customRules.forEach { rule ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = (if (rule.isAllowlist) "@@ " else "|| ") + rule.pattern,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFamily,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = rule.enabled,
                                onCheckedChange = { onToggleAdBlockRule(rule, it) }
                            )
                            IconButton(onClick = { onDeleteAdBlockRule(rule) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Supprimer la règle")
                            }
                        }
                    }
                }
            }

            // 3. Security, Passwords, User-Agent & RAM (#19, #31, #48, #58, #59, #62, #80)
            item {
                SettingsSectionCard(
                    title = "Sécurité, Moteur & Performances",
                    icon = { Icon(Icons.Filled.Security, null, tint = MaterialTheme.colorScheme.primary) }
                ) {
                    SettingsSwitchRow(
                        title = "Enregistrer les mots de passe",
                        subtitle = "Propose la sauvegarde chiffrée lors de vos connexions",
                        checked = settings.autoSavePasswords,
                        onCheckedChange = onSetAutoSavePasswords
                    )
                    SettingsSwitchRow(
                        title = "Connexion fluide Gmail / Google",
                        subtitle = "Maintient votre session Gmail sur le Web sans demandes répétées",
                        checked = settings.autoConnectGoogleWeb,
                        onCheckedChange = onSetAutoConnectGoogleWeb
                    )
                    OutlinedButton(
                        onClick = onOpenPasswords,
                        modifier = Modifier.fillMaxWidth().testTag("settings_open_passwords_btn")
                    ) {
                        Icon(Icons.Filled.Key, null, Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Gérer les mots de passe & 2FA ($savedPasswordsCount)")
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Fingerprint, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text("Verrouillage biométrique (Empreinte / PIN)", style = MaterialTheme.typography.labelLarge)
                    }
                    SettingsSwitchRow(
                        title = "Verrouiller les onglets privés",
                        subtitle = "Exige l'authentification biométrique ou PIN à la reprise",
                        checked = settings.biometricLockPrivateTabs,
                        onCheckedChange = onSetBiometricLockPrivateTabs,
                        testTag = "settings_bio_private_switch"
                    )
                    SettingsSwitchRow(
                        title = "Verrouiller le coffre de mots de passe",
                        subtitle = "Protège l'accès aux identifiants et codes TOTP 2FA",
                        checked = settings.biometricLockPasswords,
                        onCheckedChange = onSetBiometricLockPasswords,
                        testTag = "settings_bio_passwords_switch"
                    )
                    SettingsSwitchRow(
                        title = "Verrouiller l'écran Téléchargements",
                        subtitle = "Protège l'historique et l'ouverture des fichiers téléchargés",
                        checked = settings.biometricLockSensitiveDownloads,
                        onCheckedChange = onSetBiometricLockSensitiveDownloads,
                        testTag = "settings_bio_downloads_switch"
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    SettingsSwitchRow(
                        title = "Protection anti-hameçonnage & typosquatting",
                        subtitle = "Alerte avant l'ouverture de domaines frauduleux ou imités",
                        checked = settings.antiPhishingEnabled,
                        onCheckedChange = onSetAntiPhishingEnabled
                    )
                    SettingsSwitchRow(
                        title = "Bloquer les pop-ups intrusifs",
                        subtitle = "Empêche l'ouverture non sollicitée de fenêtres tierces",
                        checked = settings.blockPopupsEnabled,
                        onCheckedChange = onSetBlockPopupsEnabled
                    )
                    SettingsSwitchRow(
                        title = "HTTPS uniquement",
                        subtitle = "Met à niveau automatiquement les liens HTTP en HTTPS",
                        checked = settings.httpsOnlyEnabled,
                        onCheckedChange = onSetHttpsOnlyEnabled
                    )
                    SettingsSwitchRow(
                        title = "JavaScript actif",
                        subtitle = "Requis pour la plupart des sites et extensions Web",
                        checked = settings.javaScriptEnabled,
                        onCheckedChange = onSetJavaScriptEnabled
                    )
                    SettingsSwitchRow(
                        title = "En-tête Ne pas me pister (DNT)",
                        subtitle = "Signale votre refus du pistage publicitaire",
                        checked = settings.doNotTrackEnabled,
                        onCheckedChange = onSetDoNotTrackEnabled
                    )
                    SettingsSwitchRow(
                        title = "Suggestions de recherche en direct",
                        subtitle = "Autocomplétion instantanée dans la barre d'adresse",
                        checked = settings.liveSearchSuggestionsEnabled,
                        onCheckedChange = onSetLiveSearchSuggestions
                    )
                    SettingsSwitchRow(
                        title = "Lecture vidéo/audio écran éteint",
                        subtitle = "Maintient le son des vidéos en arrière-plan ou écran verrouillé sur tous les sites",
                        checked = settings.backgroundAudioEnabled,
                        onCheckedChange = onSetBackgroundAudioEnabled
                    )
                    SettingsSwitchRow(
                        title = "Picture-in-Picture automatique sur vidéo",
                        subtitle = "Réduit automatiquement la vidéo en fenêtre flottante quand vous quittez Kestrel",
                        checked = settings.autoPipOnVideoEnabled,
                        onCheckedChange = onSetAutoPipOnVideoEnabled,
                        testTag = "settings_auto_pip_switch"
                    )

                    val darkBypassHosts = remember(settings.darkWebBypassHostsCsv) {
                        settings.darkWebBypassHostsCsv.split(',')
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                    }
                    if (darkBypassHosts.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.DarkMode, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Text("Exclusions du mode sombre Web", style = MaterialTheme.typography.labelLarge)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            darkBypassHosts.forEach { host ->
                                FilterChip(
                                    selected = false,
                                    onClick = { onToggleDarkWebBypassHost(host) },
                                    label = { Text(host) },
                                    trailingIcon = {
                                        Icon(Icons.Filled.Close, contentDescription = "Réactiver mode sombre sur $host", modifier = Modifier.size(14.dp))
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Moteur de recherche", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SearchEngineOption.entries.forEach { engine ->
                            FilterChip(
                                selected = settings.searchEngine == engine,
                                onClick = { onSetSearchEngine(engine) },
                                label = { Text(engine.label) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text("User-Agent personnalisé (laisser vide = préréglage)", style = MaterialTheme.typography.labelLarge)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = customUaDraft,
                            onValueChange = { customUaDraft = it },
                            placeholder = { Text("Mozilla/5.0 ...") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { onSetCustomUserAgent(customUaDraft.trim()) }) {
                            Text("OK")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Onglets Chromium actifs max en RAM : ${settings.maxActiveTabsInMemory} (RAM : ${resourceSnapshot.appUsedMemoryMb} Mo)",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Slider(
                        value = settings.maxActiveTabsInMemory.toFloat(),
                        onValueChange = { onSetMaxActiveTabs(it.roundToInt()) },
                        valueRange = 2f..6f,
                        steps = 3
                    )

                    Text("Mise en veille automatique des onglets inactifs", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "Désactivée", 5 to "5 min", 15 to "15 min", 30 to "30 min").forEach { (mins, label) ->
                            FilterChip(
                                selected = settings.autoHibernationMinutes == mins,
                                onClick = { onSetAutoHibernationMinutes(mins) },
                                label = { Text(label) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Archivage / fermeture auto des onglets inactifs", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "Désactivé", 1 to "1 jour", 7 to "7 jours", 14 to "14 jours", 30 to "30 jours").forEach { (days, label) ->
                            FilterChip(
                                selected = settings.autoCloseInactiveTabDays == days,
                                onClick = { onSetAutoCloseInactiveTabDays(days) },
                                label = { Text(label) }
                            )
                        }
                    }
                    SettingsSwitchRow(
                        title = "Archiver la session avant fermeture",
                        subtitle = "Conserve les onglets inactifs dans Sessions sauvegardées plutôt que de les supprimer",
                        checked = settings.autoArchiveInactiveTabs,
                        onCheckedChange = onSetAutoArchiveInactiveTabs,
                        testTag = "settings_auto_archive_switch"
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onTrimAppCache,
                            modifier = Modifier.weight(1f).testTag("trim_cache_btn")
                        ) {
                            Text("Alléger cache ($appCacheMb Mo)")
                        }
                        OutlinedButton(
                            onClick = onClearCache,
                            modifier = Modifier.weight(1f).testTag("clear_cache_btn")
                        ) {
                            Icon(Icons.Filled.CleaningServices, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tout vider")
                        }
                    }
                }
            }

            // 4. Downloads SAF & Speed Limit (#76, #78, #79)
            item {
                SettingsSectionCard(
                    title = "Téléchargements & Stockage",
                    icon = { Icon(Icons.Filled.Download, null, tint = MaterialTheme.colorScheme.primary) }
                ) {
                    Text(
                        text = if (settings.downloadSafFolderUri.isBlank()) "Dossier : Téléchargements (par défaut)"
                        else "Dossier personnalisé SAF actif",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { safFolderLauncher.launch(null) },
                            modifier = Modifier.weight(1f).testTag("pick_saf_download_folder_btn")
                        ) {
                            Icon(Icons.Filled.FolderOpen, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Choisir dossier")
                        }
                        if (settings.downloadSafFolderUri.isNotBlank()) {
                            TextButton(onClick = { onSetDownloadSafFolderUri("") }) {
                                Text("Réinitialiser")
                            }
                        }
                    }

                    Text("Limitation de débit de téléchargement", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "Illimité", 250 to "250 Ko/s", 500 to "500 Ko/s", 1000 to "1 Mo/s").forEach { (kbps, label) ->
                            FilterChip(
                                selected = settings.downloadSpeedLimitKbps == kbps,
                                onClick = { onSetDownloadSpeedLimitKbps(kbps) },
                                label = { Text(label) }
                            )
                        }
                    }

                    SettingsSwitchRow(
                        title = "Préchargement hors-ligne en Wi-Fi uniquement",
                        subtitle = "Évite de consommer la 4G/5G pour les captures en attente",
                        checked = settings.wifiOnlyPrefetchOffline,
                        onCheckedChange = onSetWifiOnlyPrefetch
                    )
                }
            }

            // 5. Multi-Profiles (#86) & Encrypted Backup (#89)
            item {
                SettingsSectionCard(
                    title = "Profils & Sauvegarde chiffrée (.kestrelbackup)",
                    icon = { Icon(Icons.Filled.Backup, null, tint = MaterialTheme.colorScheme.primary) }
                ) {
                    Text("Profils de navigation (${profiles.size})", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        profiles.forEach { prof ->
                            FilterChip(
                                selected = prof.id == settings.activeProfileId,
                                onClick = { onSelectProfile(prof) },
                                label = { Text("${prof.badgeEmoji} ${prof.name}") },
                                trailingIcon = if (prof.id != "default") {
                                    {
                                        IconButton(onClick = { onDeleteProfile(prof) }, modifier = Modifier.size(18.dp)) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Supprimer profil", modifier = Modifier.size(14.dp))
                                        }
                                    }
                                } else null
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newProfileEmoji,
                            onValueChange = { if (it.length <= 4) newProfileEmoji = it },
                            label = { Text("Icône") },
                            singleLine = true,
                            modifier = Modifier.width(74.dp)
                        )
                        OutlinedTextField(
                            value = newProfileName,
                            onValueChange = { newProfileName = it },
                            label = { Text("Nouveau profil (ex: Travail)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                if (newProfileName.isNotBlank()) {
                                    onCreateProfile(newProfileName.trim(), newProfileEmoji.ifBlank { "🌐" })
                                    newProfileName = ""
                                }
                            },
                            modifier = Modifier.testTag("create_profile_btn")
                        ) {
                            Icon(Icons.Filled.PersonAdd, contentDescription = "Créer un profil")
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text("Sauvegarde locale chiffrée AES-256-GCM", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { exportBackupLauncher.launch("kestrel_sauvegarde.kestrelbackup") },
                            modifier = Modifier.weight(1f).testTag("export_encrypted_backup_btn")
                        ) {
                            Icon(Icons.Filled.Backup, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Exporter")
                        }
                        OutlinedButton(
                            onClick = { importBackupLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f).testTag("import_encrypted_backup_btn")
                        ) {
                            Icon(Icons.Filled.Restore, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Importer")
                        }
                    }
                }
            }

            // 5b. Ando BOT Safety Guardrails & Quotas
            item {
                SettingsSectionCard(
                    title = "Ando BOT — Sécurité & Quotas",
                    icon = { Icon(Icons.Filled.SmartToy, null, tint = MaterialTheme.colorScheme.primary) }
                ) {
                    Text(
                        text = "Protection batterie & réseau : Ando BOT se met en pause proprement si une règle est franchie.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("Batterie minimale requise (hors charge)", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "Aucune", 10 to "10%", 15 to "15%", 25 to "25%").forEach { (pct, label) ->
                            FilterChip(
                                selected = settings.botMinBatteryPercent == pct,
                                onClick = { onSetBotMinBatteryPercent(pct) },
                                label = { Text(label) }
                            )
                        }
                    }

                    SettingsSwitchRow(
                        title = "Wi-Fi uniquement pour Ando BOT",
                        subtitle = "Interrompt ou empêche l'automatisation sur données mobiles (4G/5G)",
                        checked = settings.botWifiOnly,
                        onCheckedChange = onSetBotWifiOnly,
                        testTag = "settings_bot_wifi_only_switch"
                    )

                    Text("Limite de tâches par heure", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "Illimitée", 20 to "20 / h", 40 to "40 / h", 80 to "80 / h").forEach { (limit, label) ->
                            FilterChip(
                                selected = settings.botHourlyLimit == limit,
                                onClick = { onSetBotHourlyLimit(limit) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }

            // 6. Account & E2EE Sync
            item {
                SettingsSectionCard(
                    title = "Compte Gmail & Synchronisation E2EE",
                    icon = { Icon(Icons.Filled.Shield, null, tint = MaterialTheme.colorScheme.primary) }
                ) {
                    if (currentUserEmail == null) {
                        Text(
                            text = "Mode hors ligne local actif. Connectez votre compte Gmail/Google pour synchroniser vos favoris, paramètres et onglets E2EE.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        authError?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        GoogleSignInButton(
                            onAuthSuccess = {
                                authError = null
                                onGoogleSignInSuccess()
                            },
                            onAuthError = { authError = it },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            text = "Connecté : $currentUserEmail",
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (e2eeSyncState is E2eeSyncUiState.Unlocked) {
                            Text(
                                text = "Clé E2EE active : ${e2eeSyncState.fingerprint}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFamily,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        Button(
                            onClick = onSignOut,
                            modifier = Modifier.fillMaxWidth().testTag("sign_out_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, null, Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Se déconnecter")
                        }
                    }
                }
            }

            // 7. App Updates & About
            item {
                SettingsSectionCard(
                    title = "Mises à jour & À propos",
                    icon = { Icon(Icons.Filled.SystemUpdate, null, tint = MaterialTheme.colorScheme.primary) }
                ) {
                    val updateSummary = when {
                        otaSyncState is OtaSyncState.Syncing -> "Synchronisation interne en cours…"
                        otaSyncState is OtaSyncState.Updated -> otaSyncState.summary
                        updateCheckState is AppUpdateCheckState.Available -> "Release v${updateCheckState.metadata.latestVersionName} publiée • Contenu OTA #${settings.otaContentVersion}"
                        updateCheckState is AppUpdateCheckState.UpToDate -> "À jour (v${updateCheckState.currentVersionName} • OTA #${settings.otaContentVersion})"
                        updateCheckState is AppUpdateCheckState.Checking -> "Vérification en cours…"
                        updateCheckState is AppUpdateCheckState.Error -> updateCheckState.message
                        else -> "App v${BuildConfig.VERSION_NAME} • Contenu OTA v${settings.otaContentVersionName} (#${settings.otaContentVersion})"
                    }
                    Text(updateSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (settings.otaLastSyncSummary.isNotBlank()) {
                        Text(
                            text = settings.otaLastSyncSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    SettingsSwitchRow(
                        title = "Auto-mise à jour interne (sans APK)",
                        subtitle = "Installe automatiquement les nouveaux fichiers d'extensions, filtres et éléments dans l'app",
                        checked = settings.otaAutoSyncEnabled,
                        onCheckedChange = onToggleOtaAutoSync,
                        testTag = "settings_ota_auto_sync_switch"
                    )
                    Button(
                        onClick = {
                            onSyncOtaNow()
                            onOpenUpdateDialog()
                        },
                        modifier = Modifier.fillMaxWidth().testTag("settings_check_update_btn")
                    ) {
                        Icon(Icons.Filled.SystemUpdate, null, Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Mettre à jour dans l'app (sans APK)")
                    }
                    OutlinedButton(
                        onClick = onOpenAbout,
                        modifier = Modifier.fillMaxWidth().testTag("settings_open_about_btn")
                    ) {
                        Icon(Icons.Filled.Info, null, Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("À propos de Kestrel • Ralambomanana Ando")
                    }
                }
            }
        }
    }

    if (showBackupPassphraseDialog && pendingBackupUri != null) {
        var passphrase by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                showBackupPassphraseDialog = false
                pendingBackupUri = null
            },
            title = {
                Text(if (backupDialogIsExport) "Chiffrer la sauvegarde" else "Déchiffrer la sauvegarde")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (backupDialogIsExport) "Choisissez une phrase secrète (6+ caractères) pour chiffrer vos favoris, mots de passe, règles et profils."
                        else "Saisissez la phrase secrète utilisée lors de l'exportation de ce fichier .kestrelbackup.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Phrase secrète") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("backup_passphrase_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = passphrase.length >= 6,
                    onClick = {
                        val uri = pendingBackupUri
                        showBackupPassphraseDialog = false
                        pendingBackupUri = null
                        if (uri != null) {
                            if (backupDialogIsExport) onExportEncryptedBackup(passphrase, uri)
                            else onImportEncryptedBackup(passphrase, uri)
                        }
                    },
                    modifier = Modifier.testTag("confirm_backup_passphrase_btn")
                ) {
                    Text(if (backupDialogIsExport) "Exporter" else "Importer")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showBackupPassphraseDialog = false
                        pendingBackupUri = null
                    }
                ) { Text("Annuler") }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                icon()
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}

