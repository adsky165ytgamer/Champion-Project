package com.healthindia360.app.python

import android.content.Context
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.healthindia360.app.data.DailySummary
import com.healthindia360.app.data.WaterEntry
import org.json.JSONArray
import org.json.JSONObject

/**
 * Chaquopy bridge to `water_tracker.py`.
 *
 * How Python updates reflect in Kotlin:
 *  1. Kotlin calls a Python function (e.g. `log_entry`, `create_hourly_schedule`).
 *  2. Python validates + computes and returns a dict/list.
 *  3. This bridge serialises the result to JSON via Python's `json.dumps`
 *     (avoids fragile PyObject->Kotlin map conversion).
 *  4. Kotlin parses the JSON with `org.json` (built into Android) into
 *     [WaterEntry] / [DailySummary] and the Repository re-emits them as
 *     StateFlow, so the Compose UI updates instantly.
 *
 * If Python is unavailable for any reason, every method returns null/empty
 * and the Repository falls back to equivalent Kotlin logic — the app never
 * crashes because of the bridge.
 */
object PythonBridge {

    @Volatile
    private var started = false

    /** Must be called once from Application.onCreate(). Safe to call twice. */
    fun init(context: Context) {
        if (started) return
        try {
            if (!Python.isStarted()) {
                Python.start(AndroidPlatform(context))
            }
            started = true
        } catch (t: Throwable) {
            started = false
        }
    }

    fun isAvailable(): Boolean = try {
        started && Python.isStarted()
    } catch (_: Throwable) {
        false
    }

    private fun module() = Python.getInstance().getModule("water_tracker")

    private fun jsonModule() = Python.getInstance().getModule("json")

    /** Call a Python function and return its result as a JSON string. */
    private fun callJson(method: String, vararg args: Any?): String? {
        if (!isAvailable()) return null
        return try {
            val result = module().callAttr(method, *args)
            // json.dumps(result) -> Python str -> Kotlin String via toString()
            jsonModule().callAttr("dumps", result).toString()
        } catch (t: Throwable) {
            null
        }
    }

    // -- Operations ---------------------------------------------------------

    fun logEntry(
        entryId: String,
        time: String,
        amountMl: Int,
        date: String,
        type: String = "one_off",
        isDrunk: Boolean = true,
        scheduleId: String? = null
    ): WaterEntry? {
        val json = callJson("log_entry", entryId, time, amountMl, date, type, isDrunk, scheduleId)
            ?: return null
        return try {
            parseEntry(JSONObject(json))
        } catch (_: Throwable) {
            null
        }
    }

    fun createHourlySlots(
        scheduleId: String,
        startTime: String,
        endTime: String,
        intervalHours: Int,
        amountMl: Int,
        date: String
    ): List<WaterEntry> {
        val json = callJson(
            "create_hourly_schedule", scheduleId, startTime, endTime, intervalHours, amountMl, date
        ) ?: return emptyList()
        return try {
            val arr = JSONArray(json)
            List(arr.length()) { i -> parseEntry(arr.getJSONObject(i)) }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun dailySummary(entriesJson: String, goalMl: Int): DailySummary? {
        val json = callJson("daily_summary", entriesJson, goalMl) ?: return null
        return try {
            val o = JSONObject(json)
            DailySummary(
                totalMl = o.optInt("totalMl", 0),
                goalMl = o.optInt("goalMl", goalMl),
                glasses = o.optDouble("glasses", 0.0),
                progressPercent = o.optDouble("progressPercent", 0.0).toFloat(),
                entryCount = o.optInt("entryCount", 0),
                drunkCount = o.optInt("drunkCount", 0)
            )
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

    fun isValidTime(time: String): Boolean? = try {
        if (!isAvailable()) null else module().callAttr("is_valid_time", time).toBoolean()
    } catch (_: Throwable) {
        null
    }

    // -- Parsing ------------------------------------------------------------

    private fun parseEntry(o: JSONObject): WaterEntry {
        val typeStr = o.optString("type", "one_off")
        return WaterEntry(
            id = o.optString("id"),
            time = o.optString("time"),
            amountMl = o.optInt("amountMl", 0),
            date = o.optString("date"),
            type = if (typeStr == "hourly") WaterEntry.EntryType.HOURLY else WaterEntry.EntryType.ONE_OFF,
            isDrunk = o.optBoolean("isDrunk", true),
            scheduleId = if (o.isNull("scheduleId")) null else o.optString("scheduleId").ifBlank { null }
        )
    }

    /** Serialise Kotlin entries to the JSON shape Python expects. */
    fun entriesToJson(entries: List<WaterEntry>): String {
        val arr = JSONArray()
        for (e in entries) {
            val o = JSONObject()
            o.put("id", e.id)
            o.put("time", e.time)
            o.put("amountMl", e.amountMl)
            o.put("date", e.date)
            o.put("type", if (e.type == WaterEntry.EntryType.HOURLY) "hourly" else "one_off")
            o.put("isDrunk", e.isDrunk)
            if (e.scheduleId != null) o.put("scheduleId", e.scheduleId) else o.put("scheduleId", JSONObject.NULL)
            arr.put(o)
        }
        return arr.toString()
    }
}
