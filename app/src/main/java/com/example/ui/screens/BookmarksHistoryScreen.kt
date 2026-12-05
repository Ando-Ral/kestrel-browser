package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material3.FilterChip
import com.example.data.local.BookmarkEntity
import com.example.data.local.HistoryEntity
import com.example.data.local.ReadingListEntity
import com.example.data.sync.VaultMeta
import com.example.ui.E2eeSyncUiState
import com.example.ui.GoogleSignInButton
import com.example.ui.theme.JetBrainsMonoFamily
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksHistoryScreen(
    bookmarks: List<BookmarkEntity>,
    readingList: List<ReadingListEntity>,
    history: List<HistoryEntity>,
    syncState: E2eeSyncUiState,
    onOpenUrl: (String) -> Unit,
    onAddBookmark: (String, String, String) -> Unit,
    onDeleteBookmark: (BookmarkEntity) -> Unit,
    onAddCurrentToReadingList: () -> Unit,
    onOpenReadingListItem: (ReadingListEntity) -> Unit,
    onToggleReadingListRead: (ReadingListEntity) -> Unit,
    onDeleteReadingListItem: (ReadingListEntity) -> Unit,
    onImportBookmarksHtml: (Uri) -> Unit,
    onExportBookmarksHtml: (Uri) -> Unit,
    onDeleteHistory: (HistoryEntity) -> Unit,
    onClearHistory: () -> Unit,
    onCreateE2eeVault: (String) -> Unit,
    onUnlockE2eeVault: (String, VaultMeta) -> Unit,
    onSyncNow: () -> Unit,
    onLockKey: () -> Unit,
    onGoogleSignInSuccess: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddBookmarkDialog by remember { mutableStateOf(false) }

    val importHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onImportBookmarksHtml(uri) }

    val exportHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri -> if (uri != null) onExportBookmarksHtml(uri) }

    val filteredBookmarks = remember(bookmarks, searchQuery) {
        if (searchQuery.isBlank()) bookmarks
        else bookmarks.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
                it.url.contains(searchQuery, ignoreCase = true)
        }
    }
    val filteredHistory = remember(history, searchQuery) {
        if (searchQuery.isBlank()) history
        else history.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
                it.url.contains(searchQuery, ignoreCase = true)
        }
    }

    var readingFilter by remember { mutableIntStateOf(0) } // 0=Non lus, 1=Tous, 2=Lus
    val filteredReadingList = remember(readingList, searchQuery, readingFilter) {
        readingList.filter { item ->
            val matchesQuery = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.url.contains(searchQuery, ignoreCase = true)
            val matchesFilter = when (readingFilter) {
                0 -> !item.isRead
                2 -> item.isRead
                else -> true
            }
            matchesQuery && matchesFilter
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        topBar = {
            TopAppBar(
                title = { Text("Favoris, Lecture & Historique") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("bh_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    if (selectedTab == 0) {
                        IconButton(onClick = { importHtmlLauncher.launch(arrayOf("text/html", "text/*")) }) {
                            Icon(Icons.Filled.FileUpload, contentDescription = "Importer HTML")
                        }
                        IconButton(onClick = { exportHtmlLauncher.launch("kestrel_bookmarks.html") }) {
                            Icon(Icons.Filled.FileDownload, contentDescription = "Exporter HTML")
                        }
                        IconButton(
                            onClick = { showAddBookmarkDialog = true },
                            modifier = Modifier.testTag("add_bookmark_btn")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Ajouter un favori")
                        }
                    } else if (selectedTab == 1) {
                        IconButton(
                            onClick = onAddCurrentToReadingList,
                            modifier = Modifier.testTag("add_reading_list_btn")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Ajouter l'onglet actif")
                        }
                    } else if (selectedTab == 2 && history.isNotEmpty()) {
                        IconButton(
                            onClick = onClearHistory,
                            modifier = Modifier.testTag("clear_history_btn")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = "Tout effacer")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Favoris (${bookmarks.size})", maxLines = 1) },
                    icon = { Icon(Icons.Filled.Bookmark, null, Modifier.size(18.dp)) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("À lire (${readingList.count { !it.isRead }})", maxLines = 1) },
                    icon = { Icon(Icons.Filled.BookmarkAdded, null, Modifier.size(18.dp)) }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("Hist. (${history.size})", maxLines = 1) },
                    icon = { Icon(Icons.Filled.History, null, Modifier.size(18.dp)) }
                )
                Tab(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    text = { Text("Sync", maxLines = 1) },
                    icon = { Icon(Icons.Filled.Lock, null, Modifier.size(18.dp)) }
                )
            }

            if (selectedTab != 3) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Filtrer par titre ou URL…") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }

            when (selectedTab) {
                0 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (filteredBookmarks.isEmpty()) {
                            item {
                                Text(
                                    text = "Aucun favori trouvé.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(filteredBookmarks, key = { it.id }) { bm ->
                                Card(
                                    onClick = { onOpenUrl(bm.url) },
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Filled.Bookmark,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = bm.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = bm.url,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { onDeleteBookmark(bm) }) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Supprimer")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 16.dp)
                        ) {
                            FilterChip(selected = readingFilter == 0, onClick = { readingFilter = 0 }, label = { Text("Non lus") })
                            FilterChip(selected = readingFilter == 1, onClick = { readingFilter = 1 }, label = { Text("Tous") })
                            FilterChip(selected = readingFilter == 2, onClick = { readingFilter = 2 }, label = { Text("Lus") })
                        }
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (filteredReadingList.isEmpty()) {
                                item {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "Liste de lecture vide.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        OutlinedButton(onClick = onAddCurrentToReadingList) {
                                            Icon(Icons.Filled.Add, null, Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Enregistrer la page active")
                                        }
                                    }
                                }
                            } else {
                                items(filteredReadingList, key = { it.id }) { item ->
                                    Card(
                                        onClick = { onOpenReadingListItem(item) },
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (item.isRead) {
                                                MaterialTheme.colorScheme.surfaceContainerLowest
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerLow
                                            }
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = item.title,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = if (item.isRead) FontWeight.Normal else FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                IconButton(onClick = { onToggleReadingListRead(item) }) {
                                                    Icon(
                                                        Icons.Filled.Check,
                                                        contentDescription = if (item.isRead) "Marquer non lu" else "Marquer lu",
                                                        tint = if (item.isRead) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                IconButton(onClick = { onDeleteReadingListItem(item) }) {
                                                    Icon(Icons.Filled.Delete, contentDescription = "Supprimer")
                                                }
                                            }
                                            if (item.excerpt.isNotBlank()) {
                                                Text(
                                                    text = item.excerpt,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "~${item.estimatedMinutes} min",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                if (item.offlineFilePath.isNotBlank()) {
                                                    Icon(Icons.Filled.DownloadForOffline, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.secondary)
                                                    Text("Hors ligne", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (filteredHistory.isEmpty()) {
                            item {
                                Text(
                                    text = "Historique vide (les onglets privés ne sont jamais enregistrés).",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(filteredHistory, key = { it.id }) { entry ->
                                val timeText = remember(entry.visitedAt) {
                                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                        .format(Date(entry.visitedAt))
                                }
                                Card(
                                    onClick = { onOpenUrl(entry.url) },
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = entry.url,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "$timeText • ${entry.visitCount} visite(s)",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { onDeleteHistory(entry) }) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Supprimer")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                3 -> {
                    E2eeSyncVaultPanel(
                        syncState = syncState,
                        onCreateVault = onCreateE2eeVault,
                        onUnlockVault = onUnlockE2eeVault,
                        onSyncNow = onSyncNow,
                        onLockKey = onLockKey,
                        onGoogleSignInSuccess = onGoogleSignInSuccess
                    )
                }
            }
        }
    }

    if (showAddBookmarkDialog) {
        var title by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        var folder by remember { mutableStateOf("Général") }
        AlertDialog(
            onDismissRequest = { showAddBookmarkDialog = false },
            title = { Text("Nouveau favori") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Titre") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("URL (https://...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = folder,
                        onValueChange = { folder = it },
                        label = { Text("Dossier") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (url.isNotBlank()) {
                        onAddBookmark(title.trim(), url.trim(), folder.trim())
                        showAddBookmarkDialog = false
                    }
                }) { Text("Ajouter") }
            },
            dismissButton = {
                TextButton(onClick = { showAddBookmarkDialog = false }) { Text("Annuler") }
            }
        )
    }
}

@Composable
private fun E2eeSyncVaultPanel(
    syncState: E2eeSyncUiState,
    onCreateVault: (String) -> Unit,
    onUnlockVault: (String, VaultMeta) -> Unit,
    onSyncNow: () -> Unit,
    onLockKey: () -> Unit,
    onGoogleSignInSuccess: () -> Unit
) {
    var passphrase by remember { mutableStateOf("") }
    var authError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Chiffrement de bout en bout (AES-256-GCM)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Vos favoris et votre historique sont chiffrés sur cet appareil avec votre phrase secrète (PBKDF2-HMAC-SHA256) avant tout envoi vers Firestore. La clé reste liée à votre AndroidKeyStore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                when (syncState) {
                    is E2eeSyncUiState.OfflineOnly -> {
                        Text(
                            text = "Vous êtes actuellement en mode hors ligne local uniquement.",
                            style = MaterialTheme.typography.bodyMedium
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
                            label = "Activer avec Google Sign-In",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    is E2eeSyncUiState.Loading -> {
                        Text("Vérification du coffre cloud…")
                    }

                    is E2eeSyncUiState.NeedsVaultCreation -> {
                        Text(
                            text = "Créez votre phrase secrète de chiffrement (min. 6 caractères) pour initialiser votre coffre multi-appareils :",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        OutlinedTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            label = { Text("Phrase secrète E2EE") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("e2ee_create_passphrase")
                        )
                        Button(
                            onClick = { onCreateVault(passphrase) },
                            enabled = passphrase.length >= 6,
                            modifier = Modifier.fillMaxWidth().testTag("e2ee_create_btn")
                        ) {
                            Icon(Icons.Filled.Lock, null, Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Créer et chiffrer le coffre")
                        }
                    }

                    is E2eeSyncUiState.Locked -> {
                        Text(
                            text = "Coffre détecté (empreinte ${syncState.meta.keyFingerprint}). Saisissez votre phrase secrète pour déchiffrer vos appareils :",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        OutlinedTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            label = { Text("Phrase secrète E2EE") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("e2ee_unlock_passphrase")
                        )
                        Button(
                            onClick = { onUnlockVault(passphrase, syncState.meta) },
                            enabled = passphrase.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().testTag("e2ee_unlock_btn")
                        ) {
                            Icon(Icons.Filled.LockOpen, null, Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Déverrouiller et synchroniser")
                        }
                    }

                    is E2eeSyncUiState.Unlocked -> {
                        Text(
                            text = "Coffre actif et synchronisé • ${syncState.syncedCount} élément(s) chiffré(s)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = "Empreinte de clé : ${syncState.fingerprint}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onSyncNow,
                                modifier = Modifier.weight(1f).testTag("sync_now_btn")
                            ) {
                                Icon(Icons.Filled.Sync, null, Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Synchroniser")
                            }
                            OutlinedButton(
                                onClick = onLockKey,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Lock, null, Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Verrouiller")
                            }
                        }
                    }

                    is E2eeSyncUiState.Error -> {
                        Text(
                            text = syncState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}
