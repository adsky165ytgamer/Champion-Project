package com.projectdown.stack.adaptive

import android.os.PowerManager
import com.projectdown.stack.core.PlayServicesStatus
import com.projectdown.stack.optimizer.AnimationBudget
import com.projectdown.stack.optimizer.LiteRtAcceleratorMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

class DownAdaptiveTest {

    private val engine = DeviceProfileEngine()

    @Test
    fun `low ram device tunes optimizer to reduced animations, CPU LiteRT, and 16MB cache`() {
        val report = PreflightReport(
            telemetry = HardwareTelemetry(
                apiLevel = 34,
                isLowRamDevice = true,
                memoryClassMb = 96,
                totalRamMb = 2048L,
                cpuCores = 4,
                thermalStatus = PowerManager.THERMAL_STATUS_NONE,
                animatorDurationScale = 1.0f,
                supportedAbis = listOf("armeabi-v7a"),
                is64BitUserSpace = false
            ),
            features = SystemFeaturesReport(
                hasVulkan = false,
                hasCamera = true,
                hasBiometric = false,
                hasNfc = false,
                hasBle = true
            ),
            playServices = PlayServicesStatus(isAvailable = true, statusCode = 0, isUserResolvable = false),
            unsupportedComponents = emptyMap()
        )

        val decision = engine.classifyAndTune(report)
        assertEquals(DeviceTier.LOW, decision.tier)
        assertEquals(AnimationBudget.REDUCED, decision.optimizationConfig.animationBudget)
        assertEquals(LiteRtAcceleratorMode.CPU, decision.optimizationConfig.liteRtAccelerator)
        assertEquals(16, decision.optimizationConfig.imageCacheBudgetMb)
        assertEquals(1, decision.optimizationConfig.maxBackgroundWorkConcurrency)
        assertFalse(decision.optimizationConfig.vulkanPreferred)
    }

    @Test
    fun `high tier device with Vulkan and API 35 enables NPU LiteRT and full animations`() {
        val report = PreflightReport(
            telemetry = HardwareTelemetry(
                apiLevel = 35,
                isLowRamDevice = false,
                memoryClassMb = 512,
                totalRamMb = 12288L,
                cpuCores = 8,
                thermalStatus = PowerManager.THERMAL_STATUS_NONE,
                animatorDurationScale = 1.0f,
                supportedAbis = listOf("arm64-v8a"),
                is64BitUserSpace = true
            ),
            features = SystemFeaturesReport(
                hasVulkan = true,
                hasCamera = true,
                hasBiometric = true,
                hasNfc = true,
                hasBle = true
            ),
            playServices = PlayServicesStatus(isAvailable = true, statusCode = 0, isUserResolvable = false),
            unsupportedComponents = emptyMap()
        )

        val decision = engine.classifyAndTune(report)
        assertEquals(DeviceTier.HIGH, decision.tier)
        assertEquals(AnimationBudget.FULL, decision.optimizationConfig.animationBudget)
        assertEquals(LiteRtAcceleratorMode.NPU, decision.optimizationConfig.liteRtAccelerator)
        assertEquals(64, decision.optimizationConfig.imageCacheBudgetMb)
        assertTrue(decision.optimizationConfig.vulkanPreferred)
    }

    @Test
    fun `severe thermal throttling downgrades high-memory device to CPU and reduces concurrency`() {
        val report = PreflightReport(
            telemetry = HardwareTelemetry(
                apiLevel = 35,
                isLowRamDevice = false,
                memoryClassMb = 512,
                totalRamMb = 8192L,
                cpuCores = 8,
                thermalStatus = PowerManager.THERMAL_STATUS_SEVERE,
                animatorDurationScale = 1.0f,
                supportedAbis = listOf("arm64-v8a"),
                is64BitUserSpace = true
            ),
            features = SystemFeaturesReport(
                hasVulkan = true,
                hasCamera = true,
                hasBiometric = true,
                hasNfc = false,
                hasBle = true
            ),
            playServices = PlayServicesStatus(isAvailable = true, statusCode = 0, isUserResolvable = false),
            unsupportedComponents = emptyMap()
        )

        val decision = engine.classifyAndTune(report)
        assertEquals(DeviceTier.MID, decision.tier)
        assertEquals(AnimationBudget.REDUCED, decision.optimizationConfig.animationBudget)
        assertEquals(LiteRtAcceleratorMode.CPU, decision.optimizationConfig.liteRtAccelerator)
        assertEquals(1, decision.optimizationConfig.maxBackgroundWorkConcurrency)
    }

    @Test
    fun `DownUiAuthFeedback surfaces Result failures and guarded auth exceptions with NextStep guidance`() {
        val feedback = DownUiAuthFeedback()

        feedback.reportResultFailure(
            Result.failure<Unit>(IllegalStateException("Firebase credential exchange failed"))
        )
        val firstEvent = feedback.currentFeedback.value!!
        assertEquals(com.projectdown.stack.core.credentials.DownAuthErrorSource.FIREBASE, firstEvent.source)
        assertTrue(firstEvent.nextStep != null)

        var guardedResult: com.projectdown.stack.core.credentials.DownAuthOutcome? = null
        val block: suspend () -> com.projectdown.stack.core.credentials.DownAuthOutcome = {
            feedback.runGuardedAuth(
                adaptiveConfig = DownAuthAdaptiveConfig(preventAuthCrash = true),
                sourceHint = com.projectdown.stack.core.credentials.DownAuthErrorSource.GOOGLE_SIGN_IN
            ) {
                throw com.projectdown.stack.core.credentials.DownAuthException(
                    source = com.projectdown.stack.core.credentials.DownAuthErrorSource.GOOGLE_SIGN_IN,
                    code = "DEVELOPER_ERROR",
                    message = "SHA-1 mismatch"
                )
            }
        }
        val cont = object : Continuation<com.projectdown.stack.core.credentials.DownAuthOutcome> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(result: Result<com.projectdown.stack.core.credentials.DownAuthOutcome>) {
                guardedResult = result.getOrThrow()
            }
        }
        block.startCoroutine(cont)
        assertTrue(guardedResult is com.projectdown.stack.core.credentials.DownAuthOutcome.Error)
        assertEquals("DEVELOPER_ERROR", feedback.currentFeedback.value?.errorCode)
    }
}
