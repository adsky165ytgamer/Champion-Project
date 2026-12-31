package com.healthindia360.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

enum class WidgetKind(
    val key: String,
    val displayName: String,
    val subtitle: String,
    val receiverClassName: String
) {
    CUSTOM_FOCUS(
        key = "custom_focus",
        displayName = "Custom Focus",
        subtitle = "Pick your own metrics, quick actions, colors, and corner radius",
        receiverClassName = "com.healthindia360.app.widget.CustomFocusWidgetReceiver"
    ),
    WELLNESS_HUB(
        key = "wellness_hub",
        displayName = "Daily Wellness Hub",
        subtitle = "Readiness score, steps, hydration, sleep & non-sensitive dose timing",
        receiverClassName = "com.healthindia360.app.widget.HealthSummaryWidgetReceiver"
    ),
    FITNESS_LIVE(
        key = "fitness_live",
        displayName = "Fitness & Hydration",
        subtitle = "Live progress bars with one-tap +250 ml water & +500 steps controls",
        receiverClassName = "com.healthindia360.app.widget.HydrationStepsWidgetReceiver"
    ),
    CARE_TOOLS(
        key = "care_tools",
        displayName = "Care & Quick Dock",
        subtitle = "Privacy-safe reminder pulse plus direct routes to Meds, Bills, AI Coach & Tools",
        receiverClassName = "com.healthindia360.app.widget.CareToolsWidgetReceiver"
    );

    companion object {
        fun fromKey(key: String?): WidgetKind =
            entries.firstOrNull { it.key == key } ?: WELLNESS_HUB
    }
}

enum class WidgetVisualTheme(val key: String, val label: String) {
    DYNAMIC("dynamic", "Material You"),
    AURORA("aurora", "Tonal Aurora"),
    MIDNIGHT("midnight", "Midnight"),
    CLINICAL("clinical", "Crisp Light");

    companion object {
        fun fromKey(key: String?): WidgetVisualTheme =
            entries.firstOrNull { it.key == key } ?: DYNAMIC
    }
}

enum class WidgetAccent(
    val key: String,
    val label: String,
    val lightPrimary: Long,
    val lightContainer: Long,
    val lightOnContainer: Long,
    val darkPrimary: Long,
    val darkContainer: Long,
    val darkOnContainer: Long
) {
    EMERALD(
        key = "emerald",
        label = "Emerald",
        lightPrimary = 0xFF0A6E5C,
        lightContainer = 0xFFD5F3EA,
        lightOnContainer = 0xFF04382E,
        darkPrimary = 0xFF66DFC6,
        darkContainer = 0xFF10493E,
        darkOnContainer = 0xFFBDF7E9
    ),
    OCEAN(
        key = "ocean",
        label = "Ocean",
        lightPrimary = 0xFF0E608E,
        lightContainer = 0xFFD6EDFC,
        lightOnContainer = 0xFF06324B,
        darkPrimary = 0xFF7BC8F6,
        darkContainer = 0xFF0F4463,
        darkOnContainer = 0xFFCBEAFC
    ),
    VIOLET(
        key = "violet",
        label = "Indigo",
        lightPrimary = 0xFF5946B2,
        lightContainer = 0xFFE6E0FF,
        lightOnContainer = 0xFF281966,
        darkPrimary = 0xFFC6BAFF,
        darkContainer = 0xFF3D2E87,
        darkOnContainer = 0xFFEBE6FF
    ),
    CORAL(
        key = "coral",
        label = "Warm Coral",
        lightPrimary = 0xFFB3442C,
        lightContainer = 0xFFFFE1D9,
        lightOnContainer = 0xFF4D1408,
        darkPrimary = 0xFFFFB29E,
        darkContainer = 0xFF722515,
        darkOnContainer = 0xFFFFE1D9
    );

    companion object {
        fun fromKey(key: String?): WidgetAccent =
            entries.firstOrNull { it.key == key } ?: EMERALD
    }
}

enum class WidgetCornerStyle(val key: String, val label: String, val radiusDp: Int) {
    COMPACT("compact", "Crisp 14dp", 14),
    ROUNDED("rounded", "Smooth 22dp", 22),
    PILL("pill", "Expressive 28dp", 28);

    companion object {
        fun fromKey(key: String?): WidgetCornerStyle =
            entries.firstOrNull { it.key == key } ?: ROUNDED
    }
}

enum class WidgetMetricSlot(
    val key: String,
    val label: String,
    val route: String
) {
    WATER("water", "Water", "water"),
    STEPS("steps", "Steps", "steps"),
    EXERCISE("exercise", "Exercise", "exercise"),
    SLEEP("sleep", "Sleep", "sleep"),
    REMINDERS("reminders", "Reminders", "meds"),
    READINESS("readiness", "Readiness", "insights");

    companion object {
        fun fromKey(key: String?): WidgetMetricSlot? =
            entries.firstOrNull { it.key == key }
    }
}

