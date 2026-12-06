package com.projectdown.stack.optimizer

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Central optimization coordinator for Part 2.
 * Exposes live [config] tuned by Part 3's Preflight Scanner & Device Profile Engine.
 */
class DownOptimizer(context: Context) {
    val profileBridge = ProfileInstallerBridge(context.applicationContext)
    val liteRtEngine = LiteRtAcceleratorEngine(context.applicationContext)

    private val _config = MutableStateFlow(OptimizationConfig())
    val config: StateFlow<OptimizationConfig> = _config.asStateFlow()

    fun applyConfig(newConfig: OptimizationConfig) {
        _config.value = newConfig
    }
}
