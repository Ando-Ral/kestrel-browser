package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.SavedCredentialEntity
import com.example.engine.StrongPasswordGenerator
import com.example.engine.TotpGenerator
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasswordsScreen(
    credentials: List<SavedCredentialEntity>,
    onDecryptPassword: suspend (SavedCredentialEntity) -> String?,
    onDecryptTotpSecret: suspend (SavedCredentialEntity) -> String?,
    onAddCredential: (host: String, username: String, password: String, totpSecret: String) -> Unit,
    onUpdateCredential: (existing: SavedCredentialEntity, host: String, username: String, password: String, totpSecret: String) -> Unit,
    onDeleteCredential: (SavedCredentialEntity) -> Unit,
    onOpenSite: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingCredential by remember { mutableStateOf<SavedCredentialEntity?>(null) }
    var tickerNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            tickerNowMs = System.currentTimeMillis()
        }
    }

    val filtered = remember(credentials, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) credentials
        else credentials.filter { it.host.lowercase().contains(q) || it.username.lowercase().contains(q) }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
        topBar = {
            TopAppBar(
                title = { Text("Coffre Mots de passe & 2FA (${credentials.size})") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("passwords_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                modifier = Modifier.testTag("add_password_fab")
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Ajouter un identifiant")
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Rechercher un site ou nom d'utilisateur…") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )

            // #83 Android System Autofill activation card
            Card(
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "Chiffrement matériel AES-256-GCM + codes 2FA TOTP + saisie automatique Android.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(intent)
                                }.onFailure {
                                    onShowMessage("Ouvrez Paramètres > Mots de passe et saisie automatique pour choisir Kestrel.")
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("enable_system_autofill_btn")
                        ) {
                            Icon(Icons.Filled.AutoFixHigh, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Activer Kestrel comme Saisie Auto Android")
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Filled.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text("Aucun identifiant enregistré", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Ajoutez un mot de passe (avec clé 2FA TOTP optionnelle) ou connectez-vous sur un site web.",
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
                    items(filtered, key = { it.id }) { cred ->
                        CredentialCard(
                            cred = cred,
                            tickerNowMs = tickerNowMs,
                            onDecryptPassword = onDecryptPassword,
                            onDecryptTotpSecret = onDecryptTotpSecret,
                            onEdit = { editingCredential = cred },
                            onDelete = { onDeleteCredential(cred) },
                            onOpenSite = { onOpenSite(cred.origin.ifBlank { "https://${cred.host}" }) },
                            onShowMessage = onShowMessage
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddCredentialDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { host, user, pass, totp ->
                onAddCredential(host, user, pass, totp)
                showAddDialog = false
            }
        )
    }

    editingCredential?.let { target ->
        EditCredentialDialog(
            cred = target,
            onDecryptPassword = onDecryptPassword,
            onDecryptTotpSecret = onDecryptTotpSecret,
            onDismiss = { editingCredential = null },
            onSave = { host, user, pass, totp ->
                onUpdateCredential(target, host, user, pass, totp)
                editingCredential = null
            }
        )
    }
}

@Composable
private fun CredentialCard(
    cred: SavedCredentialEntity,
    tickerNowMs: Long,
    onDecryptPassword: suspend (SavedCredentialEntity) -> String?,
    onDecryptTotpSecret: suspend (SavedCredentialEntity) -> String?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenSite: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var revealedPassword by remember(cred.id) { mutableStateOf<String?>(null) }
    var plainTotpSecret by remember(cred.id, cred.encryptedTotpSecret) { mutableStateOf<String?>(null) }

    LaunchedEffect(cred.id, cred.encryptedTotpSecret) {
        if (cred.encryptedTotpSecret.isNotBlank()) {
            plainTotpSecret = onDecryptTotpSecret(cred)
        }
    }

    val totpResult = remember(plainTotpSecret, tickerNowMs) {
        plainTotpSecret?.let { TotpGenerator.generateCurrentCode(it, tickerNowMs) }
    }

    Card(
        onClick = onOpenSite,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth().testTag("credential_card_${cred.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = cred.host.take(1).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = cred.host,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = cred.username,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onEdit, modifier = Modifier.testTag("edit_credential_btn_${cred.id}")) {
                    Icon(Icons.Filled.Edit, contentDescription = "Modifier", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_credential_btn_${cred.id}")) {
                    Icon(Icons.Filled.Delete, contentDescription = "Supprimer", tint = MaterialTheme.colorScheme.error)
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = revealedPassword ?: "••••••••••••",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = JetBrainsMonoFamily,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        if (revealedPassword != null) {
                            revealedPassword = null
                        } else {
                            scope.launch {
                                revealedPassword = onDecryptPassword(cred) ?: ""
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (revealedPassword != null) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (revealedPassword != null) "Masquer" else "Afficher"
                    )
                }
                IconButton(
                    onClick = {
                        scope.launch {
                            val pw = revealedPassword ?: onDecryptPassword(cred)
                            if (!pw.isNullOrEmpty()) {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Mot de passe", pw))
                                onShowMessage("Mot de passe copié.")
                            }
                        }
                    }
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copier le mot de passe")
                }
            }

            if (totpResult != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Security, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Code 2FA : ${totpResult.code}",
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${totpResult.remainingSeconds}s",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            IconButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Code 2FA", totpResult.code))
                                    onShowMessage("Code 2FA ${totpResult.code} copié.")
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copier le code 2FA", modifier = Modifier.size(16.dp))
                            }
                        }
                        LinearProgressIndicator(
                            progress = { totpResult.remainingSeconds / 30f },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddCredentialDialog(
    onDismiss: () -> Unit,
    onAdd: (host: String, username: String, password: String, totpSecret: String) -> Unit
) {
    var host by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var totpSecret by remember { mutableStateOf("") }
    val (strengthLabel, strengthScore) = remember(password) {
        StrongPasswordGenerator.evaluateStrength(password)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajouter un identifiant") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Site web (ex: github.com)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Nom d'utilisateur ou e-mail") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Mot de passe") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = totpSecret,
                    onValueChange = { totpSecret = it },
                    label = { Text("Clé secrète 2FA / TOTP (Base32, optionnel)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (password.isNotEmpty()) {
                    LinearProgressIndicator(
                        progress = { strengthScore },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Robustesse : $strengthLabel (${password.length} car.)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                TextButton(
                    onClick = { password = StrongPasswordGenerator.generate(18) }
                ) {
                    Text("Générer un mot de passe fort (18 car.)")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (host.isNotBlank() && username.isNotBlank() && password.isNotBlank()) {
                        onAdd(host, username, password, totpSecret)
                    }
                }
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
private fun EditCredentialDialog(
    cred: SavedCredentialEntity,
    onDecryptPassword: suspend (SavedCredentialEntity) -> String?,
    onDecryptTotpSecret: suspend (SavedCredentialEntity) -> String?,
    onDismiss: () -> Unit,
    onSave: (host: String, username: String, password: String, totpSecret: String) -> Unit
) {
    var host by remember(cred.id) { mutableStateOf(cred.host) }
    var username by remember(cred.id) { mutableStateOf(cred.username) }
    var password by remember(cred.id) { mutableStateOf("") }
    var totpSecret by remember(cred.id) { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var loaded by remember(cred.id) { mutableStateOf(false) }

    LaunchedEffect(cred.id) {
        password = onDecryptPassword(cred).orEmpty()
        totpSecret = onDecryptTotpSecret(cred).orEmpty()
        loaded = true
    }

    val (strengthLabel, strengthScore) = remember(password) {
        StrongPasswordGenerator.evaluateStrength(password)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Modifier l'identifiant") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("Site web") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_cred_host_input")
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Nom d'utilisateur ou e-mail") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_cred_username_input")
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    enabled = loaded,
                    label = { Text("Mot de passe") },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (passwordVisible) "Masquer" else "Afficher"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("edit_cred_password_input")
                )
                OutlinedTextField(
                    value = totpSecret,
                    onValueChange = { totpSecret = it },
                    enabled = loaded,
                    label = { Text("Clé secrète 2FA / TOTP (optionnel)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_cred_totp_input")
                )
                if (password.isNotEmpty()) {
                    LinearProgressIndicator(
                        progress = { strengthScore },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Robustesse : $strengthLabel (${password.length} car.)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                TextButton(
                    onClick = { password = StrongPasswordGenerator.generate(18) }
                ) {
                    Text("Générer un nouveau mot de passe fort")
                }
            }
        },
        confirmButton = {
            Button(
                enabled = loaded && host.isNotBlank() && username.isNotBlank() && password.isNotBlank(),
                onClick = { onSave(host, username, password, totpSecret) },
                modifier = Modifier.testTag("save_edited_credential_btn")
            ) {
                Text("Enregistrer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}
