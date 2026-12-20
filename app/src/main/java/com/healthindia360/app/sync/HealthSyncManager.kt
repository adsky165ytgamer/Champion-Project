package com.healthindia360.app.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.healthindia360.app.cache.ViewCache
import com.healthindia360.app.data.ExerciseEntry
import com.healthindia360.app.data.ExerciseRepository
import com.healthindia360.app.data.ExerciseRoutine
import com.healthindia360.app.data.ExerciseType
import com.healthindia360.app.data.Focus
import com.healthindia360.app.data.HydrationPoint
import com.healthindia360.app.data.HydrationType
import com.healthindia360.app.data.Intensity
import com.healthindia360.app.data.MedicineBill
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.data.MedicineRepository
import com.healthindia360.app.data.Repository
import com.healthindia360.app.data.SleepEntry
import com.healthindia360.app.data.SleepRepository
import com.healthindia360.app.data.StepEntry
import com.healthindia360.app.data.StepsRepository
import com.healthindia360.app.data.StrideConfig
import com.healthindia360.app.data.StridePreset
import com.healthindia360.app.data.WalkType
import com.healthindia360.app.python.InsightsBridge
import com.healthindia360.app.python.SleepBridge
import com.healthindia360.app.reminder.MedicineReminders
import com.healthindia360.app.reminder.SleepReminders
import com.projectdown.stack.core.DownOutboxController
import com.projectdown.stack.optimizer.DownOptimizer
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
import kotlinx.coroutines.withContext

enum class PullSyncMode {
    /** Cross-device remote pull is parked behind a local-only no-op. */
    PARKED_LOCAL_ONLY,
    ENABLED
}

