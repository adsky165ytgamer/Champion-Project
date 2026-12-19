package com.healthindia360.app.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.healthindia360.app.data.ExerciseEntry
import com.healthindia360.app.data.ExerciseRepository
import com.healthindia360.app.data.ExerciseType
import com.healthindia360.app.data.Focus
import com.healthindia360.app.data.Intensity
import com.healthindia360.app.data.MedicineBill
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.data.MedicineRepository
import com.healthindia360.app.data.Repository
import com.healthindia360.app.data.SleepEntry
import com.healthindia360.app.data.SleepRepository
import com.healthindia360.app.data.StepEntry
import com.healthindia360.app.data.StepsRepository
import com.healthindia360.app.data.WalkType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class PullSyncMode {
    /** Cross-device remote pull is parked cleanly behind a local-only no-op until rebuilt. */
    PARKED_LOCAL_ONLY,
    ENABLED
}

/**
 * Coordinates local-first persistence, pre-compiled GZIP snapshots, non-destructive
 * LWW merges, timestamp cursor pulls, offline/Wi-Fi gating, and FCM nudge wake-ups.
 */
class HealthSyncManager(
    private val context: Context,
    val transport: SyncTransport = FirebaseSyncTransport(appContext = context),
    val accountStore: SyncAccountStore = SyncAccountStore(context),
    private val waterRepo: Repository = Repository(context),
    private val stepsRepo: StepsRepository = StepsRepository(context),
    private val exerciseRepo: ExerciseRepository = ExerciseRepository(context),
    private val sleepRepo: SleepRepository = SleepRepository(context),
    private val medicineRepo: MedicineRepository = MedicineRepository(context),
    private val pullSyncMode: PullSyncMode = PullSyncMode.PARKED_LOCAL_ONLY,
    private val onlineCheckOverride: ((Boolean) -> Boolean)? = null
) {
    val isPullSyncParked: Boolean
        get() = pullSyncMode == PullSyncMode.PARKED_LOCAL_ONLY

    private val syncMutex = Mutex()
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(buildUiState(SyncStatus.IDLE, null))
    val state: StateFlow<SyncMenuUiState> = _state.asStateFlow()

    @Volatile
    private var networkCallbackRegistered = false

    init {
        registerConnectivityObserver()
    }

    private fun registerConnectivityObserver() {
        if (onlineCheckOverride != null || networkCallbackRegistered) return
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    backgroundScope.launch {
                        flushPendingIfOnline(reason = "network_restored")
                    }
                }
            })
            networkCallbackRegistered = true
        }
    }

    suspend fun flushPendingIfOnline(reason: String = "auto_flush"): Result<Unit> {
        val account = accountStore.getActiveAccount() ?: return Result.success(Unit)
        val meta = accountStore.getMetadata(account.userId)
        val needsPush = meta.dirty || meta.pendingChangesCount > 0 || meta.lastSyncedAtEpochMs == 0L
        if (!needsPush || !meta.autoSyncEnabled) {
            return Result.success(Unit)
        }
        if (!isOnline(meta.wifiOnlyEnabled)) {
            return Result.success(Unit)
        }
        return syncNow(reason = reason)
    }

    fun refreshUiState(
        statusOverride: SyncStatus? = null,
        errorMessage: String? = null,
        preserveExistingError: Boolean = false
    ) {
        val account = accountStore.getActiveAccount()
        val currentState = _state.value
        val online = if (account != null) {
            isOnline(accountStore.getMetadata(account.userId).wifiOnlyEnabled)
        } else {
            true
        }
        val resolvedStatus = when {
            statusOverride != null -> statusOverride
            account == null -> SyncStatus.IDLE
            !online -> SyncStatus.OFFLINE
            currentState.status == SyncStatus.OFFLINE -> {
                val meta = accountStore.getMetadata(account.userId)
                if (meta.lastSyncedAtEpochMs > 0L && !meta.dirty && meta.pendingChangesCount == 0) {
                    SyncStatus.SYNCED
                } else {
                    SyncStatus.IDLE
                }
            }
            else -> currentState.status
        }
        val resolvedError = when {
            errorMessage != null -> errorMessage
            preserveExistingError && resolvedStatus == SyncStatus.ERROR -> currentState.errorMessage
            else -> null
        }
        _state.value = buildUiState(resolvedStatus, resolvedError)
    }

    fun bindSignedInAccount(
        userId: String,
        displayName: String?,
        email: String?,
        photoUrl: String?
    ) {
        val account = BoundSyncAccount(
            userId = userId,
            displayName = displayName,
            email = email,
            photoUrl = photoUrl
        )
        accountStore.bindActiveAccount(account)
        // Immediately pre-compile local snapshot for this account if none exists yet or never synced.
        val existing = accountStore.loadPrecompiledPayload(userId)
        val meta = accountStore.getMetadata(userId)
        if (existing == null || (!meta.dirty && meta.lastSyncedAtEpochMs == 0L)) {
            precompileLocalSnapshot(userId, markDirty = true, deltaCount = 0)
        }
        val status = if (isOnline(accountStore.getMetadata(userId).wifiOnlyEnabled)) {
            SyncStatus.IDLE
        } else {
            SyncStatus.OFFLINE
        }
        _state.value = buildUiState(status, null)
    }

    fun signOutLocal() {
        accountStore.clearActiveAccountBinding()
        _state.value = SyncMenuUiState(isSignedIn = false, status = SyncStatus.IDLE)
    }

    /**
     * Called whenever a local record changes. Updates the dirty flag, increments
     * pendingChangesCount, and pre-compiles the GZIP payload off the UI critical path
     * so manual Refresh or app open ships bytes immediately.
     */
    suspend fun onLocalDataChanged(deltaCount: Int = 1) = withContext(Dispatchers.IO) {
        val account = accountStore.getActiveAccount() ?: return@withContext
        precompileLocalSnapshot(account.userId, markDirty = true, deltaCount = deltaCount)
        refreshUiState(preserveExistingError = true)
    }

    /**
     * Lightweight hook invoked by FirebaseMessagingService when a thin data-only
     * nudge message arrives. Pulls only if signed in, auto-sync/FCM nudge enabled,
     * and network preconditions pass.
     */
    suspend fun onRemoteNudgeReceived(): Result<Unit> = withContext(Dispatchers.IO) {
        if (pullSyncMode == PullSyncMode.PARKED_LOCAL_ONLY) {
            Log.d(TAG, "Pull sync parked (local-only); ignoring remote nudge.")
            return@withContext Result.success(Unit)
        }
        val account = accountStore.getActiveAccount() ?: return@withContext Result.success(Unit)
        val meta = accountStore.getMetadata(account.userId)
        if (!meta.fcmNudgeEnabled || !meta.autoSyncEnabled) {
            return@withContext Result.success(Unit)
        }
        syncNow(reason = "fcm_nudge")
    }

    suspend fun syncNow(reason: String = "manual"): Result<Unit> = withContext(Dispatchers.IO) {
        val account = accountStore.getActiveAccount()
            ?: return@withContext Result.failure(IllegalStateException("Sign in to sync your health records."))

        // Double-tap / concurrent sync guard.
        if (!syncMutex.tryLock()) {
            return@withContext Result.success(Unit)
        }

        try {
            val meta = accountStore.getMetadata(account.userId)
            if (!isOnline(meta.wifiOnlyEnabled)) {
                val msg = if (meta.wifiOnlyEnabled && isAnyNetworkAvailable()) {
                    "Waiting for Wi-Fi connection."
                } else {
                    "Device offline. Changes saved locally and will sync when network returns."
                }
                _state.value = buildUiState(SyncStatus.OFFLINE, msg)
                return@withContext Result.failure(IllegalStateException(msg))
            }

            _state.value = buildUiState(SyncStatus.SYNCING, null)

            // 1) Cross-device pull sync is parked behind a local-only no-op until rebuilt.
            val remotePayload: RemoteSyncPayload? = if (pullSyncMode == PullSyncMode.PARKED_LOCAL_ONLY) {
                Log.d(TAG, "syncNow($reason): pull sync parked (local-only fallback); proceeding to write-side push.")
                null
            } else {
                val pullResult = transport.pullPayload(account.userId, meta.lastPullCursorEpochMs)
                pullResult.getOrElse { err ->
                    val errorText = err.message ?: "Failed to pull cloud copy."
                    Log.e(TAG, "syncNow($reason) pull failed for uid=${account.userId}: $errorText", err)
                    _state.value = buildUiState(SyncStatus.ERROR, errorText)
                    return@withContext Result.failure(err)
                }
            }

            var updatedCursor = meta.lastPullCursorEpochMs
            var localDirty = meta.dirty || meta.pendingChangesCount > 0

            if (remotePayload != null && remotePayload.userId == account.userId) {
                val remoteEnvelope = SyncCompression.decompress(remotePayload.compressedBytes)
                val localEnvelope = readLocalEnvelope(account.userId)
                val (merged, appliedCount) = SyncMergeEngine.mergeEnvelopes(localEnvelope, remoteEnvelope)
                if (appliedCount > 0) {
                    writeMergedEnvelopeToLocal(account.userId, merged)
                    precompileLocalSnapshot(account.userId, markDirty = localDirty, deltaCount = 0)
                }
                updatedCursor = maxOf(updatedCursor, remotePayload.versionTimestamp)
            }

            // 2) Push pre-compiled GZIP bytes immediately when dirty, pending > 0, never synced, or manual refresh.
            val bytesToPush = accountStore.loadPrecompiledPayload(account.userId)
                ?: precompileLocalSnapshot(account.userId, markDirty = localDirty, deltaCount = 0)
            val pushVersion = System.currentTimeMillis()

            if (localDirty || meta.lastSyncedAtEpochMs == 0L || reason == "manual") {
                val pushResult = transport.pushPayload(account.userId, bytesToPush, pushVersion)
                pushResult.getOrElse { err ->
                    val errorText = err.message ?: "Failed to push cloud copy."
                    Log.e(TAG, "syncNow($reason) push failed for uid=${account.userId}: $errorText", err)
                    _state.value = buildUiState(SyncStatus.ERROR, errorText)
                    return@withContext Result.failure(err)
                }
                updatedCursor = maxOf(updatedCursor, pushVersion)
                localDirty = false
            }

            val syncedAt = System.currentTimeMillis()
            accountStore.updateMetadata(account.userId) {
                it.copy(
                    lastSyncedAtEpochMs = syncedAt,
                    lastPullCursorEpochMs = updatedCursor,
                    dirty = localDirty,
                    pendingChangesCount = if (localDirty) it.pendingChangesCount else 0,
                    cloudCopySizeBytes = bytesToPush.size.toLong()
                )
            }

            _state.value = buildUiState(SyncStatus.SYNCED, null)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "syncNow($reason) unexpected error for uid=${account.userId}: ${e.message}", e)
            _state.value = buildUiState(SyncStatus.ERROR, e.message ?: "Sync failed.")
            Result.failure(e)
        } finally {
            syncMutex.unlock()
        }
    }

    suspend fun clearCloudCopy(): Result<Unit> = withContext(Dispatchers.IO) {
        val account = accountStore.getActiveAccount()
            ?: return@withContext Result.failure(IllegalStateException("No signed-in account."))

        if (!syncMutex.tryLock()) {
            return@withContext Result.success(Unit)
        }

        try {
            val meta = accountStore.getMetadata(account.userId)
            if (!isOnline(meta.wifiOnlyEnabled)) {
                val msg = "Connect to the internet to clear your cloud copy."
                _state.value = buildUiState(SyncStatus.OFFLINE, msg)
                return@withContext Result.failure(IllegalStateException(msg))
            }

            _state.value = buildUiState(SyncStatus.SYNCING, null)
            val result = transport.clearCloudCopy(account.userId)
            result.getOrElse { err ->
                _state.value = buildUiState(SyncStatus.ERROR, err.message ?: "Failed to clear cloud copy.")
                return@withContext Result.failure(err)
            }

            accountStore.deletePrecompiledPayload(account.userId)
            accountStore.updateMetadata(account.userId) {
                it.copy(
                    lastSyncedAtEpochMs = 0L,
                    lastPullCursorEpochMs = 0L,
                    dirty = false,
                    pendingChangesCount = 0,
                    cloudCopySizeBytes = null
                )
            }
            _state.value = buildUiState(SyncStatus.IDLE, null)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } finally {
            syncMutex.unlock()
        }
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        val account = accountStore.getActiveAccount() ?: return
        accountStore.updateMetadata(account.userId) { it.copy(autoSyncEnabled = enabled) }
        refreshUiState(preserveExistingError = true)
    }

    fun setWifiOnlyEnabled(enabled: Boolean) {
        val account = accountStore.getActiveAccount() ?: return
        accountStore.updateMetadata(account.userId) { it.copy(wifiOnlyEnabled = enabled) }
        refreshUiState(preserveExistingError = true)
    }

    fun setFcmNudgeEnabled(enabled: Boolean) {
        val account = accountStore.getActiveAccount() ?: return
        accountStore.updateMetadata(account.userId) { it.copy(fcmNudgeEnabled = enabled) }
        refreshUiState(preserveExistingError = true)
    }

    private fun precompileLocalSnapshot(
        userId: String,
        markDirty: Boolean,
        deltaCount: Int
    ): ByteArray {
        val envelope = readLocalEnvelope(userId)
        val compressed = SyncCompression.compress(envelope)
        accountStore.savePrecompiledPayload(userId, compressed)
        accountStore.updateMetadata(userId) { current ->
            current.copy(
                dirty = markDirty || current.dirty,
                pendingChangesCount = if (markDirty) {
                    (current.pendingChangesCount + deltaCount).coerceAtLeast(1)
                } else {
                    current.pendingChangesCount
                },
                cloudCopySizeBytes = compressed.size.toLong()
            )
        }
        return compressed
    }

    private fun readLocalEnvelope(userId: String): SyncPayloadEnvelope {
        val now = System.currentTimeMillis()
        val water = waterRepo.getEntries().map { e ->
            val ts = accountStore.recordTimestamp(userId, "water", e.id).takeIf { it > 0L } ?: now
            SyncedWaterRecord(
                id = e.id,
                updatedAt = ts,
                time = e.time,
                amountMl = e.amountMl,
                date = e.date,
                type = e.type.name,
                isDrunk = e.isDrunk,
                scheduleId = e.scheduleId
            )
        }
        val steps = stepsRepo.getEntries().map { e ->
            val ts = accountStore.recordTimestamp(userId, "steps", e.id).takeIf { it > 0L } ?: now
            SyncedStepRecord(
                id = e.id,
                updatedAt = ts,
                steps = e.steps,
                date = e.date,
                walkType = e.walkType.key,
                time = e.time,
                type = e.type.name
            )
        }
        val exercise = exerciseRepo.getEntries().map { e ->
            val ts = accountStore.recordTimestamp(userId, "exercise", e.id).takeIf { it > 0L } ?: now
            SyncedExerciseRecord(
                id = e.id,
                updatedAt = ts,
                exerciseType = e.exerciseType.key,
                minutes = e.minutes,
                date = e.date,
                time = e.time,
                distanceM = e.distanceM,
                intensity = e.intensity?.key,
                focus = e.focus?.key,
                notes = e.notes,
                customName = e.customName,
                type = e.type.name,
                routineId = e.routineId
            )
        }
        val sleep = sleepRepo.getEntries().map { e ->
            SyncedSleepRecord(
                id = e.id,
                updatedAt = if (e.updatedAtEpochMs > 0L) e.updatedAtEpochMs else now,
                dateKey = e.dateKey,
                bedtime = e.bedtime,
                wakeTime = e.wakeTime,
                durationMinutes = e.durationMinutes,
                qualityRating = e.qualityRating,
                entryType = e.entryType.name,
                note = e.note
            )
        }
        val bills = medicineRepo.getBills().map { b ->
            val ts = accountStore.recordTimestamp(userId, "bill", b.id).takeIf { it > 0L } ?: now
            SyncedMedicineBillRecord(
                id = b.id,
                updatedAt = ts,
                title = b.title,
                pharmacyName = b.pharmacyName,
                amountInr = b.amountInr,
                date = b.date,
                category = b.category
            )
        }
        val reminders = medicineRepo.getReminders().map { r ->
            val ts = accountStore.recordTimestamp(userId, "reminder", r.id).takeIf { it > 0L } ?: now
            SyncedMedicineReminderRecord(
                id = r.id,
                updatedAt = ts,
                medicineName = r.medicineName,
                dosage = r.dosage,
                time = r.time,
                scheduleNote = r.scheduleNote,
                enabled = r.enabled,
                takenToday = r.takenToday
            )
        }
        return SyncPayloadEnvelope(
            schemaVersion = SyncPayloadEnvelope.CURRENT_SCHEMA_VERSION,
            userId = userId,
            generatedAt = now,
            waterEntries = water,
            stepEntries = steps,
            exerciseEntries = exercise,
            sleepEntries = sleep,
            medicineBills = bills,
            medicineReminders = reminders
        )
    }

    private fun writeMergedEnvelopeToLocal(userId: String, merged: SyncPayloadEnvelope) {
        val waterModels = merged.waterEntries.map { r ->
            accountStore.setRecordTimestamp(userId, "water", r.id, r.updatedAt)
            com.healthindia360.app.data.WaterEntry(
                id = r.id,
                time = r.time,
                amountMl = r.amountMl,
                date = r.date,
                type = if (r.type == "HOURLY") {
                    com.healthindia360.app.data.WaterEntry.EntryType.HOURLY
                } else {
                    com.healthindia360.app.data.WaterEntry.EntryType.ONE_OFF
                },
                isDrunk = r.isDrunk,
                scheduleId = r.scheduleId
            )
        }
        waterRepo.saveEntries(waterModels)

        val stepModels = merged.stepEntries.map { r ->
            accountStore.setRecordTimestamp(userId, "steps", r.id, r.updatedAt)
            StepEntry(
                id = r.id,
                steps = r.steps,
                date = r.date,
                walkType = WalkType.fromKey(r.walkType),
                time = r.time,
                type = if (r.type == "SENSOR") StepEntry.EntryType.SENSOR else StepEntry.EntryType.ONE_OFF
            )
        }
        stepsRepo.saveEntries(stepModels)

        val exerciseModels = merged.exerciseEntries.map { r ->
            accountStore.setRecordTimestamp(userId, "exercise", r.id, r.updatedAt)
            ExerciseEntry(
                id = r.id,
                exerciseType = ExerciseType.fromKey(r.exerciseType),
                minutes = r.minutes,
                date = r.date,
                time = r.time,
                distanceM = r.distanceM,
                intensity = Intensity.fromKey(r.intensity),
                focus = Focus.fromKey(r.focus),
                notes = r.notes,
                customName = r.customName,
                type = if (r.type == "ROUTINE") ExerciseEntry.EntryType.ROUTINE else ExerciseEntry.EntryType.ONE_OFF,
                routineId = r.routineId
            )
        }
        exerciseRepo.saveEntries(exerciseModels)

        val sleepModels = merged.sleepEntries.map { r ->
            SleepEntry(
                id = r.id,
                dateKey = r.dateKey,
                bedtime = r.bedtime,
                wakeTime = r.wakeTime,
                durationMinutes = r.durationMinutes,
                qualityRating = r.qualityRating,
                entryType = if (r.entryType == "ROUTINE") SleepEntry.EntryType.ROUTINE else SleepEntry.EntryType.ONE_OFF,
                note = r.note,
                updatedAtEpochMs = r.updatedAt
            )
        }
        sleepRepo.mergeEntries(sleepModels)

        val billModels = merged.medicineBills.map { b ->
            accountStore.setRecordTimestamp(userId, "bill", b.id, b.updatedAt)
            MedicineBill(
                id = b.id,
                title = b.title,
                pharmacyName = b.pharmacyName,
                amountInr = b.amountInr,
                date = b.date,
                category = b.category
            )
        }
        medicineRepo.saveBills(billModels)

        val reminderModels = merged.medicineReminders.map { r ->
            accountStore.setRecordTimestamp(userId, "reminder", r.id, r.updatedAt)
            MedicineReminder(
                id = r.id,
                medicineName = r.medicineName,
                dosage = r.dosage,
                time = r.time,
                scheduleNote = r.scheduleNote,
                enabled = r.enabled,
                takenToday = r.takenToday
            )
        }
        medicineRepo.saveReminders(reminderModels)
    }

    private fun buildUiState(status: SyncStatus, errorMessage: String?): SyncMenuUiState {
        val account = accountStore.getActiveAccount() ?: return SyncMenuUiState(
            isSignedIn = false,
            status = SyncStatus.IDLE,
            errorMessage = errorMessage
        )
        val meta = accountStore.getMetadata(account.userId)
        return SyncMenuUiState(
            isSignedIn = true,
            accountName = account.displayName,
            accountEmail = account.email,
            photoUrl = account.photoUrl,
            status = status,
            lastSyncedLabel = formatLastSynced(meta.lastSyncedAtEpochMs),
            pendingChangesCount = meta.pendingChangesCount,
            cloudCopySizeLabel = SyncCompression.formatByteSize(meta.cloudCopySizeBytes),
            autoSyncEnabled = meta.autoSyncEnabled,
            wifiOnlyEnabled = meta.wifiOnlyEnabled,
            fcmNudgeEnabled = meta.fcmNudgeEnabled,
            errorMessage = errorMessage
        )
    }

    private fun isAnyNetworkAvailable(): Boolean {
        onlineCheckOverride?.let { return it(false) }
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun isOnline(wifiOnly: Boolean): Boolean {
        onlineCheckOverride?.let { return it(wifiOnly) }
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!hasInternet) return false
        return if (wifiOnly) caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) else true
    }

    private fun formatLastSynced(epochMs: Long): String {
        if (epochMs <= 0L) return "Never"
        val elapsedSec = ((System.currentTimeMillis() - epochMs) / 1000L).coerceAtLeast(0L)
        return when {
            elapsedSec < 60L -> "Just now"
            elapsedSec < 3600L -> "${elapsedSec / 60L} min ago"
            elapsedSec < 86_400L -> "${elapsedSec / 3600L} hr ago"
            else -> SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(epochMs))
        }
    }

    private companion object {
        const val TAG = "HealthSyncManager"
    }
}
