package com.projectdown.stack.ai

import com.projectdown.stack.adaptive.PreflightReport
import com.projectdown.stack.core.DownRuntimeFallbackGuard
import com.projectdown.stack.optimizer.LiteRtAcceleratorMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

sealed class AiStreamEvent {
    data class Started(
        val appId: String,
        val activeModelId: String,
        val accelerator: LiteRtAcceleratorMode,
        val sharedWithOtherApps: Boolean
    ) : AiStreamEvent()

    data class Token(val text: String) : AiStreamEvent()

    data class Completed(
        val appId: String,
        val activeModelId: String,
        val chunkCount: Int,
        val latencyMs: Long
    ) : AiStreamEvent()

    data class Rejected(val reason: String) : AiStreamEvent()
}

class DownAiSession(
    val appId: String,
    private val handle: SharedAiHandle,
    private val systemInstruction: String? = null
) : AutoCloseable {
    private val history = mutableListOf<String>()

    fun getHistory(): List<String> = history.toList()

    fun stream(
        prompt: String,
        config: AiInferenceConfig = AiInferenceConfig()
    ): Flow<AiStreamEvent> = flow {
        val startMs = System.currentTimeMillis()
        emit(
            AiStreamEvent.Started(
                appId = appId,
                activeModelId = handle.activeModelId,
                accelerator = handle.accelerator,
                sharedWithOtherApps = handle.coalescedFromExisting
            )
        )

        var chunkCount = 0
        val streamResult = DownRuntimeFallbackGuard.guardResult {
            handle.withExclusiveAccess { model ->
                model.streamText(prompt, config, systemInstruction).collect { token ->
                    chunkCount++
                    emit(AiStreamEvent.Token(token))
                }
            }
        }
        streamResult.onFailure { err ->
            emit(AiStreamEvent.Rejected(err.message ?: "LiteRT-LM inference failed safely"))
            return@flow
        }

        history += prompt
        emit(
            AiStreamEvent.Completed(
                appId = appId,
                activeModelId = handle.activeModelId,
                chunkCount = chunkCount,
                latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            )
        )
    }.flowOn(Dispatchers.Default)

    override fun close() {
        handle.close()
    }
}

class DownAiPipeline(private val pool: DownSharedAiPool) {

    fun openSession(
        appId: String,
        capability: AiCapability,
        preferredSpec: DownAiModelSpec,
        preflight: PreflightReport,
        sharingPolicy: AiSharingPolicy = AiSharingPolicy.SHARE_BY_CAPABILITY,
        systemInstruction: String? = null
    ): Result<DownAiSession> =
        pool.acquire(appId, capability, preferredSpec, preflight, sharingPolicy)
            .map { handle -> DownAiSession(appId, handle, systemInstruction) }

    fun streamOnce(
        appId: String,
        capability: AiCapability,
        preferredSpec: DownAiModelSpec,
        preflight: PreflightReport,
        prompt: String,
        config: AiInferenceConfig = AiInferenceConfig(),
        sharingPolicy: AiSharingPolicy = AiSharingPolicy.SHARE_BY_CAPABILITY,
        systemInstruction: String? = null
    ): Flow<AiStreamEvent> = flow {
        val handle = pool.acquire(appId, capability, preferredSpec, preflight, sharingPolicy)
            .getOrElse { err ->
                emit(AiStreamEvent.Rejected(err.message ?: "Model acquisition failed"))
                return@flow
            }
        DownAiSession(appId, handle, systemInstruction).use { session ->
            session.stream(prompt, config).collect { emit(it) }
        }
    }.catch { err ->
        emit(AiStreamEvent.Rejected(err.message ?: "Stream terminated safely"))
    }.flowOn(Dispatchers.Default)
}
