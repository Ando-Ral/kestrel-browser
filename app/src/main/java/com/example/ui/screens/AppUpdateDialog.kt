package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.AppUpdateCheckState
import com.example.engine.AppUpdateMetadata
import com.example.engine.OtaPreviewState
import com.example.engine.OtaSyncState

@Composable
fun AppUpdateDialog(
    currentVersionName: String,
    currentVersionCode: Int,
    otaContentVersion: Int,
    otaContentVersionName: String,
    otaLastSyncSummary: String,
    otaAutoSyncEnabled: Boolean,
    otaSyncState: OtaSyncState,
    otaPreviewState: OtaPreviewState = OtaPreviewState.Idle,
    updateState: AppUpdateCheckState,
    manifestUrl: String,
    onSaveManifestUrl: (String) -> Unit,
    onToggleOtaAutoSync: (Boolean) -> Unit,
    onPreviewOtaNow: (String) -> Unit = {},
    onSyncOtaNow: (String) -> Unit,
    onCheckNow: (String) -> Unit,
    onOpenStoreUpdate: (AppUpdateMetadata) -> Unit,
    onOpenReleasePage: (AppUpdateMetadata) -> Unit,
    onDismiss: () -> Unit
) {
    var editedSourceUrl by remember(manifestUrl) { mutableStateOf(manifestUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = when {
                    otaSyncState is OtaSyncState.Updated || updateState is AppUpdateCheckState.Available -> Icons.Default.NewReleases
                    otaSyncState is OtaSyncState.AlreadyUpToDate || updateState is AppUpdateCheckState.UpToDate -> Icons.Default.CheckCircle
                    otaSyncState is OtaSyncState.Error || updateState is AppUpdateCheckState.Error -> Icons.Default.ErrorOutline
                    else -> Icons.Default.SystemUpdate
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Mise à jour intégrée (sans APK)",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("App / Contenu interne", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = "v$currentVersionName ($currentVersionCode) • OTA #$otaContentVersion ($otaContentVersionName)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (otaLastSyncSummary.isNotBlank()) {
                            Text(
                                text = otaLastSyncSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Auto-install internal modules toggle
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Auto-installation interne",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Met à jour Ando BOT, extensions, filtres AdBlock et raccourcis directement dans l'app sans APK.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = otaAutoSyncEnabled,
                            onCheckedChange = onToggleOtaAutoSync,
                            modifier = Modifier.testTag("ota_auto_sync_switch")
                        )
                    }
                }

                when (otaSyncState) {
                    OtaSyncState.Idle -> {
                        Text(
                            text = "Touchez « Mettre à jour dans l'app » pour installer les fichiers, extensions et filtres récents sans télécharger d'APK.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    OtaSyncState.Syncing -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(vertical = 6.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Installation interne des fichiers et éléments…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    is OtaSyncState.Updated -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text(
                                        text = "Installé dans l'app (OTA v${otaSyncState.versionName})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(otaSyncState.summary, style = MaterialTheme.typography.bodySmall)
                                if (otaSyncState.changelog.isNotBlank()) {
                                    Text(
                                        text = otaSyncState.changelog.take(300),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    is OtaSyncState.AlreadyUpToDate -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = otaSyncState.summary,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    is OtaSyncState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = otaSyncState.message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                when (otaPreviewState) {
                    OtaPreviewState.Idle -> Unit
                    OtaPreviewState.Loading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Analyse du manifeste OTA avant application…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    is OtaPreviewState.Ready -> {
                        val m = otaPreviewState.manifest
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth().testTag("ota_preview_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Aperçu OTA v${m.versionName} (#${m.contentVersion} vs local #${m.currentContentVersion})",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                if (m.changelog.isNotBlank()) {
                                    Text(m.changelog.take(220), style = MaterialTheme.typography.bodySmall)
                                }
                                if (m.extensionNames.isNotEmpty()) {
                                    Text(
                                        text = "Extensions : ${m.extensionNames.joinToString(", ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (m.extensionFiles.isNotEmpty()) {
                                    Text(
                                        text = "Fichiers (${m.extensionFiles.size}) : ${m.extensionFiles.take(4).joinToString(", ")}${if (m.extensionFiles.size > 4) "…" else ""}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (m.adBlockRuleCount > 0 || m.willRefreshEasyList) {
                                    Text(
                                        text = "AdBlock : ${m.adBlockRuleCount} règle(s) + EasyList=${if (m.willRefreshEasyList) "Oui" else "Non"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (m.speedDialTitles.isNotEmpty()) {
                                    Text(
                                        text = "Raccourcis : ${m.speedDialTitles.joinToString(", ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    is OtaPreviewState.NoManifest -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Aucun manifeste kestrel-ota.json détecté sur cette source — seuls les filtres EasyList seront actualisés.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    is OtaPreviewState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = otaPreviewState.message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        onSaveManifestUrl(editedSourceUrl)
                        onPreviewOtaNow(editedSourceUrl)
                    },
                    modifier = Modifier.fillMaxWidth().testTag("ota_preview_btn")
                ) {
                    Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Prévisualiser le contenu avant installation")
                }

                HorizontalDivider()

                // Secondary native APK/GitHub release status (Android OS prohibits overwriting native DEX/SO without APK)
                when (updateState) {
                    AppUpdateCheckState.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Vérification des releases GitHub…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    is AppUpdateCheckState.Available -> {
                        val meta = updateState.metadata
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Version native v${meta.latestVersionName} publiée",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = meta.changelog.take(260),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { onOpenReleasePage(meta) },
                                        modifier = Modifier.weight(1f).testTag("update_release_page_btn")
                                    ) {
                                        Icon(Icons.Default.OpenInNew, null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.size(4.dp))
                                        Text("Notes GitHub")
                                    }
                                    if (meta.apkDownloadUrl.isNotBlank()) {
                                        TextButton(
                                            onClick = { onOpenStoreUpdate(meta) },
                                            modifier = Modifier.testTag("update_store_btn")
                                        ) {
                                            Text("APK")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    is AppUpdateCheckState.UpToDate -> {
                        Text(
                            text = "Version binaire v${updateState.currentVersionName} à jour.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is AppUpdateCheckState.Error -> {
                        Text(
                            text = "Release GitHub : ${updateState.message}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    AppUpdateCheckState.Idle -> Unit
                }

                OutlinedTextField(
                    value = editedSourceUrl,
                    onValueChange = { editedSourceUrl = it },
                    label = { Text("Dépôt GitHub ou manifeste kestrel-ota.json") },
                    supportingText = { Text("Ex. https://github.com/Ando-Ral/kestrel-browser") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("update_manifest_url_input")
                )

                Text(
                    text = "Info Android : les fichiers web, extensions (Ando BOT), filtres AdBlock et éléments internes se mettent à jour sans APK. Seul le code natif compilé requiert un paquet APK.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveManifestUrl(editedSourceUrl)
                    onSyncOtaNow(editedSourceUrl)
                    onCheckNow(editedSourceUrl)
                },
                modifier = Modifier.testTag("ota_sync_now_btn")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("Mettre à jour dans l'app")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("update_dialog_close_btn")
            ) {
                Text("Fermer")
            }
        }
    )
}
