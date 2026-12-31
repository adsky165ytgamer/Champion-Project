package com.healthindia360.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.healthindia360.app.HealthIndia360App
import com.healthindia360.app.cache.ViewCache
import com.healthindia360.app.data.ExerciseEntry
import com.healthindia360.app.data.ExerciseRoutine
import com.healthindia360.app.data.ExerciseSummary
import com.healthindia360.app.data.ExerciseType
import com.healthindia360.app.data.ExerciseRepository
import com.healthindia360.app.data.Focus
import com.healthindia360.app.data.Intensity
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.data.HydrationPoint
import com.healthindia360.app.python.ExerciseBridge
import com.healthindia360.app.python.InsightsBridge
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

data class ExerciseUiState(
    val entries: List<ExerciseEntry> = emptyList(),
    val routines: List<ExerciseRoutine> = emptyList(),
    val summary: ExerciseSummary = ExerciseSummary(),
    val nowTime: String = "08:00"
)

/**
 * Exercise tracker ViewModel.
 *
 * All persistence/aggregation I/O runs on [Dispatchers.IO] via [viewModelScope],
 * keeping the main thread free for composition. Coroutines cancel when the
 * ViewModel clears. Hot computed views cached in [ViewCache].
 */
class ExerciseViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = ExerciseRepository(app)

    private val _state = MutableStateFlow(
        ExerciseUiState(nowTime = TimeUtil.nowTime())
    )
    val state: StateFlow<ExerciseUiState> = _state.asStateFlow()

    private var refreshJob: Job? = null

    private fun syncManager(): HealthSyncManager? =
        (getApplication<Application>() as? HealthIndia360App)?.syncManager

    init { refresh() }

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val today = TimeUtil.todayStr()
                // Only today's sessions belong in the "today" list.
                val todays = repo.getEntries().filter { e -> e.date == today }.sortedBy { e -> e.time }
                Triple(todays, repo.getRoutines(), repo.todaySummary())
            }
            _state.update {
                it.copy(
                    entries = loaded.first,
                    routines = loaded.second,
                    summary = loaded.third,
                    nowTime = TimeUtil.nowTime()
                )
            }
        }
    }

    /** Log a one-off exercise session with dynamic fields. */
    fun logExercise(
        exerciseType: ExerciseType,
        minutes: Int,
        distanceM: Double? = null,
        intensity: Intensity? = null,
        focus: Focus? = null,
        notes: String = "",
        customName: String = ""
    ) {
        if (minutes <= 0) return
        viewModelScope.launch {
            val addedId = withContext(Dispatchers.IO) {
                val id = UUID.randomUUID().toString()
                val date = TimeUtil.todayStr()
                val time = TimeUtil.nowTime()
                val entry = ExerciseBridge.logExercise(
                    id, exerciseType, minutes, date, time, distanceM, intensity, focus, notes, customName
                ) ?: ExerciseEntry(id, exerciseType, minutes, date, time, distanceM, intensity, focus, notes, customName)
                repo.addEntry(entry)
                ViewCache.clear()
                InsightsBridge.clearPythonCache()
                id
            }
            refresh()
            triggerWellnessWidgetUpdate(getApplication())
            syncManager()?.notifyLocalMutation(namespace = "exercise", mutatedIds = listOf(addedId))
        }
    }

    /** Run a saved routine: log a session derived from the routine, marking hydration. */
    fun runRoutine(routine: ExerciseRoutine) {
        viewModelScope.launch {
            val addedId = withContext(Dispatchers.IO) {
                val id = UUID.randomUUID().toString()
                val date = TimeUtil.todayStr()
                val time = TimeUtil.nowTime()
                val entry = ExerciseBridge.logExercise(
                    id, routine.exerciseType, routine.targetMinutes, date, time,
                    routine.targetDistanceM, null, null, "", routine.customName, routine.id
                ) ?: ExerciseEntry(
                    id, routine.exerciseType, routine.targetMinutes, date, time,
                    routine.targetDistanceM, null, null, "", routine.customName,
                    ExerciseEntry.EntryType.ROUTINE, routine.id
                )
                repo.addEntry(entry)
                ViewCache.clear()
                InsightsBridge.clearPythonCache()
                id
            }
            refresh()
            triggerWellnessWidgetUpdate(getApplication())
            syncManager()?.notifyLocalMutation(namespace = "exercise", mutatedIds = listOf(addedId))
        }
    }

    fun createRoutine(
        name: String,
        exerciseType: ExerciseType,
        targetMinutes: Int,
        targetDistanceM: Double? = null,
        customName: String = "",
        hydrationPoints: List<HydrationPoint> = emptyList()
    ) {
        if (targetMinutes <= 0 || name.isBlank()) return
        viewModelScope.launch {
            val addedId = withContext(Dispatchers.IO) {
                val id = "rt_" + UUID.randomUUID().toString().take(8)
                val date = TimeUtil.todayStr()
                val routine = ExerciseBridge.createRoutine(
                    id, name.trim(), exerciseType, targetMinutes, targetDistanceM, customName, hydrationPoints, date
                ) ?: ExerciseRoutine(id, name.trim(), exerciseType, targetMinutes, targetDistanceM, customName, hydrationPoints, date)
                repo.addRoutine(routine)
                ViewCache.clear()
                InsightsBridge.clearPythonCache()
                id
            }
            refresh()
            syncManager()?.notifyLocalMutation(namespace = "routine", mutatedIds = listOf(addedId))
        }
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
            syncManager()?.notifyLocalMutation(namespace = "exercise", deletedIds = listOf(id))
        }
    }

    fun removeRoutine(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repo.removeRoutine(id)
                ViewCache.clear()
                InsightsBridge.clearPythonCache()
            }
            refresh()
            syncManager()?.notifyLocalMutation(namespace = "routine", deletedIds = listOf(id))
        }
    }

    fun resetToday() {
        viewModelScope.launch {
            val removedIds = withContext(Dispatchers.IO) {
                val today = TimeUtil.todayStr()
                val todaysIds = repo.getEntries().filter { it.date == today }.map { it.id }
                repo.resetToday()
                ViewCache.clear()
                InsightsBridge.clearPythonCache()
                todaysIds
            }
            refresh()
            triggerWellnessWidgetUpdate(getApplication())
            if (removedIds.isNotEmpty()) {
                syncManager()?.notifyLocalMutation(namespace = "exercise", deletedIds = removedIds)
            }
        }
    }
}
