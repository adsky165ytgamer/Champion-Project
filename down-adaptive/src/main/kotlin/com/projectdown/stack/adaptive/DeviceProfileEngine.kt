package com.projectdown.stack.adaptive

import android.os.PowerManager
import com.projectdown.stack.optimizer.AnimationBudget
import com.projectdown.stack.optimizer.DownOptimizer
import com.projectdown.stack.optimizer.LiteRtAcceleratorMode
import com.projectdown.stack.optimizer.OptimizationConfig

enum class DeviceTier {
    LOW,
    MID,
    HIGH
}

data class DeviceTuningDecision(
    val tier: DeviceTier,
    val optimizationConfig: OptimizationConfig,
    val reason: String
)

/**
 * Combines Part 2 ([DownOptimizer]) and Part 3 ([PreflightSystemScanner]) so the
 * runtime automatically tunes animations, caches, concurrency, and ML accelerators on time.
 */
class DeviceProfileEngine {

    fun classifyAndTune(
        report: PreflightReport,
        optimizer: DownOptimizer? = null
    ): DeviceTuningDecision {
        val t = report.telemetry
        val isThermallyThrottled = t.thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE

        val tier = when {
            t.isLowRamDevice || t.memoryClassMb <= 128 || t.totalRamMb in 1..3072 -> DeviceTier.LOW
            t.memoryClassMb >= 256 && t.cpuCores >= 6 && !isThermallyThrottled -> DeviceTier.HIGH
            else -> DeviceTier.MID
        }

        val animBudget = when {
            t.animatorDurationScale == 0f -> AnimationBudget.NONE
            tier == DeviceTier.LOW || isThermallyThrottled -> AnimationBudget.REDUCED
            else -> AnimationBudget.FULL
        }

        val accelerator = when {
            tier == DeviceTier.LOW || isThermallyThrottled || !report.features.hasVulkan ->
                LiteRtAcceleratorMode.CPU
            tier == DeviceTier.HIGH && t.apiLevel >= 33 ->
                LiteRtAcceleratorMode.NPU
            else ->
                LiteRtAcceleratorMode.GPU
        }

        val config = when (tier) {
            DeviceTier.LOW -> OptimizationConfig(
                animationBudget = animBudget,
                vulkanPreferred = false,
                imageCacheBudgetMb = 16,
                httpCacheBudgetMb = 8L,
                maxBackgroundWorkConcurrency = 1,
                liteRtAccelerator = accelerator,
                enableShadersPrewarm = false
            )
            DeviceTier.MID -> OptimizationConfig(
                animationBudget = animBudget,
                vulkanPreferred = report.features.hasVulkan && !isThermallyThrottled,
                imageCacheBudgetMb = 32,
                httpCacheBudgetMb = 16L,
                maxBackgroundWorkConcurrency = if (isThermallyThrottled) 1 else 2,
                liteRtAccelerator = accelerator,
                enableShadersPrewarm = !isThermallyThrottled
            )
            DeviceTier.HIGH -> OptimizationConfig(
                animationBudget = animBudget,
                vulkanPreferred = report.features.hasVulkan,
                imageCacheBudgetMb = 64,
                httpCacheBudgetMb = 32L,
                maxBackgroundWorkConcurrency = 4,
                liteRtAccelerator = accelerator,
                enableShadersPrewarm = true
            )
        }

        val reason = buildString {
            append("tier=").append(tier)
            append(", ram=").append(t.totalRamMb).append("MB")
            append(", memClass=").append(t.memoryClassMb).append("MB")
            append(", cores=").append(t.cpuCores)
            append(", thermal=").append(t.thermalStatus)
            append(", vulkan=").append(report.features.hasVulkan)
        }

        optimizer?.applyConfig(config)
        return DeviceTuningDecision(tier = tier, optimizationConfig = config, reason = reason)
    }
}
