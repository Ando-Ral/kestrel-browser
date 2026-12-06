package com.example.ui.screens

import android.os.Build
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.engine.AppUpdateCheckState
import com.example.engine.OtaSyncState
import com.example.engine.SystemResourceSnapshot
import com.example.ui.theme.JetBrainsMonoFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    currentUserName: String?,
    currentUserEmail: String?,
    resourceSnapshot: SystemResourceSnapshot,
    totalAdsBlocked: Long,
    updateCheckState: AppUpdateCheckState,
    otaSyncState: OtaSyncState = OtaSyncState.Idle,
    otaContentVersionName: String = BuildConfig.VERSION_NAME,
    onCheckForUpdates: () -> Unit,
    onSyncOtaNow: () -> Unit = onCheckForUpdates,
    onOpenUpdateDialog: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val webViewVersion = remember(context) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val pkg = WebView.getCurrentWebViewPackage()
                "${pkg?.packageName ?: "Chromium"} ${pkg?.versionName ?: ""}".trim()
            } else {
                "Chromium System WebView"
            }
        }.getOrDefault("Chromium System WebView")
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        topBar = {
            TopAppBar(
                title = { Text("À propos de Kestrel") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("about_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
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
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    border = androidx.compose.foundation.BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.kestrel_icon_1796231638393),
                            contentDescription = "Logo Kestrel",
                            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp))
                        )
                        Column {
                            Text(
                                text = "Kestrel Browser",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Rapide, sécurisé et personnalisable.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // App Update Checker Card
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    border = androidx.compose.foundation.BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth().testTag("about_update_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.SystemUpdate, null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = "Mises à jour de l'application",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        val statusLabel = when {
                            otaSyncState is OtaSyncState.Syncing -> "Mise à jour interne en cours (sans APK)…"
                            otaSyncState is OtaSyncState.Updated -> otaSyncState.summary
                            updateCheckState is AppUpdateCheckState.Checking -> "Recherche d'une mise à jour en cours…"
                            updateCheckState is AppUpdateCheckState.Available -> "Version v${updateCheckState.metadata.latestVersionName} disponible • Contenu OTA v$otaContentVersionName"
                            updateCheckState is AppUpdateCheckState.UpToDate -> "App v${updateCheckState.currentVersionName} • Contenu OTA v$otaContentVersionName à jour"
                            updateCheckState is AppUpdateCheckState.Error -> "Erreur : ${updateCheckState.message}"
                            else -> "App v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) • Contenu interne OTA v$otaContentVersionName"
                        }
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (otaSyncState is OtaSyncState.Updated || updateCheckState is AppUpdateCheckState.Available) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    onSyncOtaNow()
                                    onOpenUpdateDialog()
                                },
                                modifier = Modifier.weight(1f).testTag("about_check_updates_btn")
                            ) {
                                Text("Mise à jour interne")
                            }
                            OutlinedButton(onClick = onOpenUpdateDialog) {
                                Text("Options")
                            }
                        }
                    }
                }
            }

            // Author Card
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    border = androidx.compose.foundation.BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth().testTag("about_author_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.Person, null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = "Auteur & Créateur",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Ralambomanana Ando",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Email, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "ralambomananaando@gmail.com",
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = JetBrainsMonoFamily
                            )
                        }
                        if (!currentUserEmail.isNullOrBlank()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            Text(
                                text = "Session Google active : ${currentUserName ?: currentUserEmail} ($currentUserEmail)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }

            // Engine & Capabilities
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    border = androidx.compose.foundation.BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Moteur & Architecture",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        AboutFeatureRow(
                            icon = Icons.Filled.Build,
                            title = "Moteur Chromium",
                            detail = webViewVersion
                        )
                        AboutFeatureRow(
                            icon = Icons.Filled.Extension,
                            title = "Extensions Web Desktop & Capture Vidéo/Iframe",
                            detail = "Importation non empaquetée (MV2/MV3), Chrome Web Store, DNR, export .zip et capture de balises <video>/<audio>/<iframe>"
                        )
                        AboutFeatureRow(
                            icon = Icons.Filled.Code,
                            title = "Pack DevTools complet",
                            detail = "Inspecteur de nœuds, throttling réseau, export HAR, Web Vitals, capture pleine page PNG et pipette"
                        )
                        AboutFeatureRow(
                            icon = Icons.Filled.Key,
                            title = "Coffre de mots de passe & 2FA",
                            detail = "Chiffrement matériel AES-256-GCM, codes TOTP 2FA et saisie automatique Android"
                        )
                        AboutFeatureRow(
                            icon = Icons.Filled.Shield,
                            title = "Sécurité & Confidentialité",
                            detail = "HTTPS-Only, anti-hameçonnage, EasyList ($totalAdsBlocked requêtes bloquées) et synchronisation E2EE"
                        )
                        HorizontalDivider()
                        Text(
                            text = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) • RAM app : ${resourceSnapshot.appUsedMemoryMb} Mo",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutFeatureRow(
    icon: ImageVector,
    title: String,
    detail: String
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Column {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

