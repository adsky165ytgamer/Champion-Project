package com.projectdown.stack.ai

import android.os.PowerManager
import com.projectdown.stack.adaptive.DeviceTier
import com.projectdown.stack.adaptive.DeviceTuningDecision
import com.projectdown.stack.adaptive.PreflightReport
import com.projectdown.stack.optimizer.LiteRtAcceleratorMode

data class AiPreflightStatus(
    val isUniversalOnDeviceReady: Boolean,
    val selectedAccelerator: LiteRtAcceleratorMode,
    val maxRecommendedModelRamMb: Int,
    val sharedModelsLoaded: Int,
    val totalActiveHandles: Int,
    val advisoryMessage: String
)

/**
 * Evaluates device hardware (without assuming flagship AICore) and reports
 * how many shared on-device models can safely run on the current device tier.
 */
class DownAiPreflight {

    fun inspect(
        report: PreflightReport,
        decision: DeviceTuningDecision,
        pool: DownSharedAiPool
    ): AiPreflightStatus {
        val snapshots = pool.snapshot()
        val thermalThrottled = report.telemetry.thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE

        val maxRamMb = when {
            thermalThrottled -> 64
            decision.tier == DeviceTier.LOW -> 96
            decision.tier == DeviceTier.MID -> 256
            else -> 512
        }

        val ready = !thermalThrottled
        val message = when {
            thermalThrottled -> "Thermal throttling active; run quantized CPU models only and avoid concurrent loads."
            decision.tier == DeviceTier.LOW -> "Low-RAM device; use shared quantized models <= ${maxRamMb}MB on CPU."
            else -> "Universal LiteRT ready (${decision.optimizationConfig.liteRtAccelerator}); shared pool budget ${maxRamMb}MB."
        }

        return AiPreflightStatus(
            isUniversalOnDeviceReady = ready,
            selectedAccelerator = decision.optimizationConfig.liteRtAccelerator,
            maxRecommendedModelRamMb = maxRamMb,
            sharedModelsLoaded = snapshots.size,
            totalActiveHandles = snapshots.sumOf { it.refCount },
            advisoryMessage = message
        )
    }
}
