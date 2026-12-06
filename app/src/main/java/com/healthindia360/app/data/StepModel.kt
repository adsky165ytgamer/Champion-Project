package com.healthindia360.app.data

/**
 * Step Counter domain models.
 *
 * Mirror the dicts produced by `steps.py`. Every type here is the Kotlin-side
 * representation that [com.healthindia360.app.python.StepsBridge] parses from
 * the JSON returned by the Python abstraction layer.
 */

/** Stride-length presets (meters per step). */
enum class StridePreset(val key: String, val label: String, val meters: Double) {
    SHORT("short", "Short", 0.65),
    AVERAGE("average", "Average", 0.75),
    LONG("long", "Long", 0.85),
    CUSTOM("custom", "Custom", 0.75);

    companion object {
        fun fromKey(key: String): StridePreset =
            entries.firstOrNull { it.key == key } ?: AVERAGE
    }
}

/** Walk type / pace — drives the (clearly-labelled) calorie & active-minute estimates. */
enum class WalkType(val key: String, val label: String) {
    CASUAL("casual", "Casual Walk"),
    BRISK("brisk", "Brisk Walk"),
    INDOOR("indoor", "Indoor / Light");

    companion object {
        fun fromKey(key: String): WalkType =
            entries.firstOrNull { it.key == key } ?: CASUAL
    }
}

/** A single logged step entry (manual or from the gated sensor hook). */
data class StepEntry(
    val id: String,
    val steps: Int,
    val date: String,                    // "YYYY-MM-DD"
    val walkType: WalkType = WalkType.CASUAL,
    val time: String = "",               // "HH:MM"
    val type: EntryType = EntryType.ONE_OFF
) {
    enum class EntryType { ONE_OFF, SENSOR }
}

/** Configured stride length + which preset it matches. */
data class StrideConfig(
    val preset: String = StridePreset.AVERAGE.key,
    val strideMeters: Double = 0.75
)

/** Aggregated daily step numbers shown in the hero card. */
data class StepSummary(
    val totalSteps: Int = 0,
    val distanceKm: Double = 0.0,
    val distanceM: Int = 0,
    val goal: Int = StepDefaults.DEFAULT_GOAL,
    val progressPercent: Float = 0f,
    val estimatedCalories: Double = 0.0,
    val estimatedMinutes: Int = 0,
    val entryCount: Int = 0
) {
    val isGoalReached: Boolean get() = totalSteps >= goal
    val remainingSteps: Int get() = (goal - totalSteps).coerceAtLeast(0)
}

object StepDefaults {
    const val DEFAULT_GOAL = 10000
    const val DEFAULT_STRIDE_M = 0.75
}
