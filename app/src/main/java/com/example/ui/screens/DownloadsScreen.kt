package com.example.ui.screens

import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DownloadEntity
import java.text.DateFormat
import java.util.Date

private val DOWNLOAD_CATEGORIES = listOf(
    "TOUT", "VIDÉOS", "AUDIO", "IMAGES", "DOCUMENTS", "ARCHIVES", "EXTENSIONS", "GÉNÉRAL"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DownloadsScreen(
    downloads: List<DownloadEntity>,
    safFolderUri: String,
    speedLimitKbps: Int,
    onSelectSafFolder: (String) -> Unit,
    onChangeSpeedLimitKbps: (Int) -> Unit,
    onPauseDownload: (DownloadEntity) -> Unit,
    onResumeDownload: (DownloadEntity) -> Unit,
    onCancelDownload: (DownloadEntity) -> Unit,
    onDeleteDownload: (DownloadEntity) -> Unit,
    onClearAll: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var selectedCategory by remember { mutableStateOf("TOUT") }
    var viewingItem by remember { mutableStateOf<DownloadEntity?>(null) }

    val safFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            onSelectSafFolder(uri.toString())
        }
    }

    val filtered = remember(downloads, selectedCategory) {
        if (selectedCategory == "TOUT") downloads
        else downloads.filter { it.category.equals(selectedCategory, ignoreCase = true) }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        topBar = {
            TopAppBar(
                title = { Text("Téléchargements (${downloads.size})") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("downloads_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                actions = {
                    if (downloads.isNotEmpty()) {
                        IconButton(onClick = onClearAll, modifier = Modifier.testTag("downloads_clear_btn")) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = "Vider la liste")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { safFolderLauncher.launch(null) },
                    modifier = Modifier.weight(1f).testTag("downloads_saf_folder_btn")
                ) {
                    Icon(Icons.Filled.FolderOpen, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (safFolderUri.isBlank()) "Dossier cible SAF" else "Dossier personnalisé ✓",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    modifier = Modifier.testTag("downloads_system_folder_btn")
                ) {
                    Text("Système")
                }
            }

            // #71 Bandwidth speed limit quick selector
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(0 to "Illimité", 512 to "512 Ko/s", 1500 to "1.5 Mo/s", 4096 to "4 Mo/s").forEach { (kbps, lbl) ->
                    FilterChip(
                        selected = speedLimitKbps == kbps,
                        onClick = { onChangeSpeedLimitKbps(kbps) },
                        label = { Text(lbl) },
                        modifier = Modifier.testTag("dl_speed_${kbps}")
                    )
                }
            }

            // #74 Auto category filter chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(DOWNLOAD_CATEGORIES) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) },
                        modifier = Modifier.testTag("dl_cat_$cat")
                    )
                }
            }

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Filled.Download,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text("Aucun téléchargement dans cette catégorie", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Les médias, sous-titres, PDF et fichiers téléchargés s'affichent ici avec pause/reprise et aperçu intégré.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id }) { item ->
                        val dateStr = remember(item.createdAt) {
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                .format(Date(item.createdAt))
                        }
                        val isRunning = item.status == "EN COURS" || item.status.startsWith("EXTRACTION")
                        val isPaused = item.status == "EN PAUSE" || item.status == "ERREUR"

                        Card(
                            onClick = {
                                if (item.localFilePath.isNotBlank() && item.status == "TERMINÉ") {
                                    viewingItem = item
                                } else {
                                    onOpenUrl(item.url)
                                }
                            },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier.fillMaxWidth().testTag("download_card_${item.id}")
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Download, null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.fileName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${item.category} • ${formatBytes(item.downloadedBytes)}" +
                                                (if (item.sizeBytes > 0) " / ${formatBytes(item.sizeBytes)}" else "") +
                                                " • $dateStr",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    AssistChip(onClick = {}, label = { Text(item.status) })
                                }

                                if (isRunning || isPaused) {
                                    LinearProgressIndicator(
                                        progress = { (item.progressPercent.coerceIn(0, 100) / 100f) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    val speedTxt = if (item.speedBytesPerSec > 0) "${formatBytes(item.speedBytesPerSec)}/s" else ""
                                    val etaTxt = if (item.speedBytesPerSec > 0 && item.sizeBytes > item.downloadedBytes) {
                                        val sec = (item.sizeBytes - item.downloadedBytes) / item.speedBytesPerSec
                                        "ETA ${sec}s"
                                    } else ""
                                    if (speedTxt.isNotBlank() || etaTxt.isNotBlank()) {
                                        Text(
                                            text = "${item.progressPercent}%  $speedTxt  $etaTxt".trim(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isRunning) {
                                        IconButton(onClick = { onPauseDownload(item) }) {
                                            Icon(Icons.Filled.Pause, contentDescription = "Mettre en pause")
                                        }
                                        IconButton(onClick = { onCancelDownload(item) }) {
                                            Icon(Icons.Filled.Close, contentDescription = "Annuler")
                                        }
                                    } else if (isPaused) {
                                        IconButton(onClick = { onResumeDownload(item) }) {
                                            Icon(Icons.Filled.PlayArrow, contentDescription = "Reprendre")
                                        }
                                        IconButton(onClick = { onCancelDownload(item) }) {
                                            Icon(Icons.Filled.Close, contentDescription = "Annuler")
                                        }
                                    }
                                    if (item.status == "TERMINÉ" && item.localFilePath.isNotBlank()) {
                                        IconButton(onClick = { viewingItem = item }) {
                                            Icon(Icons.Filled.Visibility, contentDescription = "Aperçu intégré")
                                        }
                                    }
                                    IconButton(onClick = { onDeleteDownload(item) }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Retirer")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    viewingItem?.let { dl ->
        DownloadViewerDialog(
            item = dl,
            onCopyText = { txt ->
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Contenu fichier", txt))
                onShowMessage("Contenu copié dans le presse-papiers.")
            },
            onOpenInWeb = { url ->
                viewingItem = null
                onOpenUrl(url)
            },
            onDismiss = { viewingItem = null }
        )
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes <= 0L -> "0 o"
    bytes < 1024 -> "$bytes o"
    bytes < 1024 * 1024 -> "${bytes / 1024} Ko"
    else -> String.format("%.1f Mo", bytes / (1024f * 1024f))
}
