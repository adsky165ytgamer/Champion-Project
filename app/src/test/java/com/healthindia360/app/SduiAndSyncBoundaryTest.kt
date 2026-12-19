package com.healthindia360.app

import com.healthindia360.app.sdui.SduiActionId
import com.healthindia360.app.sdui.SduiDefaults
import com.healthindia360.app.sdui.SduiPayload
import com.healthindia360.app.sdui.SduiRemoteConfigRepository
import com.healthindia360.app.sdui.SduiSource
import com.healthindia360.app.sdui.SduiValidationResult
import com.healthindia360.app.sdui.SduiValidator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SduiAndSyncBoundaryTest {

    @Test
    fun `valid sdui json activates cleanly with allowlisted components`() {
        val raw = """
            {
              "schemaVersion": 1,
              "layoutPreset": "command_center_v1",
              "components": [
                {
                  "id": "rc_banner_1",
                  "type": "banner_glow",
                  "props": {
                    "title": "Evening Hydration Check",
                    "subtitle": "Log 250 ml before your 21:00 dose.",
                    "badge": "LIVE RC",
                    "tone": "cyan",
                    "icon": "water",
                    "ctaLabel": "+250 ml"
                  },
                  "actionId": "quick_add_water_250"
                }
              ]
            }
        """.trimIndent()

        val result = SduiValidator.parseAndValidate(raw)
        assertTrue(result is SduiValidationResult.Valid)
        val valid = result as SduiValidationResult.Valid
        assertEquals(1, valid.payload.components.size)
        assertEquals(
            SduiActionId.QUICK_ADD_WATER_250,
            SduiActionId.fromKey(valid.payload.components.first().actionId)
        )
    }

    @Test
    fun `malformed json falls back safely to compiled default`() {
        val result = SduiValidator.parseAndValidate("{not valid json")
        assertTrue(result is SduiValidationResult.Fallback)
        val fallback = result as SduiValidationResult.Fallback
        assertEquals(SduiDefaults.compiledFallback, fallback.payload)
        assertTrue(fallback.reason.isNotBlank())
    }

    @Test
    fun `unsupported schemaVersion falls back safely`() {
        val raw = """
            {
              "schemaVersion": 99,
              "layoutPreset": "command_center_v1",
              "components": [
                { "id": "c1", "type": "status_strip", "props": { "title": "Future" } }
              ]
            }
        """.trimIndent()

        val result = SduiValidator.parseAndValidate(raw)
        assertTrue(result is SduiValidationResult.Fallback)
        val fallback = result as SduiValidationResult.Fallback
        assertEquals(SduiDefaults.compiledFallback, fallback.payload)
    }

    @Test
    fun `non-allowlisted actionId or component type is rejected safely`() {
        val badAction = """
            {
              "schemaVersion": 1,
              "layoutPreset": "command_center_v1",
              "components": [
                {
                  "id": "x1",
                  "type": "banner_glow",
                  "props": { "title": "Injected" },
                  "actionId": "launch_external_url"
                }
              ]
            }
        """.trimIndent()
        assertTrue(SduiValidator.parseAndValidate(badAction) is SduiValidationResult.Fallback)

        val badType = """
            {
              "schemaVersion": 1,
              "layoutPreset": "command_center_v1",
              "components": [
                {
                  "id": "x2",
                  "type": "webview_html",
                  "props": { "title": "Unsafe" }
                }
              ]
            }
        """.trimIndent()
        assertTrue(SduiValidator.parseAndValidate(badType) is SduiValidationResult.Fallback)
    }

    @Test
    fun `exceeding component cap falls back cleanly`() {
        val items = (0..SduiPayload.MAX_COMPONENTS).joinToString(",") { idx ->
            """{"id":"c_$idx","type":"status_strip","props":{"title":"Tile $idx"}}"""
        }
        val raw = """{"schemaVersion":1,"layoutPreset":"command_center_v1","components":[$items]}"""
        assertTrue(SduiValidator.parseAndValidate(raw) is SduiValidationResult.Fallback)
    }

    @Test
    fun `repository offline cold start renders compiled defaults and verification hook captures fallback`() = runBlocking {
        val repo = SduiRemoteConfigRepository(remoteConfigProvider = { null })
        assertEquals(SduiSource.LOCAL_COMPILED_DEFAULT, repo.state.value.diagnostics.source)
        assertEquals(SduiDefaults.compiledFallback, repo.state.value.payload)

        val fetched = repo.fetchAndActivate(forceRefresh = false)
        assertEquals(SduiSource.LOCAL_COMPILED_DEFAULT, fetched.diagnostics.source)
        assertEquals(SduiDefaults.compiledFallback, fetched.payload)

        val badResult = repo.applyRawPayloadForVerification("{broken_payload")
        assertTrue(badResult is SduiValidationResult.Fallback)
        assertEquals(SduiSource.FALLBACK_AFTER_INVALID, repo.state.value.diagnostics.source)
        assertNotNull(repo.state.value.diagnostics.fallbackReason)
        assertEquals(SduiDefaults.compiledFallback, repo.state.value.payload)
    }
}
