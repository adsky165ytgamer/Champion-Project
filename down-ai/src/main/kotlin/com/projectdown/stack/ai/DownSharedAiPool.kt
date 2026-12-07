package com.projectdown.stack.ai

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import com.google.mediapipe.tasks.genai.llminference.ProgressListener
import com.projectdown.stack.adaptive.PreflightReport
import com.projectdown.stack.optimizer.DownOptimizer
import com.projectdown.stack.optimizer.LiteRtAcceleratorMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

interface ManagedAiModel : AutoCloseable {
    val spec: DownAiModelSpec
    val accelerator: LiteRtAcceleratorMode
    fun streamText(prompt: String, config: AiInferenceConfig = AiInferenceConfig()): Flow<String>
}

/**
 * Production on-device LLM execution layer backed by MediaPipe [LlmInference] and
 * [LlmInferenceSession]. The heavy [LlmInference] weights live once in [DownSharedAiPool],
 * while each query opens an isolated [LlmInferenceSession] with real token streaming.
 */
internal class MediaPipeManagedModel(
    override val spec: DownAiModelSpec,
    override val accelerator: LiteRtAcceleratorMode,
    private val llmInference: LlmInference
) : ManagedAiModel {

    override fun streamText(prompt: String, config: AiInferenceConfig): Flow<String> = callbackFlow {
        val sessionOptions = LlmInferenceSession.LlmInferenceSessionOptions.builder()
            .setTopK(config.topK.coerceAtMost(spec.maxTopK))
            .setTopP(config.topP)
            .setTemperature(config.temperature)
            .build()

        val session = LlmInferenceSession.createFromOptions(llmInference, sessionOptions)
        try {
            session.addQueryChunk(prompt)

            val listener = ProgressListener<String> { partialResult, done ->
                if (partialResult.isNotEmpty()) {
                    trySend(partialResult)
                }
                if (done) {
                    close()
                }
            }

            val future = session.generateResponseAsync(listener)
            future.addListener(
                {
                    runCatching { future.get() }.onFailure { err -> close(err) }
                },
                callbackExecutor
            )
        } catch (t: Throwable) {
            runCatching { session.close() }
            close(t)
        }

        awaitClose {
            runCatching { session.cancelGenerateResponseAsync() }
            runCatching { session.close() }
        }
    }

    override fun close() {
        llmInference.close()
    }

    companion object {
        private val callbackExecutor = Executors.newCachedThreadPool()

        fun load(
            context: Context,
            spec: DownAiModelSpec,
            mode: LiteRtAcceleratorMode
        ): Result<ManagedAiModel> = runCatching {
            val file = File(spec.modelPath)
            if (!file.exists() || !file.isFile || file.length() <= 0L) {
                throw FileNotFoundException("Model file not found on disk: ${spec.modelPath}")
            }
            val backend = when (mode) {
                LiteRtAcceleratorMode.CPU -> LlmInference.Backend.CPU
                LiteRtAcceleratorMode.GPU,
                LiteRtAcceleratorMode.NPU -> LlmInference.Backend.GPU
            }
            val options = LlmInference.LlmInferenceOptions.builder()
                .setModelPath(file.absolutePath)
                .setMaxTokens(spec.maxTokens)
                .setMaxTopK(spec.maxTopK)
                .setPreferredBackend(backend)
                .build()
            val engine = LlmInference.createFromOptions(context.applicationContext, options)
            MediaPipeManagedModel(spec, mode, engine)
        }
    }
}

data class SharedModelSnapshot(
    val modelId: String,
    val capabilities: Set<AiCapability>,
    val accelerator: LiteRtAcceleratorMode,
    val refCount: Int,
    val activeApps: Set<String>
)

class SharedAiHandle internal constructor(
    val appId: String,
    val requestedCapability: AiCapability,
    val coalescedFromExisting: Boolean,
    internal val model: ManagedAiModel,
    internal val mutex: Mutex,
    private val pool: DownSharedAiPool
) : AutoCloseable {
    val activeModelId: String get() = model.spec.modelId
    val accelerator: LiteRtAcceleratorMode get() = model.accelerator

    @Volatile
    private var released = false

    suspend fun <T> withExclusiveAccess(block: suspend (ManagedAiModel) -> T): T {
        check(!released) { "SharedAiHandle for '${model.spec.modelId}' (app=$appId) was already released" }
        return mutex.withLock { block(model) }
    }

    override fun close() {
        if (!released) {
            released = true
            pool.release(this)
        }
    }
}

/**
 * Reference-counted, capability-coalescing on-device AI pool backed by MediaPipe [LlmInference].
 */
