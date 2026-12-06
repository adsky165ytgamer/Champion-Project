package com.projectdown.stack.optimizer

import android.content.Context
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel

/**
 * Hardware-accelerated on-device ML runner backed by Google LiteRT 2.3.0 CompiledModel API.
 * Selects NPU/GPU/CPU accelerator from [OptimizationConfig] with automatic CPU fallback.
 */
class LiteRtAcceleratorEngine(private val context: Context) {

    fun loadModelFromAssets(
        assetPath: String,
        preferredMode: LiteRtAcceleratorMode
    ): Result<CompiledModel> {
        val orderedCandidates = when (preferredMode) {
            LiteRtAcceleratorMode.NPU -> listOf(Accelerator.NPU, Accelerator.GPU, Accelerator.CPU)
            LiteRtAcceleratorMode.GPU -> listOf(Accelerator.GPU, Accelerator.CPU)
            LiteRtAcceleratorMode.CPU -> listOf(Accelerator.CPU)
        }

        var lastError: Throwable? = null
        for (accelerator in orderedCandidates) {
            val attempt = runCatching {
                CompiledModel.create(
                    context.assets,
                    assetPath,
                    CompiledModel.Options(accelerator)
                )
            }
            if (attempt.isSuccess) return attempt
            lastError = attempt.exceptionOrNull()
        }
        return Result.failure(lastError ?: IllegalStateException("No LiteRT accelerator available"))
    }
}
