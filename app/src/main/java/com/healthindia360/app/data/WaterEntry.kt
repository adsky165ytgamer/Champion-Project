package com.healthindia360.app.data

/**
 * One logged drink (or one scheduled hourly slot).
 *
 * Mirrors the dict produced by `water_tracker.py::log_entry`.
 */
data class WaterEntry(
    val id: String,
    val time: String,          // "HH:MM" 24h
    val amountMl: Int,
    val date: String,          // "YYYY-MM-DD"
    val type: EntryType = EntryType.ONE_OFF,
    val isDrunk: Boolean = true,
    val scheduleId: String? = null
) {
    enum class EntryType { ONE_OFF, HOURLY }

    fun glasses(glassMl: Int = 250): Double =
        if (glassMl <= 0) 0.0 else amountMl.toDouble() / glassMl
}

/** A repeating hourly rule created by the user. */
data class HourlySchedule(
    val id: String,
    val startTime: String,     // "HH:MM"
    val endTime: String,       // "HH:MM"
    val intervalHours: Int,    // 1..12
    val amountMl: Int,
    val date: String           // day the slots were generated for
)

/** Aggregated daily numbers shown in the hero card. */
data class DailySummary(
    val totalMl: Int = 0,
    val goalMl: Int = 2000,
    val glasses: Double = 0.0,
    val progressPercent: Float = 0f,
    val entryCount: Int = 0,
    val drunkCount: Int = 0
) {
    val remainingMl: Int get() = (goalMl - totalMl).coerceAtLeast(0)
    val isGoalReached: Boolean get() = totalMl >= goalMl
}
