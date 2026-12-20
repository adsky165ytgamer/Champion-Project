package com.healthindia360.app.sdui

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Strongly-typed, versioned Server-Driven UI (SDUI) schema for Health India 360.
 * Strictly declarative — NO WebViews, NO eval, NO raw HTML/JS bridges.
 */
@Serializable
data class SduiPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val layoutPreset: String = "command_center_v1",
    val components: List<SduiComponent> = emptyList()
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val MAX_COMPONENTS = 10
        const val MAX_TITLE_LENGTH = 80
        const val MAX_SUBTITLE_LENGTH = 160
        const val MAX_LABEL_LENGTH = 36
    }
}

@Serializable
data class SduiComponent(
    val id: String,
    val type: String,
    val props: SduiProps = SduiProps(),
    val actionId: String? = null
)

@Serializable
data class SduiProps(
    val title: String = "",
    val subtitle: String = "",
    val badge: String = "",
    val tone: String = "ice_blue",
    val icon: String = "insights",
    val ctaLabel: String = "",
    val dismissible: Boolean = false
)

/**
 * Strictly allowlisted SDUI actions. Remote Config cannot trigger arbitrary intents,
 * URLs, scripts, or reflection calls.
 */
enum class SduiActionId(val key: String) {
    OPEN_SCANNER("open_scanner"),
    OPEN_REMINDERS("open_reminders"),
    OPEN_BILLS("open_bills"),
    OPEN_PHARMACIES("open_pharmacies"),
    OPEN_AI_INSIGHTS("open_ai_insights"),
    OPEN_ACCOUNT_SHEET("open_account_sheet"),
    QUICK_ADD_WATER_250("quick_add_water_250"),
    OPEN_FITNESS("open_fitness");

    companion object {
        fun fromKey(raw: String?): SduiActionId? =
            raw?.trim()?.let { key -> entries.firstOrNull { it.key == key } }
    }
}

/**
 * Allowlisted native Compose component types registered in [SduiRenderer].
 */
enum class SduiComponentType(val key: String) {
    @SerialName("banner_glow") BANNER_GLOW("banner_glow"),
    @SerialName("alert_pill") ALERT_PILL("alert_pill"),
    @SerialName("insight_callout") INSIGHT_CALLOUT("insight_callout"),
    @SerialName("status_strip") STATUS_STRIP("status_strip");

    companion object {
        fun fromKey(raw: String?): SduiComponentType? =
            raw?.trim()?.let { key -> entries.firstOrNull { it.key == key } }
    }
}

enum class SduiTone(val key: String) {
    ICE_BLUE("ice_blue"),
    INDIGO("indigo"),
    VIOLET("violet"),
    CYAN("cyan"),
    MINT("mint"),
    AMBER("amber");

    companion object {
        fun fromKey(raw: String?): SduiTone =
            raw?.trim()?.let { key -> entries.firstOrNull { it.key == key } } ?: ICE_BLUE
    }
}

object SduiDefaults {
    const val REMOTE_CONFIG_KEY = "hi360_command_sdui_v1"

    val compiledFallback = SduiPayload(
        schemaVersion = SduiPayload.CURRENT_SCHEMA_VERSION,
        layoutPreset = "command_center_default",
        components = listOf(
            SduiComponent(
                id = "default_ai_strip",
                type = SduiComponentType.INSIGHT_CALLOUT.key,
                props = SduiProps(
                    title = "Wellness Insights",
                    subtitle = "Daily readiness & health coach",
                    badge = "",
                    tone = SduiTone.CYAN.key,
                    icon = "insights",
                    ctaLabel = "Open"
                ),
                actionId = SduiActionId.OPEN_AI_INSIGHTS.key
            )
        )
    )
}
