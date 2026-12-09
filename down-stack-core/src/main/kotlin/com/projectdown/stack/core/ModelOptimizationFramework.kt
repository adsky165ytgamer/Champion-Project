package com.projectdown.stack.core

import android.os.PowerManager

enum class QuantizationProfile {
    INT4,
    INT8,
    FP16
}

data class ModelExecutionPlan(
    val preferredFormat: String = ".litertlm",
    val quantization: QuantizationProfile = QuantizationProfile.INT4,
    val contextWindowTokens: Int = 1024,
    val maxTopK: Int = 40,
    val cpuThreads: Int = 4,
    val enableDiskCache: Boolean = true,
    val preferFastestAccelerator: Boolean = true,
    val allowGpu: Boolean = true,
    val rationale: String = ""
)

/**
 * Part 1 Model Optimization Base Framework.
 * Computes safe quantization, context window, thread-count, and accelerator hints
 * from device RAM, CPU cores, and thermal state before loading any native model.
 */
object ModelOptimizationFramework {

    fun buildPlan(
        totalRamMb: Long,
        availableRamMb: Long,
        isLowRamDevice: Boolean,
        thermalStatus: Int = PowerManager.THERMAL_STATUS_NONE,
        cpuCores: Int = Runtime.getRuntime().availableProcessors(),
        modelFileSizeMb: Long = 300L
    ): ModelExecutionPlan {
        val highThermal = thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
        val tightMemory = isLowRamDevice || availableRamMb in 1L..768L || totalRamMb in 1L..3584L

        val quantization = when {
            isLowRamDevice || totalRamMb <= 4096L -> QuantizationProfile.INT4
            totalRamMb >= 8192L && modelFileSizeMb <= 1024L -> QuantizationProfile.INT8
            else -> QuantizationProfile.INT4
        }

        val contextTokens = when {
            tightMemory || highThermal -> 512
            totalRamMb >= 8192L && availableRamMb >= 1800L -> 2048
            else -> 1024
        }

        val threads = when {
            highThermal -> (cpuCores / 2).coerceIn(2, 4)
            isLowRamDevice -> 2
            else -> (cpuCores - 2).coerceIn(2, 6)
        }

        val allowGpu = !isLowRamDevice &&
            !highThermal &&
            totalRamMb >= 3072L &&
            (availableRamMb <= 0L || availableRamMb >= 512L)

        val reasons = buildList {
            add("quant=${quantization.name}")
            add("ctx=$contextTokens")
            add("threads=$threads")
            if (!allowGpu) add("gpuDisabled(tightRamOrThermal)")
        }

        return ModelExecutionPlan(
            preferredFormat = ".litertlm",
            quantization = quantization,
            contextWindowTokens = contextTokens,
            maxTopK = if (tightMemory) 20 else 40,
            cpuThreads = threads,
            enableDiskCache = !isLowRamDevice,
            preferFastestAccelerator = allowGpu,
            allowGpu = allowGpu,
            rationale = reasons.joinToString(", ")
        )
    }
}
