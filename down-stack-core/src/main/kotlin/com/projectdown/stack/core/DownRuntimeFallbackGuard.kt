package com.projectdown.stack.core

import java.io.File
import kotlinx.coroutines.CancellationException

data class LiteRtLmValidationResult(
    val isCompatible: Boolean,
    val reason: String
)

/**
 * Runtime safety guard for Project Down on-device AI and fallback execution.
 */
object DownRuntimeFallbackGuard {

    suspend inline fun <T> guardWithFallback(
        fallback: () -> T,
        block: suspend () -> T
    ): T {
        return try {
            block()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            fallback()
        }
    }

    fun validateLiteRtLmModel(modelPath: String): LiteRtLmValidationResult {
        if (modelPath.isBlank()) {
            return LiteRtLmValidationResult(
                isCompatible = false,
                reason = "Model path is empty."
            )
        }
        val file = File(modelPath)
        if (!file.exists() || !file.isFile) {
            return LiteRtLmValidationResult(
                isCompatible = false,
                reason = "LiteRT-LM model file not found at $modelPath."
            )
        }
        if (!file.canRead() || file.length() <= 0L) {
            return LiteRtLmValidationResult(
                isCompatible = false,
                reason = "LiteRT-LM model file is unreadable or empty."
            )
        }
        if (!file.name.endsWith(".litertlm", ignoreCase = true)) {
            return LiteRtLmValidationResult(
                isCompatible = false,
                reason = "Unsupported model format: expected a .litertlm file."
            )
        }
        return LiteRtLmValidationResult(
            isCompatible = true,
            reason = "LiteRT-LM model validated."
        )
    }
}
