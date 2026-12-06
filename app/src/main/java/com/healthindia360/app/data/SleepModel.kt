package com.healthindia360.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import java.util.UUID

object SleepDefaults {
    const val DEFAULT_GOAL_HOURS = 8.0
    const val MIN_GOAL_HOURS = 4.0
    const val MAX_GOAL_HOURS = 12.0
    const val MAX_SLEEP_MINUTES = 20 * 60
    const val MAX_NOTE_LENGTH = 120
    const val DEFAULT_QUALITY = 3
    const val WINDOW_DAYS = 7
    const val DEFAULT_BEDTIME = "23:00"
    const val DEFAULT_WAKE = "07:00"
}

/** A single logged sleep session. [dateKey] is the WAKE-UP date, so overnight sleep counts for the morning you wake. */
data class SleepEntry(
    val id: String,
    val dateKey: String,                 // "YYYY-MM-DD" (wake-up date)
    val bedtime: String,                 // "HH:mm" 24h
    val wakeTime: String,                // "HH:mm" 24h
    val durationMinutes: Int,
    val qualityRating: Int = SleepDefaults.DEFAULT_QUALITY,   // 1..5
    val entryType: EntryType = EntryType.ONE_OFF,
    val note: String = "",
    val updatedAtEpochMs: Long = 0L      // Last-Write-Wins key for merge/import
) {
    enum class EntryType { ONE_OFF, ROUTINE }
}

data class SleepDailySummary(
    val dateKey: String = "",
    val totalMinutes: Int = 0,
    val exactHours: Double = 0.0,
    val roundedHalfHours: Double = 0.0,
    val multiDayAverageHalfHours: Double = 0.0,
    val goalHours: Double = SleepDefaults.DEFAULT_GOAL_HOURS,
    val progressRatio: Float = 0f,
    val entryCount: Int = 0,
    val consistencyLabel: String = "No Data"
)

/**
 * Deterministic sleep math. `python/sleep.py` mirrors this file function for function and
 * uses integer arithmetic for every rounding step, so both runtimes return identical numbers.
 */
object SleepMath {
    private val TIME_REGEX = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

    fun isValidTime(value: String): Boolean = TIME_REGEX.matches(value.trim())

    /**
     * Minutes slept between [bedtime] and [wakeTime] (both "HH:mm").
     * wake <= bedtime means the sleep crossed midnight, so 24h is added.
     * Returns 0 for invalid input, identical times, or an implausible (> 20h) result.
     */
    fun durationMinutes(bedtime: String, wakeTime: String): Int {
        val b = bedtime.trim()
        val w = wakeTime.trim()
        if (!isValidTime(b) || !isValidTime(w)) return 0
        var d = Duration.between(LocalTime.parse(b), LocalTime.parse(w))
        if (d.isNegative || d.isZero) d = d.plusHours(24)
        val minutes = d.toMinutes().toInt()
        return if (minutes in 1..SleepDefaults.MAX_SLEEP_MINUTES) minutes else 0
    }

    fun minutesOfDay(time: String): Int? =
        if (isValidTime(time)) time.trim().let { it.substring(0, 2).toInt() * 60 + it.substring(3, 5).toInt() } else null

    /** Nearest 0.5 hr (ties round up), integer math only. */
    fun roundToHalfHour(minutes: Int): Double = (((minutes.coerceAtLeast(0) + 15) / 30) / 2.0)

    /** Exact hours to 2 decimals, integer math only. */
    fun exactHours(minutes: Int): Double = ((minutes.coerceAtLeast(0) * 100 + 30) / 60) / 100.0

    /** Clamp to 4.0..12.0 hr in 0.5 hr steps. */
    fun validateGoalHours(goal: Double): Double {
        if (goal.isNaN()) return SleepDefaults.DEFAULT_GOAL_HOURS
        val half = Math.floor(goal * 2.0 + 0.5).toInt().coerceIn(8, 24)
        return half / 2.0
    }

    fun goalMinutes(goalHours: Double): Int = (validateGoalHours(goalHours) * 60.0).toInt()

    fun progressRatio(totalMinutes: Int, goalMinutes: Int): Float =
        if (goalMinutes <= 0) 0f else (totalMinutes.toFloat() / goalMinutes).coerceIn(0f, 1f)

    fun consistencyLabel(entryCount: Int, totalMinutes: Int, goalMinutes: Int): String = when {
        entryCount <= 0 -> "No Data"
        goalMinutes <= 0 -> "No Data"
        totalMinutes * 100 < goalMinutes * 85 -> "Sleep Debt"
        totalMinutes * 100 > goalMinutes * 115 -> "Rested"
        else -> "On Target"
    }

