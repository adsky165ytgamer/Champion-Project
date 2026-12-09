package com.projectdown.stack.optimizer

import android.app.ActivityManager
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Central optimization coordinator for Part 2.
 * Exposes live [config] tuned by Part 3's Preflight Scanner & Device Profile Engine,
 * and enforces tightened memory pressure reactions.
 */
class DownOptimizer(context: Context) {
    private val appContext = context.applicationContext
    val profileBridge = ProfileInstallerBridge(appContext)
    val liteRtEngine = LiteRtAcceleratorEngine(appContext)
    val pressureMonitor = ResourcePressureMonitor()

    private val _config = MutableStateFlow(OptimizationConfig())
    val config: StateFlow<OptimizationConfig> = _config.asStateFlow()
    val resourcePressure: StateFlow<ResourcePressureState> = pressureMonitor.state

    fun applyConfig(newConfig: OptimizationConfig) {
        _config.value = clampForPressure(newConfig, pressureMonitor.state.value)
    }

    fun refreshMemoryPressure(): ResourcePressureState {
        runCatching {
            val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                val mem = ActivityManager.MemoryInfo()
                am.getMemoryInfo(mem)
                val availMb = mem.availMem / (1024L * 1024L)
                val totalMb = mem.totalMem / (1024L * 1024L)
                pressureMonitor.reportAvailableMemory(availMb, totalMb, mem.lowMemory)
            }
        }
        val currentPressure = pressureMonitor.state.value
        _config.value = clampForPressure(_config.value, currentPressure)
        return currentPressure
    }

    private fun clampForPressure(
        base: OptimizationConfig,
        pressure: ResourcePressureState
    ): OptimizationConfig = when (pressure.level) {
        ResourcePressureLevel.CRITICAL -> base.copy(
            animationBudget = AnimationBudget.NONE,
            imageCacheBudgetMb = base.imageCacheBudgetMb.coerceAtMost(12),
            maxBackgroundWorkConcurrency = 1,
            liteRtAccelerator = LiteRtAcceleratorMode.CPU,
            maxModelContextTokens = base.maxModelContextTokens.coerceAtMost(512),
            enableShadersPrewarm = false,
            evictIdleAiMs = 5_000L
        )
        ResourcePressureLevel.HIGH -> base.copy(
            animationBudget = if (base.animationBudget == AnimationBudget.FULL) AnimationBudget.REDUCED else base.animationBudget,
            imageCacheBudgetMb = base.imageCacheBudgetMb.coerceAtMost(24),
            maxBackgroundWorkConcurrency = base.maxBackgroundWorkConcurrency.coerceAtMost(2),
            liteRtAccelerator = LiteRtAcceleratorMode.CPU,
            maxModelContextTokens = base.maxModelContextTokens.coerceAtMost(768),
            enableShadersPrewarm = false,
            evictIdleAiMs = 15_000L
        )
        ResourcePressureLevel.MODERATE -> base.copy(
            imageCacheBudgetMb = base.imageCacheBudgetMb.coerceAtMost(40),
            maxBackgroundWorkConcurrency = base.maxBackgroundWorkConcurrency.coerceAtMost(3),
            evictIdleAiMs = 30_000L
        )
        ResourcePressureLevel.NORMAL -> base
    }
}
