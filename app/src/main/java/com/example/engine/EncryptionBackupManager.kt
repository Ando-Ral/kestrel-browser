package com.example.engine

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.data.local.AdBlockRuleEntity
import com.example.data.local.BookmarkEntity
import com.example.data.local.BrowserDao
import com.example.data.local.BrowserProfileEntity
import com.example.data.local.PasswordVaultManager
import com.example.data.local.SavedCredentialEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class TotpCodeResult(
    val code: String,
    val remainingSeconds: Int
)

data class BackupRestoreSummary(
    val bookmarksRestored: Int,
    val credentialsRestored: Int,
    val adblockRulesRestored: Int,
    val profilesRestored: Int
)

/**
 * #82 RFC 6238 Base32 6-digit TOTP Authenticator generator.
 */
object TotpGenerator {
    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun generateCurrentCode(rawSecret: String, timeMillis: Long = System.currentTimeMillis()): TotpCodeResult? {
        val keyBytes = decodeBase32(rawSecret) ?: return null
        if (keyBytes.isEmpty()) return null
        val stepSeconds = 30L
        val epochSec = timeMillis / 1000L
        val counter = epochSec / stepSeconds
        val remaining = (stepSeconds - (epochSec % stepSeconds)).toInt()

        val msg = ByteBuffer.allocate(8).putLong(counter).array()
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(keyBytes, "HmacSHA1"))
        val hash = mac.doFinal(msg)

        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        val otp = (binary % 1_000_000).toString().padStart(6, '0')
        return TotpCodeResult(code = otp, remainingSeconds = remaining)
    }

    private fun decodeBase32(input: String): ByteArray? {
        val clean = input.uppercase().filter { it in BASE32_ALPHABET }
        if (clean.isEmpty()) return null
        val out = ArrayList<Byte>((clean.length * 5) / 8)
        var buffer = 0
        var bitsLeft = 0
        for (ch in clean) {
            val val5 = BASE32_ALPHABET.indexOf(ch)
            if (val5 < 0) continue
            buffer = (buffer shl 5) or val5
            bitsLeft += 5
            if (bitsLeft >= 8) {
                out.add(((buffer shr (bitsLeft - 8)) and 0xFF).toByte())
                bitsLeft -= 8
            }
        }
        return out.toByteArray()
    }
}

/**
 * #89 Passphrase-encrypted .kestrelbackup export & import (AES-256-GCM + PBKDF2-HMAC-SHA256).
 */
