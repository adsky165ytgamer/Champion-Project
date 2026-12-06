package com.healthindia360.app.python

import com.chaquo.python.Python
import com.healthindia360.app.data.ExerciseEntry
import com.healthindia360.app.data.ExerciseRoutine
import com.healthindia360.app.data.ExerciseSummary
import com.healthindia360.app.data.ExerciseType
import com.healthindia360.app.data.Focus
import com.healthindia360.app.data.HydrationPoint
import com.healthindia360.app.data.HydrationType
import com.healthindia360.app.data.Intensity
import org.json.JSONArray
import org.json.JSONObject

/**
 * Chaquopy bridge to `exercise.py`.
 *
 * Mirrors every Kotlin Exercise Tracker operation on the Python side.
 *
 * How Python updates reflect in Kotlin:
 *  1. Kotlin calls a Python function (e.g. `log_exercise`, `create_routine`,
 *     `get_daily_summary`).
 *  2. Python validates + computes and returns a dict/list.
 *  3. This bridge serialises the result to JSON via Python's `json.dumps`.
 *  4. Kotlin parses the JSON with `org.json` into [ExerciseEntry] /
 *     [ExerciseRoutine] / [ExerciseSummary] and the Repository re-emits them
 *     as a StateFlow, so the Compose UI updates instantly.
 *
 * If Python is unavailable, every method returns null/empty and the Repository
 * falls back to equivalent Kotlin logic — the app never crashes because of the bridge.
 */
object ExerciseBridge {

    /**
     * Python is started once by [PythonBridge.init] (via PythonInitializer). This
     * bridge used to keep its own `started` flag that nothing ever set, so it
     * silently stayed on the Kotlin fallback forever.
     */
    fun isAvailable(): Boolean = PythonBridge.isAvailable()

    private fun module() = Python.getInstance().getModule("exercise")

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

    fun logExercise(
        entryId: String,
        exerciseType: ExerciseType,
        minutes: Int,
        date: String,
        time: String = "",
        distanceM: Double? = null,
        intensity: Intensity? = null,
        focus: Focus? = null,
        notes: String = "",
        customName: String = "",
        routineId: String? = null
    ): ExerciseEntry? {
        val json = callJson(
            "log_exercise", entryId, exerciseType.key, minutes, date, time,
            distanceM, intensity?.key, focus?.key, notes, customName
        ) ?: return null
        return try {
            parseEntry(JSONObject(json), routineId)
        } catch (_: Throwable) {
            null
        }
    }

    fun createRoutine(
        routineId: String,
        name: String,
        exerciseType: ExerciseType,
        targetMinutes: Int,
        targetDistanceM: Double? = null,
        customName: String = "",
        hydrationPoints: List<HydrationPoint> = emptyList(),
        date: String = ""
    ): ExerciseRoutine? {
        val pointsJson = hydrationPointsToJson(hydrationPoints)
        val json = callJson(
            "create_routine", routineId, name, exerciseType.key, targetMinutes,
            targetDistanceM, customName, pointsJson, date
        ) ?: return null
        return try {
            parseRoutine(JSONObject(json))
        } catch (_: Throwable) {
            null
        }
    }

