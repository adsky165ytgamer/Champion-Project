package com.projectdown.stack.ai

import com.projectdown.stack.adaptive.PreflightReport
import com.projectdown.stack.optimizer.LiteRtAcceleratorMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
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
    private val handle: SharedAiHandle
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
        handle.withExclusiveAccess { model ->
            model.streamText(prompt, config).collect { token ->
                chunkCount++
                emit(AiStreamEvent.Token(token))
            }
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
        sharingPolicy: AiSharingPolicy = AiSharingPolicy.SHARE_BY_CAPABILITY
    ): Result<DownAiSession> =
        pool.acquire(appId, capability, preferredSpec, preflight, sharingPolicy)
            .map { handle -> DownAiSession(appId, handle) }

    fun streamOnce(
        appId: String,
        capability: AiCapability,
        preferredSpec: DownAiModelSpec,
        preflight: PreflightReport,
        prompt: String,
        config: AiInferenceConfig = AiInferenceConfig(),
        sharingPolicy: AiSharingPolicy = AiSharingPolicy.SHARE_BY_CAPABILITY
    ): Flow<AiStreamEvent> = flow {
        val handle = pool.acquire(appId, capability, preferredSpec, preflight, sharingPolicy)
            .getOrElse { err ->
                emit(AiStreamEvent.Rejected(err.message ?: "Model acquisition failed"))
                return@flow
            }
        DownAiSession(appId, handle).use { session ->
            session.stream(prompt, config).collect { emit(it) }
        }
    }.flowOn(Dispatchers.Default)
}
