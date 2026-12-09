package com.projectdown.stack.ai

import android.content.ComponentCallbacks2
import android.os.PowerManager
import com.projectdown.stack.adaptive.HardwareTelemetry
import com.projectdown.stack.adaptive.PreflightReport
import com.projectdown.stack.adaptive.SystemFeaturesReport
import com.projectdown.stack.optimizer.DownOptimizer
import com.projectdown.stack.optimizer.LiteRtAcceleratorMode
import com.projectdown.stack.core.PlayServicesStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownAiTest {

    private class FakeManagedModel(
        override val spec: DownAiModelSpec,
        override val accelerator: LiteRtAcceleratorMode
        ) : ManagedAiModel {
        var closed = false
        override fun streamText(prompt: String, config: AiInferenceConfig, systemInstruction: String?): Flow<String> =
            flowOf("tok1:", prompt)
        override fun close() {
            closed = true
        }
    }

    private fun fakePreflight(totalRamMb: Long = 8192L) = PreflightReport(
        telemetry = HardwareTelemetry(
            apiLevel = 35,
            isLowRamDevice = totalRamMb <= 3072L,
            memoryClassMb = 256,
            totalRamMb = totalRamMb,
            cpuCores = 8,
            thermalStatus = PowerManager.THERMAL_STATUS_NONE,
            animatorDurationScale = 1.0f,
            supportedAbis = listOf("arm64-v8a"),
            is64BitUserSpace = true
        ),
        features = SystemFeaturesReport(true, true, true, false, true),
        playServices = PlayServicesStatus(true, 0, false),
        unsupportedComponents = emptyMap()
    )

    @Test
    fun `two apps requesting SUMMARIZATION share one loaded model by default`() {
        val ctx = RuntimeEnvironment.getApplication()
        val optimizer = DownOptimizer(ctx)
        val loadCount = AtomicInteger(0)
        val createdModels = mutableListOf<FakeManagedModel>()

        val pool = DownSharedAiPool(ctx, optimizer) { spec, mode ->
            loadCount.incrementAndGet()
            Result.success(FakeManagedModel(spec, mode).also { createdModels += it })
        }

        val specA = DownAiModelSpec("gemma-3n-e2b", "/data/local/tmp/gemma.litertlm", setOf(AiCapability.TEXT_GENERATION, AiCapability.SUMMARIZATION))
        val specB = DownAiModelSpec("other-summarizer", "/data/local/tmp/other.litertlm", setOf(AiCapability.SUMMARIZATION))
        val preflight = fakePreflight(8192L)

        val handleA = pool.acquire("app.notes", AiCapability.SUMMARIZATION, specA, preflight).getOrThrow()
        val handleB = pool.acquire("app.reader", AiCapability.SUMMARIZATION, specB, preflight).getOrThrow()

        assertEquals(1, loadCount.get())
        assertEquals("gemma-3n-e2b", handleB.activeModelId)
        assertTrue(handleB.coalescedFromExisting)
        assertEquals(2, pool.snapshot().single().refCount)
        assertEquals(setOf("app.notes", "app.reader"), pool.snapshot().single().activeApps)

        handleA.close()
        assertFalse(createdModels.single().closed)
        assertEquals(1, pool.snapshot().single().refCount)

        handleB.close()
        assertTrue(createdModels.single().closed)
        assertTrue(pool.snapshot().isEmpty())
    }

    @Test
    fun `RAM gate rejects oversized model on 4GB phone`() {
        val ctx = RuntimeEnvironment.getApplication()
        val optimizer = DownOptimizer(ctx)
        val pool = DownSharedAiPool(ctx, optimizer) { spec, mode ->
            Result.success(FakeManagedModel(spec, mode))
        }
        val heavyModel = DownAiModelSpec("gemma-4b", "/data/local/tmp/4b.litertlm", setOf(AiCapability.TEXT_GENERATION), minDeviceRamMb = 8192L)
        val result = pool.acquire("app.notes", AiCapability.TEXT_GENERATION, heavyModel, fakePreflight(4096L))
        assertTrue(result.isFailure)
    }

    @Test
    fun `missing model file returns clean validation failure`() {
        val ctx = RuntimeEnvironment.getApplication()
        val optimizer = DownOptimizer(ctx)
        val pool = DownSharedAiPool(ctx, optimizer)
        val missingSpec = DownAiModelSpec("missing", "/nonexistent/model.litertlm", setOf(AiCapability.TEXT_GENERATION))
        val result = pool.acquire("app.notes", AiCapability.TEXT_GENERATION, missingSpec, fakePreflight())
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("does not exist") == true)
    }

    @Test
    fun `streaming pipeline emits Started, Tokens, and Completed`() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val optimizer = DownOptimizer(ctx)
        val pool = DownSharedAiPool(ctx, optimizer) { spec, mode ->
            Result.success(FakeManagedModel(spec, mode))
        }
        val pipeline = DownAiPipeline(pool)
        val spec = DownAiModelSpec("gemma-1b", "/data/local/tmp/1b.litertlm", setOf(AiCapability.SUMMARIZATION))
        val events = pipeline.streamOnce("app.notes", AiCapability.SUMMARIZATION, spec, fakePreflight(), "hello").toList()

        assertTrue(events.first() is AiStreamEvent.Started)
        assertTrue(events.any { it is AiStreamEvent.Token })
        assertTrue(events.last() is AiStreamEvent.Completed)
    }

    @Test
    fun `shared ResourcePressureMonitor triggers high pressure flag`() {
        val optimizer = DownOptimizer(RuntimeEnvironment.getApplication())
        optimizer.pressureMonitor.reportMemoryTrim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertTrue(optimizer.resourcePressure.value.shouldEvictIdleAssets)
    }
}
