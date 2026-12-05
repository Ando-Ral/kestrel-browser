package com.example.data.sync

import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Firestore repository for user-scoped E2EE vault metadata, encrypted bookmarks, and encrypted history.
 * Strictly obeys zero-trust security rules and Code-to-Rules parity.
 */
class EncryptedSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("L'utilisateur doit être connecté avec Google pour synchroniser.")
    }

    fun observeVaultMeta(userId: String): Flow<VaultMeta?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "UID mismatch" }
        val docRef = db.collection("users").document(uid)
            .collection("vault_meta").document(VAULT_META_DOC_ID)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            VaultMeta::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeEncryptedBookmarks(userId: String): Flow<List<EncryptedSyncRecord>> =
        observeEncryptedCollection(userId, "encrypted_bookmarks")

    fun observeEncryptedHistory(userId: String): Flow<List<EncryptedSyncRecord>> =
        observeEncryptedCollection(userId, "encrypted_history")

    fun observeEncryptedSettings(userId: String): Flow<List<EncryptedSyncRecord>> =
        observeEncryptedCollection(userId, "encrypted_settings")

    fun observeEncryptedTabs(userId: String): Flow<List<EncryptedSyncRecord>> =
        observeEncryptedCollection(userId, "encrypted_tabs")

    private fun observeEncryptedCollection(
        userId: String,
        collectionName: String
    ): Flow<List<EncryptedSyncRecord>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "UID mismatch" }
        val colRef = db.collection("users").document(uid).collection(collectionName)
        emitAll(
            colRef.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        EncryptedSyncRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, colRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveVaultMeta(
        userId: String,
        keySalt: String,
        keyVerifier: String,
        keyFingerprint: String
    ): Result<Unit> {
        val path = "users/$userId/vault_meta/$VAULT_META_DOC_ID"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "UID mismatch" }
            require(keySalt.length in 16..128) { "Sel invalide" }
            require(keyVerifier.length in 16..512) { "Vérificateur invalide" }
            require(keyFingerprint.length in 8..128) { "Empreinte invalide" }

            val docRef = db.collection("users").document(uid)
                .collection("vault_meta").document(VAULT_META_DOC_ID)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "keySalt" to keySalt,
                        "keyVerifier" to keyVerifier,
                        "keyFingerprint" to keyFingerprint,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "keySalt" to keySalt,
                        "keyVerifier" to keyVerifier,
                        "keyFingerprint" to keyFingerprint,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertEncryptedBookmark(
        userId: String,
        recordId: String,
        ciphertext: String,
        deleted: Boolean
    ): Result<Unit> = upsertEncryptedRecord(
        userId = userId,
        collectionName = "encrypted_bookmarks",
        recordId = recordId,
        ciphertext = ciphertext,
        deleted = deleted
    )

    suspend fun upsertEncryptedHistory(
        userId: String,
        recordId: String,
        ciphertext: String,
        deleted: Boolean
    ): Result<Unit> = upsertEncryptedRecord(
        userId = userId,
        collectionName = "encrypted_history",
        recordId = recordId,
        ciphertext = ciphertext,
        deleted = deleted
    )

    suspend fun upsertEncryptedSettings(
        userId: String,
        recordId: String,
        ciphertext: String,
        deleted: Boolean = false
    ): Result<Unit> = upsertEncryptedRecord(
        userId = userId,
        collectionName = "encrypted_settings",
        recordId = recordId,
        ciphertext = ciphertext,
        deleted = deleted
    )

    suspend fun upsertEncryptedTab(
        userId: String,
        recordId: String,
        ciphertext: String,
        deleted: Boolean = false
    ): Result<Unit> = upsertEncryptedRecord(
        userId = userId,
        collectionName = "encrypted_tabs",
        recordId = recordId,
        ciphertext = ciphertext,
        deleted = deleted
    )

    private suspend fun upsertEncryptedRecord(
        userId: String,
        collectionName: String,
        recordId: String,
        ciphertext: String,
        deleted: Boolean
    ): Result<Unit> {
        val safeId = recordId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
        val path = "users/$userId/$collectionName/$safeId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "UID mismatch" }
            require(safeId.isNotBlank()) { "Document ID vide" }
            require(ciphertext.length in 16..16384) { "Taille de charge chiffrée invalide" }

            val docRef = db.collection("users").document(uid)
                .collection(collectionName).document(safeId)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "ciphertext" to ciphertext,
                        "recordVersion" to 1L,
                        "deleted" to deleted,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "ciphertext" to ciphertext,
                        "recordVersion" to 1L,
                        "deleted" to deleted,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    companion object {
        const val VAULT_META_DOC_ID = "config"
    }
}
