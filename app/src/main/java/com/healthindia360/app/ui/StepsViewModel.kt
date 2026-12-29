package com.healthindia360.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.healthindia360.app.HealthIndia360App
import com.healthindia360.app.cache.ViewCache
import com.healthindia360.app.data.StepDefaults
import com.healthindia360.app.data.StepEntry
import com.healthindia360.app.data.StepSummary
import com.healthindia360.app.data.StrideConfig
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.data.StridePreset
import com.healthindia360.app.data.StepsRepository
import com.healthindia360.app.data.WalkType
import com.healthindia360.app.python.InsightsBridge
import com.healthindia360.app.python.StepsBridge
import com.healthindia360.app.supercore.BrokerActivitySnapshot
import com.healthindia360.app.supercore.BrokerActivityStatus
import com.healthindia360.app.supercore.BrokerResult
import com.healthindia360.app.supercore.BrokerUiState
import com.healthindia360.app.supercore.SuperCoreBrokerClient
import com.healthindia360.app.supercore.toUiState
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

data class BrokerActivityOverview(
    val status: BrokerActivityStatus,
    val snapshot: BrokerActivitySnapshot?
)

data class StepsUiState(
    val entries: List<StepEntry> = emptyList(),
    val summary: StepSummary = StepSummary(goal = StepDefaults.DEFAULT_GOAL),
    val goal: Int = StepDefaults.DEFAULT_GOAL,
    val stride: StrideConfig = StrideConfig(StridePreset.AVERAGE.key, 0.75),
    val nowTime: String = "08:00",
    val deviceActivityState: BrokerUiState<BrokerActivityOverview> = BrokerUiState.Loading,
    val isRefreshingDeviceActivity: Boolean = false
)

/**
 * Step counter ViewModel.
 *
 * All persistence/aggregation I/O and SuperCore activity IPC run on [Dispatchers.IO]
 * via [viewModelScope], keeping the main thread free. Coroutines cancel when the ViewModel clears.
 */
class StepsViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = StepsRepository(app)
    internal var brokerClient: SuperCoreBrokerClient = SuperCoreBrokerClient.default

    private val _state = MutableStateFlow(
        StepsUiState(
            goal = repo.getGoal(),
            stride = repo.getStrideConfig(),
            nowTime = TimeUtil.nowTime()
        )
    )
    val state: StateFlow<StepsUiState> = _state.asStateFlow()

    private var refreshJob: Job? = null
    private var deviceActivityJob: Job? = null

    private fun syncManager(): HealthSyncManager? =
        (getApplication<Application>() as? HealthIndia360App)?.syncManager

    init { refresh() }

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val goal = repo.getGoal()
                val stride = repo.getStrideConfig()
                val today = TimeUtil.todayStr()
                // "Today's Steps" must list only today's entries.
                val todays = repo.getEntries().filter { e -> e.date == today }.sortedBy { e -> e.time }
                Triple(Pair(goal, stride), todays, repo.todaySummary(goal, stride.strideMeters))
            }
            _state.update {
                it.copy(
                    entries = loaded.second,
                    summary = loaded.third,
                    goal = loaded.first.first,
                    stride = loaded.first.second,
                    nowTime = TimeUtil.nowTime()
                )
            }
        }
    }

    fun refreshDeviceActivity() {
        val app = getApplication<Application>()
        deviceActivityJob?.cancel()
        deviceActivityJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    deviceActivityState = BrokerUiState.Loading,
                    isRefreshingDeviceActivity = true
                )
            }
            val statusRes = brokerClient.getActivityStatus(app)
            if (statusRes is BrokerResult.Failure) {
                _state.update {
                    it.copy(
                        deviceActivityState = statusRes.toUiState(),
                        isRefreshingDeviceActivity = false
                    )
                }
                return@launch
            }
            val status = (statusRes as BrokerResult.Success).value
            val snapRes = brokerClient.getActivitySnapshot(app)
            val nextState = when (snapRes) {
                is BrokerResult.Success -> BrokerUiState.Success(
                    BrokerActivityOverview(status = status, snapshot = snapRes.value)
                )
                is BrokerResult.Failure -> snapRes.toUiState()
            }
            _state.update {
                it.copy(
                    deviceActivityState = nextState,
                    isRefreshingDeviceActivity = false
                )
            }
        }
    }

    /** Add manual steps with a chosen walk type (primary, reliable flow). */
    fun addSteps(steps: Int, walkType: WalkType) = addEntry(steps, walkType, StepEntry.EntryType.ONE_OFF)

    /** Add sensor-detected steps explicitly synced from SuperCore snapshot. */
    fun addSensorSteps(steps: Int) = addEntry(steps, WalkType.CASUAL, StepEntry.EntryType.SENSOR)

    private fun addEntry(steps: Int, walkType: WalkType, type: StepEntry.EntryType) {
        if (steps <= 0) return
        viewModelScope.launch {
            val addedId = withContext(Dispatchers.IO) {
                val id = UUID.randomUUID().toString()
                val date = TimeUtil.todayStr()
                val time = TimeUtil.nowTime()
                val entry = StepsBridge.addSteps(id, steps, date, walkType, time, type)
                    ?: StepEntry(id, steps, date, walkType, time, type)
                repo.addEntry(entry)
                ViewCache.clear()
                InsightsBridge.clearPythonCache()
                id
            }
            refresh()
            triggerWellnessWidgetUpdate(getApplication())
            syncManager()?.notifyLocalMutation(namespace = "steps", mutatedIds = listOf(addedId))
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
            syncManager()?.notifyLocalMutation(namespace = "steps", deletedIds = listOf(id))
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
                syncManager()?.notifyLocalMutation(namespace = "steps", deletedIds = removedIds)
            }
        }
    }

    fun setStride(meters: Double) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val cfg = StepsBridge.setStride(meters) ?: StrideConfig(StridePreset.CUSTOM.key, meters)
                repo.setStride(cfg)
                ViewCache.clear()
                InsightsBridge.clearPythonCache()
            }
            refresh()
            triggerWellnessWidgetUpdate(getApplication())
            syncManager()?.notifyLocalMutation(goalsChanged = true)
        }
    }

    fun setGoal(steps: Int) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repo.setGoal(steps)
                ViewCache.clear()
                InsightsBridge.clearPythonCache()
            }
            refresh()
            triggerWellnessWidgetUpdate(getApplication())
            syncManager()?.notifyLocalMutation(goalsChanged = true)
        }
    }
}
