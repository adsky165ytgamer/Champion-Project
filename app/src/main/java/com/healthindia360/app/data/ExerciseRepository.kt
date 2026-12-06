package com.healthindia360.app.data

import android.content.Context
import android.content.SharedPreferences
import com.healthindia360.app.python.ExerciseBridge

/**
 * Persists exercise entries, routines, and daily totals as JSON in
 * SharedPreferences. The Python bridge is the source of truth for validation
 * & aggregation; the Repository stores the raw data and re-derives summaries
 * through Python (falling back to equivalent Kotlin logic if the bridge is
 * unavailable).
 */
class ExerciseRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("healthindia360_exercise", Context.MODE_PRIVATE)

    private val entryKey = "exercise_entries_json"
    private val routineKey = "exercise_routines_json"

    // -- Entries ------------------------------------------------------------

    fun getEntries(): List<ExerciseEntry> = runCatching {
        val raw = prefs.getString(entryKey, null) ?: return emptyList()
        val arr = org.json.JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val dist = if (o.isNull("distanceM")) null else o.optDouble("distanceM", 0.0)
            ExerciseEntry(
                id = o.optString("id"),
                exerciseType = ExerciseType.fromKey(o.optString("exerciseType", "custom")),
                minutes = o.optInt("minutes", 0),
                date = o.optString("date"),
                time = o.optString("time"),
                distanceM = dist,
                intensity = Intensity.fromKey(o.optString("intensity").ifBlank { null }),
                focus = Focus.fromKey(o.optString("focus").ifBlank { null }),
                notes = o.optString("notes"),
                customName = o.optString("customName"),
                type = if (o.optString("type") == "routine") ExerciseEntry.EntryType.ROUTINE else ExerciseEntry.EntryType.ONE_OFF,
                routineId = if (o.isNull("routineId")) null else o.optString("routineId").ifBlank { null }
            )
        }
    }.getOrDefault(emptyList())

    fun saveEntries(entries: List<ExerciseEntry>) {
        val arr = org.json.JSONArray()
        for (e in entries) {
            val o = org.json.JSONObject()
            o.put("id", e.id)
            o.put("exerciseType", e.exerciseType.key)
            o.put("minutes", e.minutes)
            o.put("date", e.date)
            o.put("time", e.time)
            if (e.distanceM != null) o.put("distanceM", e.distanceM) else o.put("distanceM", org.json.JSONObject.NULL)
            if (e.intensity != null) o.put("intensity", e.intensity.key) else o.put("intensity", org.json.JSONObject.NULL)
            if (e.focus != null) o.put("focus", e.focus.key) else o.put("focus", org.json.JSONObject.NULL)
            o.put("notes", e.notes)
            o.put("customName", e.customName)
            o.put("type", if (e.type == ExerciseEntry.EntryType.ROUTINE) "routine" else "one_off")
            if (e.routineId != null) o.put("routineId", e.routineId) else o.put("routineId", org.json.JSONObject.NULL)
            arr.put(o)
        }
        prefs.edit().putString(entryKey, arr.toString()).apply()
    }

    @Synchronized
    fun addEntry(entry: ExerciseEntry) {
        val existing = getEntries().toMutableList()
        existing.add(entry)
        saveEntries(existing)
    }

    @Synchronized
    fun removeEntry(id: String) {
        saveEntries(getEntries().filterNot { it.id == id })
    }

    @Synchronized
    fun resetToday() {
        val today = TimeUtil.todayStr()
        saveEntries(getEntries().filterNot { it.date == today })
    }

    // -- Routines -----------------------------------------------------------

    fun getRoutines(): List<ExerciseRoutine> = runCatching {
        val raw = prefs.getString(routineKey, null) ?: return emptyList()
        val arr = org.json.JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val dist = if (o.isNull("targetDistanceM")) null else o.optDouble("targetDistanceM", 0.0)
            ExerciseRoutine(
                id = o.optString("id"),
                name = o.optString("name"),
                exerciseType = ExerciseType.fromKey(o.optString("exerciseType", "custom")),
                targetMinutes = o.optInt("targetMinutes", 0),
                targetDistanceM = dist,
                customName = o.optString("customName"),
                hydrationPoints = parseHydrationPoints(o.optJSONArray("hydrationPoints")),
                createdAt = o.optString("createdAt")
            )
        }
    }.getOrDefault(emptyList())

    private fun parseHydrationPoints(arr: org.json.JSONArray?): List<HydrationPoint> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            HydrationPoint(
                type = HydrationType.fromKey(o.optString("type", "before")),
                everyMinutes = if (o.isNull("everyMinutes")) null else o.optInt("everyMinutes"),
                offsetMinutes = if (o.isNull("offsetMinutes")) null else o.optInt("offsetMinutes"),
                amountMl = o.optInt("amountMl", 0)
            )
        }
    }

    fun saveRoutines(routines: List<ExerciseRoutine>) {
        val arr = org.json.JSONArray()
        for (r in routines) {
            val o = org.json.JSONObject()
            o.put("id", r.id)
            o.put("name", r.name)
            o.put("exerciseType", r.exerciseType.key)
            o.put("targetMinutes", r.targetMinutes)
            if (r.targetDistanceM != null) o.put("targetDistanceM", r.targetDistanceM) else o.put("targetDistanceM", org.json.JSONObject.NULL)
            o.put("customName", r.customName)
            o.put("createdAt", r.createdAt)
            val pArr = org.json.JSONArray()
            for (p in r.hydrationPoints) {
                val po = org.json.JSONObject()
                po.put("type", p.type.key)
                if (p.everyMinutes != null) po.put("everyMinutes", p.everyMinutes) else po.put("everyMinutes", org.json.JSONObject.NULL)
                if (p.offsetMinutes != null) po.put("offsetMinutes", p.offsetMinutes) else po.put("offsetMinutes", org.json.JSONObject.NULL)
                po.put("amountMl", p.amountMl)
                pArr.put(po)
            }
            o.put("hydrationPoints", pArr)
            arr.put(o)
        }
        prefs.edit().putString(routineKey, arr.toString()).apply()
    }

    @Synchronized
    fun addRoutine(routine: ExerciseRoutine) {
        val existing = getRoutines().toMutableList()
        existing.add(routine)
        saveRoutines(existing)
    }

    @Synchronized
    fun removeRoutine(id: String) {
        saveRoutines(getRoutines().filterNot { it.id == id })
    }

    // -- Summary (Python-first, Kotlin fallback) ---------------------------

    fun todaySummary(): ExerciseSummary {
        val today = TimeUtil.todayStr()
        val todays = getEntries().filter { it.date == today }
        val py = ExerciseBridge.getDailySummary(ExerciseBridge.entriesToJson(todays), today)
        if (py != null) return py
        return kotlinSummary(todays)
    }

    /** Kotlin fallback mirroring `exercise.py::get_daily_summary`. */
    private fun kotlinSummary(todays: List<ExerciseEntry>): ExerciseSummary {
        var totalMinutes = 0
        var totalDistance = 0.0
        var hydration = 0
        for (e in todays) {
            totalMinutes += e.minutes
            if (e.distanceM != null) totalDistance += e.distanceM
            if (e.routineId != null) hydration++
        }
        return ExerciseSummary(
            totalMinutes = totalMinutes,
            exerciseCount = todays.size,
            totalDistanceM = Math.round(totalDistance * 100.0) / 100.0,
            hydrationCount = hydration
        )
    }
}
