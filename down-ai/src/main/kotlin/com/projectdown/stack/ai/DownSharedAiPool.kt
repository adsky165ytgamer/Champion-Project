package com.projectdown.stack.ai

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.SamplerConfig
import com.projectdown.stack.adaptive.PreflightReport
import com.projectdown.stack.core.AiQuotaManager
import com.projectdown.stack.core.DownRuntimeFallbackGuard
import com.projectdown.stack.core.ModelOptimizationFramework
import com.projectdown.stack.optimizer.DownOptimizer
import com.projectdown.stack.optimizer.LiteRtAcceleratorMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

interface ManagedAiModel : AutoCloseable {
    val spec: DownAiModelSpec
    val accelerator: LiteRtAcceleratorMode
    fun streamText(
        prompt: String,
        config: AiInferenceConfig = AiInferenceConfig(),
        systemInstruction: String? = null
    ): Flow<String>
}

/**
 * Native Android LiteRT-LM execution layer (`com.google.ai.edge.litertlm.Engine`).
 *
 * - Runs on the fastest safe unit (`Backend.GPU()` -> `Backend.CPU()` automatic fallback).
 * - Owns [Engine] and [Conversation] on a single-thread dispatcher per LiteRT-LM mandate.
 * - Never calls `close()` if `initialize()` threw, and guards every native call via
 *   [DownRuntimeFallbackGuard] so incompatible models or GPU driver errors never crash the app.
 */
