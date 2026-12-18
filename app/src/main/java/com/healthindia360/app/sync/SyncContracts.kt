package com.healthindia360.app.sync

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class SyncStatus {
    IDLE,
    SYNCING,
    SYNCED,
    OFFLINE,
    ERROR
}

data class SyncMenuUiState(
    val isSignedIn: Boolean = false,
    val accountName: String? = null,
    val accountEmail: String? = null,
    val photoUrl: String? = null,
    val status: SyncStatus = SyncStatus.IDLE,
    val lastSyncedLabel: String = "Never",
    val pendingChangesCount: Int = 0,
    val cloudCopySizeLabel: String? = null,
    val autoSyncEnabled: Boolean = true,
    val wifiOnlyEnabled: Boolean = false,
    val fcmNudgeEnabled: Boolean = true,
    val errorMessage: String? = null
)

data class RemoteSyncPayload(
    val userId: String,
    val compressedBytes: ByteArray,
    val versionTimestamp: Long
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RemoteSyncPayload) return false
        return userId == other.userId &&
            versionTimestamp == other.versionTimestamp &&
            compressedBytes.contentEquals(other.compressedBytes)
    }

    override fun hashCode(): Int {
        var result = userId.hashCode()
        result = 31 * result + compressedBytes.contentHashCode()
        result = 31 * result + versionTimestamp.hashCode()
        return result
    }
}

/**
 * Minimal cloud transport contract decoupling HealthIndia360 from Firebase
 * (Firestore, Cloud Storage, Realtime Database, or a custom backend).
 */
interface SyncTransport {
    suspend fun pushPayload(
        userId: String,
        compressedBytes: ByteArray,
        versionTimestamp: Long
    ): Result<Unit>

    suspend fun pullPayload(
        userId: String,
        sinceTimestamp: Long
    ): Result<RemoteSyncPayload?>

    suspend fun clearCloudCopy(userId: String): Result<Unit>
}

/**
 * Firebase client transport for the per-account compressed snapshot.
 *
 * Firestore stores the small version/size metadata document while Cloud Storage
 * stores the compressed payload. Every operation requires the Firebase Auth UID
 * passed by HealthSyncManager to match the currently authenticated Firebase user.
 */
