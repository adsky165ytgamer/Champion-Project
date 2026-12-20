package com.projectdown.stack.optimizer

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownSnapshotAndConstraintTest {

    @Test
    fun gzipRoundTripCapsAndTeardown() {
        val streamer = DownSnapshotStreamer(
            defaultMaxUncompressedBytes = 1024,
            defaultMaxCompressedBytes = 1024
        )
        val payload = "{\"ok\":true,\"items\":[1,2,3,4,5]}".repeat(10).toByteArray(Charsets.UTF_8)
        val compressed = streamer.compress(payload).getOrThrow()
        assertTrue(compressed.compressedSizeBytes < payload.size)
        assertTrue(compressed.sha256Hex.length == 64)

        val restored = streamer.decompress(compressed.compressedBytes).getOrThrow()
        assertArrayEquals(payload, restored)

        val oversized = streamer.compress(ByteArray(2048))
        assertTrue(oversized.isFailure)

        streamer.teardown()
        assertNull(streamer.lastChecksum())
        assertEquals("0 B", streamer.lastSizeLabel())
    }

    @Test
    fun syncConstraintAdvisorGatesPressureAndBattery() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val advisor = DownSyncConstraintAdvisor(app, ResourcePressureMonitor())

        val criticalAuto = advisor.evaluateSignals(
            userInitiated = false,
            pressureLevel = ResourcePressureLevel.CRITICAL,
            batteryPercent = 80,
            isCharging = false,
            isPowerSaveMode = false
        )
        assertFalse(criticalAuto.canRun)

        val lowBatteryAuto = advisor.evaluateSignals(
            userInitiated = false,
            pressureLevel = ResourcePressureLevel.NORMAL,
            batteryPercent = 10,
            isCharging = false,
            isPowerSaveMode = false
        )
        assertFalse(lowBatteryAuto.canRun)

        val userInitiatedLowBat = advisor.evaluateSignals(
            userInitiated = true,
            pressureLevel = ResourcePressureLevel.MODERATE,
            batteryPercent = 10,
            isCharging = false,
            isPowerSaveMode = true
        )
        assertTrue(userInitiatedLowBat.canRun)
        assertEquals(128 * 1024, userInitiatedLowBat.maxPayloadBytes)
    }
}
