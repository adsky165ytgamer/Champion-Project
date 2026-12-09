package com.projectdown.stack.core

import java.io.File
import java.io.RandomAccessFile

enum class ModelFormatCompatibility {
    LITERT_LM,
    TFLITE,
    LEGACY_TASK,
    CORRUPT_OR_TEXT,
    UNKNOWN
}

data class ModelValidationResult(
    val isCompatible: Boolean,
    val format: ModelFormatCompatibility,
    val fileSizeBytes: Long,
    val reason: String
)

/**
 * Part 1 Runtime Fallback Guard.
 * Validates model binaries before native JNI/Engine initialization and wraps
 * risky native calls so incompatible files, missing `.so` libraries, or
 * driver failures degrade gracefully without crashing the host app.
 */
object DownRuntimeFallbackGuard {

    private const val MIN_VALID_MODEL_BYTES = 1024L * 1024L // 1 MB sanity floor

    fun validateLiteRtLmModel(modelPath: String): ModelValidationResult = runCatching {
        val file = File(modelPath)
        if (!file.exists() || !file.isFile) {
            return ModelValidationResult(
                isCompatible = false,
                format = ModelFormatCompatibility.UNKNOWN,
                fileSizeBytes = 0L,
                reason = "Model file does not exist: ${file.name}"
            )
        }
        val size = file.length()
        if (size < MIN_VALID_MODEL_BYTES) {
            return ModelValidationResult(
                isCompatible = false,
                format = ModelFormatCompatibility.CORRUPT_OR_TEXT,
                fileSizeBytes = size,
                reason = "Model file '${file.name}' is too small ($size bytes) or incomplete."
            )
        }

        val header = ByteArray(16)
        RandomAccessFile(file, "r").use { raf ->
            raf.read(header)
        }
        val asciiHeader = String(header, Charsets.US_ASCII)
        if (asciiHeader.startsWith("<!DOC", ignoreCase = true) ||
            asciiHeader.startsWith("<html", ignoreCase = true) ||
            asciiHeader.startsWith("{")
        ) {
            return ModelValidationResult(
                isCompatible = false,
                format = ModelFormatCompatibility.CORRUPT_OR_TEXT,
                fileSizeBytes = size,
                reason = "File '${file.name}' looks like HTML/JSON error text instead of a binary model."
            )
        }

        val ext = file.extension.lowercase()
        when (ext) {
            "litertlm" -> ModelValidationResult(
                isCompatible = true,
                format = ModelFormatCompatibility.LITERT_LM,
                fileSizeBytes = size,
                reason = "Valid LiteRT-LM (.litertlm) binary"
            )
            "tflite" -> ModelValidationResult(
                isCompatible = false,
                format = ModelFormatCompatibility.TFLITE,
                fileSizeBytes = size,
                reason = "'${file.name}' is a .tflite graph; LiteRT-LM requires a .litertlm bundle."
            )
            "task", "bin" -> ModelValidationResult(
                isCompatible = false,
                format = ModelFormatCompatibility.LEGACY_TASK,
                fileSizeBytes = size,
                reason = "'${file.name}' uses legacy .$ext format; LiteRT-LM requires a .litertlm model."
            )
            else -> ModelValidationResult(
                isCompatible = false,
                format = ModelFormatCompatibility.UNKNOWN,
                fileSizeBytes = size,
                reason = "Unsupported model format '.${ext.ifBlank { "none" }}'. Expected .litertlm."
            )
        }
    }.getOrElse { err ->
        ModelValidationResult(
            isCompatible = false,
            format = ModelFormatCompatibility.UNKNOWN,
            fileSizeBytes = 0L,
            reason = "Unable to inspect model file: ${err.message ?: err::class.java.simpleName}"
        )
    }

    inline fun <T> guardResult(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (t: Throwable) {
        Result.failure(t)
    }

    inline fun <T> guardWithFallback(fallback: (Throwable) -> T, block: () -> T): T = try {
        block()
    } catch (t: Throwable) {
        fallback(t)
    }
}
