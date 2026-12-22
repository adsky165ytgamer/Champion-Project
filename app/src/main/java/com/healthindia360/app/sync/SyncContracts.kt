package com.healthindia360.app.sync

import android.content.Context
import android.util.Base64
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageException
import com.healthindia360.app.ai.ensureAppCheckConfigured
import com.projectdown.stack.core.DownOutboxState
import com.projectdown.stack.optimizer.DownSnapshotStreamer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject

enum class SyncStatus {
    IDLE,
    SYNCING,
    SYNCED,
    OFFLINE,
    ERROR
}

enum class SyncOperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

class SyncTransportException(
    val code: String?,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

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
    val outboxState: DownOutboxState = DownOutboxState.PAUSED_PULL,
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
 * Targets the verified named Firestore database (`ai-studio-android-bada-efcb34fb-2a49-428a-9c59-9da901a264a3`)
 * rather than `(default)`. Ensures lazy initialization of FirebaseApp, Auth ID token readiness,
 * cold-start `get()` retry/backoff, and structured Firestore error logging.
 */
class FirebaseSyncTransport(
    private val appContext: Context? = null,
    private val databaseId: String = resolveDatabaseId(appContext),
    private val authProvider: () -> FirebaseAuth = {
        FirebaseAuth.getInstance(ensureFirebaseApp(appContext))
    },
    private val firestoreProvider: () -> FirebaseFirestore = {
        val app = ensureFirebaseApp(appContext)
        val targetDb = databaseId.takeIf { it.isNotBlank() && it != "(default)" }
            ?: error("Named Firestore database ID is missing or invalid: '$databaseId'")
        FirebaseFirestore.getInstance(app, targetDb)
    },
    private val storageProvider: () -> FirebaseStorage = {
        FirebaseStorage.getInstance(ensureFirebaseApp(appContext))
    }
) : SyncTransport {

    private val auth: FirebaseAuth by lazy(authProvider)
    private val firestore: FirebaseFirestore by lazy(firestoreProvider)
    private val storage: FirebaseStorage by lazy(storageProvider)

    @Volatile
    private var networkEnsured = false

    val targetDatabaseId: String
        get() = databaseId

    private suspend fun ensureReady(userId: String) {
        val firebaseAuth = auth
        val currentUser = firebaseAuth.currentUser
            ?: throw SyncTransportException(
                code = "UNAUTHENTICATED",
                message = "Firebase authentication is required before cloud sync."
            )
        if (currentUser.uid != userId) {
            throw SyncTransportException(
                code = "UID_MISMATCH",
                message = "Signed-in Firebase UID (${currentUser.uid}) does not match sync account ($userId)."
            )
        }
        try {
            currentUser.getIdToken(false).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Auth token preflight failed for uid=${currentUser.uid}: ${e.message}")
        }
        // Touch firestore lazy handle after auth token is ready and ensure network is enabled.
        val db = firestore
        if (!networkEnsured) {
            try {
                db.enableNetwork().await()
                networkEnsured = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "Firestore enableNetwork preflight warning (db=$databaseId): ${e.message}")
            }
        }
    }

    private fun metadataPath(userId: String): String = "users/$userId/sync/meta"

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

    private suspend fun getMetadataWithRetry(userId: String): DocumentSnapshot {
        val docRef = metadataDocument(userId)
        val path = metadataPath(userId)
        var lastError: Throwable? = null
        val backoffsMs = longArrayOf(0L, 400L, 1000L)

        for ((attempt, waitMs) in backoffsMs.withIndex()) {
            if (waitMs > 0L) {
                delay(waitMs)
                try {
                    auth.currentUser?.getIdToken(false)?.await()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
                try {
                    firestore.enableNetwork().await()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
            }
            // Always hit SERVER when syncing online so cross-device updates are never masked by stale local cache.
            val source = Source.SERVER
            try {
                return docRef.get(source).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastError = e
                val fsCode = findFirestoreException(e)?.code
                if (fsCode == FirebaseFirestoreException.Code.UNAVAILABLE && attempt < backoffsMs.lastIndex) {
                    Log.w(
                        TAG,
                        "Transient UNAVAILABLE on $path (db=$databaseId, attempt=${attempt + 1}/${backoffsMs.size}); retrying..."
                    )
                    continue
                }
                throw toTransportException(e, SyncOperationType.GET, path)
            }
        }
        throw toTransportException(
            lastError ?: IllegalStateException("Failed to fetch $path"),
            SyncOperationType.GET,
            path
        )
    }

    private suspend fun writeMetadataWithRetry(userId: String, data: Map<String, Any>) {
        val docRef = metadataDocument(userId)
        val path = metadataPath(userId)
        val backoffsMs = longArrayOf(0L, 400L, 1000L)
        var lastError: Throwable? = null

        for ((attempt, waitMs) in backoffsMs.withIndex()) {
            if (waitMs > 0L) {
                delay(waitMs)
                try {
                    firestore.enableNetwork().await()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
            }
            try {
                docRef.set(data).await()
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastError = e
                val fsCode = findFirestoreException(e)?.code
                if (fsCode == FirebaseFirestoreException.Code.UNAVAILABLE && attempt < backoffsMs.lastIndex) {
                    Log.w(
                        TAG,
                        "Transient UNAVAILABLE writing $path (db=$databaseId, attempt=${attempt + 1}/${backoffsMs.size}); retrying..."
                    )
                    continue
                }
                throw toTransportException(e, SyncOperationType.WRITE, path)
            }
        }
        throw toTransportException(
            lastError ?: IllegalStateException("Failed to write $path"),
            SyncOperationType.WRITE,
            path
        )
    }

    private fun isStorageFallbackable(error: Throwable): Boolean {
        val storageEx = generateSequence(error) { it.cause }
            .filterIsInstance<StorageException>()
            .firstOrNull()
        if (storageEx != null) return true
        val msg = error.message.orEmpty().lowercase()
        return msg.contains("storage") || msg.contains("bucket") || msg.contains("not authorized")
    }

    override suspend fun pushPayload(
        userId: String,
        compressedBytes: ByteArray,
        versionTimestamp: Long
    ): Result<Unit> {
        return try {
            ensureReady(userId)
            require(compressedBytes.isNotEmpty()) { "Cannot upload an empty sync payload." }

            var storageMode = "cloud_storage"
            var inlineBase64: String? = null

            try {
                payloadReference(userId).putBytes(compressedBytes).await()
            } catch (e: CancellationException) {
                throw e
            } catch (storageErr: Throwable) {
                if (isStorageFallbackable(storageErr) && compressedBytes.size <= MAX_INLINE_GZIP_BYTES) {
                    Log.w(
                        TAG,
                        "Cloud Storage unavailable (${storageErr.message}); storing inline GZIP snapshot in Firestore $databaseId/${metadataPath(userId)}."
                    )
                    storageMode = "firestore_inline"
                    inlineBase64 = Base64.encodeToString(compressedBytes, Base64.NO_WRAP)
                } else {
                    throw storageErr
                }
            }

            val metaPayload = linkedMapOf<String, Any>(
                "versionTimestamp" to versionTimestamp,
                "sizeBytes" to compressedBytes.size.toLong(),
                "storageMode" to storageMode,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (inlineBase64 != null) {
                metaPayload["payloadGzipBase64"] = inlineBase64
            } else {
                metaPayload["payloadGzipBase64"] = FieldValue.delete()
            }

            writeMetadataWithRetry(userId, metaPayload)
            Log.d(
                TAG,
                "Synced ${compressedBytes.size} bytes to db=$databaseId path=${metadataPath(userId)} mode=$storageMode"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (error: Throwable) {
            val wrapped = if (error is SyncTransportException) {
                error
            } else {
                toTransportException(error, SyncOperationType.WRITE, metadataPath(userId))
            }
            Result.failure(wrapped)
        }
    }

    override suspend fun pullPayload(
        userId: String,
        sinceTimestamp: Long
    ): Result<RemoteSyncPayload?> {
        return try {
            ensureReady(userId)
            val metadata = getMetadataWithRetry(userId)
            val payload = if (!metadata.exists()) {
                null
            } else {
                val versionTimestamp = metadata.getLong("versionTimestamp")
                if (versionTimestamp == null || versionTimestamp <= sinceTimestamp) {
                    null
                } else {
                    val inlineBase64 = metadata.getString("payloadGzipBase64")
                    if (!inlineBase64.isNullOrBlank()) {
                        val compressedBytes = Base64.decode(inlineBase64, Base64.DEFAULT)
                        RemoteSyncPayload(userId, compressedBytes, versionTimestamp)
                    } else {
                        val sizeBytes = (metadata.getLong("sizeBytes") ?: 0L).coerceAtLeast(1L)
                        try {
                            val compressedBytes = payloadReference(userId)
                                .getBytes(maxOf(sizeBytes + 1024L, MAX_DOWNLOAD_BYTES))
                                .await()
                            RemoteSyncPayload(userId, compressedBytes, versionTimestamp)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (storageErr: Throwable) {
                            if (isStorageFallbackable(storageErr)) {
                                Log.w(
                                    TAG,
                                    "Metadata exists at ${metadataPath(userId)} without readable Storage blob (${storageErr.message}); skipping remote pull so local push can heal."
                                )
                                null
                            } else {
                                throw storageErr
                            }
                        }
                    }
                }
            }
            Result.success(payload)
        } catch (e: CancellationException) {
            throw e
        } catch (error: Throwable) {
            val wrapped = if (error is SyncTransportException) {
                error
            } else {
                toTransportException(error, SyncOperationType.GET, metadataPath(userId))
            }
            Result.failure(wrapped)
        }
    }

    override suspend fun clearCloudCopy(userId: String): Result<Unit> {
        return try {
            ensureReady(userId)
            try {
                payloadReference(userId).delete().await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Deleting a missing payload is equivalent to an empty cloud copy.
            }
            metadataDocument(userId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (error: Throwable) {
            Result.failure(toTransportException(error, SyncOperationType.DELETE, metadataPath(userId)))
        }
    }

    private fun findFirestoreException(error: Throwable): FirebaseFirestoreException? {
        return generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
    }

    private fun toTransportException(
        error: Throwable,
        operationType: SyncOperationType,
        path: String
    ): SyncTransportException {
        if (error is SyncTransportException) return error
        handleFirestoreError(error, operationType, path)
        val fsEx = findFirestoreException(error)
        val currentUid = runCatching { auth.currentUser?.uid }.getOrNull() ?: "none"
        if (fsEx != null) {
            val msg = when (fsEx.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "Firestore permission denied (${fsEx.code.name}) for $path in database $databaseId (uid=$currentUid)."
                FirebaseFirestoreException.Code.UNAVAILABLE ->
                    "Firestore unavailable (${fsEx.code.name}) for database $databaseId at $path: ${fsEx.localizedMessage ?: "network unreachable"}"
                FirebaseFirestoreException.Code.NOT_FOUND ->
                    "Firestore target not found (${fsEx.code.name}) at $path in database $databaseId."
                FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                    "Firebase session is unauthenticated (${fsEx.code.name}). Please sign in again."
                else ->
                    "Firestore error (${fsEx.code.name}) at $path in database $databaseId: ${fsEx.localizedMessage ?: fsEx.message}"
            }
            return SyncTransportException(code = fsEx.code.name, message = msg, cause = error)
        }
        return SyncTransportException(
            code = null,
            message = error.localizedMessage ?: error.message ?: "Cloud sync operation failed at $path.",
            cause = error
        )
    }

    fun handleFirestoreError(
        exception: Throwable,
        operationType: SyncOperationType,
        path: String?
    ): String {
        val causes = generateSequence(exception) { it.cause }
        val firestoreError = causes.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
        val rootError = firestoreError
            ?: causes.firstOrNull { it !is CancellationException }
            ?: exception

        val currentUser = runCatching { auth.currentUser }.getOrNull()
        val providerInfoList = currentUser?.providerData?.map { provider ->
            JSONObject().apply {
                put("providerId", provider.providerId)
                put("email", provider.email)
            }
        } ?: emptyList()

        val authInfoJson = JSONObject().apply {
            put("userId", currentUser?.uid)
            put("email", currentUser?.email)
            put("emailVerified", currentUser?.isEmailVerified)
            put("tenantId", currentUser?.tenantId)
            put("providerInfo", JSONArray(providerInfoList))
        }

        val errorInfoJson = JSONObject().apply {
            put("error", rootError.message ?: rootError.toString())
            put("errorCode", firestoreError?.code?.name)
            put("databaseId", databaseId)
            put("operationType", operationType.value)
            put("path", path)
            put("authInfo", authInfoJson)
        }

        val jsonString = errorInfoJson.toString()
        runCatching {
            Log.e(FIRESTORE_ERROR_TAG, "Firestore Error: $jsonString")
            Log.e(
                TAG,
                "Sync failed op=${operationType.value} db=$databaseId path=$path uid=${currentUser?.uid} code=${firestoreError?.code?.name}: ${rootError.message}",
                rootError
            )
        }
        return jsonString
    }

    companion object {
        private const val TAG = "SyncTransport"
        private const val FIRESTORE_ERROR_TAG = "FirestoreError"
        private const val MAX_DOWNLOAD_BYTES = 50L * 1024L * 1024L
        private const val MAX_INLINE_GZIP_BYTES = 700 * 1024
        const val VERIFIED_DATABASE_ID = "ai-studio-android-bada-efcb34fb-2a49-428a-9c59-9da901a264a3"

        fun resolveDatabaseId(context: Context?): String {
            val ctx = context?.applicationContext ?: return VERIFIED_DATABASE_ID
            val resId = ctx.resources.getIdentifier("firestore_database_id", "string", ctx.packageName)
            if (resId != 0) {
                val configured = ctx.getString(resId).trim()
                if (configured.isNotEmpty() && configured != "(default)") {
                    return configured
                }
            }
            return VERIFIED_DATABASE_ID
        }

        fun ensureFirebaseApp(context: Context?): FirebaseApp {
            val ctx = context?.applicationContext
            if (ctx != null) {
                val app = FirebaseApp.getApps(ctx).firstOrNull()
                    ?: FirebaseApp.initializeApp(ctx)
                    ?: error("FirebaseApp could not be initialized. Check google-services.json.")
                ensureAppCheckConfigured(ctx)
                return app
            }
            return FirebaseApp.getInstance()
        }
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
data class SyncedHydrationPoint(
    val type: String,
    val everyMinutes: Int? = null,
    val offsetMinutes: Int? = null,
    val amountMl: Int
)

@Serializable
data class SyncedExerciseRoutineRecord(
    override val id: String,
    override val updatedAt: Long,
    val name: String,
    val exerciseType: String,
    val targetMinutes: Int,
    val targetDistanceM: Double? = null,
    val customName: String = "",
    val hydrationPoints: List<SyncedHydrationPoint> = emptyList(),
    val createdAt: String = ""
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
    val takenToday: Boolean = false,
    val takenDate: String = "",
    val snoozedUntilMillis: Long = 0L
) : SyncedRecord

@Serializable
data class SyncPayloadEnvelope(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val userId: String,
    val generatedAt: Long,
    val waterEntries: List<SyncedWaterRecord> = emptyList(),
    val stepEntries: List<SyncedStepRecord> = emptyList(),
    val exerciseEntries: List<SyncedExerciseRecord> = emptyList(),
    val exerciseRoutines: List<SyncedExerciseRoutineRecord> = emptyList(),
    val sleepEntries: List<SyncedSleepRecord> = emptyList(),
    val medicineBills: List<SyncedMedicineBillRecord> = emptyList(),
    val medicineReminders: List<SyncedMedicineReminderRecord> = emptyList(),
    val waterGoalMl: Int? = null,
    val stepsGoal: Int? = null,
    val stridePreset: String? = null,
    val strideMeters: Double? = null,
    val sleepGoalHours: Double? = null,
    val sleepRemindersEnabled: Boolean? = null,
    val goalsUpdatedAt: Long = 0L,
    val deletedRecords: Map<String, Long> = emptyMap()
) {
    val totalRecordCount: Int
        get() = waterEntries.size + stepEntries.size + exerciseEntries.size +
            exerciseRoutines.size + sleepEntries.size + medicineBills.size + medicineReminders.size

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

object SyncCompression {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val streamer: DownSnapshotStreamer = DownSnapshotStreamer()

    fun compress(envelope: SyncPayloadEnvelope): ByteArray {
        val raw = json.encodeToString(envelope).toByteArray(Charsets.UTF_8)
        return streamer.compress(raw).getOrThrow().compressedBytes
    }

    fun decompress(compressedBytes: ByteArray): SyncPayloadEnvelope {
        val raw = streamer.decompress(compressedBytes).getOrThrow()
        return json.decodeFromString(raw.toString(Charsets.UTF_8))
    }

    fun formatByteSize(bytes: Long?): String? {
        if (bytes == null || bytes < 0L) return null
        return DownSnapshotStreamer.formatBytes(bytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    }
}
