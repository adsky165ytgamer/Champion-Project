package com.healthindia360.app.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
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
}