    fun computeSummary(entries: List<SleepEntry>, dateKey: String, goalHours: Double): SleepDailySummary {
        val goal = validateGoalHours(goalHours)
        val goalMin = goalMinutes(goal)
        val windowStart = runCatching {
            LocalDate.parse(dateKey).minusDays(SleepDefaults.WINDOW_DAYS - 1L).toString()
        }.getOrDefault(dateKey)

        val todays = entries.filter { it.dateKey == dateKey }
        val total = todays.sumOf { it.durationMinutes }

        val perDay = entries
            .filter { it.dateKey >= windowStart && it.dateKey <= dateKey }
            .groupBy { it.dateKey }
            .map { (_, list) -> list.sumOf { it.durationMinutes } }
        val avgMinutes = if (perDay.isEmpty()) 0 else {
            val sum = perDay.sum()
            val n = perDay.size
            (2 * sum + n) / (2 * n)       // round-half-up integer mean
        }

        return SleepDailySummary(
            dateKey = dateKey,
            totalMinutes = total,
            exactHours = exactHours(total),
            roundedHalfHours = roundToHalfHour(total),
            multiDayAverageHalfHours = roundToHalfHour(avgMinutes),
            goalHours = goal,
            progressRatio = progressRatio(total, goalMin),
            entryCount = todays.size,
            consistencyLabel = consistencyLabel(todays.size, total, goalMin)
        )
    }

    /** Validate + normalise a raw entry. Returns null when it cannot be stored. */
    fun buildEntry(
        id: String?,
        dateKey: String,
        bedtime: String,
        wakeTime: String,
        quality: Int,
        type: SleepEntry.EntryType,
        note: String,
        updatedAtEpochMs: Long
    ): SleepEntry? {
        val minutes = durationMinutes(bedtime, wakeTime)
        if (minutes <= 0) return null
        if (runCatching { LocalDate.parse(dateKey) }.isFailure) return null
        return SleepEntry(
            id = id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
            dateKey = dateKey,
            bedtime = bedtime.trim(),
            wakeTime = wakeTime.trim(),
            durationMinutes = minutes,
            qualityRating = quality.coerceIn(1, 5),
            entryType = type,
            note = note.trim().take(SleepDefaults.MAX_NOTE_LENGTH),
            updatedAtEpochMs = if (updatedAtEpochMs > 0L) updatedAtEpochMs else System.currentTimeMillis()
        )
    }

    fun formatDuration(minutes: Int): String {
        val m = minutes.coerceAtLeast(0)
        return "${m / 60} h ${"%02d".format(Locale.US, m % 60)} min"
    }

    fun formatHours(hours: Double): String = String.format(Locale.US, "%.1f", hours)
}

/** JSON <-> model, shared by the repository and the Python bridge (same key names as sleep.py). */
object SleepJson {
    fun entryToJson(e: SleepEntry): JSONObject = JSONObject().apply {
        put("id", e.id)
        put("dateKey", e.dateKey)
        put("bedtime", e.bedtime)
        put("wakeTime", e.wakeTime)
        put("durationMinutes", e.durationMinutes)
        put("qualityRating", e.qualityRating)
        put("entryType", if (e.entryType == SleepEntry.EntryType.ROUTINE) "routine" else "one_off")
        put("note", e.note)
        put("updatedAtEpochMs", e.updatedAtEpochMs)
    }

    fun entryFromJson(o: JSONObject): SleepEntry = SleepEntry(
        id = o.optString("id"),
        dateKey = o.optString("dateKey"),
        bedtime = o.optString("bedtime"),
        wakeTime = o.optString("wakeTime"),
        durationMinutes = o.optInt("durationMinutes", 0),
        qualityRating = o.optInt("qualityRating", SleepDefaults.DEFAULT_QUALITY).coerceIn(1, 5),
        entryType = if (o.optString("entryType") == "routine") SleepEntry.EntryType.ROUTINE else SleepEntry.EntryType.ONE_OFF,
        note = o.optString("note"),
        updatedAtEpochMs = o.optLong("updatedAtEpochMs", 0L)
    )

    fun entriesToJson(entries: List<SleepEntry>): String {
        val arr = JSONArray()
        entries.forEach { arr.put(entryToJson(it)) }
        return arr.toString()
    }

    fun parseEntries(raw: String?): List<SleepEntry> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i -> entryFromJson(arr.getJSONObject(i)) }
    }.getOrDefault(emptyList())

    fun summaryFromJson(o: JSONObject, fallbackGoal: Double): SleepDailySummary = SleepDailySummary(
        dateKey = o.optString("dateKey"),
        totalMinutes = o.optInt("totalMinutes", 0),
        exactHours = o.optDouble("exactHours", 0.0),
        roundedHalfHours = o.optDouble("roundedHalfHours", 0.0),
        multiDayAverageHalfHours = o.optDouble("multiDayAverageHalfHours", 0.0),
        goalHours = o.optDouble("goalHours", fallbackGoal),
        progressRatio = o.optDouble("progressRatio", 0.0).toFloat(),
        entryCount = o.optInt("entryCount", 0),
        consistencyLabel = o.optString("consistencyLabel", "No Data")
    )
}
