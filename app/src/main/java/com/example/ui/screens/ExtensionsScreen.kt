package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.ViewSidebar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.local.ExtensionEntity
import com.example.data.local.UserscriptEntity
import com.example.engine.AndoBotSnapshot
import com.example.engine.BuiltinPrSocialExtensionSource
import com.example.engine.ExtensionContextMenuItem
import com.example.engine.ExtensionDebugLogEntry
import com.example.engine.ExtensionFileEntry
import com.example.engine.ExtensionManager
import com.example.engine.ExtensionManifestParser
import com.example.engine.KestrelBotRuntime
import com.example.engine.UserscriptCodec
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExtensionsScreen(
    extensions: List<ExtensionEntity>,
    userscripts: List<UserscriptEntity>,
    debugLogs: List<ExtensionDebugLogEntry>,
    extensionManager: ExtensionManager,
    activeTabId: String,
    activeTabUrl: String,
    activeTabTitle: String,
    contextMenus: List<ExtensionContextMenuItem>,
    pendingConsentExtension: ExtensionEntity?,
    onConfirmExtensionConsent: (ExtensionEntity, Boolean) -> Unit,
    onImportFolder: (Uri) -> Unit,
    onImportArchive: (Uri) -> Unit,
    onExportExtensionZip: (ExtensionEntity, Uri) -> Unit,
    onCreateCustomExtension: (String, String, String, String, String, String) -> Unit,
    onToggleExtension: (ExtensionEntity, Boolean) -> Unit,
    onDeleteExtension: (ExtensionEntity) -> Unit,
    onImportUserscriptUri: (Uri) -> Unit,
    onSaveUserscriptRaw: (String, String?) -> Unit,
    onToggleUserscript: (UserscriptEntity, Boolean) -> Unit,
    onDeleteUserscript: (UserscriptEntity) -> Unit,
    onClearDebugLogs: () -> Unit,
    onLoadFiles: suspend (ExtensionEntity) -> List<ExtensionFileEntry>,
    onReadFile: suspend (ExtensionEntity, String) -> String,
    onSaveFile: suspend (ExtensionEntity, String, String) -> Result<Unit>,
    onLoadPopupHtml: suspend (ExtensionEntity) -> String,
    onOpenSidePanel: (ExtensionEntity) -> Unit,
    onRelayMessageToActiveTab: (String, String) -> Unit,
    onExecuteFilesInActiveTab: (String, List<String>) -> Unit,
    onTriggerContextMenu: (ExtensionContextMenuItem) -> Unit,
    onOpenTabUrl: (String) -> Unit,
    onDownloadUrl: (url: String, filename: String) -> Unit,
    onDownloadMediaWithMode: (url: String, filename: String, mode: String) -> Unit,
    onInspectM3u8VariantsJson: suspend (String) -> String,
    onInstallIframeMediaExt: () -> Unit,
    onInstallPrSocialExt: () -> Unit = {},
    botSnapshot: AndoBotSnapshot = AndoBotSnapshot(),
    notifPanelPinned: Boolean = false,
    openAndoBotSignal: Boolean = false,
    onConsumeOpenAndoBotSignal: () -> Unit = {},
    onToggleAndoBotNotifMode: (Boolean) -> Unit = {},
    onPinAndoBotWidget: () -> Unit = {},
    isInstallingChromeExt: Boolean,
    onInstallFromChromeWebStore: (String) -> Unit,
    onOpenChromeWebStoreBrowser: () -> Unit,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onToggleAndoBotNotifMode(true)
        } else {
            onShowMessage("Autorisez les notifications pour afficher le journal Ando BOT en notification.")
        }
    }

    val requestEnableAndoBotNotif: (Boolean) -> Unit = { enable ->
        if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onToggleAndoBotNotifMode(enable)
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var debugLevelFilter by remember { mutableStateOf("ALL") }

    val folderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) onImportFolder(uri)
    }

    val archiveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportArchive(uri)
    }

    val userscriptLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportUserscriptUri(uri)
    }

    var exportTargetExt by remember { mutableStateOf<ExtensionEntity?>(null) }
    val exportZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val ext = exportTargetExt
        exportTargetExt = null
        if (uri != null && ext != null) {
            onExportExtensionZip(ext, uri)
        }
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var showChromeStoreDialog by remember { mutableStateOf(false) }
    var inspectedExtension by remember { mutableStateOf<ExtensionEntity?>(null) }
    var popupExtension by remember { mutableStateOf<ExtensionEntity?>(null) }
    var showUserscriptEditor by remember { mutableStateOf(false) }
    var editingUserscript by remember { mutableStateOf<UserscriptEntity?>(null) }

    LaunchedEffect(openAndoBotSignal, extensions) {
        if (openAndoBotSignal) {
            val andoExt = extensions.firstOrNull { it.id == BuiltinPrSocialExtensionSource.EXTENSION_ID }
            if (andoExt != null) {
                selectedTab = 0
                popupExtension = andoExt
                onConsumeOpenAndoBotSignal()
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("Extensions & Scripts") },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("extensions_back_btn")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                        }
                    }
                )
                PrimaryTabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Extensions (${extensions.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("ext_tab_extensions")
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Userscripts (${userscripts.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("ext_tab_userscripts")
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("Console (${debugLogs.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("ext_tab_debug")
                    )
                }
            }
        }
    ) { padding ->
        when (selectedTab) {
            0 -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Importer des extensions Chrome / Firefox",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Chargez depuis le Chrome Web Store, un dossier non empaqueté (MV2/MV3), une archive .zip / .xpi / .crx, ou créez une extension locale avec panneau latéral.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        AnimatedVisibility(visible = isInstallingChromeExt) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Text(
                                    text = "Téléchargement et extraction de l'extension depuis Chrome Web Store…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { showChromeStoreDialog = true },
                                modifier = Modifier.testTag("open_chrome_web_store_dialog_btn")
                            ) {
                                Icon(Icons.Filled.Download, null, Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Chrome Web Store")
                            }
                            FilledTonalButton(
                                onClick = { folderLauncher.launch(null) },
                                modifier = Modifier.testTag("import_unpacked_folder_btn")
                            ) {
                                Icon(Icons.Filled.CreateNewFolder, null, Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Dossier non empaqueté")
                            }
                            FilledTonalButton(
                                onClick = {
                                    archiveLauncher.launch(
                                        arrayOf(
                                            "application/zip",
                                            "application/x-zip-compressed",
                                            "application/x-xpinstall",
                                            "application/octet-stream",
                                            "*/*"
                                        )
                                    )
                                },
                                modifier = Modifier.testTag("import_archive_btn")
                            ) {
                                Icon(Icons.Filled.Archive, null, Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(".zip / .xpi / .crx")
                            }
                            OutlinedButton(
                                onClick = { showCreateDialog = true },
                                modifier = Modifier.testTag("create_custom_extension_btn")
                            ) {
                                Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Créer")
                            }
                            FilledTonalButton(
                                onClick = onInstallIframeMediaExt,
                                modifier = Modifier.testTag("install_iframe_media_ext_btn")
                            ) {
                                Icon(Icons.Filled.ViewSidebar, null, Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Capture Vidéo & Iframe")
                            }
                            FilledTonalButton(
                                onClick = onInstallPrSocialExt,
                                modifier = Modifier.testTag("install_pr_social_ext_btn")
                            ) {
                                Icon(Icons.Filled.Extension, null, Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Ando BOT")
                            }
                        }
                    }
                }
            }

            if (contextMenus.isNotEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Menus contextuels enregistrés (${contextMenus.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                contextMenus.forEach { menu ->
                                    AssistChip(
                                        onClick = { onTriggerContextMenu(menu) },
                                        label = { Text("${menu.extensionName} : ${menu.title}") }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (extensions.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Filled.Extension,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "Aucune extension installée",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Importez une extension Chrome/Firefox et ouvrez son popup ou son panneau latéral pendant que vous naviguez.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(extensions, key = { it.id }) { ext ->
                    ExtensionCard(
                        ext = ext,
                        botSnapshot = botSnapshot,
                        notifPanelPinned = notifPanelPinned,
                        onToggle = { onToggleExtension(ext, it) },
                        onInspect = { inspectedExtension = ext },
                        onOpenPopup = { popupExtension = ext },
                        onOpenSidePanel = { onOpenSidePanel(ext) },
                        onToggleAndoBotNotifMode = requestEnableAndoBotNotif,
                        onPinAndoBotWidget = onPinAndoBotWidget,
                        onStartStopAndoBotHeadless = { start ->
                            if (start) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                KestrelBotRuntime.startBot(context)
                            } else {
                                KestrelBotRuntime.stopBot(context)
                            }
                        },
                        onExportZip = {
                            exportTargetExt = ext
                            val cleanName = ext.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { ext.id }
                            exportZipLauncher.launch("$cleanName-kestrel.zip")
                        },
                        onDelete = { onDeleteExtension(ext) }
                    )
                }
            }
        }

            1 -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Gestionnaire de Userscripts (.user.js)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Compatible ==UserScript== (@match, @exclude, @run-at document-start/end, GM_getValue, GM_setValue, GM_addStyle).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { userscriptLauncher.launch(arrayOf("*/*")) },
                                    modifier = Modifier.weight(1f).testTag("import_userscript_btn")
                                ) {
                                    Icon(Icons.Filled.UploadFile, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Importer .user.js")
                                }
                                FilledTonalButton(
                                    onClick = {
                                        editingUserscript = null
                                        showUserscriptEditor = true
                                    },
                                    modifier = Modifier.weight(1f).testTag("create_userscript_btn")
                                ) {
                                    Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Créer")
                                }
                            }
                        }
                    }
                }
                if (userscripts.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp).fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.Code, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                                Text("Aucun userscript installé", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Importez un script Tampermonkey/Greasemonkey (.user.js) ou écrivez le vôtre.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(userscripts, key = { it.id }) { script ->
                        val patterns = remember(script.matchPatternsJson) {
                            UserscriptCodec.decodePatterns(script.matchPatternsJson)
                        }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier.fillMaxWidth().testTag("userscript_card_${script.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${script.name}  v${script.version}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "${script.runAt} • ${patterns.joinToString(", ")}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFamily,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Switch(
                                        checked = script.enabled,
                                        onCheckedChange = { onToggleUserscript(script, it) },
                                        modifier = Modifier.testTag("userscript_toggle_${script.id}")
                                    )
                                }
                                if (script.description.isNotBlank()) {
                                    Text(
                                        text = script.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            editingUserscript = script
                                            showUserscriptEditor = true
                                        },
                                        modifier = Modifier.testTag("edit_userscript_${script.id}")
                                    ) {
                                        Icon(Icons.Filled.Edit, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Éditer")
                                    }
                                    IconButton(
                                        onClick = { onDeleteUserscript(script) },
                                        modifier = Modifier.testTag("delete_userscript_${script.id}")
                                    ) {
                                        Icon(
                                            Icons.Filled.Delete,
                                            contentDescription = "Supprimer le userscript",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                val filteredLogs = remember(debugLogs, debugLevelFilter) {
                    if (debugLevelFilter == "ALL") debugLogs
                    else debugLogs.filter { it.level.equals(debugLevelFilter, ignoreCase = true) }
                }
                val timeFmt = remember { DateFormat.getTimeInstance(DateFormat.MEDIUM) }
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Filled.BugReport, null, tint = MaterialTheme.colorScheme.primary)
                                        Text(
                                            text = "Console WebExtensions (${filteredLogs.size})",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Row {
                                        IconButton(
                                            onClick = {
                                                val dump = filteredLogs.joinToString("\n") { entry ->
                                                    "[${timeFmt.format(Date(entry.timestamp))}] [${entry.level}] [${entry.extensionName}/${entry.source}] ${entry.message}"
                                                }
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("Kestrel Extension Logs", dump))
                                                onShowMessage("${filteredLogs.size} ligne(s) copiée(s).")
                                            },
                                            modifier = Modifier.testTag("copy_ext_debug_logs_btn")
                                        ) {
                                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copier les journaux")
                                        }
                                        IconButton(
                                            onClick = onClearDebugLogs,
                                            modifier = Modifier.testTag("clear_ext_debug_logs_btn")
                                        ) {
                                            Icon(Icons.Filled.ClearAll, contentDescription = "Effacer la console")
                                        }
                                    }
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("ALL" to "Tous", "ERROR" to "Erreurs", "WARN" to "Alertes", "API" to "API", "INFO" to "Info").forEach { (lvl, label) ->
                                        FilterChip(
                                            selected = debugLevelFilter == lvl,
                                            onClick = { debugLevelFilter = lvl },
                                            label = { Text(label) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (filteredLogs.isEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Aucun événement capturé pour ce filtre.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(20.dp)
                                )
                            }
                        }
                    } else {
                        items(filteredLogs, key = { it.id }) { entry ->
                            val badgeColor = when (entry.level) {
                                "ERROR" -> MaterialTheme.colorScheme.errorContainer
                                "WARN" -> MaterialTheme.colorScheme.tertiaryContainer
                                "API" -> MaterialTheme.colorScheme.secondaryContainer
                                else -> MaterialTheme.colorScheme.primaryContainer
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(shape = RoundedCornerShape(6.dp), color = badgeColor) {
                                            Text(
                                                text = entry.level,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = "${entry.extensionName} • ${entry.source}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = timeFmt.format(Date(entry.timestamp)),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFamily,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = entry.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = JetBrainsMonoFamily
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (pendingConsentExtension != null) {
        ExtensionPermissionConsentDialog(
            extension = pendingConsentExtension,
            onConfirm = { approved -> onConfirmExtensionConsent(pendingConsentExtension, approved) }
        )
    }

    if (showChromeStoreDialog) {
        ChromeWebStoreInstallDialog(
            isInstalling = isInstallingChromeExt,
            onDismiss = { showChromeStoreDialog = false },
            onOpenStoreBrowser = {
                showChromeStoreDialog = false
                onOpenChromeWebStoreBrowser()
            },
            onInstall = { urlOrId ->
                onInstallFromChromeWebStore(urlOrId)
                showChromeStoreDialog = false
            }
        )
    }

    if (showCreateDialog) {
        CreateExtensionDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, version, desc, matches, js, css ->
                onCreateCustomExtension(name, version, desc, matches, js, css)
                showCreateDialog = false
            }
        )
    }

    inspectedExtension?.let { ext ->
        ExtensionInspectorDialog(
            extension = ext,
            onLoadFiles = onLoadFiles,
            onReadFile = onReadFile,
            onSaveFile = onSaveFile,
            onShowMessage = onShowMessage,
            onDismiss = { inspectedExtension = null }
        )
    }

    popupExtension?.let { ext ->
        ExtensionPopupDialog(
            extension = ext,
            extensionManager = extensionManager,
            activeTabId = activeTabId,
            activeTabUrl = activeTabUrl,
            activeTabTitle = activeTabTitle,
            loadPopupHtml = { onLoadPopupHtml(ext) },
            onRelayMessageToActiveTab = onRelayMessageToActiveTab,
            onExecuteFilesInActiveTab = onExecuteFilesInActiveTab,
            onOpenTabUrl = onOpenTabUrl,
            onDownloadUrl = onDownloadUrl,
            onDownloadMediaWithMode = onDownloadMediaWithMode,
            onInspectM3u8VariantsJson = onInspectM3u8VariantsJson,
            onDismiss = { popupExtension = null }
        )
    }

    if (showUserscriptEditor) {
        UserscriptEditorDialog(
            existing = editingUserscript,
            onDismiss = {
                showUserscriptEditor = false
                editingUserscript = null
            },
            onSave = { source ->
                onSaveUserscriptRaw(source, editingUserscript?.id)
                showUserscriptEditor = false
                editingUserscript = null
            }
        )
    }
}

@Composable
private fun UserscriptEditorDialog(
    existing: UserscriptEntity?,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val defaultTemplate = remember {
        """
        // ==UserScript==
        // @name        Mon Script Kestrel
        // @namespace   kestrel.local
        // @version     1.0
        // @description Personnalise la page courante
        // @match       *://*/*
        // @run-at      document_end
        // ==/UserScript==

        (function() {
          'use strict';
          // Votre code ici
        })();
        """.trimIndent()
    }
    var rawCode by remember(existing?.id) {
        mutableStateOf(existing?.code ?: defaultTemplate)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Nouveau Userscript" else "Éditer : ${existing.name}") },
        text = {
            OutlinedTextField(
                value = rawCode,
                onValueChange = { rawCode = it },
                minLines = 10,
                maxLines = 16,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                modifier = Modifier.fillMaxWidth().testTag("userscript_source_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { if (rawCode.isNotBlank()) onSave(rawCode) },
                enabled = rawCode.isNotBlank(),
                modifier = Modifier.testTag("save_userscript_btn")
            ) {
                Text("Enregistrer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}

@Composable
fun ExtensionPermissionConsentDialog(
    extension: ExtensionEntity,
    onConfirm: (approved: Boolean) -> Unit
) {
    val allPerms = remember(extension.permissionsJson) {
        ExtensionManifestParser.parsePermissions(extension.permissionsJson)
    }
    val sensitivePerms = remember(allPerms) {
        ExtensionManifestParser.findSensitivePermissions(allPerms)
    }
    AlertDialog(
        onDismissRequest = { onConfirm(false) },
        icon = { Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Autoriser « ${extension.name} » ?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Cette extension demande l'accès aux autorisations suivantes :",
                    style = MaterialTheme.typography.bodySmall
                )
                (sensitivePerms.ifEmpty { allPerms }).take(8).forEach { perm ->
                    Text(
                        text = "• $perm",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = JetBrainsMonoFamily
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(true) },
                modifier = Modifier.testTag("ext_consent_approve_btn")
            ) {
                Text("Approuver & Activer")
            }
        },
        dismissButton = {
            TextButton(
                onClick = { onConfirm(false) },
                modifier = Modifier.testTag("ext_consent_deny_btn")
            ) {
                Text("Laisser désactivée")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExtensionCard(
    ext: ExtensionEntity,
    botSnapshot: AndoBotSnapshot,
    notifPanelPinned: Boolean,
    onToggle: (Boolean) -> Unit,
    onInspect: () -> Unit,
    onOpenPopup: () -> Unit,
    onOpenSidePanel: () -> Unit,
    onToggleAndoBotNotifMode: (Boolean) -> Unit,
    onPinAndoBotWidget: () -> Unit,
    onStartStopAndoBotHeadless: (Boolean) -> Unit,
    onExportZip: () -> Unit,
    onDelete: () -> Unit
) {
    val permissions = remember(ext.permissionsJson) {
        ExtensionManifestParser.parsePermissions(ext.permissionsJson)
    }
    val contentScripts = remember(ext.contentScriptsJson) {
        ExtensionManifestParser.parseContentScripts(ext.contentScriptsJson)
    }
    val isAndoBot = ext.id == BuiltinPrSocialExtensionSource.EXTENSION_ID

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier.fillMaxWidth().testTag("extension_card_${ext.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${ext.name}  v${ext.version}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "MV${ext.manifestVersion} • ${
                            when (ext.sourceType) {
                                "CHROME_WEB_STORE" -> "Chrome Web Store"
                                "UNPACKED_FOLDER" -> "Dossier non empaqueté"
                                "ZIP_ARCHIVE" -> "Archive extraite"
                                else -> "Locale"
                            }
                        } • ${contentScripts.size} script(s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = ext.enabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("extension_toggle_${ext.id}")
                )
            }

            if (ext.description.isNotBlank()) {
                Text(
                    text = ext.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (isAndoBot) {
                val notifActive = botSnapshot.notifModeEnabled && (notifPanelPinned || botSnapshot.isRunning)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (botSnapshot.isRunning) {
                                    "ACTIF • ${botSnapshot.done} validées • ${botSnapshot.skipped} prises • ${botSnapshot.bugs} bugs"
                                } else {
                                    "Mode Arrière-plan • ${botSnapshot.done} validées • ${botSnapshot.bugs} bugs"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (botSnapshot.isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = notifActive,
                                onClick = { onToggleAndoBotNotifMode(!notifActive) },
                                label = {
                                    Text(if (notifActive) "Notif Logs + Panel : ON" else "Mode Notification")
                                },
                                modifier = Modifier.testTag("ando_bot_notif_mode_btn")
                            )
                            AssistChip(
                                onClick = onPinAndoBotWidget,
                                label = { Text("Widget écran") },
                                modifier = Modifier.testTag("ando_bot_pin_widget_btn")
                            )
                            FilledTonalButton(
                                onClick = { onStartStopAndoBotHeadless(!botSnapshot.isRunning) },
                                modifier = Modifier.testTag("ando_bot_headless_toggle_btn")
                            ) {
                                Text(if (botSnapshot.isRunning) "■ Stopper" else "▶ Lancer sans ouvrir")
                            }
                        }
                    }
                }
            }

            if (permissions.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    permissions.take(6).forEach { perm ->
                        AssistChip(onClick = {}, label = { Text(perm) })
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilledTonalButton(
                    onClick = onOpenSidePanel,
                    enabled = ext.enabled,
                    modifier = Modifier.testTag("extension_sidepanel_${ext.id}")
                ) {
                    Icon(Icons.Filled.ViewSidebar, null, Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Panneau live")
                }
                if (!ext.popupPath.isNullOrBlank()) {
                    OutlinedButton(onClick = onOpenPopup) {
                        Icon(Icons.Filled.OpenInNew, null, Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Popup")
                    }
                }
                OutlinedButton(onClick = onInspect) {
                    Icon(Icons.Filled.Code, null, Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Code")
                }
                OutlinedButton(
                    onClick = onExportZip,
                    modifier = Modifier.testTag("export_extension_zip_${ext.id}")
                ) {
                    Icon(Icons.Filled.FileDownload, null, Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Exporter .zip")
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Supprimer l'extension",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun ChromeWebStoreInstallDialog(
    isInstalling: Boolean,
    onDismiss: () -> Unit,
    onOpenStoreBrowser: () -> Unit,
    onInstall: (String) -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    val detectedId = remember(inputText) { ExtensionManager.extractChromeStoreExtensionId(inputText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Installer depuis Chrome Web Store") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Ouvrez le Chrome Web Store dans Kestrel pour installer en 1 toucher depuis n'importe quelle fiche, ou collez l'URL / ID (32 caractères) d'une extension ou d'un fichier .crx.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = onOpenStoreBrowser,
                    modifier = Modifier.fillMaxWidth().testTag("browse_chrome_web_store_btn")
                ) {
                    Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Ouvrir Chrome Web Store")
                }
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    label = { Text("URL Chrome Web Store, ID ou lien .crx") },
                    placeholder = { Text("https://chromewebstore.google.com/detail/...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("chrome_web_store_url_input")
                )
                if (detectedId != null) {
                    Text(
                        text = "ID détecté : $detectedId",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (inputText.isNotBlank()) onInstall(inputText.trim()) },
                enabled = inputText.isNotBlank() && !isInstalling,
                modifier = Modifier.testTag("confirm_chrome_web_store_install_btn")
            ) {
                Text("Télécharger & Installer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}

@Composable
private fun CreateExtensionDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var version by remember { mutableStateOf("1.0.0") }
    var description by remember { mutableStateOf("") }
    var matchPattern by remember { mutableStateOf("<all_urls>") }
    var jsCode by remember {
        mutableStateOf(
            "// Script injecté (compatible chrome.storage & chrome.runtime.onMessage)\nchrome.runtime.onMessage.addListener(function(msg) {\n  console.log('Message reçu du panneau :', msg);\n});"
        )
    }
    var cssCode by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Créer une extension MV3") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nom de l'extension") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = version,
                    onValueChange = { version = it },
                    label = { Text("Version") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = matchPattern,
                    onValueChange = { matchPattern = it },
                    label = { Text("Motif URL (matches)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = jsCode,
                    onValueChange = { jsCode = it },
                    label = { Text("Script JS (content.js)") },
                    minLines = 3,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cssCode,
                    onValueChange = { cssCode = it },
                    label = { Text("Feuille CSS (styles.css, optionnel)") },
                    minLines = 2,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onCreate(name.trim(), version.trim(), description.trim(), matchPattern.trim(), jsCode, cssCode)
                    }
                }
            ) {
                Text("Installer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}

@Composable
private fun ExtensionInspectorDialog(
    extension: ExtensionEntity,
    onLoadFiles: suspend (ExtensionEntity) -> List<ExtensionFileEntry>,
    onReadFile: suspend (ExtensionEntity, String) -> String,
    onSaveFile: suspend (ExtensionEntity, String, String) -> Result<Unit>,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<ExtensionFileEntry>>(emptyList()) }
    var selectedPath by remember { mutableStateOf("manifest.json") }
    var editorText by remember { mutableStateOf("") }

    LaunchedEffect(extension.id) {
        files = onLoadFiles(extension)
        val firstPath = files.firstOrNull { it.relativePath == "manifest.json" }?.relativePath
            ?: files.firstOrNull()?.relativePath
            ?: "manifest.json"
        selectedPath = firstPath
        editorText = onReadFile(extension, firstPath)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Inspecteur : ${extension.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(files, key = { it.relativePath }) { file ->
                        FilterChip(
                            selected = selectedPath == file.relativePath,
                            onClick = {
                                selectedPath = file.relativePath
                                scope.launch {
                                    editorText = onReadFile(extension, file.relativePath)
                                }
                            },
                            label = { Text(file.relativePath) }
                        )
                    }
                }
                OutlinedTextField(
                    value = editorText,
                    onValueChange = { editorText = it },
                    minLines = 8,
                    maxLines = 14,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    scope.launch {
                        val res = onSaveFile(extension, selectedPath, editorText)
                        onShowMessage(
                            if (res.isSuccess) "Fichier « $selectedPath » sauvegardé."
                            else "Erreur lors de la sauvegarde."
                        )
                    }
                }
            ) {
                Text("Enregistrer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Fermer") }
        }
    )
}

@Composable
fun ExtensionPopupDialog(
    extension: ExtensionEntity,
    extensionManager: ExtensionManager,
    activeTabId: String,
    activeTabUrl: String,
    activeTabTitle: String,
    loadPopupHtml: suspend () -> String,
    onRelayMessageToActiveTab: (String, String) -> Unit,
    onExecuteFilesInActiveTab: (String, List<String>) -> Unit,
    onOpenTabUrl: (String) -> Unit,
    onDownloadUrl: (String, String) -> Unit,
    onDownloadMediaWithMode: (String, String, String) -> Unit = { url, file, _ -> onDownloadUrl(url, file) },
    onInspectM3u8VariantsJson: suspend (String) -> String = { "[]" },
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(extension.name) },
        text = {
            ExtensionPanelWebView(
                extension = extension,
                extensionManager = extensionManager,
                activeTabId = activeTabId,
                activeTabUrl = activeTabUrl,
                activeTabTitle = activeTabTitle,
                loadHtml = loadPopupHtml,
                onRelayMessageToActiveTab = onRelayMessageToActiveTab,
                onExecuteFilesInActiveTab = onExecuteFilesInActiveTab,
                onOpenTabUrl = onOpenTabUrl,
                onDownloadUrl = onDownloadUrl,
                onDownloadMediaWithMode = onDownloadMediaWithMode,
                onInspectM3u8VariantsJson = onInspectM3u8VariantsJson,
                modifier = Modifier.fillMaxWidth().height(440.dp)
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fermer") }
        }
    )
}

private class BridgeStateHolder(
    @Volatile var tabId: String,
    @Volatile var tabUrl: String,
    @Volatile var tabTitle: String
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ExtensionPanelWebView(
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
    onDownloadMediaWithMode: (String, String, String) -> Unit = { url, file, _ -> onDownloadUrl(url, file) },
    onInspectM3u8VariantsJson: suspend (String) -> String = { "[]" },
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var html by remember(extension.id) { mutableStateOf<String?>(null) }
    val bridgeState = remember { BridgeStateHolder(activeTabId, activeTabUrl, activeTabTitle) }

    SideEffect {
        bridgeState.tabId = activeTabId
        bridgeState.tabUrl = activeTabUrl
        bridgeState.tabTitle = activeTabTitle
    }

    LaunchedEffect(extension.id) {
        html = loadHtml()
    }

    val content = html
    if (content == null) {
        Text("Chargement de l'extension…", modifier = Modifier.padding(12.dp))
    } else if (content.isBlank()) {
        Text("Interface HTML introuvable.", modifier = Modifier.padding(12.dp))
    } else {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    tag = extension.id
                    extensionManager.registerPanelWebView(extension.id, this)
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?
                        ): Boolean {
                            extensionManager.unregisterPanelWebView(extension.id, this@apply)
                            view?.removeAllViews()
                            view?.destroy()
                            return true
                        }
                    }
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    addJavascriptInterface(
                        extensionManager.createExtJsBridge(scope),
                        "KestrelExtBridge"
                    )
                    addJavascriptInterface(
                        extensionManager.createPanelJsBridge(
                            getTabIdOverride = { bridgeState.tabId },
                            getTabUrlOverride = { bridgeState.tabUrl },
                            getTabTitleOverride = { bridgeState.tabTitle },
                            onOpenTabFallback = onOpenTabUrl,
                            onDownloadFallback = onDownloadMediaWithMode,
                            onExecuteFilesFallback = onExecuteFilesInActiveTab,
                            onRelayMessageFallback = onRelayMessageToActiveTab,
                            onInspectM3u8JsonOverride = onInspectM3u8VariantsJson
                        ),
                        "KestrelPanelBridge"
                    )
                    loadDataWithBaseURL(
                        "https://extension.kestrel.local/",
                        content,
                        "text/html",
                        "UTF-8",
                        null
                    )
                }
            },
            update = { wv ->
                val prevId = wv.tag as? String
                if (prevId != extension.id) {
                    if (prevId != null) {
                        extensionManager.unregisterPanelWebView(prevId, wv)
                    }
                    wv.tag = extension.id
                    extensionManager.registerPanelWebView(extension.id, wv)
                    wv.loadDataWithBaseURL(
                        "https://extension.kestrel.local/",
                        content,
                        "text/html",
                        "UTF-8",
                        null
                    )
                }
            },
            onRelease = { wv ->
                val extId = (wv.tag as? String) ?: extension.id
                extensionManager.unregisterPanelWebView(extId, wv)
                wv.stopLoading()
                wv.removeAllViews()
                wv.destroy()
            },
            modifier = modifier
        )
    }
}