class DownSharedAiPool(
    context: Context,
    private val optimizer: DownOptimizer,
    private val modelLoader: (DownAiModelSpec, LiteRtAcceleratorMode) -> Result<ManagedAiModel> =
        { spec, mode -> MediaPipeManagedModel.load(context.applicationContext, spec, mode) }
) {
    private data class PoolEntry(
        val key: String,
        val model: ManagedAiModel,
        val isPrivate: Boolean,
        val mutex: Mutex = Mutex(),
        var refCount: Int = 0,
        val activeApps: MutableSet<String> = mutableSetOf()
    )

    private val entries = ConcurrentHashMap<String, PoolEntry>()
    private val poolLock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        scope.launch {
            optimizer.resourcePressure.collect { pressure ->
                if (pressure.shouldEvictIdleAssets) {
                    evictUnused()
                }
            }
        }
    }

    fun acquire(
        appId: String,
        capability: AiCapability,
        preferredSpec: DownAiModelSpec,
        preflight: PreflightReport,
        sharingPolicy: AiSharingPolicy = AiSharingPolicy.SHARE_BY_CAPABILITY
    ): Result<SharedAiHandle> = synchronized(poolLock) {
        if (optimizer.resourcePressure.value.shouldEvictIdleAssets) {
            evictUnused()
        }

        if (sharingPolicy == AiSharingPolicy.SHARE_BY_CAPABILITY) {
            val reusable = entries.values.firstOrNull { entry ->
                !entry.isPrivate && capability in entry.model.spec.capabilities
            }
            if (reusable != null) {
                reusable.refCount += 1
                reusable.activeApps += appId
                return@synchronized Result.success(
                    SharedAiHandle(
                        appId = appId,
                        requestedCapability = capability,
                        coalescedFromExisting = reusable.model.spec.modelId != preferredSpec.modelId,
                        model = reusable.model,
                        mutex = reusable.mutex,
                        pool = this
                    )
                )
            }
        }

        val deviceRamMb = preflight.telemetry.totalRamMb
        if (deviceRamMb > 0L && deviceRamMb < preferredSpec.minDeviceRamMb) {
            return@synchronized Result.failure(
                IllegalStateException(
                    "Insufficient RAM for '${preferredSpec.modelId}': requires ${preferredSpec.minDeviceRamMb} MB, device has $deviceRamMb MB"
                )
            )
        }

        val mode = optimizer.config.value.liteRtAccelerator
        val key = when (sharingPolicy) {
            AiSharingPolicy.ISOLATED_PRIVATE -> "private:${appId}:${preferredSpec.modelId}@$mode:${System.nanoTime()}"
            AiSharingPolicy.SHARE_BY_CAPABILITY,
            AiSharingPolicy.PIN_EXACT_MODEL -> "${preferredSpec.modelId}@$mode"
        }

        val entry = entries[key] ?: run {
            val loaded = modelLoader(preferredSpec, mode).getOrElse { return@synchronized Result.failure(it) }
            PoolEntry(
                key = key,
                model = loaded,
                isPrivate = sharingPolicy == AiSharingPolicy.ISOLATED_PRIVATE
            ).also { entries[key] = it }
        }

        entry.refCount += 1
        entry.activeApps += appId
        Result.success(
            SharedAiHandle(
                appId = appId,
                requestedCapability = capability,
                coalescedFromExisting = false,
                model = entry.model,
                mutex = entry.mutex,
                pool = this
            )
        )
    }

    internal fun release(handle: SharedAiHandle) = synchronized(poolLock) {
        val entry = entries.values.firstOrNull { it.model === handle.model } ?: return
        entry.refCount = (entry.refCount - 1).coerceAtLeast(0)
        entry.activeApps.remove(handle.appId)
        if (entry.refCount == 0) {
            entries.remove(entry.key)
            runCatching { entry.model.close() }
        }
    }

    fun evictUnused() = synchronized(poolLock) {
        val toRemove = entries.filterValues { it.refCount <= 0 }.keys.toList()
        for (key in toRemove) {
            entries.remove(key)?.let { runCatching { it.model.close() } }
        }
    }

    fun snapshot(): List<SharedModelSnapshot> = synchronized(poolLock) {
        entries.values.map {
            SharedModelSnapshot(
                modelId = it.model.spec.modelId,
                capabilities = it.model.spec.capabilities,
                accelerator = it.model.accelerator,
                refCount = it.refCount,
                activeApps = it.activeApps.toSet()
            )
        }
    }

    fun shutdown() = synchronized(poolLock) {
        entries.values.forEach { runCatching { it.model.close() } }
        entries.clear()
    }
}
