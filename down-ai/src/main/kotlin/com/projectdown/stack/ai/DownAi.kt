package com.projectdown.stack.ai

import android.content.Context
import com.projectdown.stack.adaptive.DeviceProfileEngine
import com.projectdown.stack.adaptive.PreflightReport
import com.projectdown.stack.adaptive.PreflightSystemScanner
import com.projectdown.stack.core.AiQuotaManager
import com.projectdown.stack.core.AiQuotaPolicy
import com.projectdown.stack.core.DownRuntimeFallbackGuard
import com.projectdown.stack.optimizer.DownOptimizer
import com.projectdown.stack.optimizer.LiteRtAcceleratorMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

@DslMarker
annotation class DownAiDsl

data class DownAiResponse(
    val text: String,
    val usedFallback: Boolean,
    val accelerator: LiteRtAcceleratorMode,
    val latencyMs: Long,
    val errorReason: String? = null
)

@DownAiDsl
class DownAiDeclaration internal constructor() {
    var appId: String = "down-ai-client"
    var modelId: String = "litertlm-default"
    var modelPath: String = ""
    var capability: AiCapability = AiCapability.TEXT_GENERATION
    var preferFastestUnit: Boolean = true
    var systemPrompt: String = ""
    var maxTokens: Int = 1024
    var temperature: Float = 0.7f
    var topK: Int = 40
    var topP: Float = 0.95f
    var minDeviceRamMb: Long = 2048L
    var dailyRequestLimit: Int = 250
    var requestsPerMinuteLimit: Int = 20
    internal var fallbackHandler: (suspend (prompt: String, reason: String) -> String)? = null

    fun fallback(handler: suspend (prompt: String, reason: String) -> String) {
        fallbackHandler = handler
    }
}

/**
 * Direct declarative client for the Down AI Stack.
 * Auto-wires Preflight, DeviceProfileEngine, DownOptimizer, AiQuotaManager,
 * DownRuntimeFallbackGuard, and native LiteRT-LM (GPU -> CPU fallback) with zero manual plumbing.
 */
