package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as lazyRowItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.ui.graphics.Color
import com.example.data.local.SavedTabSessionEntity
import com.example.data.local.TabLayoutStyle
import com.example.engine.BrowserTabState
import com.example.engine.FaviconAndSearchService
import com.example.engine.SystemResourceSnapshot
import com.example.engine.TabGroupColor

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TabSwitcherScreen(
    tabs: List<BrowserTabState>,
    activeTabId: String,
    recentlyClosedCount: Int,
    layoutStyle: TabLayoutStyle,
    resourceSnapshot: SystemResourceSnapshot,
    faviconService: FaviconAndSearchService,
    autoHibernationMinutes: Int,
    savedSessions: List<SavedTabSessionEntity>,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onPinTab: (String) -> Unit,
    onDuplicateTab: (String) -> Unit,
    onAssignTabGroup: (String, String, TabGroupColor) -> Unit,
    onRemoveTabGroup: (String) -> Unit,
    onSaveSession: (String) -> Unit,
    onRestoreSession: (SavedTabSessionEntity) -> Unit,
    onDeleteSession: (SavedTabSessionEntity) -> Unit,
    onArchiveInactiveNow: () -> Unit,
    onReopenClosedTab: () -> Unit,
    onCloseOtherTabs: () -> Unit,
    onClosePrivateTabs: () -> Unit,
    onNewTab: (Boolean) -> Unit,
    onHibernateBackground: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var searchQuery by remember { mutableStateOf("") }
    var selectedGroupFilter by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var groupTargetTab by remember { mutableStateOf<BrowserTabState?>(null) }
    var showSessionsDialog by remember { mutableStateOf(false) }
    var showSaveSessionDialog by remember { mutableStateOf(false) }

    val activeGroups = remember(tabs) {
        tabs.mapNotNull { t ->
            val name = t.groupName?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            name to (t.groupColor ?: TabGroupColor.CYAN)
        }.distinctBy { it.first }
    }

    val filteredTabs = remember(tabs, searchQuery, selectedGroupFilter) {
        val q = searchQuery.trim().lowercase()
        tabs.filter { tab ->
            val matchesQuery = q.isEmpty() || tab.title.lowercase().contains(q) || tab.url.lowercase().contains(q)
            val matchesGroup = selectedGroupFilter == null || tab.groupName == selectedGroupFilter
            matchesQuery && matchesGroup
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        topBar = {
            TopAppBar(
                title = { Text("Onglets (${tabs.size})") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("tabs_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    if (recentlyClosedCount > 0) {
                        IconButton(onClick = onReopenClosedTab, modifier = Modifier.testTag("reopen_closed_tab_btn")) {
                            Icon(Icons.Filled.Restore, contentDescription = "Rouvrir le dernier onglet fermé")
                        }
                    }
                    IconButton(onClick = { showSessionsDialog = true }, modifier = Modifier.testTag("open_sessions_btn")) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = "Sessions sauvegardées (${savedSessions.size})")
                    }
                    TextButton(
                        onClick = onHibernateBackground,
                        modifier = Modifier.testTag("hibernate_tabs_btn")
                    ) {
                        Icon(Icons.Filled.Bedtime, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Veille")
                    }
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Options onglets")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Sauvegarder la session") },
                            leadingIcon = { Icon(Icons.Filled.BookmarkAdd, null) },
                            onClick = { menuOpen = false; showSaveSessionDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Sessions & archives (${savedSessions.size})") },
                            leadingIcon = { Icon(Icons.Filled.FolderOpen, null) },
                            onClick = { menuOpen = false; showSessionsDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Archiver les onglets inactifs") },
                            leadingIcon = { Icon(Icons.Filled.Archive, null) },
                            onClick = { menuOpen = false; onArchiveInactiveNow() }
                        )
                        DropdownMenuItem(
                            text = { Text("Rouvrir dernier onglet fermé ($recentlyClosedCount)") },
                            leadingIcon = { Icon(Icons.Filled.Restore, null) },
                            enabled = recentlyClosedCount > 0,
                            onClick = { menuOpen = false; onReopenClosedTab() }
                        )
                        DropdownMenuItem(
                            text = { Text("Fermer les autres onglets") },
                            onClick = { menuOpen = false; onCloseOtherTabs() }
                        )
                        DropdownMenuItem(
                            text = { Text("Fermer tous les onglets privés") },
                            leadingIcon = { Icon(Icons.Filled.VisibilityOff, null) },
                            onClick = { menuOpen = false; onClosePrivateTabs() }
                        )
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onNewTab(true) },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("new_private_tab_btn")
                    ) {
                        Icon(Icons.Filled.VisibilityOff, null, Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Onglet privé")
                    }
                    Button(
                        onClick = { onNewTab(false) },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("new_tab_btn")
                    ) {
                        Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Nouvel onglet")
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Rechercher un onglet ouvert…") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
            )

            // System Resource Monitor Card
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Filled.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Gestion des ressources Chromium",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        val autoSleepLabel = if (autoHibernationMinutes > 0) "${autoHibernationMinutes}m" else "Off"
                        Text(
                            text = "Actifs : ${resourceSnapshot.activeWebViewsInMemory}/${resourceSnapshot.maxActiveTabsLimit} • Veille : ${resourceSnapshot.hibernatedTabsCount} (Auto $autoSleepLabel) • RAM : ${resourceSnapshot.appUsedMemoryMb} Mo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (activeGroups.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedGroupFilter == null,
                            onClick = { selectedGroupFilter = null },
                            label = { Text("Tous") }
                        )
                    }
                    lazyRowItems(activeGroups, key = { it.first }) { (groupName, groupColor) ->
                        FilterChip(
                            selected = selectedGroupFilter == groupName,
                            onClick = {
                                selectedGroupFilter = if (selectedGroupFilter == groupName) null else groupName
                            },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(groupColor.argb))
                                )
                            },
                            label = { Text(groupName) }
                        )
                    }
                }
            }

            if (layoutStyle == TabLayoutStyle.GRID) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 165.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredTabs, key = { it.id }) { tab ->
                        TabCard(
                            tab = tab,
                            isActive = tab.id == activeTabId,
                            showThumbnail = true,
                            faviconService = faviconService,
                            onSelect = { onSelectTab(tab.id) },
                            onClose = { onCloseTab(tab.id) },
                            onPin = { onPinTab(tab.id) },
                            onDuplicate = { onDuplicateTab(tab.id) },
                            onGroup = { groupTargetTab = tab }
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredTabs, key = { it.id }) { tab ->
                        TabCard(
                            tab = tab,
                            isActive = tab.id == activeTabId,
                            showThumbnail = false,
                            faviconService = faviconService,
                            onSelect = { onSelectTab(tab.id) },
                            onClose = { onCloseTab(tab.id) },
                            onPin = { onPinTab(tab.id) },
                            onDuplicate = { onDuplicateTab(tab.id) },
                            onGroup = { groupTargetTab = tab }
                        )
                    }
                }
            }
        }
    }

    groupTargetTab?.let { target ->
        var nameInput by remember(target.id) { mutableStateOf(target.groupName.orEmpty()) }
        var colorChoice by remember(target.id) { mutableStateOf(target.groupColor ?: TabGroupColor.CYAN) }
        AlertDialog(
            onDismissRequest = { groupTargetTab = null },
            title = { Text("Grouper l'onglet") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Nom du groupe") },
                        placeholder = { Text("Travail, Shopping, Lecture…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (activeGroups.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            activeGroups.forEach { (gName, gColor) ->
                                AssistChip(
                                    onClick = { nameInput = gName; colorChoice = gColor },
                                    label = { Text(gName) }
                                )
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TabGroupColor.entries.forEach { c ->
                            FilterChip(
                                selected = colorChoice == c,
                                onClick = { colorChoice = c },
                                leadingIcon = {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(Color(c.argb)))
                                },
                                label = { Text(c.labelFr) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onAssignTabGroup(target.id, nameInput, colorChoice)
                    groupTargetTab = null
                }) {
                    Text("Enregistrer")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!target.groupName.isNullOrBlank()) {
                        TextButton(onClick = {
                            onRemoveTabGroup(target.id)
                            groupTargetTab = null
                        }) {
                            Text("Retirer")
                        }
                    }
                    TextButton(onClick = { groupTargetTab = null }) { Text("Annuler") }
                }
            }
        )
    }

    if (showSaveSessionDialog) {
        var sessionName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveSessionDialog = false },
            title = { Text("Sauvegarder la session") },
            text = {
                OutlinedTextField(
                    value = sessionName,
                    onValueChange = { sessionName = it },
                    label = { Text("Nom de la session") },
                    placeholder = { Text("Ex: Recherche projet") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onSaveSession(sessionName)
                    showSaveSessionDialog = false
                }) { Text("Sauvegarder") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveSessionDialog = false }) { Text("Annuler") }
            }
        )
    }

    if (showSessionsDialog) {
        AlertDialog(
            onDismissRequest = { showSessionsDialog = false },
            title = { Text("Sessions & archives (${savedSessions.size})") },
            text = {
                if (savedSessions.isEmpty()) {
                    Text("Aucune session sauvegardée ni archive pour l'instant.")
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().height(280.dp)
                    ) {
                        items(savedSessions, key = { it.id }) { sess ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(sess.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = "${sess.tabCount} onglet(s)" + if (sess.isAutoArchive) " • Archive auto" else "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(onClick = {
                                        onRestoreSession(sess)
                                        showSessionsDialog = false
                                    }) { Text("Ouvrir") }
                                    IconButton(onClick = { onDeleteSession(sess) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Filled.Close, contentDescription = "Supprimer", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showSessionsDialog = false
                    showSaveSessionDialog = true
                }) { Text("Nouvelle sauvegarde") }
            },
            dismissButton = {
                TextButton(onClick = { showSessionsDialog = false }) { Text("Fermer") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TabCard(
    tab: BrowserTabState,
    isActive: Boolean,
    showThumbnail: Boolean,
    faviconService: FaviconAndSearchService,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onPin: () -> Unit,
    onDuplicate: () -> Unit,
    onGroup: () -> Unit
) {
    val faviconBitmap = remember(tab.url, tab.faviconHost) {
        faviconService.getCachedFavicon(tab.faviconHost ?: tab.url)?.asImageBitmap()
    }
    val thumbnailBitmap = remember(tab.thumbnailPath, showThumbnail) {
        if (!showThumbnail || tab.thumbnailPath.isNullOrBlank()) null
        else runCatching { BitmapFactory.decodeFile(tab.thumbnailPath)?.asImageBitmap() }.getOrNull()
    }
    val groupColor = tab.groupColor?.let { Color(it.argb) }

    Card(
        onClick = onSelect,
        border = when {
            isActive -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            groupColor != null -> BorderStroke(1.5.dp, groupColor)
            else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier.fillMaxWidth().testTag("tab_card_${tab.id}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (faviconBitmap != null) {
                    Image(
                        bitmap = faviconBitmap,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp).clip(RoundedCornerShape(4.dp))
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = tab.title.ifBlank { "Nouvel onglet" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onGroup, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Filled.Folder,
                        contentDescription = "Grouper l'onglet",
                        tint = groupColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(onClick = onPin, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = if (tab.isPinned) "Désépingler" else "Épingler",
                        tint = if (tab.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(onClick = onDuplicate, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = "Dupliquer", modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Fermer", modifier = Modifier.size(16.dp))
                }
            }
            Text(
                text = if (tab.url == "kestrel://start") "Page d'accueil" else (Uri.parse(tab.url).host ?: tab.url),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (thumbnailBitmap != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Image(
                    bitmap = thumbnailBitmap,
                    contentDescription = "Aperçu de ${tab.title}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!tab.groupName.isNullOrBlank()) {
                    AssistChip(
                        onClick = onGroup,
                        leadingIcon = {
                            if (groupColor != null) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(groupColor))
                            }
                        },
                        label = { Text(tab.groupName) }
                    )
                }
                if (tab.isPinned) AssistChip(onClick = onPin, label = { Text("Épinglé") })
                if (tab.isPrivate) AssistChip(onClick = {}, label = { Text("Privé") })
                if (tab.isDesktopMode) AssistChip(onClick = {}, label = { Text("Bureau") })
                if (tab.isMuted) AssistChip(onClick = {}, label = { Text("Muet") })
                if (tab.isHibernated) AssistChip(onClick = {}, label = { Text("Veille") })
                if (tab.adsBlockedInTab > 0) AssistChip(onClick = {}, label = { Text("${tab.adsBlockedInTab} pub") })
            }
        }
    }
}

