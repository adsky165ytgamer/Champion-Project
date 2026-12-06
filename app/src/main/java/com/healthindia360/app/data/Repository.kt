package com.healthindia360.app.data

import android.content.Context
import android.content.SharedPreferences
import com.healthindia360.app.python.PythonBridge

/**
 * Persists entries + schedules + goal as JSON in SharedPreferences.
 *
 * The Python bridge is the source of truth for validation/aggregation; the
 * Repository stores the raw entry list and re-derives summaries through
 * Python (falling back to Kotlin if the bridge is unavailable).
 */
class Repository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("water_tracker_prefs", Context.MODE_PRIVATE)

    private val entryKey = "entries_json"
    private val goalKey = "daily_goal_ml"

    fun getGoalMl(): Int = prefs.getInt(goalKey, DEFAULT_GOAL)

    fun setGoalMl(ml: Int) {
        prefs.edit().putInt(goalKey, ml.coerceIn(100, 10000)).apply()
    }

    fun getEntries(): List<WaterEntry> = runCatching {
        val raw = prefs.getString(entryKey, null) ?: return emptyList()
        val arr = org.json.JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val typeStr = o.optString("type", "one_off")
            WaterEntry(
                id = o.optString("id"),
                time = o.optString("time"),
                amountMl = o.optInt("amountMl", 0),
                date = o.optString("date"),
                type = if (typeStr == "hourly") WaterEntry.EntryType.HOURLY else WaterEntry.EntryType.ONE_OFF,
                isDrunk = o.optBoolean("isDrunk", true),
                scheduleId = if (o.isNull("scheduleId")) null else o.optString("scheduleId").ifBlank { null }
            )
        }
    }.getOrDefault(emptyList())

    fun saveEntries(entries: List<WaterEntry>) {
        val arr = org.json.JSONArray()
        for (e in entries) {
            val o = org.json.JSONObject()
            o.put("id", e.id)
            o.put("time", e.time)
            o.put("amountMl", e.amountMl)
            o.put("date", e.date)
            o.put("type", if (e.type == WaterEntry.EntryType.HOURLY) "hourly" else "one_off")
            o.put("isDrunk", e.isDrunk)
            if (e.scheduleId != null) o.put("scheduleId", e.scheduleId) else o.put("scheduleId", org.json.JSONObject.NULL)
            arr.put(o)
        }
        prefs.edit().putString(entryKey, arr.toString()).apply()
    }

    /** Add a single log entry (via Python when available). */
    @Synchronized
    fun addEntry(entry: WaterEntry) {
        val existing = getEntries().toMutableList()
        existing.add(entry)
        saveEntries(existing)
    }

    /** Add several hourly slots at once. */
    @Synchronized
    fun addEntries(entries: List<WaterEntry>) {
        val existing = getEntries().toMutableList()
        existing.addAll(entries)
        saveEntries(existing)
    }

    @Synchronized
    fun removeEntry(id: String) {
        saveEntries(getEntries().filterNot { it.id == id })
    }

    @Synchronized
    fun removeSchedule(scheduleId: String) {
        saveEntries(getEntries().filterNot { it.scheduleId == scheduleId })
    }

    @Synchronized
    fun toggleDrunk(id: String): List<WaterEntry> {
        val updated = getEntries().map {
            if (it.id == id) it.copy(isDrunk = !it.isDrunk) else it
        }
        saveEntries(updated)
        return updated
    }

    /** Compute today's summary via Python (Kotlin fallback if bridge missing). */
    fun todaySummary(goalMl: Int): DailySummary {
        val today = TimeUtil.todayStr()
        val todays = getEntries().filter { it.date == today }
        val py = PythonBridge.dailySummary(PythonBridge.entriesToJson(todays), goalMl)
        if (py != null) return py

        val total = todays.sumOf { if (it.isDrunk) it.amountMl else 0 }
        return DailySummary(
            totalMl = total,
            goalMl = goalMl,
            glasses = total.toDouble() / 250.0,
            progressPercent = (total.toFloat() / goalMl.toFloat() * 100f).coerceIn(0f, 100f),
            entryCount = todays.size,
            drunkCount = todays.count { it.isDrunk }
        )
    }

    companion object {
        const val DEFAULT_GOAL = 2000
    }
}
