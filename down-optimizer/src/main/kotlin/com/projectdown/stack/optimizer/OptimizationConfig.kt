package com.projectdown.stack.optimizer

enum class AnimationBudget {
    FULL,
    REDUCED,
    NONE
}

enum class LiteRtAcceleratorMode {
    NPU,
    GPU,
    CPU
}

/**
 * Live optimization configuration applied across rendering, caching, background work,
 * and on-device ML acceleration. Updated dynamically by Part 3's Preflight Scanner.
 */
data class OptimizationConfig(
    val animationBudget: AnimationBudget = AnimationBudget.FULL,
    val vulkanPreferred: Boolean = true,
    val imageCacheBudgetMb: Int = 64,
    val httpCacheBudgetMb: Long = 24L,
    val maxBackgroundWorkConcurrency: Int = 4,
    val liteRtAccelerator: LiteRtAcceleratorMode = LiteRtAcceleratorMode.GPU,
    val enableShadersPrewarm: Boolean = true
)
