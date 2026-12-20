package com.projectdown.stack.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownOutboxControllerTest {

    @Test
    fun transitionsAndNonDestructiveResetWork() {
        val controller = DownOutboxController(initialPullSyncEnabled = false)
        assertEquals(DownOutboxState.PAUSED_PULL, controller.snapshot.value.state)

        controller.markQueued(3)
        assertEquals(DownOutboxState.QUEUED, controller.snapshot.value.state)
        assertEquals(3, controller.snapshot.value.pendingCount)

        controller.markSyncing()
        assertEquals(DownOutboxState.SYNCING, controller.snapshot.value.state)

        controller.markSynced(syncedAtEpochMs = 123456L, remainingPending = 0)
        assertEquals(DownOutboxState.SYNCED, controller.snapshot.value.state)
        assertEquals(0, controller.snapshot.value.pendingCount)
        assertEquals(123456L, controller.snapshot.value.lastSyncedEpochMs)

        controller.markError("Network down", pendingCount = 2)
        assertEquals(DownOutboxState.ERROR, controller.snapshot.value.state)
        assertTrue(controller.snapshot.value.lastError!!.contains("Network"))

        controller.resetSyncStateKeepLocalData()
        assertEquals(DownOutboxState.PAUSED_PULL, controller.snapshot.value.state)
        assertEquals(0, controller.snapshot.value.pendingCount)
        assertNull(controller.snapshot.value.lastSyncedEpochMs)
        assertNull(controller.snapshot.value.lastError)
    }
}