internal class LiteRtLmManagedModel(
    override val spec: DownAiModelSpec,
    override val accelerator: LiteRtAcceleratorMode,
    private val engine: Engine
) : ManagedAiModel {

    override fun streamText(
        prompt: String,
        config: AiInferenceConfig,
        systemInstruction: String?
    ): Flow<String> = flow {
        var conversation: Conversation? = null
        try {
            conversation = withContext(ENGINE_DISPATCHER) {
                val convConfig = ConversationConfig(
                    systemInstruction = systemInstruction?.takeIf { it.isNotBlank() }?.let { Contents.of(it) },
                    samplerConfig = SamplerConfig(
                        topK = config.topK.coerceAtMost(spec.maxTopK),
                        topP = config.topP.toDouble(),
                        temperature = config.temperature.toDouble()
                    )
                )
                engine.createConversation(convConfig)
            }
            conversation.sendMessageAsync(prompt)
                .catch { err -> throw err }
                .collect { msg ->
                    val chunk = msg.toString()
                    if (chunk.isNotEmpty()) {
                        emit(chunk)
                    }
                }
        } finally {
            conversation?.let { active ->
                withContext(ENGINE_DISPATCHER) {
                    runCatching { active.close() }
                }
            }
        }
    }.flowOn(ENGINE_DISPATCHER)

    override fun close() {
        runCatching { engine.close() }
    }

    companion object {
        private val ENGINE_EXECUTOR = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "litertlm-owner").apply { isDaemon = true }
        }
        val ENGINE_DISPATCHER = ENGINE_EXECUTOR.asCoroutineDispatcher()

        fun load(
            context: Context,
            spec: DownAiModelSpec,
            mode: LiteRtAcceleratorMode,
            maxTokensOverride: Int? = null,
            enableDiskCache: Boolean = true
        ): Result<ManagedAiModel> = DownRuntimeFallbackGuard.guardResult {
            val validation = DownRuntimeFallbackGuard.validateLiteRtLmModel(spec.modelPath)
            if (!validation.isCompatible) {
                throw IllegalArgumentException(validation.reason)
            }

            val file = File(spec.modelPath)
            val appCtx = context.applicationContext
            val cacheDirPath = if (enableDiskCache) {
                File(appCtx.cacheDir, "litertlm_cache").apply { mkdirs() }.absolutePath
            } else {
                null
            }

            runCatching { Engine.setNativeMinLogSeverity(LogSeverity.ERROR) }

            val preferredBackends: List<Pair<Backend, LiteRtAcceleratorMode>> = when (mode) {
                LiteRtAcceleratorMode.CPU -> listOf(Backend.CPU() to LiteRtAcceleratorMode.CPU)
                LiteRtAcceleratorMode.GPU,
                LiteRtAcceleratorMode.NPU -> listOf(
                    Backend.GPU() to LiteRtAcceleratorMode.GPU,
                    Backend.CPU() to LiteRtAcceleratorMode.CPU
                )
            }

            val resolvedMaxTokens = (maxTokensOverride ?: spec.maxTokens).coerceIn(256, 4096)
            var lastError: Throwable? = null

            for ((backend, resolvedMode) in preferredBackends) {
                val attempt = DownRuntimeFallbackGuard.guardResult {
                    val engineConfig = EngineConfig(
                        modelPath = file.absolutePath,
                        backend = backend,
                        maxNumTokens = resolvedMaxTokens,
                        cacheDir = cacheDirPath
                    )
                    val engine = Engine(engineConfig)
                    try {
                        engine.initialize()
                    } catch (t: Throwable) {
                        // Mandate: never call close() on an engine whose initialize() threw
                        throw t
                    }
                    LiteRtLmManagedModel(spec.copy(maxTokens = resolvedMaxTokens), resolvedMode, engine)
                }
                if (attempt.isSuccess) return attempt
                lastError = attempt.exceptionOrNull()
            }
            throw (lastError ?: IllegalStateException("Failed to initialize LiteRT-LM Engine"))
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
 * Reference-counted, capability-coalescing on-device AI pool backed by native LiteRT-LM.
 * Enforces Part 1 [AiQuotaManager], [ModelOptimizationFramework], [DownRuntimeFallbackGuard],
 * and Part 2 [DownOptimizer] memory pressure restrictions.
 */
class DownSharedAiPool(
    context: Context,
    private val optimizer: DownOptimizer,
    private val quotaManager: AiQuotaManager = AiQuotaManager(context.applicationContext),
    private val modelLoader: (DownAiModelSpec, LiteRtAcceleratorMode) -> Result<ManagedAiModel> =
        { spec, mode -> LiteRtLmManagedModel.load(context.applicationContext, spec, mode) }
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
        val pressure = optimizer.refreshMemoryPressure()
        if (pressure.shouldEvictIdleAssets) {
            evictUnused()
        }

        val quotaDecision = quotaManager.checkAndConsume(appId, preferredSpec.maxTokens / 2)
        if (!quotaDecision.allowed) {
            return@synchronized Result.failure(
                IllegalStateException(quotaDecision.reason ?: "AI quota limit reached")
            )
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

        if (pressure.shouldBlockNewModelLoads) {
            return@synchronized Result.failure(
                IllegalStateException(
                    "Memory pressure is ${pressure.level} (${pressure.availableRamMb} MB free); blocking heavy AI load to keep app stable."
                )
            )
        }

        val deviceRamMb = preflight.telemetry.totalRamMb
        if (deviceRamMb > 0L && deviceRamMb < preferredSpec.minDeviceRamMb) {
            return@synchronized Result.failure(
                IllegalStateException(
                    "Insufficient RAM for '${preferredSpec.modelId}': requires ${preferredSpec.minDeviceRamMb} MB, device has $deviceRamMb MB"
                )
            )
        }

        val optPlan = ModelOptimizationFramework.buildPlan(
            totalRamMb = preflight.telemetry.totalRamMb,
            availableRamMb = pressure.availableRamMb,
            isLowRamDevice = preflight.telemetry.isLowRamDevice,
            thermalStatus = preflight.telemetry.thermalStatus,
            cpuCores = preflight.telemetry.cpuCores
        )

        val configuredMode = optimizer.config.value.liteRtAccelerator
        val effectiveMode = if (pressure.shouldDowngradeGpuToCpu || !optPlan.allowGpu) {
            LiteRtAcceleratorMode.CPU
        } else {
            configuredMode
        }

        val tunedSpec = preferredSpec.copy(
            maxTokens = minOf(preferredSpec.maxTokens, optPlan.contextWindowTokens, optimizer.config.value.maxModelContextTokens),
            maxTopK = minOf(preferredSpec.maxTopK, optPlan.maxTopK)
        )

        val key = when (sharingPolicy) {
            AiSharingPolicy.ISOLATED_PRIVATE -> "private:${appId}:${tunedSpec.modelId}@$effectiveMode:${System.nanoTime()}"
            AiSharingPolicy.SHARE_BY_CAPABILITY,
            AiSharingPolicy.PIN_EXACT_MODEL -> "${tunedSpec.modelId}@$effectiveMode"
        }

        val entry = entries[key] ?: run {
            val loaded = modelLoader(tunedSpec, effectiveMode).getOrElse {
                return@synchronized Result.failure(it)
            }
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
