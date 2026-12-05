package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BorderAll
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.ConsoleLogEntry
import com.example.engine.ConsoleLogLevel
import com.example.engine.CssThemeAnalysis
import com.example.engine.DomInspectionResult
import com.example.engine.NetworkLogEntry
import com.example.engine.NetworkRequestStatus
import com.example.engine.NetworkThrottleProfile
import com.example.engine.PageLinksMediaResult
import com.example.engine.SelectedDomNode
import com.example.engine.SeoAuditResult
import com.example.engine.StorageInspectionResult
import com.example.engine.WebVitalsReport
import com.example.ui.theme.JetBrainsMonoFamily

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DevToolsPanel(
    domAnalysis: DomInspectionResult,
    cssThemeAnalysis: CssThemeAnalysis,
    storageAnalysis: StorageInspectionResult,
    seoAudit: SeoAuditResult,
    linksMedia: PageLinksMediaResult,
    networkLogs: List<NetworkLogEntry>,
    consoleLogs: List<ConsoleLogEntry>,
    domOutlinesEnabled: Boolean,
    isDesignMode: Boolean,
    networkThrottleProfile: NetworkThrottleProfile,
    selectedDomNode: SelectedDomNode?,
    webVitals: WebVitalsReport,
    onRefresh: () -> Unit,
    onToggleOutlines: () -> Unit,
    onRunConsoleJs: (String) -> Unit,
    onClearLogs: () -> Unit,
    onRemoveStorageKey: (kind: String, key: String) -> Unit,
    onToggleDesignMode: () -> Unit,
    onHighlightA11y: () -> Unit,
    onInjectCustomCss: (String) -> Unit,
    onExportAuditJson: () -> Unit,
    onSetNetworkThrottle: (NetworkThrottleProfile) -> Unit,
    onExportHar: (Uri) -> Unit,
    onStartNodeInspector: () -> Unit,
    onMutateInspectedNode: (cssText: String?, newText: String?, remove: Boolean) -> Unit,
    onSetCookie: (name: String, value: String) -> Unit,
    onCaptureFullPagePng: () -> Unit,
    onStartEyedropper: () -> Unit,
    onRefreshWebVitals: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)

    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabTitles = listOf("HTML / DOM", "Thème & CSS", "Réseau", "Console JS", "Stockage", "SEO & Médias")

    val harLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) onExportHar(uri)
    }

    Surface(
        tonalElevation = 6.dp,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier.fillMaxSize().testTag("devtools_panel")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Code, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Kestrel DevTools", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = onStartEyedropper, modifier = Modifier.testTag("devtools_eyedropper_btn")) {
                    Icon(Icons.Filled.Colorize, contentDescription = "Pipette couleur", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onCaptureFullPagePng, modifier = Modifier.testTag("devtools_fullshot_btn")) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = "Capture page complète PNG")
                }
                IconButton(onClick = onToggleOutlines, modifier = Modifier.testTag("devtools_outlines_btn")) {
                    Icon(
                        Icons.Filled.BorderAll,
                        contentDescription = "Bordures DOM",
                        tint = if (domOutlinesEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefresh, modifier = Modifier.testTag("devtools_refresh_btn")) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Actualiser l'analyse")
                }
                IconButton(onClick = onClose, modifier = Modifier.testTag("devtools_close_btn")) {
                    Icon(Icons.Filled.Close, contentDescription = "Fermer DevTools")
                }
            }

            PrimaryScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 8.dp) {
                tabTitles.forEachIndexed { index, title ->
                    val labelText = when (index) {
                        2 -> "$title (${networkLogs.size})"
                        3 -> "$title (${consoleLogs.size})"
                        else -> title
                    }
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(labelText, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }

            when (selectedTab) {
                0 -> DomInspectorTab(
                    dom = domAnalysis,
                    domOutlinesEnabled = domOutlinesEnabled,
                    isDesignMode = isDesignMode,
                    selectedDomNode = selectedDomNode,
                    onToggleOutlines = onToggleOutlines,
                    onToggleDesignMode = onToggleDesignMode,
                    onStartNodeInspector = onStartNodeInspector,
                    onMutateInspectedNode = onMutateInspectedNode,
                    onCopyHtml = {
                        copyText(context, "HTML DOM", domAnalysis.htmlSnippet)
                        onShowMessage("Code HTML copié dans le presse-papiers.")
                    }
                )
                1 -> ThemeCssInspectorTab(
                    css = cssThemeAnalysis,
                    onInjectCustomCss = onInjectCustomCss,
                    onStartEyedropper = onStartEyedropper,
                    onCaptureFullPagePng = onCaptureFullPagePng,
                    onCopyHex = { hex ->
                        copyText(context, "Couleur CSS", hex)
                        onShowMessage("Couleur $hex copiée.")
                    }
                )
                2 -> NetworkMonitorTab(
                    logs = networkLogs,
                    throttleProfile = networkThrottleProfile,
                    onSetThrottleProfile = onSetNetworkThrottle,
                    onExportHar = { harLauncher.launch("kestrel_network_${System.currentTimeMillis()}.har.json") },
                    onClear = onClearLogs
                )
                3 -> ConsoleReplTab(logs = consoleLogs, onRunCode = onRunConsoleJs, onClear = onClearLogs)
                4 -> StorageAndPerfTab(
                    storage = storageAnalysis,
                    webVitals = webVitals,
                    onRefreshWebVitals = onRefreshWebVitals,
                    onSetCookie = onSetCookie,
                    onRemoveStorageKey = onRemoveStorageKey
                )
                5 -> SeoAndMediaTab(
                    seo = seoAudit,
                    linksMedia = linksMedia,
                    onHighlightA11y = onHighlightA11y,
                    onExportAuditJson = onExportAuditJson,
                    onOpenUrl = onOpenUrl
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DomInspectorTab(
    dom: DomInspectionResult,
    domOutlinesEnabled: Boolean,
    isDesignMode: Boolean,
    selectedDomNode: SelectedDomNode?,
    onToggleOutlines: () -> Unit,
    onToggleDesignMode: () -> Unit,
    onStartNodeInspector: () -> Unit,
    onMutateInspectedNode: (cssText: String?, newText: String?, remove: Boolean) -> Unit,
    onCopyHtml: () -> Unit
) {
    var inlineCss by remember(selectedDomNode?.selector) { mutableStateOf("") }
    var editedText by remember(selectedDomNode?.selector, selectedDomNode?.innerText) {
        mutableStateOf(selectedDomNode?.innerText.orEmpty())
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MetricBadge("Noeuds DOM", "${dom.elementCount}")
                MetricBadge("Scripts", "${dom.scriptsCount}")
                MetricBadge("Stylesheets", "${dom.stylesheetsCount}")
                MetricBadge("Images", "${dom.imagesCount}")
                MetricBadge("Liens", "${dom.linksCount}")
                MetricBadge("Formulaires", "${dom.formsCount}")
            }
        }

        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = onStartNodeInspector, modifier = Modifier.testTag("devtools_node_picker_btn")) {
                    Icon(Icons.Filled.TouchApp, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Inspecter un nœud")
                }
                FilledTonalButton(onClick = onToggleOutlines) {
                    Icon(Icons.Filled.BorderAll, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (domOutlinesEnabled) "Masquer DOM" else "Grille DOM")
                }
                FilledTonalButton(onClick = onToggleDesignMode) {
                    Icon(Icons.Filled.Edit, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isDesignMode) "Édition : ON" else "Éditer page")
                }
                OutlinedButton(onClick = onCopyHtml, enabled = dom.htmlSnippet.isNotBlank()) {
                    Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copier HTML")
                }
            }
        }

        if (selectedDomNode != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().testTag("devtools_selected_node_card")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Nœud sélectionné : <${selectedDomNode.tagName}> ${selectedDomNode.selector}",
                            style = MaterialTheme.typography.titleSmall,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "display: ${selectedDomNode.display} • font: ${selectedDomNode.fontSize} • color: ${selectedDomNode.computedColor} • bg: ${selectedDomNode.computedBg}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily
                        )
                        OutlinedTextField(
                            value = editedText,
                            onValueChange = { editedText = it },
                            label = { Text("Texte (innerText)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = inlineCss,
                            onValueChange = { inlineCss = it },
                            label = { Text("Style inline CSS (ex: color: red; font-size: 20px;)") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    onMutateInspectedNode(
                                        inlineCss.takeIf { it.isNotBlank() },
                                        editedText,
                                        false
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Appliquer") }
                            OutlinedButton(
                                onClick = { onMutateInspectedNode(null, null, true) }
                            ) {
                                Icon(Icons.Filled.Delete, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Supprimer")
                            }
                        }
                    }
                }
            }
        }

        if (dom.metaTags.isNotEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Balises <meta> (${dom.metaTags.size})", style = MaterialTheme.typography.labelLarge)
                        dom.metaTags.forEach { (k, v) ->
                            Text("$k = $v", style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Source HTML active", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = dom.htmlSnippet.ifBlank { "Ouvrez une page Web pour inspecter son DOM HTML." },
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMonoFamily
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemeCssInspectorTab(
    css: CssThemeAnalysis,
    onInjectCustomCss: (String) -> Unit,
    onStartEyedropper: () -> Unit,
    onCaptureFullPagePng: () -> Unit,
    onCopyHex: (String) -> Unit
) {
    var liveCss by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalButton(onClick = onStartEyedropper) {
                    Icon(Icons.Filled.Colorize, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pipette couleur")
                }
                OutlinedButton(onClick = onCaptureFullPagePng) {
                    Icon(Icons.Filled.CameraAlt, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Capture page PNG")
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Palette, null, tint = MaterialTheme.colorScheme.primary)
                        Text("Analyse Thème & Typographie", style = MaterialTheme.typography.titleSmall)
                    }
                    Text("Color-Scheme : ${css.colorScheme}", style = MaterialTheme.typography.bodySmall)
                    if (css.themeColorMeta.isNotBlank()) Text("Meta theme-color : ${css.themeColorMeta}", style = MaterialTheme.typography.bodySmall)
                    Text("Fond <body> : ${css.bodyBgColor.ifBlank { "-" }}  |  Texte : ${css.bodyTextColor.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily)
                    Text("Police Titres : ${css.primaryHeadingFont.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall)
                    Text("Police Corps : ${css.bodyFont.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall)
                    Text("Feuilles CSS : ${css.stylesheetsCount} • Blocs <style> : ${css.inlineStylesCount} • Variables : ${css.cssVariablesCount}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Injecteur CSS en direct", style = MaterialTheme.typography.labelLarge)
                    OutlinedTextField(
                        value = liveCss,
                        onValueChange = { liveCss = it },
                        placeholder = { Text("body { background: #111; color: #eee; }") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onInjectCustomCss(liveCss) }, modifier = Modifier.weight(1f)) { Text("Injecter CSS") }
                        OutlinedButton(onClick = { liveCss = ""; onInjectCustomCss("") }) { Text("Reset") }
                    }
                }
            }
        }

        if (css.frameworkHints.isNotEmpty()) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    css.frameworkHints.forEach { hint -> AssistChip(onClick = {}, label = { Text(hint) }) }
                }
            }
        }

        if (css.dominantColors.isNotEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Palette détectée (toucher pour copier)", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            css.dominantColors.forEach { hex ->
                                val parsedColor = parseHexColorOrNull(hex)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .clickable { onCopyHex(hex) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clip(CircleShape)
                                            .background(parsedColor ?: MaterialTheme.colorScheme.primary)
                                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(hex, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (css.cssVariableSamples.isNotEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Variables CSS (:root)", style = MaterialTheme.typography.labelLarge)
                        css.cssVariableSamples.forEach { (k, v) ->
                            Text("$k: $v;", style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NetworkMonitorTab(
    logs: List<NetworkLogEntry>,
    throttleProfile: NetworkThrottleProfile,
    onSetThrottleProfile: (NetworkThrottleProfile) -> Unit,
    onExportHar: () -> Unit,
    onClear: () -> Unit
) {
    var filterMode by remember { mutableStateOf("ALL") }
    val filtered = remember(logs, filterMode) {
        when (filterMode) {
            "BLOCKED" -> logs.filter { it.status != NetworkRequestStatus.ALLOWED }
            "XHR" -> logs.filter { it.resourceType == "XHR" || it.resourceType == "DOC" }
            else -> logs
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            NetworkThrottleProfile.entries.forEach { profile ->
                FilterChip(
                    selected = throttleProfile == profile,
                    onClick = { onSetThrottleProfile(profile) },
                    label = { Text(profile.labelFr) }
                )
            }
            OutlinedButton(onClick = onExportHar, enabled = logs.isNotEmpty(), modifier = Modifier.testTag("devtools_export_har_btn")) {
                Icon(Icons.Filled.Download, null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Exporter .har")
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(selected = filterMode == "ALL", onClick = { filterMode = "ALL" }, label = { Text("Tout (${logs.size})") })
            FilterChip(selected = filterMode == "BLOCKED", onClick = { filterMode = "BLOCKED" }, label = { Text("Bloquées (${logs.count { it.status != NetworkRequestStatus.ALLOWED }})") })
            FilterChip(selected = filterMode == "XHR", onClick = { filterMode = "XHR" }, label = { Text("DOC/XHR") })
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onClear) { Icon(Icons.Filled.DeleteSweep, contentDescription = "Effacer") }
        }
        HorizontalDivider()
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (filtered.isEmpty()) {
                item {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Wifi, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        Text("Aucune requête capturée.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                items(filtered, key = { it.id }) { entry ->
                    val statusBadge = when (entry.status) {
                        NetworkRequestStatus.ALLOWED -> "OK"
                        NetworkRequestStatus.BLOCKED_AD -> "ADBLOCK"
                        NetworkRequestStatus.BLOCKED_OFFLINE -> "HORS-LIGNE"
                        NetworkRequestStatus.BLOCKED_FIREWALL -> "PARE-FEU"
                    }
                    val statusColor = when (entry.status) {
                        NetworkRequestStatus.ALLOWED -> MaterialTheme.colorScheme.secondary
                        NetworkRequestStatus.BLOCKED_AD -> MaterialTheme.colorScheme.error
                        NetworkRequestStatus.BLOCKED_OFFLINE -> MaterialTheme.colorScheme.tertiary
                        NetworkRequestStatus.BLOCKED_FIREWALL -> MaterialTheme.colorScheme.error
                    }
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(entry.method, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold)
                                Text(entry.resourceType, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(statusBadge, style = MaterialTheme.typography.labelSmall, color = statusColor, fontWeight = FontWeight.Bold)
                                Text(entry.host, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(entry.url, style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConsoleReplTab(logs: List<ConsoleLogEntry>, onRunCode: (String) -> Unit, onClear: () -> Unit) {
    var jsCommand by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = jsCommand,
                onValueChange = { jsCommand = it },
                placeholder = { Text("Exécuter JavaScript (ex: document.title)") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onRunCode(jsCommand); jsCommand = "" }),
                modifier = Modifier.weight(1f).testTag("devtools_console_input")
            )
            IconButton(onClick = { onRunCode(jsCommand); jsCommand = "" }, modifier = Modifier.testTag("devtools_console_run_btn")) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Exécuter JS")
            }
            IconButton(onClick = onClear) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = "Effacer la console")
            }
        }

        FlowRow(modifier = Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("document.title" to "document.title", "Liens" to "document.links.length", "Images" to "document.images.length", "UserAgent" to "navigator.userAgent")
                .forEach { (label, snippet) -> AssistChip(onClick = { onRunCode(snippet) }, label = { Text(label) }) }
        }

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (logs.isEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Terminal, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        Text("Console prête. Saisissez une expression JavaScript ci-dessus.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                items(logs, key = { it.id }) { item ->
                    val textColor = when (item.level) {
                        ConsoleLogLevel.ERROR -> MaterialTheme.colorScheme.error
                        ConsoleLogLevel.WARN -> MaterialTheme.colorScheme.tertiary
                        ConsoleLogLevel.COMMAND -> MaterialTheme.colorScheme.primary
                        ConsoleLogLevel.RESULT -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    Text(item.message, style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily, color = textColor, modifier = Modifier.fillMaxWidth())
                    HorizontalDivider(modifier = Modifier.padding(top = 4.dp), thickness = 0.5.dp)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StorageAndPerfTab(
    storage: StorageInspectionResult,
    webVitals: WebVitalsReport,
    onRefreshWebVitals: () -> Unit,
    onSetCookie: (name: String, value: String) -> Unit,
    onRemoveStorageKey: (kind: String, key: String) -> Unit
) {
    var showAddCookieDialog by remember { mutableStateOf(false) }

    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Speed, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Core Web Vitals & Performance", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        IconButton(onClick = onRefreshWebVitals, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Mesurer Web Vitals", modifier = Modifier.size(18.dp))
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        MetricBadge("TTFB", "${webVitals.ttfbMs} ms")
                        MetricBadge("FCP", "${webVitals.fcpMs} ms")
                        MetricBadge("LCP", "${webVitals.lcpMs} ms")
                        MetricBadge("DOM", "${webVitals.domInteractiveMs.takeIf { it > 0 } ?: storage.domInteractiveMs} ms")
                        MetricBadge("Req.", "${webVitals.requestCount}")
                        MetricBadge("Transfert", "${webVitals.transferKb} Ko")
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Storage, null, tint = MaterialTheme.colorScheme.primary)
                        Text("Stockage Web", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { showAddCookieDialog = true }, modifier = Modifier.testTag("devtools_add_cookie_btn")) {
                            Icon(Icons.Filled.Add, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Cookie")
                        }
                    }
                    Text("DOM Interactive : ${storage.domInteractiveMs} ms  •  Chargement complet : ${storage.loadTimeMs} ms", style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily)
                }
            }
        }
        item { StorageSectionCard("Cookies actifs (${storage.cookiesList.size})", "cookie", storage.cookiesList, onRemoveStorageKey) }
        item { StorageSectionCard("localStorage (${storage.localStorageItems.size})", "localStorage", storage.localStorageItems, onRemoveStorageKey) }
        item { StorageSectionCard("sessionStorage (${storage.sessionStorageItems.size})", "sessionStorage", storage.sessionStorageItems, onRemoveStorageKey) }
    }

    if (showAddCookieDialog) {
        var name by remember { mutableStateOf("") }
        var value by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCookieDialog = false },
            title = { Text("Ajouter / Modifier un cookie") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nom du cookie") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text("Valeur") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        onSetCookie(name.trim(), value)
                        showAddCookieDialog = false
                    }
                }) { Text("Définir") }
            },
            dismissButton = {
                TextButton(onClick = { showAddCookieDialog = false }) { Text("Annuler") }
            }
        )
    }
}

@Composable
private fun StorageSectionCard(
    title: String,
    kind: String,
    items: List<Pair<String, String>>,
    onRemoveKey: (String, String) -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            if (items.isEmpty()) {
                Text("Aucune entrée.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                items.forEach { (k, v) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "$k = $v",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = JetBrainsMonoFamily,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onRemoveKey(kind, k) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Filled.Delete, contentDescription = "Supprimer $k", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeoAndMediaTab(
    seo: SeoAuditResult,
    linksMedia: PageLinksMediaResult,
    onHighlightA11y: () -> Unit,
    onExportAuditJson: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Score SEO & Accessibilité : ${seo.scorePercent}/100", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    LinearProgressIndicator(progress = { seo.scorePercent / 100f }, modifier = Modifier.fillMaxWidth())
                    Text("Titre (${seo.titleLength} car.) : ${seo.title.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall)
                    Text("Meta desc (${seo.metaDescLength} car.) : ${seo.metaDescription.ifBlank { "Absente" }}", style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("Langue : ${seo.langAttribute.ifBlank { "-" }} • H1 : ${seo.h1Count} • H2 : ${seo.h2Count} • Mots : ${seo.wordCount} (~${seo.readingMinutes} min)", style = MaterialTheme.typography.labelSmall)
                    Text("Images sans alt : ${seo.imagesMissingAltCount} • Liens vides : ${seo.emptyLinksCount}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = onHighlightA11y) { Text("Surligner erreurs a11y") }
                        OutlinedButton(onClick = onExportAuditJson) { Text("Exporter JSON") }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.Link, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text("Liens extraits (${linksMedia.links.size})", style = MaterialTheme.typography.labelLarge)
                    }
                    if (linksMedia.links.isEmpty()) {
                        Text("Aucun lien extrait.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        linksMedia.links.take(25).forEach { link ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onOpenUrl(link.href) }
                                    .padding(vertical = 4.dp)
                            ) {
                                Text(link.text.ifBlank { link.href }, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(link.href, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.Image, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text("Images & Médias (${linksMedia.media.size})", style = MaterialTheme.typography.labelLarge)
                    }
                    if (linksMedia.media.isEmpty()) {
                        Text("Aucun média extrait.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        linksMedia.media.take(20).forEach { m ->
                            Text(
                                text = "[${m.kind}] ${m.alt.ifBlank { m.src }}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable { onOpenUrl(m.src) }.padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricBadge(label: String, value: String) {
    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun parseHexColorOrNull(hex: String): Color? {
    if (!hex.startsWith("#") || (hex.length != 7 && hex.length != 9)) return null
    return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
}

private fun copyText(context: Context, label: String, text: String) {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cb.setPrimaryClip(ClipData.newPlainText(label, text))
}