/**
 * Coordinates local-first persistence, pre-compiled GZIP snapshots, non-destructive
 * LWW merges with deletion tombstones, cross-device pulls, offline/Wi-Fi gating,
 * and automatic background flushes after mutations.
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
    private val pullSyncMode: PullSyncMode = PullSyncMode.ENABLED,
    private val onlineCheckOverride: ((Boolean) -> Boolean)? = null,
    private val downOptimizer: DownOptimizer? = null
) {
    val isPullSyncParked: Boolean
        get() = pullSyncMode == PullSyncMode.PARKED_LOCAL_ONLY

    val outboxController: DownOutboxController = DownOutboxController(
        initialPullSyncEnabled = pullSyncMode == PullSyncMode.ENABLED
    )

    private val syncMutex = Mutex()
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(buildUiState(SyncStatus.IDLE, null))
    val state: StateFlow<SyncMenuUiState> = _state.asStateFlow()

    private val _syncAppliedVersion = MutableStateFlow(0L)
    val syncAppliedVersion: StateFlow<Long> = _syncAppliedVersion.asStateFlow()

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
        val decision = downOptimizer?.syncConstraintAdvisor?.evaluate(userInitiated = false)
        if (decision != null && !decision.canRun) {
            Log.d(TAG, "flushPendingIfOnline($reason) deferred by :down-optimizer: ${decision.reason}")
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
        accountStore.adoptPreSignInMutations(userId)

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
     * Fire-and-forget wrapper for ViewModels and BroadcastReceivers so every
     * mutation records accurate per-record LWW timestamps/tombstones and auto-syncs.
     */
    fun notifyLocalMutation(
        namespace: String? = null,
        mutatedIds: List<String> = emptyList(),
        deletedIds: List<String> = emptyList(),
        goalsChanged: Boolean = false
    ) {
        backgroundScope.launch {
            onLocalDataChanged(
                deltaCount = 1,
                namespace = namespace,
                mutatedIds = mutatedIds,
                deletedIds = deletedIds,
                goalsChanged = goalsChanged
            )
        }
    }

    /**
     * Called whenever a local record changes. Updates per-record LWW timestamps or
     * deletion tombstones, marks pending changes, pre-compiles the GZIP payload,
     * and flushes automatically when signed in & online.
     */
    suspend fun onLocalDataChanged(
        deltaCount: Int = 1,
        namespace: String? = null,
        mutatedIds: List<String> = emptyList(),
        deletedIds: List<String> = emptyList(),
        goalsChanged: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val activeUid = accountStore.getActiveAccount()?.userId
        if (namespace != null) {
            mutatedIds.forEach { id ->
                accountStore.setMutationTimestamp(activeUid, namespace, id, now)
            }
            deletedIds.forEach { id ->
                accountStore.recordTombstone(activeUid, namespace, id, now)
            }
        }
        if (goalsChanged) {
            accountStore.setGoalsUpdatedAt(activeUid, now)
        }

        val account = accountStore.getActiveAccount() ?: return@withContext
        val totalDelta = (mutatedIds.size + deletedIds.size + if (goalsChanged) 1 else 0)
            .coerceAtLeast(deltaCount)
        precompileLocalSnapshot(account.userId, markDirty = true, deltaCount = totalDelta)
        refreshUiState(preserveExistingError = true)
        if (totalDelta > 0) {
            flushPendingIfOnline(reason = "local_mutation")
        }
    }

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
            outboxController.markSyncing()

            // 1) Pull remote snapshot first whenever cross-device pull sync is enabled.
            val sinceTimestamp = if (meta.lastSyncedAtEpochMs == 0L || reason in FORCE_FULL_PULL_REASONS) {
                0L
            } else {
                meta.lastPullCursorEpochMs
            }

            val remotePayload: RemoteSyncPayload? = if (pullSyncMode == PullSyncMode.PARKED_LOCAL_ONLY) {
                Log.d(TAG, "syncNow($reason): pull sync parked (local-only fallback); proceeding to write-side push.")
                null
            } else {
                val pullResult = transport.pullPayload(account.userId, sinceTimestamp)
                pullResult.getOrElse { err ->
                    val errorText = err.message ?: "Failed to pull cloud copy."
                    Log.e(TAG, "syncNow($reason) pull failed for uid=${account.userId}: $errorText", err)
                    outboxController.markError(errorText, meta.pendingChangesCount)
                    _state.value = buildUiState(SyncStatus.ERROR, errorText)
                    return@withContext Result.failure(err)
                }
            }

            var updatedCursor = meta.lastPullCursorEpochMs
            var localDirty = meta.dirty || meta.pendingChangesCount > 0
            var remoteEnvelope: SyncPayloadEnvelope? = null
            var mergedEnvelope: SyncPayloadEnvelope? = null

            if (remotePayload != null && remotePayload.userId == account.userId) {
                val decodedRemote = SyncCompression.decompress(remotePayload.compressedBytes)
                remoteEnvelope = decodedRemote
                val localEnvelope = readLocalEnvelope(account.userId)
                val (merged, appliedCount) = SyncMergeEngine.mergeEnvelopes(localEnvelope, decodedRemote)
                mergedEnvelope = merged
                if (appliedCount > 0) {
                    writeMergedEnvelopeToLocal(account.userId, merged)
                    precompileLocalSnapshot(account.userId, markDirty = false, deltaCount = 0)
                    invalidateCachesAndRescheduleAlarms()
                    _syncAppliedVersion.value = _syncAppliedVersion.value + 1L
                }
                updatedCursor = maxOf(updatedCursor, remotePayload.versionTimestamp)
            }

            // 2) Push merged GZIP bytes only when needed (never overwrite remote cloud copy with an empty local snapshot).
            val currentLocalEnvelope = mergedEnvelope ?: readLocalEnvelope(account.userId)
            val bytesToPush = if (remoteEnvelope != null && mergedEnvelope != null) {
                precompileEnvelopeBytes(account.userId, mergedEnvelope, markDirty = false)
            } else {
                accountStore.loadPrecompiledPayload(account.userId)
                    ?: precompileLocalSnapshot(account.userId, markDirty = localDirty, deltaCount = 0)
            }

            val shouldPush = when {
                remoteEnvelope == null ->
                    localDirty || meta.lastSyncedAtEpochMs == 0L || reason == "manual"
                else ->
                    hasChangesBeyondRemote(currentLocalEnvelope, remoteEnvelope) ||
                        (reason == "manual" && localDirty && currentLocalEnvelope.totalRecordCount > 0)
            }

            val pushVersion = System.currentTimeMillis()
            if (shouldPush) {
                val pushResult = transport.pushPayload(account.userId, bytesToPush, pushVersion)
                pushResult.getOrElse { err ->
                    val errorText = err.message ?: "Failed to push cloud copy."
                    Log.e(TAG, "syncNow($reason) push failed for uid=${account.userId}: $errorText", err)
                    outboxController.markError(errorText, meta.pendingChangesCount)
                    _state.value = buildUiState(SyncStatus.ERROR, errorText)
                    return@withContext Result.failure(err)
                }
                updatedCursor = maxOf(updatedCursor, pushVersion)
            }
            localDirty = false

            val syncedAt = System.currentTimeMillis()
            accountStore.updateMetadata(account.userId) {
                it.copy(
                    lastSyncedAtEpochMs = syncedAt,
                    lastPullCursorEpochMs = updatedCursor,
                    dirty = false,
                    pendingChangesCount = 0,
                    cloudCopySizeBytes = bytesToPush.size.toLong()
                )
            }

            outboxController.markSynced(syncedAt, remainingPending = 0)
            _state.value = buildUiState(SyncStatus.SYNCED, null)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val errMsg = e.message ?: "Sync failed."
            Log.e(TAG, "syncNow($reason) unexpected error for uid=${account.userId}: $errMsg", e)
            outboxController.markError(errMsg, accountStore.getMetadata(account.userId).pendingChangesCount)
            _state.value = buildUiState(SyncStatus.ERROR, errMsg)
            Result.failure(e)
        } finally {
            (downOptimizer?.snapshotStreamer ?: SyncCompression.streamer).teardown()
            syncMutex.unlock()
        }
    }

    private fun hasChangesBeyondRemote(
        merged: SyncPayloadEnvelope,
        remote: SyncPayloadEnvelope
    ): Boolean {
        return merged.copy(userId = "", generatedAt = 0L) !=
            remote.copy(userId = "", generatedAt = 0L)
    }

    private fun invalidateCachesAndRescheduleAlarms() {
        runCatching {
            ViewCache.clear()
            SleepBridge.clearPythonCache()
            InsightsBridge.clearPythonCache()
            MedicineReminders.rescheduleAllEnabled(context)
            if (sleepRepo.isRemindersEnabled()) {
                SleepReminders.schedule(context)
            } else {
                SleepReminders.cancel(context)
            }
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

    fun resetSyncStateKeepLocalData() {
        outboxController.resetSyncStateKeepLocalData()
        (downOptimizer?.snapshotStreamer ?: SyncCompression.streamer).teardown()
        val account = accountStore.getActiveAccount()
        if (account != null) {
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
        }
        _state.value = buildUiState(SyncStatus.IDLE, null)
    }

    private fun precompileLocalSnapshot(
        userId: String,
        markDirty: Boolean,
        deltaCount: Int
    ): ByteArray {
        val envelope = readLocalEnvelope(userId)
        return precompileEnvelopeBytes(userId, envelope, markDirty, deltaCount)
    }

    private fun precompileEnvelopeBytes(
        userId: String,
        envelope: SyncPayloadEnvelope,
        markDirty: Boolean,
        deltaCount: Int = 0
    ): ByteArray {
        val compressed = SyncCompression.compress(envelope)
        accountStore.savePrecompiledPayload(userId, compressed)
        var nextPending = 0
        accountStore.updateMetadata(userId) { current ->
            nextPending = if (markDirty) {
                (current.pendingChangesCount + deltaCount).coerceAtLeast(1)
            } else {
                current.pendingChangesCount
            }
            current.copy(
                dirty = markDirty || current.dirty,
                pendingChangesCount = nextPending,
                cloudCopySizeBytes = compressed.size.toLong()
            )
        }
        if (markDirty) {
            outboxController.markQueued(nextPending)
        } else if (isPullSyncParked && nextPending == 0) {
            outboxController.markPausedPull(0)
        }
        return compressed
    }

    private fun readLocalEnvelope(userId: String): SyncPayloadEnvelope {
        val now = System.currentTimeMillis()
        fun stableTimestamp(namespace: String, id: String): Long {
            val existing = accountStore.recordTimestamp(userId, namespace, id)
            if (existing > 0L) return existing
            accountStore.setRecordTimestamp(userId, namespace, id, now)
            return now
        }

        val water = waterRepo.getEntries().map { e ->
            SyncedWaterRecord(
                id = e.id,
                updatedAt = stableTimestamp("water", e.id),
                time = e.time,
                amountMl = e.amountMl,
                date = e.date,
                type = e.type.name,
                isDrunk = e.isDrunk,
                scheduleId = e.scheduleId
            )
        }
        val steps = stepsRepo.getEntries().map { e ->
            SyncedStepRecord(
                id = e.id,
                updatedAt = stableTimestamp("steps", e.id),
                steps = e.steps,
                date = e.date,
                walkType = e.walkType.key,
                time = e.time,
                type = e.type.name
            )
        }
        val exercise = exerciseRepo.getEntries().map { e ->
            SyncedExerciseRecord(
                id = e.id,
                updatedAt = stableTimestamp("exercise", e.id),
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
        val routines = exerciseRepo.getRoutines().map { r ->
            SyncedExerciseRoutineRecord(
                id = r.id,
                updatedAt = stableTimestamp("routine", r.id),
                name = r.name,
                exerciseType = r.exerciseType.key,
                targetMinutes = r.targetMinutes,
                targetDistanceM = r.targetDistanceM,
                customName = r.customName,
                hydrationPoints = r.hydrationPoints.map { hp ->
                    SyncedHydrationPoint(
                        type = hp.type.key,
                        everyMinutes = hp.everyMinutes,
                        offsetMinutes = hp.offsetMinutes,
                        amountMl = hp.amountMl
                    )
                },
                createdAt = r.createdAt
            )
        }
        val sleep = sleepRepo.getEntries().map { e ->
            SyncedSleepRecord(
                id = e.id,
                updatedAt = if (e.updatedAtEpochMs > 0L) e.updatedAtEpochMs else stableTimestamp("sleep", e.id),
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
            SyncedMedicineBillRecord(
                id = b.id,
                updatedAt = stableTimestamp("bill", b.id),
                title = b.title,
                pharmacyName = b.pharmacyName,
                amountInr = b.amountInr,
                date = b.date,
                category = b.category
            )
        }
        val reminders = medicineRepo.getReminders().map { r ->
            SyncedMedicineReminderRecord(
                id = r.id,
                updatedAt = stableTimestamp("reminder", r.id),
                medicineName = r.medicineName,
                dosage = r.dosage,
                time = r.time,
                scheduleNote = r.scheduleNote,
                enabled = r.enabled,
                takenToday = r.takenToday,
                takenDate = r.takenDate,
                snoozedUntilMillis = r.snoozedUntilMillis
            )
        }
        val stride = stepsRepo.getStrideConfig()
        val goalsTs = accountStore.getGoalsUpdatedAt(userId)
        val tombstones = accountStore.getTombstones(userId)

        return SyncPayloadEnvelope(
            schemaVersion = SyncPayloadEnvelope.CURRENT_SCHEMA_VERSION,
            userId = userId,
            generatedAt = now,
            waterEntries = water,
            stepEntries = steps,
            exerciseEntries = exercise,
            exerciseRoutines = routines,
            sleepEntries = sleep,
            medicineBills = bills,
            medicineReminders = reminders,
            waterGoalMl = waterRepo.getGoalMl(),
            stepsGoal = stepsRepo.getGoal(),
            stridePreset = stride.preset,
            strideMeters = stride.strideMeters,
            sleepGoalHours = sleepRepo.getGoalHours(),
            sleepRemindersEnabled = sleepRepo.isRemindersEnabled(),
            goalsUpdatedAt = goalsTs,
            deletedRecords = tombstones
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

        val routineModels = merged.exerciseRoutines.map { r ->
            accountStore.setRecordTimestamp(userId, "routine", r.id, r.updatedAt)
            ExerciseRoutine(
                id = r.id,
                name = r.name,
                exerciseType = ExerciseType.fromKey(r.exerciseType),
                targetMinutes = r.targetMinutes,
                targetDistanceM = r.targetDistanceM,
                customName = r.customName,
                hydrationPoints = r.hydrationPoints.map { hp ->
                    HydrationPoint(
                        type = HydrationType.fromKey(hp.type),
                        everyMinutes = hp.everyMinutes,
                        offsetMinutes = hp.offsetMinutes,
                        amountMl = hp.amountMl
                    )
                },
                createdAt = r.createdAt
            )
        }
        exerciseRepo.saveRoutines(routineModels)

        val sleepModels = merged.sleepEntries.map { r ->
            accountStore.setRecordTimestamp(userId, "sleep", r.id, r.updatedAt)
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
        sleepRepo.replaceAllEntries(sleepModels)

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
                takenToday = r.takenToday,
                snoozedUntilMillis = r.snoozedUntilMillis,
                takenDate = r.takenDate
            )
        }
        medicineRepo.saveReminders(reminderModels)

        if (merged.goalsUpdatedAt > accountStore.getGoalsUpdatedAt(userId)) {
            merged.waterGoalMl?.let { waterRepo.setGoalMl(it) }
            merged.stepsGoal?.let { stepsRepo.setGoal(it) }
            val preset = merged.stridePreset
            val meters = merged.strideMeters
            if (preset != null && meters != null) {
                stepsRepo.setStride(StrideConfig(preset, meters))
            }
            merged.sleepGoalHours?.let { sleepRepo.setGoalHours(it) }
            merged.sleepRemindersEnabled?.let { sleepRepo.setRemindersEnabled(it) }
            accountStore.setGoalsUpdatedAt(userId, merged.goalsUpdatedAt)
        }

        accountStore.saveTombstones(userId, merged.deletedRecords)
    }

    private fun buildUiState(status: SyncStatus, errorMessage: String?): SyncMenuUiState {
        val outboxState = outboxController.snapshot.value.state
        val account = accountStore.getActiveAccount() ?: return SyncMenuUiState(
            isSignedIn = false,
            status = SyncStatus.IDLE,
            outboxState = outboxState,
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
            outboxState = outboxState,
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
        val FORCE_FULL_PULL_REASONS = setOf(
            "sign_in",
            "account_switch",
            "session_restore",
            "manual",
            "fcm_nudge"
        )
    }
}
