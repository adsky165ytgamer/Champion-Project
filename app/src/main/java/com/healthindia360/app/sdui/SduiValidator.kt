package com.healthindia360.app.sdui

import kotlinx.serialization.json.Json

sealed interface SduiValidationResult {
    data class Valid(val payload: SduiPayload) : SduiValidationResult
    data class Fallback(
        val payload: SduiPayload = SduiDefaults.compiledFallback,
        val reason: String
    ) : SduiValidationResult
}

/**
 * Strict validator for Remote Config SDUI payloads.
 * Rejects unknown schema versions, disallowed component types, non-allowlisted actionIds,
 * blank IDs, oversized strings, or malformed JSON — falling back silently to compiled defaults.
 */
object SduiValidator {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
        explicitNulls = false
    }

    private val allowedPresets = setOf(
        "command_center_default",
        "command_center_v1",
        "command_center_compact",
        "command_center_focus_meds"
    )

    fun parseAndValidate(rawJson: String?): SduiValidationResult {
        if (rawJson.isNullOrBlank()) {
            return SduiValidationResult.Fallback(reason = "Empty Remote Config payload")
        }
        val decoded = try {
            json.decodeFromString<SduiPayload>(rawJson)
        } catch (e: Throwable) {
            return SduiValidationResult.Fallback(reason = "Malformed SDUI JSON: ${e.message?.take(80) ?: "parse error"}")
        }

        if (decoded.schemaVersion != SduiPayload.CURRENT_SCHEMA_VERSION) {
            return SduiValidationResult.Fallback(
                reason = "Unsupported schemaVersion=${decoded.schemaVersion} (expected ${SduiPayload.CURRENT_SCHEMA_VERSION})"
            )
        }

        if (decoded.layoutPreset !in allowedPresets) {
            return SduiValidationResult.Fallback(
                reason = "Disallowed layoutPreset='${decoded.layoutPreset.take(32)}'"
            )
        }

        if (decoded.components.size > SduiPayload.MAX_COMPONENTS) {
            return SduiValidationResult.Fallback(
                reason = "Component count ${decoded.components.size} exceeds max ${SduiPayload.MAX_COMPONENTS}"
            )
        }

        val sanitized = mutableListOf<SduiComponent>()
        val seenIds = mutableSetOf<String>()

        for (component in decoded.components) {
            val id = component.id.trim()
            if (id.isEmpty() || !seenIds.add(id)) {
                return SduiValidationResult.Fallback(reason = "Invalid or duplicate component id='$id'")
            }

            if (SduiComponentType.fromKey(component.type) == null) {
                return SduiValidationResult.Fallback(
                    reason = "Unknown component type='${component.type.take(32)}'"
                )
            }

            val rawAction = component.actionId
            if (rawAction != null && rawAction.isNotBlank() && SduiActionId.fromKey(rawAction) == null) {
                return SduiValidationResult.Fallback(
                    reason = "Blocked non-allowlisted actionId='${rawAction.take(32)}'"
                )
            }

            val safeProps = component.props.copy(
                title = component.props.title.trim().take(SduiPayload.MAX_TITLE_LENGTH),
                subtitle = component.props.subtitle.trim().take(SduiPayload.MAX_SUBTITLE_LENGTH),
                badge = component.props.badge.trim().take(24),
                tone = SduiTone.fromKey(component.props.tone).key,
                icon = component.props.icon.trim().take(24),
                ctaLabel = component.props.ctaLabel.trim().take(SduiPayload.MAX_LABEL_LENGTH)
            )
            if (safeProps.title.isEmpty()) {
                return SduiValidationResult.Fallback(reason = "Component '$id' missing required title")
            }

            sanitized.add(
                SduiComponent(
                    id = id,
                    type = component.type.trim(),
                    props = safeProps,
                    actionId = rawAction?.trim()?.takeIf { it.isNotEmpty() }
                )
            )
        }

        if (sanitized.isEmpty()) {
            return SduiValidationResult.Fallback(reason = "No valid SDUI components in payload")
        }

        return SduiValidationResult.Valid(decoded.copy(components = sanitized))
    }
}