enum class WidgetQuickAction(
    val key: String,
    val label: String,
    val shortLabel: String,
    val route: String?
) {
    LOG_WATER_250("log_water", "Add +250 ml water", "+250 ml", null),
    LOG_STEPS_500("log_steps", "Add +500 steps", "+500 steps", null),
    OPEN_AI_COACH("open_ai", "Open AI Coach", "AI Coach", "insights"),
    OPEN_MEDS("open_meds", "Medications & Scan", "Meds", "meds"),
    OPEN_BILLS("open_bills", "Bills & Records", "Bills", "bills"),
    OPEN_UTILITIES("open_utilities", "BMI & Calories", "Utilities", "utilities"),
    OPEN_FITNESS("open_fitness", "Fitness Hub", "Fitness", "water");

    companion object {
        fun fromKey(key: String?): WidgetQuickAction? =
            entries.firstOrNull { it.key == key }
    }
}

data class WidgetStyleConfig(
    val kind: WidgetKind = WidgetKind.CUSTOM_FOCUS,
    val customTitle: String = "",
    val theme: WidgetVisualTheme = WidgetVisualTheme.DYNAMIC,
    val accent: WidgetAccent = WidgetAccent.EMERALD,
    val cornerStyle: WidgetCornerStyle = WidgetCornerStyle.ROUNDED,
    val metrics: List<WidgetMetricSlot> = listOf(
        WidgetMetricSlot.WATER,
        WidgetMetricSlot.STEPS,
        WidgetMetricSlot.REMINDERS,
        WidgetMetricSlot.READINESS
    ),
    val quickActions: List<WidgetQuickAction> = listOf(
        WidgetQuickAction.LOG_WATER_250,
        WidgetQuickAction.LOG_STEPS_500,
        WidgetQuickAction.OPEN_AI_COACH
    ),
    val showProgressBars: Boolean = true,
    val showActionDock: Boolean = true,
    val showHeaderBadge: Boolean = true
) {
    fun effectiveTitle(defaultTitle: String): String =
        customTitle.trim().ifBlank { defaultTitle }

    fun toJson(): JSONObject = JSONObject().apply {
        put("kind", kind.key)
        put("customTitle", customTitle)
        put("theme", theme.key)
        put("accent", accent.key)
        put("cornerStyle", cornerStyle.key)
        put("metrics", JSONArray(metrics.map { it.key }))
        put("quickActions", JSONArray(quickActions.map { it.key }))
        put("showProgressBars", showProgressBars)
        put("showActionDock", showActionDock)
        put("showHeaderBadge", showHeaderBadge)
    }

    companion object {
        fun defaultForKind(kind: WidgetKind): WidgetStyleConfig = when (kind) {
            WidgetKind.CUSTOM_FOCUS -> WidgetStyleConfig(
                kind = WidgetKind.CUSTOM_FOCUS,
                customTitle = "",
                theme = WidgetVisualTheme.AURORA,
                accent = WidgetAccent.EMERALD,
                cornerStyle = WidgetCornerStyle.PILL,
                metrics = listOf(
                    WidgetMetricSlot.WATER,
                    WidgetMetricSlot.STEPS,
                    WidgetMetricSlot.SLEEP,
                    WidgetMetricSlot.REMINDERS
                ),
                quickActions = listOf(
                    WidgetQuickAction.LOG_WATER_250,
                    WidgetQuickAction.LOG_STEPS_500,
                    WidgetQuickAction.OPEN_AI_COACH,
                    WidgetQuickAction.OPEN_UTILITIES
                ),
                showProgressBars = true,
                showActionDock = true,
                showHeaderBadge = true
            )
            WidgetKind.WELLNESS_HUB -> WidgetStyleConfig(
                kind = WidgetKind.WELLNESS_HUB,
                customTitle = "",
                theme = WidgetVisualTheme.DYNAMIC,
                accent = WidgetAccent.EMERALD,
                cornerStyle = WidgetCornerStyle.ROUNDED,
                metrics = listOf(
                    WidgetMetricSlot.STEPS,
                    WidgetMetricSlot.WATER,
                    WidgetMetricSlot.REMINDERS,
                    WidgetMetricSlot.SLEEP
                ),
                quickActions = listOf(
                    WidgetQuickAction.LOG_WATER_250,
                    WidgetQuickAction.OPEN_AI_COACH,
                    WidgetQuickAction.OPEN_MEDS
                ),
                showProgressBars = true,
                showActionDock = true,
                showHeaderBadge = true
            )
            WidgetKind.FITNESS_LIVE -> WidgetStyleConfig(
                kind = WidgetKind.FITNESS_LIVE,
                customTitle = "",
                theme = WidgetVisualTheme.AURORA,
                accent = WidgetAccent.OCEAN,
                cornerStyle = WidgetCornerStyle.ROUNDED,
                metrics = listOf(
                    WidgetMetricSlot.WATER,
                    WidgetMetricSlot.STEPS,
                    WidgetMetricSlot.EXERCISE,
                    WidgetMetricSlot.SLEEP
                ),
                quickActions = listOf(
                    WidgetQuickAction.LOG_WATER_250,
                    WidgetQuickAction.LOG_STEPS_500,
                    WidgetQuickAction.OPEN_FITNESS
                ),
                showProgressBars = true,
                showActionDock = true,
                showHeaderBadge = true
            )
            WidgetKind.CARE_TOOLS -> WidgetStyleConfig(
                kind = WidgetKind.CARE_TOOLS,
                customTitle = "",
                theme = WidgetVisualTheme.CLINICAL,
                accent = WidgetAccent.VIOLET,
                cornerStyle = WidgetCornerStyle.ROUNDED,
                metrics = listOf(
                    WidgetMetricSlot.REMINDERS,
                    WidgetMetricSlot.READINESS
                ),
                quickActions = listOf(
                    WidgetQuickAction.OPEN_MEDS,
                    WidgetQuickAction.OPEN_AI_COACH,
                    WidgetQuickAction.OPEN_BILLS,
                    WidgetQuickAction.OPEN_UTILITIES
                ),
                showProgressBars = true,
                showActionDock = true,
                showHeaderBadge = true
            )
        }

        fun fromJson(raw: String, fallbackKind: WidgetKind): WidgetStyleConfig? = runCatching {
            val obj = JSONObject(raw)
            val parsedKind = WidgetKind.fromKey(obj.optString("kind", fallbackKind.key))
            val defaults = defaultForKind(parsedKind)

            val metricsArr = obj.optJSONArray("metrics")
            val parsedMetrics = if (metricsArr != null) {
                (0 until metricsArr.length())
                    .mapNotNull { WidgetMetricSlot.fromKey(metricsArr.optString(it)) }
                    .distinct()
                    .take(4)
            } else emptyList()

            val actionsArr = obj.optJSONArray("quickActions")
            val parsedActions = if (actionsArr != null) {
                (0 until actionsArr.length())
                    .mapNotNull { WidgetQuickAction.fromKey(actionsArr.optString(it)) }
                    .distinct()
                    .take(4)
            } else emptyList()

            WidgetStyleConfig(
                kind = parsedKind,
                customTitle = obj.optString("customTitle", "").take(28),
                theme = WidgetVisualTheme.fromKey(obj.optString("theme", defaults.theme.key)),
                accent = WidgetAccent.fromKey(obj.optString("accent", defaults.accent.key)),
                cornerStyle = WidgetCornerStyle.fromKey(obj.optString("cornerStyle", defaults.cornerStyle.key)),
                metrics = parsedMetrics.ifEmpty { defaults.metrics },
                quickActions = parsedActions,
                showProgressBars = obj.optBoolean("showProgressBars", defaults.showProgressBars),
                showActionDock = obj.optBoolean("showActionDock", defaults.showActionDock),
                showHeaderBadge = obj.optBoolean("showHeaderBadge", defaults.showHeaderBadge)
            )
        }.getOrNull()
    }
}

