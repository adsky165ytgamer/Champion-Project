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
 * and on-device ML acceleration. Updated dynamically by Part 3's Preflight Scanner
 * and tightened automatically under memory/thermal pressure.
 */
data class OptimizationConfig(
    val animationBudget: AnimationBudget = AnimationBudget.FULL,
    val vulkanPreferred: Boolean = true,
    val imageCacheBudgetMb: Int = 64,
    val httpCacheBudgetMb: Long = 24L,
    val maxBackgroundWorkConcurrency: Int = 4,
    val liteRtAccelerator: LiteRtAcceleratorMode = LiteRtAcceleratorMode.GPU,
    val enableShadersPrewarm: Boolean = true,
    val maxModelContextTokens: Int = 1024,
    val strictMemoryGuard: Boolean = true,
    val evictIdleAiMs: Long = 45_000L
)
