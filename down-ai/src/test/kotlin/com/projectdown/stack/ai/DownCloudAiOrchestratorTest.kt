package com.projectdown.stack.ai

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownCloudAiOrchestratorTest {

    @Test
    fun transientPrimaryErrorFallsBackToFallbackModel() = runBlocking {
        val orchestrator = DownCloudAiOrchestrator(
            transport = object : DownAiTransport {
                override suspend fun generate(modelName: String, request: DownAiRequest): String {
                    if (modelName == "primary") throw IllegalStateException("503 service unavailable")
                    return "```json\n{\"headline\":\"Good hydration\"}\n```"
                }
            },
            config = DownAiModelConfig(primaryModel = "primary", fallbackModel = "fallback")
        )

        val outcome = orchestrator.executeStructured(DownAiRequest("status")) { json ->
            if (json.contains("Good hydration")) "Good hydration" else null
        }
        assertTrue(outcome is DownAiCallOutcome.Fallback)
        assertEquals("Good hydration", (outcome as DownAiCallOutcome.Fallback).value)
        assertEquals("fallback", outcome.modelUsed)
    }

    @Test
    fun nonTransientPrimaryErrorFailsFastWithoutFallback() = runBlocking {
        var calls = 0
        val orchestrator = DownCloudAiOrchestrator(
            transport = object : DownAiTransport {
                override suspend fun generate(modelName: String, request: DownAiRequest): String {
                    calls += 1
                    throw IllegalArgumentException("HTTP 400 invalid schema")
                }
            },
            config = DownAiModelConfig(primaryModel = "primary", fallbackModel = "fallback")
        )

        val outcome = orchestrator.execute(DownAiRequest("status"))
        assertTrue(outcome is DownAiCallOutcome.Error)
        assertEquals(1, calls)
    }
}