class EncryptionBackupManager(
    private val context: Context,
    private val dao: BrowserDao,
    private val passwordVaultManager: PasswordVaultManager
) {
    suspend fun exportEncryptedBackup(passphrase: String, destUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(passphrase.length >= 6) { "La phrase secrète doit contenir au moins 6 caractères." }
            val root = JSONObject()
            root.put("format", "kestrel_backup_v1")
            root.put("exportedAt", System.currentTimeMillis())

            val bmArr = JSONArray()
            dao.getAllBookmarksIncludingDeleted().filter { !it.deleted }.forEach { bm ->
                bmArr.put(
                    JSONObject().apply {
                        put("id", bm.id)
                        put("title", bm.title)
                        put("url", bm.url)
                        put("folder", bm.folder)
                        put("createdAt", bm.createdAt)
                    }
                )
            }
            root.put("bookmarks", bmArr)

            val credArr = JSONArray()
            dao.getAllSavedCredentials().forEach { c ->
                val plainPw = passwordVaultManager.decryptSecret(c.encryptedPassword).orEmpty()
                val plainTotp = if (c.encryptedTotpSecret.isNotBlank()) {
                    passwordVaultManager.decryptSecret(c.encryptedTotpSecret).orEmpty()
                } else ""
                credArr.put(
                    JSONObject().apply {
                        put("id", c.id)
                        put("host", c.host)
                        put("origin", c.origin)
                        put("username", c.username)
                        put("password", plainPw)
                        put("totp", plainTotp)
                    }
                )
            }
            root.put("credentials", credArr)

            val adArr = JSONArray()
            dao.getAllAdBlockRules().forEach { r ->
                adArr.put(
                    JSONObject().apply {
                        put("pattern", r.pattern)
                        put("isAllowlist", r.isAllowlist)
                        put("enabled", r.enabled)
                    }
                )
            }
            root.put("adblock_rules", adArr)

            val profArr = JSONArray()
            dao.getAllProfiles().forEach { p ->
                profArr.put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("badgeEmoji", p.badgeEmoji)
                        put("accentId", p.accentId)
                        put("speedDialJson", p.speedDialJson)
                    }
                )
            }
            root.put("profiles", profArr)

            val encryptedText = encryptWithPassphrase(root.toString(), passphrase)
            context.contentResolver.openOutputStream(destUri)?.use { out ->
                out.write(encryptedText.toByteArray(Charsets.UTF_8))
            } ?: throw IllegalStateException("Impossible d'écrire le fichier de sauvegarde.")
        }
    }

    suspend fun importEncryptedBackup(passphrase: String, sourceUri: Uri): Result<BackupRestoreSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(sourceUri)?.bufferedReader(Charsets.UTF_8)?.readText()
                ?: throw IllegalStateException("Impossible de lire le fichier.")
            val plainJson = decryptWithPassphrase(raw, passphrase)
            val root = JSONObject(plainJson)
            require(root.optString("format") == "kestrel_backup_v1") { "Format de sauvegarde non reconnu." }

            var bmCount = 0
            val bmArr = root.optJSONArray("bookmarks") ?: JSONArray()
            for (i in 0 until bmArr.length()) {
                val obj = bmArr.optJSONObject(i) ?: continue
                val url = obj.optString("url")
                if (url.isBlank()) continue
                dao.upsertBookmark(
                    BookmarkEntity(
                        id = obj.optString("id").ifBlank { "bm_$i" },
                        title = obj.optString("title", url),
                        url = url,
                        folder = obj.optString("folder", "Général"),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = System.currentTimeMillis(),
                        deleted = false
                    )
                )
                bmCount++
            }

            var credCount = 0
            val credArr = root.optJSONArray("credentials") ?: JSONArray()
            for (i in 0 until credArr.length()) {
                val obj = credArr.optJSONObject(i) ?: continue
                val host = obj.optString("host")
                val pw = obj.optString("password")
                if (host.isBlank() || pw.isBlank()) continue
                val totp = obj.optString("totp")
                dao.upsertCredential(
                    SavedCredentialEntity(
                        id = obj.optString("id").ifBlank { "cred_${System.currentTimeMillis()}_$i" },
                        host = host,
                        origin = obj.optString("origin", "https://$host"),
                        username = obj.optString("username", "Compte"),
                        encryptedPassword = passwordVaultManager.encryptSecret(pw),
                        encryptedTotpSecret = if (totp.isNotBlank()) passwordVaultManager.encryptSecret(totp) else "",
                        neverSave = false,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                credCount++
            }

            var adCount = 0
            val adArr = root.optJSONArray("adblock_rules") ?: JSONArray()
            for (i in 0 until adArr.length()) {
                val obj = adArr.optJSONObject(i) ?: continue
                val pat = obj.optString("pattern")
                if (pat.isBlank()) continue
                dao.insertAdBlockRule(
                    AdBlockRuleEntity(
                        pattern = pat,
                        isAllowlist = obj.optBoolean("isAllowlist", false),
                        enabled = obj.optBoolean("enabled", true)
                    )
                )
                adCount++
            }

            var profCount = 0
            val profArr = root.optJSONArray("profiles") ?: JSONArray()
            for (i in 0 until profArr.length()) {
                val obj = profArr.optJSONObject(i) ?: continue
                val pid = obj.optString("id")
                val pname = obj.optString("name")
                if (pid.isNotBlank() && pname.isNotBlank()) {
                    dao.upsertProfile(
                        BrowserProfileEntity(
                            id = pid,
                            name = pname,
                            badgeEmoji = obj.optString("badgeEmoji", "🌐"),
                            accentId = obj.optString("accentId", "cyan"),
                            speedDialJson = obj.optString("speedDialJson")
                        )
                    )
                    profCount++
                }
            }

            BackupRestoreSummary(
                bookmarksRestored = bmCount,
                credentialsRestored = credCount,
                adblockRulesRestored = adCount,
                profilesRestored = profCount
            )
        }
    }

    private fun encryptWithPassphrase(plaintext: String, passphrase: String): String {
        val rng = SecureRandom()
        val salt = ByteArray(16).also { rng.nextBytes(it) }
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val key = deriveAesKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val cipherBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))

        val envelope = JSONObject().apply {
            put("v", 1)
            put("alg", "PBKDF2WithHmacSHA256+AES256GCM")
            put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("data", Base64.encodeToString(cipherBytes, Base64.NO_WRAP))
        }
        return envelope.toString()
    }

    private fun decryptWithPassphrase(envelopeJson: String, passphrase: String): String {
        val obj = JSONObject(envelopeJson)
        val salt = Base64.decode(obj.getString("salt"), Base64.NO_WRAP)
        val iv = Base64.decode(obj.getString("iv"), Base64.NO_WRAP)
        val cipherBytes = Base64.decode(obj.getString("data"), Base64.NO_WRAP)
        val key = deriveAesKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    }

    private fun deriveAesKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, 120_000, 256)
        val raw = factory.generateSecret(spec).encoded
        return SecretKeySpec(raw, "AES")
    }
}
