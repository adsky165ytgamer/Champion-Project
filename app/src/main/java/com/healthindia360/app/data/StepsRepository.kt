package com.healthindia360.app.data

import android.content.Context
import android.content.SharedPreferences
import com.healthindia360.app.python.StepsBridge

/**
 * Persists step entries, stride config, goal, and walk context as JSON in
 * SharedPreferences. The Python bridge is the source of truth for validation
 * & aggregation; the Repository stores the raw entry list and re-derives the
 * summary through Python (falling back to equivalent Kotlin logic if the
 * bridge is unavailable).
 */
class StepsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("healthindia360_steps", Context.MODE_PRIVATE)

    private val entryKey = "steps_entries_json"
    private val goalKey = "steps_goal"
    private val stridePresetKey = "steps_stride_preset"
    private val strideMKey = "steps_stride_m"

    // -- Goal ---------------------------------------------------------------

    fun getGoal(): Int = prefs.getInt(goalKey, StepDefaults.DEFAULT_GOAL)

    fun setGoal(steps: Int) {
        prefs.edit().putInt(goalKey, steps.coerceIn(100, 100_000)).apply()
    }

    // -- Stride -------------------------------------------------------------

    fun getStrideConfig(): StrideConfig {
        val preset = prefs.getString(stridePresetKey, StridePreset.AVERAGE.key) ?: StridePreset.AVERAGE.key
        val meters = prefs.getFloat(strideMKey, 0.75f).toDouble()
        return StrideConfig(preset = preset, strideMeters = meters)
    }

    fun setStride(cfg: StrideConfig) {
        prefs.edit()
            .putString(stridePresetKey, cfg.preset)
            .putFloat(strideMKey, cfg.strideMeters.toFloat())
            .apply()
    }

    // -- Entries ------------------------------------------------------------

    fun getEntries(): List<StepEntry> = runCatching {
        val raw = prefs.getString(entryKey, null) ?: return emptyList()
        val arr = org.json.JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            StepEntry(
                id = o.optString("id"),
                steps = o.optInt("steps", 0),
                date = o.optString("date"),
                walkType = WalkType.fromKey(o.optString("walkType", "casual")),
                time = o.optString("time"),
                type = if (o.optString("type") == "sensor") StepEntry.EntryType.SENSOR else StepEntry.EntryType.ONE_OFF
            )
        }
    }.getOrDefault(emptyList())

    fun saveEntries(entries: List<StepEntry>) {
        val arr = org.json.JSONArray()
        for (e in entries) {
            val o = org.json.JSONObject()
            o.put("id", e.id)
            o.put("steps", e.steps)
            o.put("date", e.date)
            o.put("walkType", e.walkType.key)
            o.put("time", e.time)
            o.put("type", if (e.type == StepEntry.EntryType.SENSOR) "sensor" else "one_off")
            arr.put(o)
        }
        prefs.edit().putString(entryKey, arr.toString()).apply()
    }

    @Synchronized
    fun addEntry(entry: StepEntry) {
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

    // -- Summary (Python-first, Kotlin fallback) ---------------------------

    fun todaySummary(goal: Int, strideM: Double): StepSummary {
        val today = TimeUtil.todayStr()
        val todays = getEntries().filter { it.date == today }
        val py = StepsBridge.getDailySummary(StepsBridge.entriesToJson(todays), goal, strideM)
        if (py != null) return py
        return kotlinSummary(todays, goal, strideM)
    }

    /** Kotlin fallback mirroring `steps.py::get_daily_summary`. */
    private fun kotlinSummary(todays: List<StepEntry>, goal: Int, strideM: Double): StepSummary {
        var totalSteps = 0
        var calories = 0.0
        var minutes = 0.0
        for (e in todays) {
            totalSteps += e.steps
            calories += e.steps * (WALK_CALORIES[e.walkType] ?: 0.0)
            minutes += e.steps / 1000.0 * (WALK_MIN_PER_1000[e.walkType] ?: 0)
        }
        val distanceKm = round3(totalSteps * strideM / 1000.0)
        val progress = (totalSteps.toFloat() / goal.toFloat() * 100f).coerceIn(0f, 100f)
        return StepSummary(
            totalSteps = totalSteps,
            distanceKm = distanceKm,
            distanceM = (distanceKm * 1000.0).toInt(),
            goal = goal,
            progressPercent = progress,
            estimatedCalories = round1(calories),
            estimatedMinutes = minutes.toInt(),
            entryCount = todays.size
        )
    }

    private fun round3(v: Double): Double = Math.round(v * 1000.0) / 1000.0
    private fun round1(v: Double): Double = Math.round(v * 10.0) / 10.0

    companion object {
        // Mirrors WALK_TYPES in steps.py (estimates only, not medical advice).
        private val WALK_CALORIES = mapOf(
            WalkType.CASUAL to 0.04,
            WalkType.BRISK to 0.06,
            WalkType.INDOOR to 0.03
        )
        private val WALK_MIN_PER_1000 = mapOf(
            WalkType.CASUAL to 11,
            WalkType.BRISK to 8,
            WalkType.INDOOR to 14
        )
    }
}
