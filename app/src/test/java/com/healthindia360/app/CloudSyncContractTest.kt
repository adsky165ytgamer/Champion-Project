package com.healthindia360.app.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudSyncContractTest {

    @Test
    fun `mergeByIdAndTimestamp is idempotent and non-destructive`() {
        val local = listOf(
            SyncedWaterRecord("w1", 100L, "08:00", 250, "2026-12-17", "ONE_OFF", true),
            SyncedWaterRecord("w2", 200L, "09:00", 500, "2026-12-17", "ONE_OFF", true)
        )
        val remote = listOf(
            SyncedWaterRecord("w1", 150L, "08:00", 300, "2026-12-17", "ONE_OFF", true), // newer -> wins
            SyncedWaterRecord("w2", 180L, "09:00", 100, "2026-12-17", "ONE_OFF", false), // older -> ignored
            SyncedWaterRecord("w3", 120L, "10:00", 200, "2026-12-17", "ONE_OFF", true) // new -> added
        )

        val first = SyncMergeEngine.mergeByIdAndTimestamp(local, remote)
        assertEquals(3, first.merged.size)
        assertEquals(2, first.appliedRemoteCount)
        assertEquals(300, first.merged.first { it.id == "w1" }.amountMl)
        assertEquals(500, first.merged.first { it.id == "w2" }.amountMl)

        // Merging again is strictly idempotent.
        val second = SyncMergeEngine.mergeByIdAndTimestamp(first.merged, remote)
        assertEquals(3, second.merged.size)
        assertEquals(0, second.appliedRemoteCount)
    }

    @Test
    fun `gzip compression round-trips envelope faithfully`() {
        val envelope = SyncPayloadEnvelope(
            userId = "google-uid-abc",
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
}
