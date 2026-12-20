package com.projectdown.stack.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Model routing configuration for cloud AI orchestration with split-timeout fallback.
 */
data class DownAiModelConfig(
    val primaryModel: String,
    val fallbackModel: String,
    val primaryTimeoutMs: Long = 10_000L,
    val fallbackTimeoutMs: Long = 12_000L
)

data class DownAiRequest(
    val prompt: String,
    val systemPrompt: String = "",
    val expectJson: Boolean = false
)

sealed interface DownAiCallOutcome<out T> {
    data class Success<T>(
        val value: T,
        val modelUsed: String,
        val latencyMs: Long
    ) : DownAiCallOutcome<T>

    data class Fallback<T>(
        val value: T,
        val primaryError: String,
        val modelUsed: String,
        val latencyMs: Long
    ) : DownAiCallOutcome<T>

    data class Error(
        val reason: String,
        val transient: Boolean,
        val primaryError: String? = null
    ) : DownAiCallOutcome<Nothing>
}

/**
 * Host-supplied cloud AI transport (e.g., Firebase AI Logic / Gemini) kept strictly outside
 * `:down-ai` so Project Down never embeds credentials or vendor-specific setup.
 */
interface DownAiTransport {
    suspend fun generate(modelName: String, request: DownAiRequest): String
}

/**
 * Orchestrates primary -> fallback model calls with split timeouts, transient error classification,
 * cancellation safety, and optional structured JSON extraction/decoding.
 */
class DownCloudAiOrchestrator(
    private val transport: DownAiTransport,
    private val config: DownAiModelConfig
) {
    suspend fun execute(request: DownAiRequest): DownAiCallOutcome<String> {
        val startedAt = System.currentTimeMillis()
        val primaryAttempt = runAttempt(config.primaryModel, request, config.primaryTimeoutMs)
        primaryAttempt.text?.let { text ->
            return DownAiCallOutcome.Success(
                value = text,
                modelUsed = config.primaryModel,
                latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
            )
        }

        val primaryErr = primaryAttempt.error ?: "Primary model failed"
        if (!primaryAttempt.transient) {
            return DownAiCallOutcome.Error(
                reason = primaryErr,
                transient = false,
                primaryError = primaryErr
            )
        }

        val fallbackAttempt = runAttempt(config.fallbackModel, request, config.fallbackTimeoutMs)
        fallbackAttempt.text?.let { text ->
            return DownAiCallOutcome.Fallback(
                value = text,
                primaryError = primaryErr,
                modelUsed = config.fallbackModel,
                latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
            )
        }

        return DownAiCallOutcome.Error(
            reason = fallbackAttempt.error ?: primaryErr,
            transient = fallbackAttempt.transient,
            primaryError = primaryErr
        )
    }

    suspend fun <T> executeStructured(
        request: DownAiRequest,
        parser: (rawJson: String) -> T?
    ): DownAiCallOutcome<T> {
        val jsonRequest = request.copy(expectJson = true)
        return when (val outcome = execute(jsonRequest)) {
            is DownAiCallOutcome.Success -> {
                val parsed = parser(extractJsonObject(outcome.value))
                if (parsed != null) {
                    DownAiCallOutcome.Success(parsed, outcome.modelUsed, outcome.latencyMs)
                } else {
                    DownAiCallOutcome.Error("Malformed structured JSON response", transient = false)
                }
            }
            is DownAiCallOutcome.Fallback -> {
                val parsed = parser(extractJsonObject(outcome.value))
                if (parsed != null) {
                    DownAiCallOutcome.Fallback(parsed, outcome.primaryError, outcome.modelUsed, outcome.latencyMs)
                } else {
                    DownAiCallOutcome.Error(
                        reason = "Malformed structured JSON response from fallback model",
                        transient = false,
                        primaryError = outcome.primaryError
                    )
                }
            }
            is DownAiCallOutcome.Error -> outcome
        }
    }

    private data class AttemptResult(
        val text: String? = null,
        val error: String? = null,
        val transient: Boolean = true
    )

    private suspend fun runAttempt(
        modelName: String,
        request: DownAiRequest,
        timeoutMs: Long
    ): AttemptResult {
        return try {
            val result = withTimeoutOrNull(timeoutMs) {
                transport.generate(modelName, request).trim()
            }
            when {
                result == null -> AttemptResult(error = "Timed out after ${timeoutMs}ms ($modelName)", transient = true)
                result.isEmpty() -> AttemptResult(error = "Empty output from $modelName", transient = true)
                else -> AttemptResult(text = result)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val msg = t.message?.trim().orEmpty().ifEmpty { t::class.simpleName ?: "Unknown error" }
            AttemptResult(error = msg, transient = isTransientError(msg))
        }
    }

    companion object {
        fun isTransientError(message: String): Boolean {
            val lower = message.lowercase()
            return listOf(
                "timeout", "timed out", "unavailable", "deadline", "503", "502", "504",
                "429", "quota", "rate limit", "overloaded", "network", "connection",
                "resource_exhausted", "internal"
            ).any { it in lower }
        }

        fun extractJsonObject(raw: String): String {
            val trimmed = raw.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            return if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
        }
    }
}