class DownAiClient internal constructor(
    private val context: Context,
    private val declaration: DownAiDeclaration,
    private val optimizer: DownOptimizer,
    private val quotaManager: AiQuotaManager,
    private val pool: DownSharedAiPool,
    private val pipeline: DownAiPipeline
) : AutoCloseable {

    @Volatile
    private var cachedPreflight: PreflightReport? = null

    private fun resolvePreflight(): PreflightReport {
        cachedPreflight?.let { return it }
        val report = PreflightSystemScanner(context.applicationContext).scan()
        DeviceProfileEngine().classifyAndTune(report, optimizer)
        if (!declaration.preferFastestUnit) {
            optimizer.applyConfig(optimizer.config.value.copy(liteRtAccelerator = LiteRtAcceleratorMode.CPU))
        }
        cachedPreflight = report
        return report
    }

    private fun buildSpec(): DownAiModelSpec = DownAiModelSpec(
        modelId = declaration.modelId,
        modelPath = declaration.modelPath,
        capabilities = setOf(declaration.capability),
        maxTokens = declaration.maxTokens,
        maxTopK = declaration.topK,
        minDeviceRamMb = declaration.minDeviceRamMb
    )

    fun stream(prompt: String): Flow<AiStreamEvent> = flow {
        val preflight = resolvePreflight()
        val config = AiInferenceConfig(
            topK = declaration.topK,
            topP = declaration.topP,
            temperature = declaration.temperature
        )
        var emittedToken = false
        var rejectedReason: String? = null

        pipeline.streamOnce(
            appId = declaration.appId,
            capability = declaration.capability,
            preferredSpec = buildSpec(),
            preflight = preflight,
            prompt = prompt,
            config = config,
            systemInstruction = declaration.systemPrompt.ifBlank { null }
        ).collect { event ->
            when (event) {
                is AiStreamEvent.Token -> {
                    emittedToken = true
                    emit(event)
                }
                is AiStreamEvent.Rejected -> {
                    rejectedReason = event.reason
                    val fb = declaration.fallbackHandler
                    if (fb != null && !emittedToken) {
                        val fbText = DownRuntimeFallbackGuard.guardWithFallback(
                            fallback = { "Fallback unavailable: ${event.reason}" }
                        ) { fb(prompt, event.reason) }
                        emit(AiStreamEvent.Token(fbText))
                        emit(AiStreamEvent.Completed(declaration.appId, "fallback", 1, 1L))
                    } else {
                        emit(event)
                    }
                }
                else -> emit(event)
            }
        }
        if (!emittedToken && rejectedReason == null) {
            declaration.fallbackHandler?.let { fb ->
                val fbText = fb(prompt, "Empty model output")
                emit(AiStreamEvent.Token(fbText))
            }
        }
    }

    suspend fun ask(prompt: String): DownAiResponse {
        val start = System.currentTimeMillis()
        val sb = StringBuilder()
        var usedAcc = LiteRtAcceleratorMode.CPU
        var errReason: String? = null
        var usedFallback = false

        stream(prompt).collect { event ->
            when (event) {
                is AiStreamEvent.Started -> usedAcc = event.accelerator
                is AiStreamEvent.Token -> sb.append(event.text)
                is AiStreamEvent.Completed -> if (event.activeModelId == "fallback") usedFallback = true
                is AiStreamEvent.Rejected -> errReason = event.reason
            }
        }

        val text = sb.toString().trim()
        if (text.isEmpty()) {
            usedFallback = true
            val reason = errReason ?: "Model returned no output"
            val fbText = declaration.fallbackHandler?.invoke(prompt, reason) ?: reason
            return DownAiResponse(
                text = fbText,
                usedFallback = true,
                accelerator = usedAcc,
                latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
                errorReason = reason
            )
        }

        return DownAiResponse(
            text = text,
            usedFallback = usedFallback,
            accelerator = usedAcc,
            latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
            errorReason = errReason
        )
    }

    override fun close() {
        pool.shutdown()
    }
}

/**
 * Top-level declarative entry point for the Project Down AI Stack.
 *
 * Example:
 * ```kotlin
 * val ai = DownAi.declare(context) {
 *     modelPath = "/data/user/0/.../files/models/gemma-3-270m-it-int8.litertlm"
 *     preferFastestUnit = true
 *     systemPrompt = "You are a concise health coach."
 *     fallback { prompt, reason -> "Offline insight ($reason)" }
 * }
 * val answer = ai.ask("How is my hydration?")
 * ```
 */
object DownAi {

    fun declare(
        context: Context,
        optimizer: DownOptimizer? = null,
        block: DownAiDeclaration.() -> Unit
    ): DownAiClient {
        val appCtx = context.applicationContext
        val decl = DownAiDeclaration().apply(block)
        val opt = optimizer ?: DownOptimizer(appCtx)
        val quota = AiQuotaManager(
            appCtx,
            AiQuotaPolicy(
                maxRequestsPerMinute = decl.requestsPerMinuteLimit,
                maxRequestsPerDay = decl.dailyRequestLimit
            )
        )
        val pool = DownSharedAiPool(appCtx, opt, quota)
        val pipeline = DownAiPipeline(pool)
        return DownAiClient(appCtx, decl, opt, quota, pool, pipeline)
    }

    suspend fun quickAsk(
        context: Context,
        modelPath: String,
        prompt: String,
        systemPrompt: String = "",
        fallbackText: String = "On-device AI unavailable; using safe fallback."
    ): DownAiResponse {
        val client = declare(context) {
            this.modelPath = modelPath
            this.systemPrompt = systemPrompt
            fallback { _, _ -> fallbackText }
        }
        return client.use { it.ask(prompt) }
    }
}
