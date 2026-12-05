package com.example.data.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Client-side End-to-End Encryption (E2EE) manager.
 * - Derives an AES-256 key from user passphrase + 16-byte salt via PBKDF2WithHmacSHA256 (100k rounds).
 * - Encrypts/decrypts bookmark and history payloads with AES-256-GCM (12-byte IV + 128-bit tag).
 * - Caches the derived AES key locally wrapped by AndroidKeyStore so plaintext passphrases are never stored.
 */
class E2eeCryptoManager(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        "kestrel_e2ee_keystore_wrap",
        Context.MODE_PRIVATE
    )
    private val secureRandom = SecureRandom()

    @Volatile
    private var activeAesKey: SecretKeySpec? = null

    @Volatile
    private var activeFingerprint: String? = null

    fun isUnlocked(): Boolean = activeAesKey != null

    fun currentFingerprint(): String? = activeFingerprint

    fun tryRestoreLocalKey(uid: String): Boolean {
        val wrapped = prefs.getString("wrapped_key_$uid", null) ?: return false
        val ivB64 = prefs.getString("wrapped_iv_$uid", null) ?: return false
        val fp = prefs.getString("fingerprint_$uid", null) ?: return false
        return runCatching {
            val masterKey = getOrCreateAndroidKeyStoreKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                masterKey,
                GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP))
            )
            val keyBytes = cipher.doFinal(Base64.decode(wrapped, Base64.NO_WRAP))
            activeAesKey = SecretKeySpec(keyBytes, "AES")
            activeFingerprint = fp
            true
        }.getOrDefault(false)
    }

    data class CreatedVaultSecrets(
        val keySaltBase64: String,
        val keyVerifierBase64: String,
        val keyFingerprint: String
    )

    fun createNewVaultKey(uid: String, passphrase: String): CreatedVaultSecrets {
        require(passphrase.length >= 6) { "La phrase secrète doit contenir au moins 6 caractères." }
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val key = deriveAes256Key(passphrase, salt)
        val fingerprint = computeFingerprint(key.encoded)
        activeAesKey = key
        activeFingerprint = fingerprint
        persistWrappedKey(uid, key.encoded, fingerprint)
        val verifier = encryptStringWithKey(VERIFIER_PLAINTEXT, key)
        return CreatedVaultSecrets(
            keySaltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
            keyVerifierBase64 = verifier,
            keyFingerprint = fingerprint
        )
    }

    fun unlockExistingVault(
        uid: String,
        passphrase: String,
        keySaltBase64: String,
        keyVerifierBase64: String
    ): Result<String> {
        return runCatching {
            val salt = Base64.decode(keySaltBase64, Base64.NO_WRAP)
            val key = deriveAes256Key(passphrase, salt)
            val decryptedVerifier = decryptStringWithKey(keyVerifierBase64, key)
            if (decryptedVerifier != VERIFIER_PLAINTEXT) {
                throw SecurityException("Phrase secrète incorrecte.")
            }
            val fingerprint = computeFingerprint(key.encoded)
            activeAesKey = key
            activeFingerprint = fingerprint
            persistWrappedKey(uid, key.encoded, fingerprint)
            fingerprint
        }
    }

    fun lockAndClear(uid: String? = null) {
        activeAesKey = null
        activeFingerprint = null
        if (uid != null) {
            prefs.edit()
                .remove("wrapped_key_$uid")
                .remove("wrapped_iv_$uid")
                .remove("fingerprint_$uid")
                .apply()
        }
    }

    fun encryptBookmark(payload: BookmarkPlainPayload): String {
        val key = activeAesKey ?: throw IllegalStateException("Coffre E2EE verrouillé.")
        val json = JSONObject().apply {
            put("id", payload.id)
            put("title", payload.title)
            put("url", payload.url)
            put("folder", payload.folder)
            put("createdAt", payload.createdAt)
            put("updatedAt", payload.updatedAt)
            put("deleted", payload.deleted)
        }.toString()
        return encryptStringWithKey(json, key)
    }

    fun decryptBookmark(ciphertext: String): BookmarkPlainPayload? {
        val key = activeAesKey ?: return null
        return runCatching {
            val raw = decryptStringWithKey(ciphertext, key)
            val obj = JSONObject(raw)
            BookmarkPlainPayload(
                id = obj.getString("id"),
                title = obj.getString("title"),
                url = obj.getString("url"),
                folder = obj.optString("folder", "Général"),
                createdAt = obj.getLong("createdAt"),
                updatedAt = obj.getLong("updatedAt"),
                deleted = obj.optBoolean("deleted", false)
            )
        }.getOrNull()
    }

    fun encryptHistory(payload: HistoryPlainPayload): String {
        val key = activeAesKey ?: throw IllegalStateException("Coffre E2EE verrouillé.")
        val json = JSONObject().apply {
            put("id", payload.id)
            put("title", payload.title)
            put("url", payload.url)
            put("visitedAt", payload.visitedAt)
            put("visitCount", payload.visitCount)
            put("deleted", payload.deleted)
        }.toString()
        return encryptStringWithKey(json, key)
    }

    fun decryptHistory(ciphertext: String): HistoryPlainPayload? {
        val key = activeAesKey ?: return null
        return runCatching {
            val raw = decryptStringWithKey(ciphertext, key)
            val obj = JSONObject(raw)
            HistoryPlainPayload(
                id = obj.getString("id"),
                title = obj.getString("title"),
                url = obj.getString("url"),
                visitedAt = obj.getLong("visitedAt"),
                visitCount = obj.optInt("visitCount", 1),
                deleted = obj.optBoolean("deleted", false)
            )
        }.getOrNull()
    }

    fun encryptJsonPayload(jsonString: String): String {
        val key = activeAesKey ?: throw IllegalStateException("Coffre E2EE verrouillé.")
        return encryptStringWithKey(jsonString, key)
    }

    fun decryptJsonPayload(ciphertext: String): String? {
        val key = activeAesKey ?: return null
        return runCatching { decryptStringWithKey(ciphertext, key) }.getOrNull()
    }

    private fun deriveAes256Key(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, 100_000, 256)
        val secret = factory.generateSecret(spec)
        return SecretKeySpec(secret.encoded, "AES")
    }

    private fun encryptStringWithKey(plaintext: String, key: SecretKeySpec): String {
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptStringWithKey(base64Payload: String, key: SecretKeySpec): String {
        val combined = Base64.decode(base64Payload, Base64.NO_WRAP)
        require(combined.size > 12) { "Charge utile chiffrée invalide." }
        val iv = combined.copyOfRange(0, 12)
        val encrypted = combined.copyOfRange(12, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(encrypted)
        return String(plain, Charsets.UTF_8)
    }

    private fun computeFingerprint(keyBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(keyBytes)
        return digest.take(8)
            .joinToString("") { "%02X".format(it) }
            .chunked(4)
            .joinToString("-")
    }

    private fun persistWrappedKey(uid: String, rawKey: ByteArray, fingerprint: String) {
        val masterKey = getOrCreateAndroidKeyStoreKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, masterKey)
        val wrapped = cipher.doFinal(rawKey)
        prefs.edit()
            .putString("wrapped_key_$uid", Base64.encodeToString(wrapped, Base64.NO_WRAP))
            .putString("wrapped_iv_$uid", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("fingerprint_$uid", fingerprint)
            .apply()
    }

    private fun getOrCreateAndroidKeyStoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private companion object {
        const val KEYSTORE_ALIAS = "kestrel_e2ee_wrapper_v1"
        const val VERIFIER_PLAINTEXT = "KESTREL_E2EE_VERIFIER_V1"
    }
}
