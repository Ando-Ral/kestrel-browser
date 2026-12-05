package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.DownloadEntity
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class PendingDuplicateDownload(
    val url: String,
    val suggestedFileName: String,
    val mimeType: String,
    val existingFileName: String
)

/**
 * #72: Confirmation dialog when a download filename already exists.
 */
@Composable
fun DuplicateDownloadDialog(
    pending: PendingDuplicateDownload,
    onRename: () -> Unit,
    onOverwrite: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Fichier déjà téléchargé", fontWeight = FontWeight.Bold) },
        text = {
            Text(
                text = "Un fichier nommé « ${pending.existingFileName} » existe déjà. Que souhaitez-vous faire ?"
            )
        },
        confirmButton = {
            Button(
                onClick = onRename,
                modifier = Modifier.testTag("dup_dl_rename_btn")
            ) {
                Text("Renommer")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("dup_dl_cancel_btn")
                ) {
                    Text("Annuler")
                }
                OutlinedButton(
                    onClick = onOverwrite,
                    modifier = Modifier.testTag("dup_dl_overwrite_btn")
                ) {
                    Text("Écraser")
                }
            }
        }
    )
}

/**
 * #77: Built-in zero-permission viewer for downloaded Images, Text/JSON/Subtitles, and PDF pages (PdfRenderer).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadViewerDialog(
    item: DownloadEntity,
    onCopyText: (String) -> Unit,
    onOpenInWeb: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val file = remember(item.localFilePath) {
        if (item.localFilePath.isNotBlank()) File(item.localFilePath) else null
    }
    val lowerName = item.fileName.lowercase()
    val lowerMime = item.mimeType.lowercase()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(item.fileName, maxLines = 1) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss, modifier = Modifier.testTag("viewer_close_btn")) {
                            Icon(Icons.Default.Close, contentDescription = "Fermer l'aperçu")
                        }
                    }
                )
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                if (file == null || !file.exists()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Fichier local introuvable sur l'appareil.")
                        Button(onClick = { onOpenInWeb(item.url) }) {
                            Text("Ouvrir l'URL source")
                        }
                    }
                } else if (lowerMime.startsWith("image/") || lowerName.endsWith(".png") ||
                    lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") || lowerName.endsWith(".webp")
                ) {
                    var bmp by remember(file.absolutePath) { mutableStateOf<Bitmap?>(null) }
                    LaunchedEffect(file.absolutePath) {
                        bmp = withContext(Dispatchers.IO) {
                            runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
                        }
                    }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp!!.asImageBitmap(),
                            contentDescription = item.fileName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text("Chargement de l'image…")
                    }
                } else if (lowerMime == "application/pdf" || lowerName.endsWith(".pdf")) {
                    PdfPagesViewer(file = file)
                } else if (lowerMime.startsWith("text/") || lowerMime == "application/json" ||
                    lowerName.endsWith(".txt") || lowerName.endsWith(".json") ||
                    lowerName.endsWith(".vtt") || lowerName.endsWith(".srt") ||
                    lowerName.endsWith(".csv") || lowerName.endsWith(".html") || lowerName.endsWith(".xml")
                ) {
                    var textContent by remember(file.absolutePath) { mutableStateOf("") }
                    LaunchedEffect(file.absolutePath) {
                        textContent = withContext(Dispatchers.IO) {
                            runCatching { file.readText(Charsets.UTF_8).take(120_000) }
                                .getOrDefault("Impossible de lire le texte.")
                        }
                    }
                    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            OutlinedButton(onClick = { onCopyText(textContent) }) {
                                Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Copier le contenu")
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(12.dp))
                                .padding(12.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = textContent,
                                fontFamily = JetBrainsMonoFamily,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Format binaire : ${item.mimeType}", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Taille : ${file.length() / 1024} Ko • Emplacement privé Kestrel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = { onOpenInWeb(item.url) }) {
                            Text("Ouvrir dans un onglet")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPagesViewer(file: File) {
    var pages by remember(file.absolutePath) { mutableStateOf<List<Bitmap>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(file.absolutePath) {
        withContext(Dispatchers.IO) {
            runCatching {
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                pfd.use {
                    PdfRenderer(it).use { renderer ->
                        val maxPages = minOf(renderer.pageCount, 20)
                        val rendered = buildList {
                            for (i in 0 until maxPages) {
                                renderer.openPage(i).use { page ->
                                    val w = (page.width * 2).coerceAtMost(1400)
                                    val h = ((page.height.toFloat() / page.width.toFloat()) * w).toInt().coerceAtLeast(1)
                                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                    bmp.eraseColor(android.graphics.Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    add(bmp)
                                }
                            }
                        }
                        pages = rendered
                    }
                }
            }.onFailure { err ->
                errorMsg = "PDF illisible : ${err.localizedMessage}"
            }
        }
    }

    DisposableEffect(pages) {
        onDispose {
            pages.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    if (errorMsg != null) {
        Text(errorMsg.orEmpty(), color = MaterialTheme.colorScheme.error)
    } else if (pages.isEmpty()) {
        Text("Rendu du document PDF…")
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(pages) { pageBmp ->
                Image(
                    bitmap = pageBmp.asImageBitmap(),
                    contentDescription = "Page PDF",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White, RoundedCornerShape(8.dp))
                )
            }
        }
    }
}
