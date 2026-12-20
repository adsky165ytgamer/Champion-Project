package com.projectdown.stack.optimizer

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager

/**
 * Result of consulting battery, power-saver, thermal, and memory pressure before
 * running background or cloud snapshot sync operations.
 */
data class SyncExecutionDecision(
    val canRun: Boolean,
    val reason: String,
    val maxPayloadBytes: Int,
    val batteryPercent: Int?,
    val isCharging: Boolean,
    val isPowerSaveMode: Boolean,
    val pressureLevel: ResourcePressureLevel
)

/**
 * Battery- and pressure-aware sync gate living in `:down-optimizer`.
 */
class DownSyncConstraintAdvisor(
    context: Context,
    private val pressureMonitor: ResourcePressureMonitor
) {
    private val appContext = context.applicationContext

    fun evaluate(
        userInitiated: Boolean = false,
        defaultMaxPayloadBytes: Int = 512 * 1024,
        constrainedMaxPayloadBytes: Int = 128 * 1024,
        minAutoBatteryPercent: Int = 15
    ): SyncExecutionDecision {
        val pressure = pressureMonitor.state.value.level
        val batteryIntent = runCatching {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else null
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val powerSave = runCatching {
            (appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
        }.getOrDefault(false)

        return evaluateSignals(
            userInitiated = userInitiated,
            pressureLevel = pressure,
            batteryPercent = batteryPct,
            isCharging = charging,
            isPowerSaveMode = powerSave,
            defaultMaxPayloadBytes = defaultMaxPayloadBytes,
            constrainedMaxPayloadBytes = constrainedMaxPayloadBytes,
            minAutoBatteryPercent = minAutoBatteryPercent
        )
    }

    /** Pure signal evaluator for deterministic unit tests. */
    fun evaluateSignals(
        userInitiated: Boolean,
        pressureLevel: ResourcePressureLevel,
        batteryPercent: Int?,
        isCharging: Boolean,
        isPowerSaveMode: Boolean,
        defaultMaxPayloadBytes: Int = 512 * 1024,
        constrainedMaxPayloadBytes: Int = 128 * 1024,
        minAutoBatteryPercent: Int = 15
    ): SyncExecutionDecision {
        val blockedByPressure = pressureLevel == ResourcePressureLevel.CRITICAL && !userInitiated
        val blockedByHighPressure = pressureLevel == ResourcePressureLevel.HIGH && !userInitiated
        val blockedByBattery = !userInitiated && !isCharging &&
            ((batteryPercent != null && batteryPercent < minAutoBatteryPercent) || isPowerSaveMode)

        return when {
            blockedByPressure -> SyncExecutionDecision(
                canRun = false,
                reason = "Deferred due to critical thermal/memory pressure",
                maxPayloadBytes = 0,
                batteryPercent = batteryPercent,
                isCharging = isCharging,
                isPowerSaveMode = isPowerSaveMode,
                pressureLevel = pressureLevel
            )
            blockedByHighPressure -> SyncExecutionDecision(
                canRun = false,
                reason = "Deferred under high device pressure",
                maxPayloadBytes = constrainedMaxPayloadBytes,
                batteryPercent = batteryPercent,
                isCharging = isCharging,
                isPowerSaveMode = isPowerSaveMode,
                pressureLevel = pressureLevel
            )
            blockedByBattery -> SyncExecutionDecision(
                canRun = false,
                reason = if (isPowerSaveMode) "Deferred while Battery Saver is active" else "Deferred on low battery",
                maxPayloadBytes = constrainedMaxPayloadBytes,
                batteryPercent = batteryPercent,
                isCharging = isCharging,
                isPowerSaveMode = isPowerSaveMode,
                pressureLevel = pressureLevel
            )
            pressureLevel == ResourcePressureLevel.MODERATE || isPowerSaveMode -> SyncExecutionDecision(
                canRun = true,
                reason = "Allowed with bounded payload",
                maxPayloadBytes = constrainedMaxPayloadBytes,
                batteryPercent = batteryPercent,
                isCharging = isCharging,
                isPowerSaveMode = isPowerSaveMode,
                pressureLevel = pressureLevel
            )
            else -> SyncExecutionDecision(
                canRun = true,
                reason = "Ready",
                maxPayloadBytes = defaultMaxPayloadBytes,
                batteryPercent = batteryPercent,
                isCharging = isCharging,
                isPowerSaveMode = isPowerSaveMode,
                pressureLevel = pressureLevel
            )
        }
    }
}
