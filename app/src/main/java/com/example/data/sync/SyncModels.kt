package com.example.data.sync

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class VaultMeta(
    @DocumentId val id: String = "",
    val userId: String = "",
    val keySalt: String = "",
    val keyVerifier: String = "",
    val keyFingerprint: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EncryptedSyncRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val ciphertext: String = "",
    val recordVersion: Long = 1L,
    val deleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class BookmarkPlainPayload(
    val id: String,
    val title: String,
    val url: String,
    val folder: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean
)

data class HistoryPlainPayload(
    val id: String,
    val title: String,
    val url: String,
    val visitedAt: Long,
    val visitCount: Int,
    val deleted: Boolean
)

data class PreferencesSyncPayload(
    val speedDialJson: String,
    val customRulesJson: String,
    val searchEngineId: String,
    val toolbarOrderCsv: String,
    val updatedAt: Long
)

data class SharedTabPayload(
    val id: String,
    val title: String,
    val url: String,
    val senderDevice: String,
    val sentAt: Long,
    val deleted: Boolean = false
)
