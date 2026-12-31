package com.healthindia360.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.healthindia360.app.HealthIndia360App
import com.healthindia360.app.cache.ViewCache
import com.healthindia360.app.data.DailySummary
import com.healthindia360.app.data.Repository
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.data.WaterEntry
import com.healthindia360.app.python.InsightsBridge
import com.healthindia360.app.python.PythonBridge
import com.healthindia360.app.sync.HealthSyncManager
import com.healthindia360.app.widget.triggerWellnessWidgetUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class UiState(
    val entries: List<WaterEntry> = emptyList(),
    val summary: DailySummary = DailySummary(0, Repository.DEFAULT_GOAL, 0.0, 0f, 0, 0),
    val goalMl: Int = Repository.DEFAULT_GOAL,
    val nowTime: String = "08:00"
)

/**
 * Water tracker ViewModel.
 *
 * All persistence/aggregation I/O (SharedPreferences reads, JSON parse, Python
 * summary calls) runs on [Dispatchers.IO] via [viewModelScope], keeping the main
 * thread free for the first Compose frame. Coroutines are cancelled when the
 * ViewModel is cleared (onCleared via AndroidViewModel lifecycle).
 *
 * Hot computed views (sorted entries, summary) are cached in [ViewCache] keyed
 * by a cheaply-computed data hash, so rapid recompositions reuse the last
 * result instead of re-reading prefs + re-parsing JSON each time.
 */
class WaterTrackerViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = Repository(app)

    private val _state = MutableStateFlow(
        UiState(
            goalMl = repo.getGoalMl(),
            nowTime = TimeUtil.nowTime(),
            summary = DailySummary(0, repo.getGoalMl(), 0.0, 0f, 0, 0)
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var refreshJob: Job? = null

    private fun syncManager(): HealthSyncManager? =
        (getApplication<Application>() as? HealthIndia360App)?.syncManager

    init { refresh() }

    /**
     * Load today's entries + summary off the main thread. A newer refresh cancels
     * an older one still in flight, so a slow earlier load can never overwrite a
     * fresher result.
     */
    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val goalMl = repo.getGoalMl()
                val today = TimeUtil.todayStr()
                // The list is titled "Today's Log", so only show today's entries
                // (the summary already only counted today).
                val todays = repo.getEntries().filter { e -> e.date == today }.sortedBy { e -> e.time }
                Triple(goalMl, todays, repo.todaySummary(goalMl))
            }
            _state.update {
                it.copy(
                    entries = loaded.second,
                    summary = loaded.third,
                    goalMl = loaded.first,
                    nowTime = TimeUtil.nowTime()
                )
            }
        }
    }

    fun addOneOff(time: String, amountMl: Int) {
        if (!TimeUtil.isValidTime(time) || amountMl !in 1..5000) return
        viewModelScope.launch {
            val addedId = withContext(Dispatchers.IO) {
                val id = UUID.randomUUID().toString()
                val date = TimeUtil.todayStr()
                val entry = PythonBridge.logEntry(id, time, amountMl, date)
                    ?: WaterEntry(id, time, amountMl, date, WaterEntry.EntryType.ONE_OFF, true, null)
                repo.addEntry(entry)
                ViewCache.clear()
                InsightsBridge.clearPythonCache()
                id
            }
            refresh()
            triggerWellnessWidgetUpdate(getApplication())
            syncManager()?.notifyLocalMutation(namespace = "water", mutatedIds = listOf(addedId))
        }
    }

    fun addHourlySchedule(startTime: String, endTime: String, intervalHours: Int, amountMl: Int) {
        viewModelScope.launch {
            val addedIds = withContext(Dispatchers.IO) {
                val date = TimeUtil.todayStr()
                val sid = "sch_" + UUID.randomUUID().toString().take(8)
                // Python-first; the Kotlin fallback keeps schedules working while the
                // interpreter is still starting (previously this silently did nothing).
                val slots = PythonBridge.createHourlySlots(sid, startTime, endTime, intervalHours, amountMl, date)
                    .ifEmpty { kotlinSlots(sid, startTime, endTime, intervalHours, amountMl, date) }
                if (slots.isNotEmpty()) {
                    repo.addEntries(slots)
                    ViewCache.clear()
                    InsightsBridge.clearPythonCache()
                }
                slots.map { it.id }
            }
            refresh()
            triggerWellnessWidgetUpdate(getApplication())
            if (addedIds.isNotEmpty()) {
                syncManager()?.notifyLocalMutation(namespace = "water", mutatedIds = addedIds)
            }
        }
    }

    /** Kotlin mirror of `water_tracker.py::generate_hourly_slots`. */
    private fun kotlinSlots(
        scheduleId: String,
        startTime: String,
        endTime: String,
        intervalHours: Int,
        amountMl: Int,
        date: String
    ): List<WaterEntry> {
        if (!TimeUtil.isValidTime(startTime) || !TimeUtil.isValidTime(endTime)) return emptyList()
        if (intervalHours !in 1..12 || amountMl !in 1..5000) return emptyList()
        val start = TimeUtil.toMinutes(startTime)
        val end = TimeUtil.toMinutes(endTime)
        if (end < start) return emptyList()
        val slots = ArrayList<WaterEntry>()
        var current = start
        var index = 0
        while (current <= end) {
            slots.add(
                WaterEntry(
                    id = "$scheduleId-$index",
                    time = TimeUtil.fromMinutes(current),
                    amountMl = amountMl,
                    date = date,
                    type = WaterEntry.EntryType.HOURLY,
                    isDrunk = false,
                    scheduleId = scheduleId
                )
            )
            current += intervalHours * 60
            index++
        }
        return slots
    }

    fun removeEntry(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repo.removeEntry(id)
                ViewCache.clear()
                InsightsBridge.clearPythonCache()
            }
            refresh()
            triggerWellnessWidgetUpdate(getApplication())
            syncManager()?.notifyLocalMutation(namespace = "water", deletedIds = listOf(id))
        }
    }

    fun removeSchedule(scheduleId: String) {
        viewModelScope.launch {
            val removedIds = withContext(Dispatchers.IO) {
                val targetIds = repo.getEntries()
                    .filter { it.scheduleId == scheduleId }
                    .map { it.id }
                repo.removeSchedule(scheduleId)
                ViewCache.clear()
                InsightsBridge.clearPythonCache()
                targetIds
            }
            refresh()
            triggerWellnessWidgetUpdate(getApplication())
            if (removedIds.isNotEmpty()) {
                syncManager()?.notifyLocalMutation(namespace = "water", deletedIds = removedIds)
            }
        }
    }

    fun toggleDrunk(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repo.toggleDrunk(id)
                ViewCache.clear()
                InsightsBridge.clearPythonCache()
            }
            refresh()
            triggerWellnessWidgetUpdate(getApplication())
            syncManager()?.notifyLocalMutation(namespace = "water", mutatedIds = listOf(id))
        }
    }

    fun setGoal(ml: Int) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repo.setGoalMl(ml)
                ViewCache.clear()
                InsightsBridge.clearPythonCache()
            }
            refresh()
            triggerWellnessWidgetUpdate(getApplication())
            syncManager()?.notifyLocalMutation(goalsChanged = true)
        }
    }
}
