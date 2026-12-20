package com.healthindia360.app.data

import android.content.Context
import android.content.SharedPreferences
import com.healthindia360.app.python.SleepBridge
import java.time.LocalDate

/**
 * Persists sleep entries, the daily goal and a derived "typical sleep window" as JSON /
 * primitives in SharedPreferences (`healthindia360_sleep_prefs`).
 *
 * Mutations are synchronized (read-modify-write), and entries merge by id with
 * Last-Write-Wins on `updatedAtEpochMs`, so a local import/export or sync never duplicates.
 */
class SleepRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("healthindia360_sleep_prefs", Context.MODE_PRIVATE)

    // -- Entries ------------------------------------------------------------

    fun getEntries(): List<SleepEntry> = SleepJson.parseEntries(prefs.getString(KEY_ENTRIES, null))

    @Synchronized
    private fun save(entries: List<SleepEntry>) {
        prefs.edit().putString(KEY_ENTRIES, SleepJson.entriesToJson(entries)).apply()
        recomputeTypicalWindow(entries)
    }

    /** Insert, or replace the entry with the same id (Last-Write-Wins). */
    @Synchronized
    fun addEntry(entry: SleepEntry) {
        val current = getEntries()
        val existing = current.firstOrNull { it.id == entry.id }
        if (existing != null && existing.updatedAtEpochMs > entry.updatedAtEpochMs) return
        save(current.filterNot { it.id == entry.id } + entry)
    }

    @Synchronized
    fun updateEntry(entry: SleepEntry): Boolean {
        val current = getEntries()
        val existing = current.firstOrNull { it.id == entry.id } ?: return false
        if (existing.updatedAtEpochMs > entry.updatedAtEpochMs) return false
        save(current.map { if (it.id == entry.id) entry else it })
        return true
    }

    @Synchronized
    fun removeEntry(id: String) {
        save(getEntries().filterNot { it.id == id })
    }

    /** UUID-deduplicated merge. The newer `updatedAtEpochMs` wins; ties keep the existing entry. Returns changes. */
    @Synchronized
    fun mergeEntries(incoming: List<SleepEntry>): Int {
        val byId = LinkedHashMap<String, SleepEntry>()
        getEntries().forEach { byId[it.id] = it }
        var changed = 0
        for (e in incoming) {
            val existing = byId[e.id]
            if (existing == null || e.updatedAtEpochMs > existing.updatedAtEpochMs) {
                byId[e.id] = e
                changed++
            }
        }
        if (changed > 0) save(byId.values.toList())
        return changed
    }

    @Synchronized
    fun replaceAllEntries(entries: List<SleepEntry>) {
        save(entries)
    }

    fun getEntriesForDate(dateKey: String): List<SleepEntry> = getEntries().filter { it.dateKey == dateKey }

    /** Entries whose wake-up date is within the last [days] days, ending at [endDate] (inclusive). */
    fun getRecentEntries(days: Int = SleepDefaults.WINDOW_DAYS, endDate: String = TimeUtil.todayStr()): List<SleepEntry> {
        val start = runCatching { LocalDate.parse(endDate).minusDays(days - 1L).toString() }.getOrDefault(endDate)
        return getEntries().filter { it.dateKey >= start && it.dateKey <= endDate }
    }

    fun todaySummary(goalHours: Double = getGoalHours()): SleepDailySummary {
        val today = TimeUtil.todayStr()
        return SleepBridge.dailySummary(getRecentEntries(SleepDefaults.WINDOW_DAYS, today), today, goalHours)
    }

    // -- Goal ---------------------------------------------------------------

    fun getGoalHours(): Double =
        SleepMath.validateGoalHours(prefs.getFloat(KEY_GOAL, SleepDefaults.DEFAULT_GOAL_HOURS.toFloat()).toDouble())

    fun setGoalHours(hours: Double) {
        prefs.edit().putFloat(KEY_GOAL, SleepMath.validateGoalHours(hours).toFloat()).apply()
    }

    // -- Reminders flag -----------------------------------------------------

    fun isRemindersEnabled(): Boolean = prefs.getBoolean(KEY_REMINDERS, false)

    fun setRemindersEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REMINDERS, enabled).apply()
    }

    // -- Typical sleep window (behavioural signal for the runtime) -----------

    /**
     * Typical (median) bedtime and wake-up, in minutes of day, or null until at least
     * two nights are logged. Cheap enough to read from the sensor controller.
     */
    fun quietWindow(): Pair<Int, Int>? {
        val bed = prefs.getInt(KEY_TYPICAL_BED, -1)
        val wake = prefs.getInt(KEY_TYPICAL_WAKE, -1)
        return if (bed < 0 || wake < 0) null else bed to wake
    }

    /** "HH:mm" strings for the UI / reminders. */
    fun typicalBedtime(): String? = quietWindow()?.let { TimeUtil.fromMinutes(it.first) }
    fun typicalWake(): String? = quietWindow()?.let { TimeUtil.fromMinutes(it.second) }

    private fun recomputeTypicalWindow(entries: List<SleepEntry>) {
        val recent = entries.sortedByDescending { it.dateKey }.take(14)
        if (recent.size < 2) {
            prefs.edit().remove(KEY_TYPICAL_BED).remove(KEY_TYPICAL_WAKE).apply()
            return
        }
        // Bedtimes after midnight (before noon) are shifted by 24h so 23:30 and 00:30 sit close together.
        val beds = recent.mapNotNull { SleepMath.minutesOfDay(it.bedtime) }
            .map { if (it < 12 * 60) it + 1440 else it }.sorted()
        val wakes = recent.mapNotNull { SleepMath.minutesOfDay(it.wakeTime) }.sorted()
        if (beds.isEmpty() || wakes.isEmpty()) return
        prefs.edit()
            .putInt(KEY_TYPICAL_BED, beds[beds.size / 2] % 1440)
            .putInt(KEY_TYPICAL_WAKE, wakes[wakes.size / 2])
            .apply()
    }

    companion object {
        private const val KEY_ENTRIES = "sleep_entries_json"
        private const val KEY_GOAL = "sleep_goal_hours"
        private const val KEY_REMINDERS = "sleep_reminders_enabled"
        private const val KEY_TYPICAL_BED = "sleep_typical_bed_min"
        private const val KEY_TYPICAL_WAKE = "sleep_typical_wake_min"
    }
}
