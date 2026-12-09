package com.projectdown.stack.optimizer

import android.content.ComponentCallbacks2
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ResourcePressureLevel {
    NORMAL,
    MODERATE,
    HIGH,
    CRITICAL
}

data class ResourcePressureState(
    val level: ResourcePressureLevel = ResourcePressureLevel.NORMAL,
    val lastTrimLevel: Int = 0,
    val thermalStatus: Int = PowerManager.THERMAL_STATUS_NONE
) {
    val shouldEvictIdleAssets: Boolean
        get() = level == ResourcePressureLevel.HIGH || level == ResourcePressureLevel.CRITICAL
}

/**
 * Single shared memory and thermal pressure coordinator living in Part 2 (:down-optimizer).
 * Part 4 (:down-ai) subscribes to this instead of duplicating memory/thermal tracking.
 */
class ResourcePressureMonitor {
    private val _state = MutableStateFlow(ResourcePressureState())
    val state: StateFlow<ResourcePressureState> = _state.asStateFlow()

    fun reportMemoryTrim(trimLevel: Int) {
        val level = when {
            trimLevel >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
                trimLevel >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> ResourcePressureLevel.CRITICAL
            trimLevel >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                trimLevel >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> ResourcePressureLevel.HIGH
            trimLevel >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> ResourcePressureLevel.MODERATE
            else -> ResourcePressureLevel.NORMAL
        }
        val current = _state.value
        _state.value = current.copy(
            level = maxOf(level, thermalToLevel(current.thermalStatus)),
            lastTrimLevel = trimLevel
        )
    }

    fun reportThermalStatus(thermalStatus: Int) {
        val current = _state.value
        _state.value = current.copy(
            level = maxOf(thermalToLevel(thermalStatus), current.level),
            thermalStatus = thermalStatus
        )
    }

    fun resetToNormal() {
        _state.value = ResourcePressureState()
    }

    private fun thermalToLevel(thermalStatus: Int): ResourcePressureLevel = when {
        thermalStatus >= PowerManager.THERMAL_STATUS_CRITICAL -> ResourcePressureLevel.CRITICAL
        thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE -> ResourcePressureLevel.HIGH
        thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> ResourcePressureLevel.MODERATE
        else -> ResourcePressureLevel.NORMAL
    }
}
