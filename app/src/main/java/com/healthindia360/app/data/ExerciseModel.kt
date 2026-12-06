package com.healthindia360.app.data

/**
 * Exercise Tracker domain models.
 *
 * Mirror the dicts produced by `exercise.py`. Every type here is the Kotlin-side
 * representation that [com.healthindia360.app.python.ExerciseBridge] parses from
 * the JSON returned by the Python abstraction layer.
 */

/** Supported exercise types (plus a custom/typed option). */
enum class ExerciseType(val key: String, val label: String) {
    RUNNING("running", "Running"),
    WALKING("walking", "Walking"),
    CYCLING("cycling", "Cycling"),
    STRENGTH("strength", "Strength / Bodyweight"),
    YOGA("yoga", "Yoga / Stretching"),
    CUSTOM("custom", "Custom");

    companion object {
        fun fromKey(key: String): ExerciseType =
            entries.firstOrNull { it.key == key } ?: CUSTOM
    }
}

enum class Intensity(val key: String, val label: String) {
    LOW("low", "Low"),
    MODERATE("moderate", "Moderate"),
    HIGH("high", "High");

    companion object {
        fun fromKey(key: String?): Intensity? = entries.firstOrNull { it.key == key }
    }
}

enum class Focus(val key: String, val label: String) {
    MOBILITY("mobility", "Mobility"),
    BREATHWORK("breathwork", "Breathwork"),
    RECOVERY("recovery", "Recovery"),
    STRENGTH("strength", "Strength"),
    CARDIO("cardio", "Cardio"),
    FLEXIBILITY("flexibility", "Flexibility");

    companion object {
        fun fromKey(key: String?): Focus? = entries.firstOrNull { it.key == key }
    }
}

/** When to drink water during/around a routine. */
enum class HydrationType(val key: String, val label: String) {
    BEFORE("before", "Before workout"),
    INTERVAL("interval", "Every N minutes"),
    AFTER("after", "After workout");

    companion object {
        fun fromKey(key: String): HydrationType =
            entries.firstOrNull { it.key == key } ?: BEFORE
    }
}

/** A single hydration checkpoint inside a routine. */
data class HydrationPoint(
    val type: HydrationType = HydrationType.BEFORE,
    val everyMinutes: Int? = null,
    val offsetMinutes: Int? = null,
    val amountMl: Int = 0
)

/** A single logged exercise session. */
data class ExerciseEntry(
    val id: String,
    val exerciseType: ExerciseType = ExerciseType.CUSTOM,
    val minutes: Int,
    val date: String,                    // "YYYY-MM-DD"
    val time: String = "",               // "HH:MM"
    val distanceM: Double? = null,
    val intensity: Intensity? = null,
    val focus: Focus? = null,
    val notes: String = "",
    val customName: String = "",
    val type: EntryType = EntryType.ONE_OFF,
    val routineId: String? = null
) {
    enum class EntryType { ONE_OFF, ROUTINE }
}

/** A saved exercise routine combining exercise params + hydration timing/volume. */
data class ExerciseRoutine(
    val id: String,
    val name: String,
    val exerciseType: ExerciseType = ExerciseType.CUSTOM,
    val targetMinutes: Int,
    val targetDistanceM: Double? = null,
    val customName: String = "",
    val hydrationPoints: List<HydrationPoint> = emptyList(),
    val createdAt: String = ""
)

/** Aggregated daily exercise numbers shown in the hero card. */
data class ExerciseSummary(
    val totalMinutes: Int = 0,
    val exerciseCount: Int = 0,
    val totalDistanceM: Double = 0.0,
    val hydrationCount: Int = 0
)

object ExerciseDefaults {
    const val DEFAULT_GOAL_MINUTES = 60
}
