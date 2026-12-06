package com.healthindia360.app.python

import com.chaquo.python.Python
import com.healthindia360.app.data.StrideConfig
import com.healthindia360.app.data.StepEntry
import com.healthindia360.app.data.StepSummary
import com.healthindia360.app.data.WalkType
import org.json.JSONArray
import org.json.JSONObject

/**
 * Chaquopy bridge to `steps.py`.
 *
 * Mirrors every Kotlin Step Counter operation on the Python side.
 *
 * How Python updates reflect in Kotlin:
 *  1. Kotlin calls a Python function (e.g. `add_steps`, `get_daily_summary`).
 *  2. Python validates + computes and returns a dict/list.
 *  3. This bridge serialises the result to JSON via Python's `json.dumps`
 *     (avoids fragile PyObject->Kotlin map conversion).
 *  4. Kotlin parses the JSON with `org.json` into [StepEntry] / [StepSummary]
 *     and the Repository re-emits them as a StateFlow, so the Compose UI
 *     updates instantly.
 *
 * If Python is unavailable, every method returns null/empty and the Repository
 * falls back to equivalent Kotlin logic — the app never crashes because of the bridge.
 */
object StepsBridge {

    /**
     * Python is started once by [PythonBridge.init] (via PythonInitializer). This
     * bridge used to keep its own `started` flag that nothing ever set, so it
     * silently stayed on the Kotlin fallback forever.
     */
    fun isAvailable(): Boolean = PythonBridge.isAvailable()

    private fun module() = Python.getInstance().getModule("steps")

    private fun jsonModule() = Python.getInstance().getModule("json")

    /** Call a Python function and return its result as a JSON string. */
    private fun callJson(method: String, vararg args: Any?): String? {
        if (!isAvailable()) return null
        return try {
            val result = module().callAttr(method, *args)
            jsonModule().callAttr("dumps", result).toString()
        } catch (t: Throwable) {
            null
        }
    }

    // -- Operations ---------------------------------------------------------

    fun addSteps(
        entryId: String,
        steps: Int,
        date: String,
        walkType: WalkType = WalkType.CASUAL,
        time: String = "",
        type: StepEntry.EntryType = StepEntry.EntryType.ONE_OFF
    ): StepEntry? {
        val json = callJson("add_steps", entryId, steps, date, walkType.key, time)
            ?: return null
        return try {
            parseEntry(JSONObject(json), type)
        } catch (_: Throwable) {
            null
        }
    }

    fun setStride(strideM: Double): StrideConfig? {
        val json = callJson("set_stride", strideM) ?: return null
        return try {
            val o = JSONObject(json)
            StrideConfig(
                preset = o.optString("preset", "custom"),
                strideMeters = o.optDouble("strideM", 0.75)
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun setGoal(goal: Int): Int? {
        val json = callJson("set_goal", goal) ?: return null
        return try { JSONObject(json).optInt("goal", goal) } catch (_: Throwable) { null }
    }

    fun getDistanceKm(steps: Int, strideM: Double): Double? {
        val json = callJson("get_distance_km", steps, strideM) ?: return null
        return try { JSONObject(json).optDouble("km", 0.0) } catch (_: Throwable) { null }
    }

    fun getDailySummary(entriesJson: String, goal: Int, strideM: Double): StepSummary? {
        val json = callJson("get_daily_summary", entriesJson, goal, strideM) ?: return null
        return try {
            val o = JSONObject(json)
            StepSummary(
                totalSteps = o.optInt("totalSteps", 0),
                distanceKm = o.optDouble("distanceKm", 0.0),
                distanceM = o.optInt("distanceM", 0),
                goal = o.optInt("goal", goal),
                progressPercent = o.optDouble("progressPercent", 0.0).toFloat(),
                estimatedCalories = o.optDouble("estimatedCalories", 0.0),
                estimatedMinutes = o.optInt("estimatedMinutes", 0),
                entryCount = o.optInt("entryCount", 0)
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun resetToday(entriesJson: String): List<StepEntry>? {
        val json = callJson("reset_today", entriesJson) ?: return null
        return try {
            val arr = JSONArray(json)
            List(arr.length()) { i -> parseEntry(arr.getJSONObject(i), StepEntry.EntryType.ONE_OFF) }
        } catch (_: Throwable) {
            null
        }
    }

    fun nowTime(): String? = try {
        if (!isAvailable()) null else module().callAttr("now_time").toString()
    } catch (_: Throwable) {
        null
    }

    fun todayStr(): String? = try {
        if (!isAvailable()) null else module().callAttr("today_str").toString()
    } catch (_: Throwable) {
        null
    }

    // -- Parsing / serialising ------------------------------------------------

    private fun parseEntry(o: JSONObject, type: StepEntry.EntryType): StepEntry {
        return StepEntry(
            id = o.optString("id"),
            steps = o.optInt("steps", 0),
            date = o.optString("date"),
            walkType = WalkType.fromKey(o.optString("walkType", "casual")),
            time = o.optString("time"),
            type = if (o.optString("type") == "sensor") StepEntry.EntryType.SENSOR else type
        )
    }

    /** Serialise Kotlin entries to the JSON shape Python expects. */
    fun entriesToJson(entries: List<StepEntry>): String {
        val arr = JSONArray()
        for (e in entries) {
            val o = JSONObject()
            o.put("id", e.id)
            o.put("steps", e.steps)
            o.put("date", e.date)
            o.put("walkType", e.walkType.key)
            o.put("time", e.time)
            o.put("type", if (e.type == StepEntry.EntryType.SENSOR) "sensor" else "one_off")
            arr.put(o)
        }
        return arr.toString()
    }
}
