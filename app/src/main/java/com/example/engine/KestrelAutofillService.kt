package com.example.engine

import android.app.assist.AssistStructure
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import com.example.R
import com.example.data.local.BrowserDatabase
import com.example.data.local.PasswordVaultManager
import com.example.data.local.SavedCredentialEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * #83: Android System AutofillService backed by Kestrel's Hardware-Keystore Encrypted Password Vault.
 */
@RequiresApi(Build.VERSION_CODES.O)
class KestrelAutofillService : AutofillService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess(null)
            return
        }

        val parsed = parseStructure(structure)
        if (parsed.passwordIds.isEmpty() && parsed.usernameIds.isEmpty()) {
            callback.onSuccess(null)
            return
        }

        val hostKey = parsed.webDomain.ifBlank { parsed.packageName }.lowercase()
        if (hostKey.isBlank()) {
            callback.onSuccess(null)
            return
        }

        serviceScope.launch {
            val dao = BrowserDatabase.getInstance(applicationContext).browserDao()
            val vault = PasswordVaultManager()
            val allCreds = dao.getAllSavedCredentials().filter { cred ->
                cred.host.equals(hostKey, ignoreCase = true) ||
                    hostKey.endsWith(".${cred.host.lowercase()}") ||
                    cred.host.lowercase().endsWith(".$hostKey")
            }

            if (cancellationSignal.isCanceled) return@launch

            val responseBuilder = FillResponse.Builder()
            var hasDatasets = false

            for (cred in allCreds) {
                val plainPw = vault.decryptSecret(cred.encryptedPassword) ?: continue
                val presentation = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply {
                    setTextViewText(android.R.id.text1, "Kestrel • ${cred.username} (${cred.host})")
                }
                @Suppress("DEPRECATION")
                val dsBuilder = Dataset.Builder(presentation)
                var attached = false
                parsed.usernameIds.forEach { id ->
                    dsBuilder.setValue(id, AutofillValue.forText(cred.username))
                    attached = true
                }
                parsed.passwordIds.forEach { id ->
                    dsBuilder.setValue(id, AutofillValue.forText(plainPw))
                    attached = true
                }
                if (attached) {
                    responseBuilder.addDataset(dsBuilder.build())
                    hasDatasets = true
                }
            }

            val allSaveIds = (parsed.usernameIds + parsed.passwordIds).toTypedArray()
            if (allSaveIds.isNotEmpty()) {
                val saveType = if (parsed.passwordIds.isNotEmpty()) {
                    SaveInfo.SAVE_DATA_TYPE_PASSWORD
                } else {
                    SaveInfo.SAVE_DATA_TYPE_USERNAME
                }
                responseBuilder.setSaveInfo(SaveInfo.Builder(saveType, allSaveIds).build())
            }

            callback.onSuccess(if (hasDatasets || allSaveIds.isNotEmpty()) responseBuilder.build() else null)
        }
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess()
            return
        }
        val parsed = parseStructure(structure)
        val host = parsed.webDomain.ifBlank { parsed.packageName }.lowercase()
        val username = parsed.capturedUsername.ifBlank { "Compte" }
        val password = parsed.capturedPassword

        if (host.isBlank() || password.isBlank()) {
            callback.onSuccess()
            return
        }

        serviceScope.launch {
            runCatching {
                val dao = BrowserDatabase.getInstance(applicationContext).browserDao()
                val vault = PasswordVaultManager()
                val existing = dao.findCredential(host, username)
                dao.upsertCredential(
                    SavedCredentialEntity(
                        id = existing?.id ?: "cred_${UUID.randomUUID().toString().take(12)}",
                        host = host,
                        origin = "https://$host",
                        username = username,
                        encryptedPassword = vault.encryptSecret(password),
                        encryptedTotpSecret = existing?.encryptedTotpSecret.orEmpty(),
                        neverSave = false,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
            callback.onSuccess()
        }
    }

    private data class ParsedAutofillStructure(
        val packageName: String,
        val webDomain: String,
        val usernameIds: List<AutofillId>,
        val passwordIds: List<AutofillId>,
        val capturedUsername: String,
        val capturedPassword: String
    )

    private fun parseStructure(structure: AssistStructure): ParsedAutofillStructure {
        val userIds = mutableListOf<AutofillId>()
        val pwIds = mutableListOf<AutofillId>()
        var domain = ""
        var pkg = ""
        var capUser = ""
        var capPw = ""

        fun walk(node: AssistStructure.ViewNode) {
            if (domain.isBlank() && !node.webDomain.isNullOrBlank()) {
                domain = node.webDomain.orEmpty()
            }
            if (pkg.isBlank() && !node.idPackage.isNullOrBlank()) {
                pkg = node.idPackage.orEmpty()
            }
            val aid = node.autofillId
            val hints = node.autofillHints?.map { it.lowercase() }.orEmpty()
            val inputType = node.inputType
            val isPasswordType = (inputType and InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0 ||
                (inputType and InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) != 0 ||
                (inputType and InputType.TYPE_NUMBER_VARIATION_PASSWORD) != 0
            val hintStr = (node.hint ?: "").lowercase() + " " + (node.idEntry ?: "").lowercase()
            val valueStr = node.autofillValue?.takeIf { it.isText }?.textValue?.toString().orEmpty()

            if (aid != null && node.autofillType != View.AUTOFILL_TYPE_NONE) {
                when {
                    hints.any { it.contains("password") } || isPasswordType || hintStr.contains("pass") -> {
                        pwIds.add(aid)
                        if (valueStr.isNotBlank()) capPw = valueStr
                    }
                    hints.any { it.contains("username") || it.contains("email") } ||
                        hintStr.contains("user") || hintStr.contains("mail") || hintStr.contains("login") -> {
                        userIds.add(aid)
                        if (valueStr.isNotBlank()) capUser = valueStr
                    }
                }
            }
            for (i in 0 until node.childCount) {
                walk(node.getChildAt(i))
            }
        }

        for (i in 0 until structure.windowNodeCount) {
            walk(structure.getWindowNodeAt(i).rootViewNode)
        }
        return ParsedAutofillStructure(pkg, domain, userIds, pwIds, capUser, capPw)
    }
}
