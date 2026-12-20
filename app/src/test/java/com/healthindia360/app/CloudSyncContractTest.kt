package com.healthindia360.app.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.healthindia360.app.data.ExerciseEntry
import com.healthindia360.app.data.ExerciseRepository
import com.healthindia360.app.data.ExerciseRoutine
import com.healthindia360.app.data.ExerciseType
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
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.data.WalkType
import com.healthindia360.app.data.WaterEntry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CloudSyncContractTest {

    @Test
    fun `mergeByIdAndTimestamp is idempotent and non-destructive`() {
        val local = listOf(
            SyncedWaterRecord("w1", 100L, "08:00", 250, "2026-12-17", "ONE_OFF", true),
            SyncedWaterRecord("w2", 200L, "09:00", 500, "2026-12-17", "ONE_OFF", true)
        )
        val remote = listOf(
            SyncedWaterRecord("w1", 150L, "08:00", 300, "2026-12-17", "ONE_OFF", true),
            SyncedWaterRecord("w2", 180L, "09:00", 100, "2026-12-17", "ONE_OFF", false),
            SyncedWaterRecord("w3", 120L, "10:00", 200, "2026-12-17", "ONE_OFF", true)
        )

        val first = SyncMergeEngine.mergeByIdAndTimestamp(local, remote)
        assertEquals(3, first.merged.size)
        assertEquals(2, first.appliedRemoteCount)
        assertEquals(300, first.merged.first { it.id == "w1" }.amountMl)
        assertEquals(500, first.merged.first { it.id == "w2" }.amountMl)

        val second = SyncMergeEngine.mergeByIdAndTimestamp(first.merged, remote)
        assertEquals(3, second.merged.size)
        assertEquals(0, second.appliedRemoteCount)
    }

    @Test
    fun `gzip compression round-trips envelope faithfully`() {
        val envelope = SyncPayloadEnvelope(
            userId = "ER3KRr0jsccgNLENrw53RQUoS973",
            generatedAt = 1_765_000_000_000L,
            waterEntries = listOf(
                SyncedWaterRecord("w1", 100L, "08:00", 250, "2026-12-17", "ONE_OFF", true)
            )
        )
        val compressed = SyncCompression.compress(envelope)
        assertTrue(compressed.isNotEmpty())
        val restored = SyncCompression.decompress(compressed)
        assertEquals(envelope, restored)
    }

    @Test
    fun `resolveDatabaseId targets verified named database instead of default`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbId = FirebaseSyncTransport.resolveDatabaseId(context)
        assertEquals(
            "ai-studio-android-bada-efcb34fb-2a49-428a-9c59-9da901a264a3",
            dbId
        )
        assertNotEquals("(default)", dbId)
    }

    @Test
    fun `fresh install sign-in drains pending changes and updates last synced timestamp`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pushedPayloads = mutableListOf<ByteArray>()
        val fakeTransport = object : SyncTransport {
            override suspend fun pushPayload(
                userId: String,
                compressedBytes: ByteArray,
                versionTimestamp: Long
            ): Result<Unit> {
                pushedPayloads.add(compressedBytes)
                return Result.success(Unit)
            }

            override suspend fun pullPayload(
                userId: String,
                sinceTimestamp: Long
            ): Result<RemoteSyncPayload?> = Result.success(null)

            override suspend fun clearCloudCopy(userId: String): Result<Unit> = Result.success(Unit)
        }

        val manager = HealthSyncManager(
            context = context,
            transport = fakeTransport,
            onlineCheckOverride = { true }
        )

        val uid = "ER3KRr0jsccgNLENrw53RQUoS973"
        manager.bindSignedInAccount(
            userId = uid,
            displayName = "Test User",
            email = "adsky165ytgamer@gmail.com",
            photoUrl = null
        )

        assertEquals(1, manager.state.value.pendingChangesCount)
        assertEquals("Never", manager.state.value.lastSyncedLabel)

        val syncResult = manager.syncNow(reason = "sign_in")
        assertTrue(syncResult.isSuccess)
        assertEquals(1, pushedPayloads.size)
        assertEquals(SyncStatus.SYNCED, manager.state.value.status)
        assertEquals(0, manager.state.value.pendingChangesCount)
        assertEquals("Just now", manager.state.value.lastSyncedLabel)
        assertEquals(null, manager.state.value.errorMessage)
        assertFalse(manager.accountStore.getMetadata(uid).dirty)
    }

    @Test
    fun `firestore error surfaces diagnostic detail without collapsing into offline state and recovers on retry`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var failPull = true
        val fakeTransport = object : SyncTransport {
            override suspend fun pushPayload(
                userId: String,
                compressedBytes: ByteArray,
                versionTimestamp: Long
            ): Result<Unit> = Result.success(Unit)

            override suspend fun pullPayload(
                userId: String,
                sinceTimestamp: Long
            ): Result<RemoteSyncPayload?> {
                return if (failPull) {
                    Result.failure(
                        SyncTransportException(
                            code = "UNAVAILABLE",
                            message = "Firestore unavailable (UNAVAILABLE) for database ai-studio-android-bada-efcb34fb-2a49-428a-9c59-9da901a264a3"
                        )
                    )
                } else {
                    Result.success(null)
                }
            }

            override suspend fun clearCloudCopy(userId: String): Result<Unit> = Result.success(Unit)
        }

        val manager = HealthSyncManager(
            context = context,
            transport = fakeTransport,
            pullSyncMode = PullSyncMode.ENABLED,
            onlineCheckOverride = { true }
        )
        val uid = "retry_uid_001"
        manager.bindSignedInAccount(uid, "Retry User", "retry@example.com", null)

        val firstAttempt = manager.syncNow(reason = "manual")
        assertTrue(firstAttempt.isFailure)
        assertEquals(SyncStatus.ERROR, manager.state.value.status)
        assertTrue(manager.state.value.errorMessage!!.contains("UNAVAILABLE"))
        assertEquals(1, manager.state.value.pendingChangesCount)

        // Preserves error across UI refresh while online until next sync recovers
        manager.refreshUiState(preserveExistingError = true)
        assertEquals(SyncStatus.ERROR, manager.state.value.status)
        assertTrue(manager.state.value.errorMessage!!.contains("UNAVAILABLE"))

        failPull = false
        val secondAttempt = manager.syncNow(reason = "manual")
        assertTrue(secondAttempt.isSuccess)
        assertEquals(SyncStatus.SYNCED, manager.state.value.status)
        assertEquals(0, manager.state.value.pendingChangesCount)
        assertEquals("Just now", manager.state.value.lastSyncedLabel)
    }

    @Test
    fun `parked pull sync skips remote pull while keeping write-side snapshot push active`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var pushCount = 0
        var pullCount = 0
        val fakeTransport = object : SyncTransport {
            override suspend fun pushPayload(
                userId: String,
                compressedBytes: ByteArray,
                versionTimestamp: Long
            ): Result<Unit> {
                pushCount++
                return Result.success(Unit)
            }

            override suspend fun pullPayload(
                userId: String,
                sinceTimestamp: Long
            ): Result<RemoteSyncPayload?> {
                pullCount++
                return Result.failure(SyncTransportException("UNAVAILABLE", "Should never be called while parked"))
            }

            override suspend fun clearCloudCopy(userId: String): Result<Unit> = Result.success(Unit)
        }

        val manager = HealthSyncManager(
            context = context,
            transport = fakeTransport,
            pullSyncMode = PullSyncMode.PARKED_LOCAL_ONLY,
            onlineCheckOverride = { true }
        )
        assertTrue(manager.isPullSyncParked)

        val uid = "parked_uid_001"
        manager.bindSignedInAccount(uid, "Parked User", "parked@example.com", null)
        val syncResult = manager.syncNow(reason = "manual")
        assertTrue(syncResult.isSuccess)
        assertEquals(1, pushCount)
        assertEquals(0, pullCount)
        assertEquals(SyncStatus.SYNCED, manager.state.value.status)
        assertEquals(0, manager.state.value.pendingChangesCount)

        val nudgeResult = manager.onRemoteNudgeReceived()
        assertTrue(nudgeResult.isSuccess)
        assertEquals(0, pullCount)
    }

    @Test
    fun `cross device google sign in syncs records routines goals and deletion tombstones two ways`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        fun clearAllLocalPrefs() {
            listOf(
                "water_tracker_prefs",
                "healthindia360_steps",
                "healthindia360_exercise",
                "healthindia360_sleep_prefs",
                "healthindia360_medicine_prefs",
                "healthindia360_cloud_sync_prefs"
            ).forEach { name ->
                context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
                    .edit().clear().commit()
            }
            java.io.File(context.applicationContext.noBackupFilesDir, "sync_payloads").deleteRecursively()
        }

        val cloudStore = mutableMapOf<String, RemoteSyncPayload>()
        var pushCalls = 0
        val cloudTransport = object : SyncTransport {
            override suspend fun pushPayload(
                userId: String,
                compressedBytes: ByteArray,
                versionTimestamp: Long
            ): Result<Unit> {
                pushCalls++
                cloudStore[userId] = RemoteSyncPayload(
                    userId = userId,
                    compressedBytes = compressedBytes,
                    versionTimestamp = versionTimestamp
                )
                return Result.success(Unit)
            }

            override suspend fun pullPayload(
                userId: String,
                sinceTimestamp: Long
            ): Result<RemoteSyncPayload?> {
                val payload = cloudStore[userId] ?: return Result.success(null)
                return if (payload.versionTimestamp > sinceTimestamp) {
                    Result.success(payload)
                } else {
                    Result.success(null)
                }
            }

            override suspend fun clearCloudCopy(userId: String): Result<Unit> {
                cloudStore.remove(userId)
                return Result.success(Unit)
            }
        }

        clearAllLocalPrefs()
        val uid = "google_cross_device_uid"

        // --- Device A: user logs records before & after signing in ---
        val waterRepoA = Repository(context)
        val stepsRepoA = StepsRepository(context)
        val exerciseRepoA = ExerciseRepository(context)
        val sleepRepoA = SleepRepository(context)
        val medicineRepoA = MedicineRepository(context)
        val managerA = HealthSyncManager(
            context = context,
            transport = cloudTransport,
            waterRepo = waterRepoA,
            stepsRepo = stepsRepoA,
            exerciseRepo = exerciseRepoA,
            sleepRepo = sleepRepoA,
            medicineRepo = medicineRepoA,
            onlineCheckOverride = { true }
        )

        val today = TimeUtil.todayStr()
        waterRepoA.addEntry(WaterEntry("w_a1", "08:15", 300, today, WaterEntry.EntryType.ONE_OFF, true))
        waterRepoA.setGoalMl(3000)
        stepsRepoA.addEntry(StepEntry("s_a1", 4200, today, WalkType.BRISK, "07:30"))
        stepsRepoA.setGoal(9500)
        stepsRepoA.setStride(StrideConfig(StridePreset.LONG.key, StridePreset.LONG.meters))
        exerciseRepoA.addEntry(
            ExerciseEntry(
                id = "e_a1",
                exerciseType = ExerciseType.RUNNING,
                minutes = 30,
                date = today,
                time = "06:45",
                distanceM = 4500.0,
                intensity = Intensity.MODERATE
            )
        )
        exerciseRepoA.saveRoutines(
            listOf(
                ExerciseRoutine(
                    id = "rt_a1",
                    name = "Morning Track",
                    exerciseType = ExerciseType.RUNNING,
                    targetMinutes = 30,
                    targetDistanceM = 5000.0,
                    hydrationPoints = listOf(HydrationPoint(HydrationType.INTERVAL, 15, null, 200)),
                    createdAt = today
                )
            )
        )
        sleepRepoA.addEntry(
            SleepEntry(
                id = "sl_a1",
                dateKey = today,
                bedtime = "23:00",
                wakeTime = "06:30",
                durationMinutes = 450,
                qualityRating = 4,
                entryType = SleepEntry.EntryType.ONE_OFF,
                note = "Rested"
            )
        )
        sleepRepoA.setGoalHours(8.5)
        medicineRepoA.addBill(MedicineBill("b_a1", "Metformin Pack", "Apollo Pharmacy", 240.0, today, "Medicine"))
        medicineRepoA.addReminder(
            MedicineReminder("r_a1", "Metformin 500mg", "1 tablet", "09:00", "After breakfast", true, true, 0L, today)
        )

        managerA.onLocalDataChanged(namespace = "water", mutatedIds = listOf("w_a1"))
        managerA.onLocalDataChanged(namespace = "bill", mutatedIds = listOf("b_a1"))
        managerA.onLocalDataChanged(namespace = "goal", goalsChanged = true)
        managerA.bindSignedInAccount(uid, "Arjun", "arjun@example.com", null)
        val syncAResult = managerA.syncNow(reason = "sign_in")
        assertTrue(syncAResult.isSuccess)
        assertTrue(cloudStore.containsKey(uid))
        val pushesAfterDeviceA = pushCalls

        // --- Device B: clean install signs in with the SAME Google account ---
        clearAllLocalPrefs()
        val waterRepoB = Repository(context)
        val stepsRepoB = StepsRepository(context)
        val exerciseRepoB = ExerciseRepository(context)
        val sleepRepoB = SleepRepository(context)
        val medicineRepoB = MedicineRepository(context)
        val managerB = HealthSyncManager(
            context = context,
            transport = cloudTransport,
            waterRepo = waterRepoB,
            stepsRepo = stepsRepoB,
            exerciseRepo = exerciseRepoB,
            sleepRepo = sleepRepoB,
            medicineRepo = medicineRepoB,
            onlineCheckOverride = { true }
        )

        assertTrue(waterRepoB.getEntries().isEmpty())
        assertTrue(sleepRepoB.getEntries().isEmpty())
        assertTrue(medicineRepoB.getBills().isEmpty())
        managerB.bindSignedInAccount(uid, "Arjun", "arjun@example.com", null)
        val syncBResult = managerB.syncNow(reason = "sign_in")
        assertTrue(syncBResult.isSuccess)
        // Fresh empty Device B must pull remote without overwriting it
        assertEquals(pushesAfterDeviceA, pushCalls)
        assertTrue(managerB.syncAppliedVersion.value >= 1L)

        // All records, routines, reminders, and goals arrived on Device B
        assertEquals(1, waterRepoB.getEntries().size)
        assertEquals(300, waterRepoB.getEntries().first().amountMl)
        assertEquals(3000, waterRepoB.getGoalMl())
        assertEquals(4200, stepsRepoB.getEntries().first().steps)
        assertEquals(9500, stepsRepoB.getGoal())
        assertEquals(1, exerciseRepoB.getEntries().size)
        assertEquals(1, exerciseRepoB.getRoutines().size)
        assertEquals("Morning Track", exerciseRepoB.getRoutines().first().name)
        assertEquals(1, sleepRepoB.getEntries().size)
        assertEquals(8.5, sleepRepoB.getGoalHours(), 0.01)
        assertEquals(1, medicineRepoB.getBills().size)
        assertEquals(1, medicineRepoB.getReminders().size)
        assertTrue(medicineRepoB.getReminders().first().takenToday)

        // Device B deletes the bill, adds a new water log, and syncs
        medicineRepoB.removeBill("b_a1")
        managerB.onLocalDataChanged(namespace = "bill", deletedIds = listOf("b_a1"))
        waterRepoB.addEntry(WaterEntry("w_b2", "11:00", 500, today, WaterEntry.EntryType.ONE_OFF, true))
        managerB.onLocalDataChanged(namespace = "water", mutatedIds = listOf("w_b2"))
        assertTrue(managerB.syncNow(reason = "manual").isSuccess)

        // Simulated Device C pulls from cloud and observes both deletion tombstone & new water log
        clearAllLocalPrefs()
        val waterRepoC = Repository(context)
        val medicineRepoC = MedicineRepository(context)
        val managerC = HealthSyncManager(
            context = context,
            transport = cloudTransport,
            waterRepo = waterRepoC,
            stepsRepo = StepsRepository(context),
            exerciseRepo = ExerciseRepository(context),
            sleepRepo = SleepRepository(context),
            medicineRepo = medicineRepoC,
            onlineCheckOverride = { true }
        )
        managerC.bindSignedInAccount(uid, "Arjun", "arjun@example.com", null)
        assertTrue(managerC.syncNow(reason = "sign_in").isSuccess)
        assertEquals(2, waterRepoC.getEntries().size)
        assertTrue(medicineRepoC.getBills().isEmpty())
    }

    @Test
    fun `medicine reminder takenToday resets automatically on a new day`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.applicationContext.getSharedPreferences("healthindia360_medicine_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        val repo = MedicineRepository(context)
        val today = TimeUtil.todayStr()

        repo.saveReminders(
            listOf(
                MedicineReminder("r_old", "Vitamin D3", "1 cap", "09:00", "Daily", true, true, 0L, "2020-01-01"),
                MedicineReminder("r_today", "Calcium", "1 tab", "20:00", "Daily", true, true, 0L, today)
            )
        )

        val loaded = repo.getReminders()
        val oldRem = loaded.first { it.id == "r_old" }
        val todayRem = loaded.first { it.id == "r_today" }
        assertFalse(oldRem.takenToday)
        assertEquals("", oldRem.takenDate)
        assertTrue(todayRem.takenToday)
        assertEquals(today, todayRem.takenDate)
    }
}