class WidgetConfigStore(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getConfig(appWidgetId: Int, kind: WidgetKind): WidgetStyleConfig {
        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            val rawInstance = prefs.getString(instanceKey(appWidgetId), null)
            if (rawInstance != null) {
                WidgetStyleConfig.fromJson(rawInstance, kind)?.let { return it }
            }
        }
        val rawTemplate = prefs.getString(templateKey(kind), null)
        if (rawTemplate != null) {
            WidgetStyleConfig.fromJson(rawTemplate, kind)?.let { return it }
        }
        return WidgetStyleConfig.defaultForKind(kind)
    }

    fun saveConfig(appWidgetId: Int, config: WidgetStyleConfig) {
        val json = config.toJson().toString()
        val editor = prefs.edit().putString(templateKey(config.kind), json)
        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            editor.putString(instanceKey(appWidgetId), json)
        }
        editor.apply()
    }

    fun saveTemplate(config: WidgetStyleConfig) {
        prefs.edit().putString(templateKey(config.kind), config.toJson().toString()).apply()
    }

    fun deleteConfig(appWidgetId: Int) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        prefs.edit().remove(instanceKey(appWidgetId)).apply()
    }

    companion object {
        private const val PREFS_NAME = "healthindia360_widget_configs"
        private fun instanceKey(appWidgetId: Int) = "widget_cfg_$appWidgetId"
        private fun templateKey(kind: WidgetKind) = "widget_tpl_${kind.key}"
    }
}
