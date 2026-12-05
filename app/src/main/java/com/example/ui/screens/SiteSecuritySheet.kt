package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DomainFirewallRuleEntity
import com.example.data.local.SitePermissionEntity
import com.example.engine.PhishingWarningResult
import com.example.engine.SslCertInspectionResult
import com.example.ui.theme.JetBrainsMonoFamily

/**
 * #38 SSL Inspector + #58 Anti-Phishing Alert + #59 Per-Site Permissions + #52 Visual Element Rules.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SiteSecuritySheetDialog(
    ssl: SslCertInspectionResult,
    host: String,
    sitePermission: SitePermissionEntity,
    phishingWarning: PhishingWarningResult?,
    hiddenElementsCount: Int,
    observedThirdPartyHosts: List<String> = emptyList(),
    firewallRules: List<DomainFirewallRuleEntity> = emptyList(),
    onSetFirewallRule: (host: String, scopeHost: String, action: String) -> Unit = { _, _, _ -> },
    onRemoveFirewallRule: (DomainFirewallRuleEntity) -> Unit = {},
    onUpdatePermission: (SitePermissionEntity) -> Unit,
    onStartElementPicker: () -> Unit,
    onResetHiddenElements: () -> Unit,
    onClearSiteData: () -> Unit,
    onDismiss: () -> Unit
) {
    var manualFirewallHost by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (phishingWarning?.isSuspicious == true) Icons.Default.Warning else Icons.Default.Lock,
                contentDescription = null,
                tint = if (phishingWarning?.isSuspicious == true || !ssl.isHttps) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                }
            )
        },
        title = {
            Text(
                text = if (host.isNotBlank()) host else "Sécurité du site",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (phishingWarning?.isSuspicious == true) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "Alerte Anti-Phishing (${phishingWarning.severity})",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = phishingWarning.reasonFr,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = if (ssl.isHttps) "Connexion chiffrée HTTPS / TLS" else "Connexion HTTP non chiffrée",
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (ssl.isHttps) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                        if (ssl.issuedToCn.isNotBlank()) Text("Délivré à : ${ssl.issuedToCn}", style = MaterialTheme.typography.bodySmall)
                        if (ssl.issuedByCn.isNotBlank()) Text("Émetteur : ${ssl.issuedByCn}", style = MaterialTheme.typography.bodySmall)
                        if (ssl.validUntil.isNotBlank()) Text("Validité : ${ssl.validFrom} -> ${ssl.validUntil}", style = MaterialTheme.typography.bodySmall)
                        if (ssl.trackerParamsStrippedInfo.isNotBlank()) {
                            Text(
                                text = ssl.trackerParamsStrippedInfo,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                if (host.isNotBlank()) {
                    HorizontalDivider()
                    Text(
                        text = "Permissions du domaine ($host)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )

                    SitePermSwitchRow("JavaScript actif", sitePermission.allowJs, "site_perm_js") {
                        onUpdatePermission(sitePermission.copy(allowJs = it))
                    }
                    SitePermSwitchRow("Bouclier AdBlock sur ce site", sitePermission.allowAdBlock, "site_perm_adblock") {
                        onUpdatePermission(sitePermission.copy(allowAdBlock = it))
                    }
                    SitePermSwitchRow("Autoriser les Pop-ups", sitePermission.allowPopups, "site_perm_popups") {
                        onUpdatePermission(sitePermission.copy(allowPopups = it))
                    }
                    SitePermSwitchRow("Caméra Web (WebRTC)", sitePermission.allowCamera, "site_perm_cam") {
                        onUpdatePermission(sitePermission.copy(allowCamera = it))
                    }
                    SitePermSwitchRow("Microphone Web", sitePermission.allowMic, "site_perm_mic") {
                        onUpdatePermission(sitePermission.copy(allowMic = it))
                    }

                    HorizontalDivider()
                    Text(
                        text = "Sélecteur d'élément visuel (#52)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "$hiddenElementsCount élément(s) masqué(s) sur $host",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                onDismiss()
                                onStartElementPicker()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("site_pick_element_btn")
                        ) {
                            Text("Masquer un bloc")
                        }
                        if (hiddenElementsCount > 0) {
                            OutlinedButton(
                                onClick = onResetHiddenElements,
                                modifier = Modifier.testTag("site_reset_elements_btn")
                            ) {
                                Text("Rétablir")
                            }
                        }
                    }

                    HorizontalDivider()
                    Text(
                        text = "Pare-feu requêtes tiers",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Bloquez ou autorisez les domaines tiers contactés par $host.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = manualFirewallHost,
                            onValueChange = { manualFirewallHost = it },
                            placeholder = { Text("ex: tracker.exemple.com") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                            modifier = Modifier.weight(1f).testTag("firewall_manual_host_input")
                        )
                        Button(
                            onClick = {
                                if (manualFirewallHost.isNotBlank()) {
                                    onSetFirewallRule(manualFirewallHost.trim(), host, "BLOCK")
                                    manualFirewallHost = ""
                                }
                            },
                            enabled = manualFirewallHost.isNotBlank(),
                            modifier = Modifier.testTag("firewall_manual_block_btn")
                        ) {
                            Text("Bloquer")
                        }
                    }

                    val relevantRules = firewallRules.filter { it.scopeHost == host || it.scopeHost == "*" }
                    val candidateHosts = (observedThirdPartyHosts + relevantRules.map { it.host }).distinct().take(18)
                    if (candidateHosts.isEmpty()) {
                        Text(
                            text = "Aucun domaine tiers détecté sur cet onglet pour l'instant.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            candidateHosts.forEach { thirdHost ->
                                val scopedRule = relevantRules.firstOrNull { it.host == thirdHost && it.scopeHost == host }
                                val globalRule = relevantRules.firstOrNull { it.host == thirdHost && it.scopeHost == "*" }
                                val activeRule = scopedRule ?: globalRule
                                val isBlocked = activeRule?.action.equals("BLOCK", ignoreCase = true)
                                val isAllowed = activeRule?.action.equals("ALLOW", ignoreCase = true)

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = thirdHost,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontFamily = JetBrainsMonoFamily,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            FilterChip(
                                                selected = isBlocked,
                                                onClick = { onSetFirewallRule(thirdHost, host, "BLOCK") },
                                                label = { Text("Bloquer (site)") }
                                            )
                                            FilterChip(
                                                selected = globalRule?.action.equals("BLOCK", ignoreCase = true),
                                                onClick = { onSetFirewallRule(thirdHost, "*", "BLOCK") },
                                                label = { Text("Bloquer partout") }
                                            )
                                            FilterChip(
                                                selected = isAllowed,
                                                onClick = { onSetFirewallRule(thirdHost, host, "ALLOW") },
                                                label = { Text("Autoriser") }
                                            )
                                            if (activeRule != null) {
                                                TextButton(onClick = { onRemoveFirewallRule(activeRule) }) {
                                                    Text("Reset")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (host.isNotBlank()) {
                OutlinedButton(
                    onClick = onClearSiteData,
                    modifier = Modifier.testTag("site_clear_data_btn")
                ) {
                    Text("Effacer cookies")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("site_security_close_btn")) {
                Text("Fermer")
            }
        }
    )
}

@Composable
private fun SitePermSwitchRow(
    label: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}