class FirebaseSyncTransport(
    private val authProvider: () -> FirebaseAuth = { FirebaseAuth.getInstance() },
    private val firestoreProvider: () -> FirebaseFirestore = { FirebaseFirestore.getInstance() },
    private val storageProvider: () -> FirebaseStorage = { FirebaseStorage.getInstance() }
) : SyncTransport {

    private val auth: FirebaseAuth by lazy(authProvider)
    private val firestore: FirebaseFirestore by lazy(firestoreProvider)
    private val storage: FirebaseStorage by lazy(storageProvider)

    private fun requireCurrentUser(userId: String) {
        val currentUser = auth.currentUser
            ?: error("Firebase authentication is required before cloud sync.")
        check(currentUser.uid == userId) {
            "The signed-in Firebase account does not match the sync account."
        }
    }

    private fun metadataDocument(userId: String) = firestore
        .collection("users")
        .document(userId)
        .collection("sync")
        .document("meta")

    private fun payloadReference(userId: String) = storage.reference
        .child("users")
        .child(userId)
        .child("sync")
        .child("payload.gz")

    override suspend fun pushPayload(
        userId: String,
        compressedBytes: ByteArray,
        versionTimestamp: Long
    ): Result<Unit> {
        return try {
            requireCurrentUser(userId)
            require(compressedBytes.isNotEmpty()) { "Cannot upload an empty sync payload." }
            payloadReference(userId).putBytes(compressedBytes).await()
            metadataDocument(userId).set(
                mapOf(
                    "versionTimestamp" to versionTimestamp,
                    "sizeBytes" to compressedBytes.size.toLong(),
                    "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    override suspend fun pullPayload(
        userId: String,
        sinceTimestamp: Long
    ): Result<RemoteSyncPayload?> {
        return try {
            requireCurrentUser(userId)
            val metadata = metadataDocument(userId).get().await()
            val payload = if (!metadata.exists()) {
                null
            } else {
                val versionTimestamp = metadata.getLong("versionTimestamp")
                if (versionTimestamp == null || versionTimestamp <= sinceTimestamp) {
                    null
                } else {
                    val sizeBytes = (metadata.getLong("sizeBytes") ?: 0L).coerceAtLeast(1L)
                    val compressedBytes = payloadReference(userId)
                        .getBytes(maxOf(sizeBytes + 1024L, MAX_DOWNLOAD_BYTES))
                        .await()
                    RemoteSyncPayload(userId, compressedBytes, versionTimestamp)
                }
            }
            Result.success(payload)
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    override suspend fun clearCloudCopy(userId: String): Result<Unit> {
        return try {
            requireCurrentUser(userId)
            try {
                payloadReference(userId).delete().await()
            } catch (_: Throwable) {
                // Deleting a missing payload is equivalent to an empty cloud copy.
            }
            metadataDocument(userId).delete().await()
            Result.success(Unit)
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    private companion object {
        const val MAX_DOWNLOAD_BYTES = 50L * 1024L * 1024L
    }
}

/** Every synced record carries a unique [id] and [updatedAt] epoch millis for idempotent LWW merges. */
interface SyncedRecord {
    val id: String
    val updatedAt: Long
}

@Serializable
data class SyncedWaterRecord(
    override val id: String,
    override val updatedAt: Long,
    val time: String,
    val amountMl: Int,
    val date: String,
    val type: String,
    val isDrunk: Boolean,
    val scheduleId: String? = null
) : SyncedRecord

@Serializable
data class SyncedStepRecord(
    override val id: String,
    override val updatedAt: Long,
    val steps: Int,
    val date: String,
    val walkType: String,
    val time: String,
    val type: String
) : SyncedRecord

@Serializable
data class SyncedExerciseRecord(
    override val id: String,
    override val updatedAt: Long,
    val exerciseType: String,
    val minutes: Int,
    val date: String,
    val time: String,
    val distanceM: Double? = null,
    val intensity: String? = null,
    val focus: String? = null,
    val notes: String = "",
    val customName: String = "",
    val type: String = "ONE_OFF",
    val routineId: String? = null
) : SyncedRecord

@Serializable
data class SyncedSleepRecord(
    override val id: String,
    override val updatedAt: Long,
    val dateKey: String,
    val bedtime: String,
    val wakeTime: String,
    val durationMinutes: Int,
    val qualityRating: Int,
    val entryType: String,
    val note: String = ""
) : SyncedRecord

@Serializable
data class SyncedMedicineBillRecord(
    override val id: String,
    override val updatedAt: Long,
    val title: String,
    val pharmacyName: String,
    val amountInr: Double,
    val date: String,
    val category: String = "Prescription"
) : SyncedRecord

@Serializable
data class SyncedMedicineReminderRecord(
    override val id: String,
    override val updatedAt: Long,
    val medicineName: String,
    val dosage: String,
    val time: String,
    val scheduleNote: String,
    val enabled: Boolean = true,
    val takenToday: Boolean = false
) : SyncedRecord

@Serializable
data class SyncPayloadEnvelope(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val userId: String,
    val generatedAt: Long,
    val waterEntries: List<SyncedWaterRecord> = emptyList(),
    val stepEntries: List<SyncedStepRecord> = emptyList(),
    val exerciseEntries: List<SyncedExerciseRecord> = emptyList(),
    val sleepEntries: List<SyncedSleepRecord> = emptyList(),
    val medicineBills: List<SyncedMedicineBillRecord> = emptyList(),
    val medicineReminders: List<SyncedMedicineReminderRecord> = emptyList()
) {
    val totalRecordCount: Int
        get() = waterEntries.size + stepEntries.size + exerciseEntries.size +
            sleepEntries.size + medicineBills.size + medicineReminders.size

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

object SyncCompression {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun compress(envelope: SyncPayloadEnvelope): ByteArray {
        val raw = json.encodeToString(envelope).toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream(raw.size / 2 + 64)
        GZIPOutputStream(out).use { gzip -> gzip.write(raw) }
        return out.toByteArray()
    }

    fun decompress(compressedBytes: ByteArray): SyncPayloadEnvelope {
        val raw = GZIPInputStream(ByteArrayInputStream(compressedBytes)).use { gzip ->
            gzip.readBytes()
        }
        return json.decodeFromString(raw.toString(Charsets.UTF_8))
    }

    fun formatByteSize(bytes: Long?): String? {
        if (bytes == null || bytes < 0L) return null
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(java.util.Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        }
    }
}
