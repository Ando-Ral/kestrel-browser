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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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

@Composable
fun AppUpdateDialog(
    currentVersionName: String,
    currentVersionCode: Int,
    updateState: AppUpdateCheckState,
    manifestUrl: String,
    onSaveManifestUrl: (String) -> Unit,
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
                imageVector = when (updateState) {
                    is AppUpdateCheckState.Available -> Icons.Default.NewReleases
                    is AppUpdateCheckState.UpToDate -> Icons.Default.CheckCircle
                    is AppUpdateCheckState.Error -> Icons.Default.ErrorOutline
                    else -> Icons.Default.SystemUpdate
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Mise à jour de Kestrel",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Version installée",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = "v$currentVersionName (build $currentVersionCode)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                when (updateState) {
                    AppUpdateCheckState.Idle -> {
                        Text(
                            text = "Touchez « Vérifier » pour rechercher une nouvelle version de Kestrel.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    AppUpdateCheckState.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            Text("Recherche des mises à jour disponibles…")
                        }
                    }
                    is AppUpdateCheckState.UpToDate -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Kestrel v${updateState.currentVersionName} est à jour. Aucune version plus récente publiée.",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    is AppUpdateCheckState.Available -> {
                        val meta = updateState.metadata
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Nouvelle version disponible : v${meta.latestVersionName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                if (meta.publishedAt.isNotBlank()) {
                                    Text(
                                        text = "Publiée le ${meta.publishedAt}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                Text(
                                    text = meta.changelog.take(600),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onOpenStoreUpdate(meta) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("update_store_btn")
                            ) {
                                Text(if (meta.apkDownloadUrl.isNotBlank()) "Télécharger APK" else "Mettre à jour")
                            }
                            OutlinedButton(
                                onClick = { onOpenReleasePage(meta) },
                                modifier = Modifier.testTag("update_release_page_btn")
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Notes")
                            }
                        }
                    }
                    is AppUpdateCheckState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = updateState.message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = editedSourceUrl,
                    onValueChange = { editedSourceUrl = it },
                    label = { Text("Dépôt GitHub ou JSON de mise à jour") },
                    supportingText = { Text("Ex. https://github.com/utilisateur/depot ou URL JSON") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("update_manifest_url_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveManifestUrl(editedSourceUrl)
                    onCheckNow(editedSourceUrl)
                },
                modifier = Modifier.testTag("update_check_now_btn")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("Vérifier")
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
