package com.projectdown.stack.optimizer

import android.content.ComponentCallbacks2
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ResourcePressureLevel { NORMAL, MODERATE, HIGH, CRITICAL }

data class ResourcePressureState(
    val level: ResourcePressureLevel = ResourcePressureLevel.NORMAL,
    val lastTrimLevel: Int = 0,
    val thermalStatus: Int = PowerManager.THERMAL_STATUS_NONE,
    val availableRamMb: Long = -1L,
    val totalRamMb: Long = -1L
) {
    /** Tightened: evict idle AI assets on MODERATE+ if RAM is tight, always on HIGH/CRITICAL. */
    val shouldEvictIdleAssets: Boolean
        get() = level == ResourcePressureLevel.HIGH ||
            level == ResourcePressureLevel.CRITICAL ||
            (level == ResourcePressureLevel.MODERATE && availableRamMb in 1L..768L)

    /** Tightened: downgrade GPU -> CPU on HIGH or CRITICAL pressure to prevent OOM/thermal kills. */
    val shouldDowngradeGpuToCpu: Boolean
        get() = level == ResourcePressureLevel.HIGH || level == ResourcePressureLevel.CRITICAL

    /** Block loading brand-new heavy models when memory is critically low. */
    val shouldBlockNewModelLoads: Boolean
        get() = level == ResourcePressureLevel.CRITICAL || (availableRamMb in 1L..280L)
}

/**
 * Tightened Part 2 memory and thermal pressure monitor consumed by DownOptimizer and DownAi.
 */
class ResourcePressureMonitor {
    private val _state = MutableStateFlow(ResourcePressureState())
    val state: StateFlow<ResourcePressureState> = _state.asStateFlow()

    @Suppress("DEPRECATION")
    fun reportMemoryTrim(trimLevel: Int) {
        val trimPressure = when {
            trimLevel >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
                trimLevel >= ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
                trimLevel >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> ResourcePressureLevel.CRITICAL
            trimLevel >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                trimLevel >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> ResourcePressureLevel.HIGH
            trimLevel >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                trimLevel >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> ResourcePressureLevel.MODERATE
            else -> ResourcePressureLevel.NORMAL
        }
        val current = _state.value
        _state.value = current.copy(
            level = maxOf(trimPressure, thermalToLevel(current.thermalStatus), ramToLevel(current.availableRamMb, current.totalRamMb, false)),
            lastTrimLevel = trimLevel
        )
    }

    fun reportThermalStatus(thermalStatus: Int) {
        val current = _state.value
        _state.value = current.copy(
            level = maxOf(
                thermalToLevel(thermalStatus),
                ramToLevel(current.availableRamMb, current.totalRamMb, false),
                current.level
            ),
            thermalStatus = thermalStatus
        )
    }

    fun reportAvailableMemory(availRamMb: Long, totalRamMb: Long, systemLowMemory: Boolean) {
        val current = _state.value
        val ramLevel = ramToLevel(availRamMb, totalRamMb, systemLowMemory)
        _state.value = current.copy(
            level = maxOf(ramLevel, thermalToLevel(current.thermalStatus), current.level),
            availableRamMb = availRamMb,
            totalRamMb = totalRamMb
        )
    }

    fun resetToNormal() {
        _state.value = ResourcePressureState()
    }

    private fun thermalToLevel(status: Int): ResourcePressureLevel = when {
        status >= PowerManager.THERMAL_STATUS_CRITICAL -> ResourcePressureLevel.CRITICAL
        status >= PowerManager.THERMAL_STATUS_SEVERE -> ResourcePressureLevel.HIGH
        status >= PowerManager.THERMAL_STATUS_MODERATE -> ResourcePressureLevel.MODERATE
        else -> ResourcePressureLevel.NORMAL
    }

    private fun ramToLevel(availRamMb: Long, totalRamMb: Long, systemLowMemory: Boolean): ResourcePressureLevel {
        if (systemLowMemory) return ResourcePressureLevel.CRITICAL
        if (availRamMb <= 0L) return ResourcePressureLevel.NORMAL
        val ratio = if (totalRamMb > 0L) availRamMb.toFloat() / totalRamMb.toFloat() else 1f
        return when {
            availRamMb < 320L || ratio < 0.08f -> ResourcePressureLevel.CRITICAL
            availRamMb < 650L || ratio < 0.15f -> ResourcePressureLevel.HIGH
            availRamMb < 1024L || ratio < 0.22f -> ResourcePressureLevel.MODERATE
            else -> ResourcePressureLevel.NORMAL
        }
    }
}
