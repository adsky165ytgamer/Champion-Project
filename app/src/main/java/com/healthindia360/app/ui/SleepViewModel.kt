package com.healthindia360.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.healthindia360.app.HealthIndia360App
import com.healthindia360.app.cache.ViewCache
import com.healthindia360.app.data.SleepDailySummary
import com.healthindia360.app.data.SleepDefaults
import com.healthindia360.app.data.SleepEntry
import com.healthindia360.app.data.SleepMath
import com.healthindia360.app.data.SleepRepository
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.python.InsightsBridge
import com.healthindia360.app.python.SleepBridge
import com.healthindia360.app.reminder.SleepReminders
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

data class SleepUiState(
    /** Entries from the last 7 days, newest first. */
    val entries: List<SleepEntry> = emptyList(),
    val summary: SleepDailySummary = SleepDailySummary(),
    val goalHours: Double = SleepDefaults.DEFAULT_GOAL_HOURS,
    val typicalBedtime: String? = null,
    val typicalWake: String? = null,
    val remindersEnabled: Boolean = false,
    /** The most recently deleted entry, kept so the user can undo. */
    val lastDeleted: SleepEntry? = null,
    val today: String = TimeUtil.todayStr()
)

/**
 * Sleep ViewModel. Every SharedPreferences read/write, JSON parse and bridge call runs on
 * Dispatchers.IO; hot summaries live in [ViewCache] and both caches (Kotlin + Python) are
 * cleared on every mutation.
 */
class SleepViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SleepRepository(app)

    private val _state = MutableStateFlow(
        SleepUiState(goalHours = repo.getGoalHours(), remindersEnabled = repo.isRemindersEnabled())
    )
    val state: StateFlow<SleepUiState> = _state.asStateFlow()

    private var refreshJob: Job? = null

    private fun syncManager(): HealthSyncManager? =
        (getApplication<Application>() as? HealthIndia360App)?.syncManager

    init { refresh() }

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val today = TimeUtil.todayStr()
                val goal = repo.getGoalHours()
                val recent = repo.getRecentEntries(SleepDefaults.WINDOW_DAYS, today)
                    .sortedWith(compareByDescending<SleepEntry> { it.dateKey }.thenByDescending { it.updatedAtEpochMs })
                val key = "sleep:$today:$goal:${recent.hashCode()}:${recent.size}"
                val summary = ViewCache.getOrCompute(key) { SleepBridge.dailySummary(recent, today, goal) }
                SleepUiState(
                    entries = recent,
                    summary = summary,
                    goalHours = goal,
                    typicalBedtime = repo.typicalBedtime(),
                    typicalWake = repo.typicalWake(),
                    remindersEnabled = repo.isRemindersEnabled(),
                    today = today
                )
            }
            _state.update { loaded.copy(lastDeleted = it.lastDeleted) }
        }
    }

    /** Log a sleep session (wake-up date = today). Invalid or zero-length input is ignored. */
    fun logEntry(
        bedtime: String,
        wakeTime: String,
        quality: Int = SleepDefaults.DEFAULT_QUALITY,
        type: SleepEntry.EntryType = SleepEntry.EntryType.ONE_OFF,
        note: String = ""
    ) {
        viewModelScope.launch {
            val savedId = withContext(Dispatchers.IO) {
                val entry = SleepBridge.buildEntry(
                    null, TimeUtil.todayStr(), bedtime, wakeTime, quality, type, note, System.currentTimeMillis()
                ) ?: return@withContext null
                repo.addEntry(entry)
                afterMutation()
                entry.id
            }
            if (savedId != null) {
                _state.update { it.copy(lastDeleted = null) }
                refresh()
                triggerWellnessWidgetUpdate(getApplication())
                syncManager()?.notifyLocalMutation(namespace = "sleep", mutatedIds = listOf(savedId))
            }
        }
    }

    /** One-tap preset: sleep of [hours], ending at the typical wake-up (or 07:00). */
    fun logPreset(hours: Double) {
        val minutes = Math.round(hours * 60.0).toInt()
        val wake = _state.value.typicalWake ?: SleepDefaults.DEFAULT_WAKE
        val wakeMin = SleepMath.minutesOfDay(wake) ?: return
        val bedMin = ((wakeMin - minutes) % 1440 + 1440) % 1440
        logEntry(TimeUtil.fromMinutes(bedMin), wake)
    }

    fun removeEntry(id: String) {
        val removed = _state.value.entries.firstOrNull { it.id == id }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repo.removeEntry(id)
                afterMutation()
            }
            _state.update { it.copy(lastDeleted = removed) }
            refresh()
            triggerWellnessWidgetUpdate(getApplication())
            syncManager()?.notifyLocalMutation(namespace = "sleep", deletedIds = listOf(id))
        }
    }

    fun undoRemove() {
        val entry = _state.value.lastDeleted ?: return
        viewModelScope.launch {
            val restoredId = withContext(Dispatchers.IO) {
                repo.addEntry(entry.copy(updatedAtEpochMs = System.currentTimeMillis()))
                afterMutation()
                entry.id
            }
            _state.update { it.copy(lastDeleted = null) }
            refresh()
            triggerWellnessWidgetUpdate(getApplication())
            syncManager()?.notifyLocalMutation(namespace = "sleep", mutatedIds = listOf(restoredId))
        }
    }

    fun dismissUndo() {
        _state.update { it.copy(lastDeleted = null) }
    }

    fun setGoalHours(hours: Double) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repo.setGoalHours(hours)
                invalidateCaches()
            }
            refresh()
            triggerWellnessWidgetUpdate(getApplication())
            syncManager()?.notifyLocalMutation(goalsChanged = true)
        }
    }

    fun setRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repo.setRemindersEnabled(enabled)
                if (enabled) SleepReminders.schedule(getApplication()) else SleepReminders.cancel(getApplication())
            }
            refresh()
            syncManager()?.notifyLocalMutation(goalsChanged = true)
        }
    }

    /** Runs on IO after any write: drop stale caches and re-arm reminders for the new typical window. */
    private fun afterMutation() {
        invalidateCaches()
        if (repo.isRemindersEnabled()) SleepReminders.schedule(getApplication())
    }

    private fun invalidateCaches() {
        ViewCache.clear()
        SleepBridge.clearPythonCache()
        InsightsBridge.clearPythonCache()
    }
}
