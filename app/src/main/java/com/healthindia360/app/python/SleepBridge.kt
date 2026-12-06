package com.healthindia360.app.python

import com.chaquo.python.Python
import com.healthindia360.app.data.SleepDailySummary
import com.healthindia360.app.data.SleepEntry
import com.healthindia360.app.data.SleepJson
import com.healthindia360.app.data.SleepMath
import org.json.JSONObject

/**
 * Chaquopy bridge to `sleep.py`.
 *
 * Never starts Python and never blocks for it: if the interpreter is not ready
 * (still booting, or unavailable) every call returns instantly from the
 * deterministic Kotlin implementation in [SleepMath], which produces identical
 * numbers (both sides use integer rounding). Call from a background dispatcher.
 */
object SleepBridge {

    fun isAvailable(): Boolean = PythonBridge.isAvailable()

    private fun module() = Python.getInstance().getModule("sleep")

    /** Call a Python function and return its result as a string, or null on any failure. */
    private fun callRaw(method: String, vararg args: Any?): String? {
        if (!isAvailable()) return null
        return try {
            module().callAttr(method, *args).toString()
        } catch (_: Throwable) {
            null
        }
    }

    /** Call a function returning a dict and serialise it with `json.dumps`. */
    private fun callJson(method: String, vararg args: Any?): String? {
        if (!isAvailable()) return null
        return try {
            val result = module().callAttr(method, *args)
            Python.getInstance().getModule("json").callAttr("dumps", result).toString()
        } catch (_: Throwable) {
            null
        }
    }

    /** Exact minutes slept (0 when invalid). */
    fun calculateSleepMinutes(bedtime: String, wakeTime: String): Int =
        callRaw("calculate_sleep_minutes", bedtime, wakeTime)?.toIntOrNull()
            ?: SleepMath.durationMinutes(bedtime, wakeTime)

    fun roundToHalfHour(minutes: Int): Double =
        callRaw("round_to_half_hour", minutes)?.toDoubleOrNull() ?: SleepMath.roundToHalfHour(minutes)

    /** Validate + normalise an entry; null if it is invalid. */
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
        val raw = JSONObject().apply {
            if (id != null) put("id", id)
            put("dateKey", dateKey)
            put("bedtime", bedtime)
            put("wakeTime", wakeTime)
            put("qualityRating", quality)
            put("entryType", if (type == SleepEntry.EntryType.ROUTINE) "routine" else "one_off")
            put("note", note)
            put("updatedAtEpochMs", updatedAtEpochMs)
        }.toString()
        val json = callJson("validate_and_build_entry", raw)
        if (json != null) {
            return try {
                SleepJson.entryFromJson(JSONObject(json))
            } catch (_: Throwable) {
                null
            }
        }
        return SleepMath.buildEntry(id, dateKey, bedtime, wakeTime, quality, type, note, updatedAtEpochMs)
    }

    fun dailySummary(entries: List<SleepEntry>, dateKey: String, goalHours: Double): SleepDailySummary {
        val py = callRaw("get_daily_summary", SleepJson.entriesToJson(entries), dateKey, goalHours)
        if (py != null) {
            try {
                return SleepJson.summaryFromJson(JSONObject(py), goalHours)
            } catch (_: Throwable) {
                // fall through to Kotlin
            }
        }
        return SleepMath.computeSummary(entries, dateKey, goalHours)
    }

    /** Mirror ViewCache.clear() on the Python side. Best effort; never starts Python. */
    fun clearPythonCache() {
        callRaw("clear_cache")
    }
}