    fun getDailySummary(entriesJson: String, date: String): ExerciseSummary? {
        val json = callJson("get_daily_summary", entriesJson, date) ?: return null
        return try {
            val o = JSONObject(json)
            ExerciseSummary(
                totalMinutes = o.optInt("totalMinutes", 0),
                exerciseCount = o.optInt("exerciseCount", 0),
                totalDistanceM = o.optDouble("totalDistanceM", 0.0),
                hydrationCount = o.optInt("hydrationCount", 0)
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun resetToday(entriesJson: String): List<ExerciseEntry>? {
        val json = callJson("reset_today", entriesJson) ?: return null
        return try {
            val o = JSONObject(json)
            parseEntries(o.optJSONArray("entries"))
        } catch (_: Throwable) {
            null
        }
    }

    fun deleteEntry(entriesJson: String, entryId: String): List<ExerciseEntry>? {
        val json = callJson("delete_entry", entriesJson, entryId) ?: return null
        return try {
            val o = JSONObject(json)
            parseEntries(o.optJSONArray("entries"))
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

    // -- Parsing / serialising ----------------------------------------------

    private fun parseEntry(o: JSONObject, routineId: String?): ExerciseEntry {
        val dist = if (o.isNull("distanceM")) null else o.optDouble("distanceM", 0.0)
        return ExerciseEntry(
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
            type = if (routineId != null) ExerciseEntry.EntryType.ROUTINE else ExerciseEntry.EntryType.ONE_OFF,
            routineId = if (o.isNull("routineId")) routineId else o.optString("routineId").ifBlank { null }
        )
    }

    private fun parseRoutine(o: JSONObject): ExerciseRoutine {
        val dist = if (o.isNull("targetDistanceM")) null else o.optDouble("targetDistanceM", 0.0)
        return ExerciseRoutine(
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

    private fun parseHydrationPoints(arr: JSONArray?): List<HydrationPoint> {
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

    private fun parseEntries(arr: JSONArray?): List<ExerciseEntry> {
        if (arr == null) return emptyList()
        return List(arr.length()) { i -> parseEntry(arr.getJSONObject(i), null) }
    }

    fun entriesToJson(entries: List<ExerciseEntry>): String {
        val arr = JSONArray()
        for (e in entries) {
            val o = JSONObject()
            o.put("id", e.id)
            o.put("exerciseType", e.exerciseType.key)
            o.put("minutes", e.minutes)
            o.put("date", e.date)
            o.put("time", e.time)
            if (e.distanceM != null) o.put("distanceM", e.distanceM) else o.put("distanceM", JSONObject.NULL)
            if (e.intensity != null) o.put("intensity", e.intensity.key) else o.put("intensity", JSONObject.NULL)
            if (e.focus != null) o.put("focus", e.focus.key) else o.put("focus", JSONObject.NULL)
            o.put("notes", e.notes)
            o.put("customName", e.customName)
            o.put("type", if (e.type == ExerciseEntry.EntryType.ROUTINE) "routine" else "one_off")
            if (e.routineId != null) o.put("routineId", e.routineId) else o.put("routineId", JSONObject.NULL)
            arr.put(o)
        }
        return arr.toString()
    }

    fun routinesToJson(routines: List<ExerciseRoutine>): String {
        val arr = JSONArray()
        for (r in routines) {
            val o = JSONObject()
            o.put("id", r.id)
            o.put("name", r.name)
            o.put("exerciseType", r.exerciseType.key)
            o.put("targetMinutes", r.targetMinutes)
            if (r.targetDistanceM != null) o.put("targetDistanceM", r.targetDistanceM) else o.put("targetDistanceM", JSONObject.NULL)
            o.put("customName", r.customName)
            o.put("createdAt", r.createdAt)
            val pArr = JSONArray()
            for (p in r.hydrationPoints) {
                val po = JSONObject()
                po.put("type", p.type.key)
                if (p.everyMinutes != null) po.put("everyMinutes", p.everyMinutes) else po.put("everyMinutes", JSONObject.NULL)
                if (p.offsetMinutes != null) po.put("offsetMinutes", p.offsetMinutes) else po.put("offsetMinutes", JSONObject.NULL)
                po.put("amountMl", p.amountMl)
                pArr.put(po)
            }
            o.put("hydrationPoints", pArr)
            arr.put(o)
        }
        return arr.toString()
    }

    private fun hydrationPointsToJson(points: List<HydrationPoint>): String {
        val arr = JSONArray()
        for (p in points) {
            val o = JSONObject()
            o.put("type", p.type.key)
            if (p.everyMinutes != null) o.put("everyMinutes", p.everyMinutes) else o.put("everyMinutes", JSONObject.NULL)
            if (p.offsetMinutes != null) o.put("offsetMinutes", p.offsetMinutes) else o.put("offsetMinutes", JSONObject.NULL)
            o.put("amountMl", p.amountMl)
            arr.put(o)
        }
        return arr.toString()
    }
}
