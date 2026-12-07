package com.healthindia360.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.healthindia360.app.HealthIndia360App
import com.healthindia360.app.cache.ViewCache
import com.healthindia360.app.data.DailyWellnessSnapshot
import com.healthindia360.app.data.DayBalancePoint
import com.healthindia360.app.data.ExerciseDefaults
import com.healthindia360.app.data.ExerciseEntry
import com.healthindia360.app.data.ExerciseRepository
import com.healthindia360.app.data.ExerciseType
import com.healthindia360.app.data.InsightSource
import com.healthindia360.app.data.InsightsReport
import com.healthindia360.app.data.Repository
import com.healthindia360.app.data.SleepDefaults
import com.healthindia360.app.data.SleepRepository
import com.healthindia360.app.data.StepDefaults
import com.healthindia360.app.data.StepsRepository
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.python.DeterministicInsightsEngine
import com.healthindia360.app.python.InsightsBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

data class InsightsUiState(
    val report: InsightsReport = DeterministicInsightsEngine.compute(emptySnapshot()),
    val snapshot: DailyWellnessSnapshot = emptySnapshot(),
    val sevenDayBalance: List<DayBalancePoint> = emptyList(),
    val isRefreshing: Boolean = false
) {
    companion object {
        fun emptySnapshot(): DailyWellnessSnapshot = DailyWellnessSnapshot(
            dateKey = TimeUtil.todayStr(),
            waterTotalMl = 0,
            waterGoalMl = Repository.DEFAULT_GOAL,
            stepsTotal = 0,
            stepsGoal = StepDefaults.DEFAULT_GOAL,
            stepsDistanceKm = 0.0,
            exerciseMinutes = 0,
            exerciseGoalMinutes = ExerciseDefaults.DEFAULT_GOAL_MINUTES / 2,
            exerciseCount = 0,
            routineCount = 0,
            lastExerciseType = null,
            sleepMinutes = 0,
            sleepRoundedHalfHours = 0.0,
            sleepSevenDayAvgHalfHours = 0.0,
            sleepGoalHours = SleepDefaults.DEFAULT_GOAL_HOURS,
            sleepConsistencyLabel = "No Data"
        )
    }
}

/**
 * ViewModel for On-Device AI Daily Insights.
 *
 * Aggregates all 4 local repositories on [Dispatchers.IO], emits an immediate
 * deterministic baseline (launch 1 ready with zero learning wait), caches
 * derived results in [ViewCache], and runs optional `:down-ai` / gated AICore
 * refinement only when explicitly triggered (never eagerly on startup/onResume).
 */
class InsightsViewModel(app: Application) : AndroidViewModel(app) {

    private val waterRepo = Repository(app)
    private val stepsRepo = StepsRepository(app)
    private val exerciseRepo = ExerciseRepository(app)
    private val sleepRepo = SleepRepository(app)

    private val _state = MutableStateFlow(InsightsUiState())
    val state: StateFlow<InsightsUiState> = _state.asStateFlow()

    private var refreshJob: Job? = null

    init {
        refresh(allowAiRefinement = false)
    }

    fun forceRefresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            withContext(Dispatchers.IO) {
                ViewCache.clear()
                InsightsBridge.clearPythonCache()
            }
            loadInsights(allowAiRefinement = true)
        }
    }

    fun refresh(allowAiRefinement: Boolean = false) {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            loadInsights(allowAiRefinement = allowAiRefinement)
        }
    }

    private suspend fun loadInsights(allowAiRefinement: Boolean) {
        _state.update { it.copy(isRefreshing = true) }

        val (snapshot, sevenDay) = withContext(Dispatchers.IO) {
            buildSnapshotAndHistory()
        }

        val cacheKey = "insights:report:${snapshot.hashCode()}"
        val cachedReport = withContext(Dispatchers.IO) {
            ViewCache.getOrNull<InsightsReport>(cacheKey)
        }

        if (cachedReport != null && (!allowAiRefinement || cachedReport.source == InsightSource.ON_DEVICE_AI)) {
            _state.update {
                it.copy(
                    report = cachedReport,
                    snapshot = snapshot,
                    sevenDayBalance = sevenDay,
                    isRefreshing = false
                )
            }
            return
        }

        // Immediate deterministic baseline off-main so UI never waits for runtime AI
        val baseReport = cachedReport ?: withContext(Dispatchers.IO) {
            InsightsBridge.computeBaseReport(snapshot).also { computed ->
                ViewCache.getOrCompute(cacheKey) { computed }
            }
        }
        _state.update {
            it.copy(
                report = baseReport,
                snapshot = snapshot,
                sevenDayBalance = sevenDay,
                isRefreshing = allowAiRefinement
            )
        }

        if (!allowAiRefinement) {
            return
        }

        val app = getApplication<Application>()
        val healthApp = app as? HealthIndia360App
        val finalReport = withContext(Dispatchers.IO) {
            InsightsBridge.generateInsights(
                context = app,
                snapshot = snapshot,
                optimizer = healthApp?.downOptimizer,
                aiPipeline = healthApp?.downAiPipeline,
                aiPool = healthApp?.downAiPool,
                allowAiRefinement = true
            ).also { result ->
                ViewCache.remove(cacheKey)
                ViewCache.getOrCompute(cacheKey) { result }
            }
        }

        _state.update {
            it.copy(
                report = finalReport,
                snapshot = snapshot,
                sevenDayBalance = sevenDay,
                isRefreshing = false
            )
        }
    }

    private fun buildSnapshotAndHistory(): Pair<DailyWellnessSnapshot, List<DayBalancePoint>> {
        val today = TimeUtil.todayStr()
        val todayDate = runCatching { LocalDate.parse(today) }.getOrElse { LocalDate.now() }

        val waterGoal = waterRepo.getGoalMl()
        val allWater = waterRepo.getEntries()
        val waterSummary = waterRepo.todaySummary(waterGoal)

        val stepsGoal = stepsRepo.getGoal()
        val stride = stepsRepo.getStrideConfig()
        val allSteps = stepsRepo.getEntries()
        val stepsSummary = stepsRepo.todaySummary(stepsGoal, stride.strideMeters)

        val allExercises = exerciseRepo.getEntries()
        val todaysExercises = allExercises.filter { it.date == today }
        val exerciseSummary = exerciseRepo.todaySummary()
        val routineSessionsToday = todaysExercises.count { it.type == ExerciseEntry.EntryType.ROUTINE }
        val savedRoutineCount = exerciseRepo.getRoutines().size
        val lastExerciseType = todaysExercises.lastOrNull()?.let { e ->
            if (e.exerciseType == ExerciseType.CUSTOM && e.customName.isNotBlank()) {
                e.customName
            } else {
                e.exerciseType.label
            }
        }

        val sleepGoal = sleepRepo.getGoalHours()
        val sleepSummary = sleepRepo.todaySummary(sleepGoal)
        val recentSleep = sleepRepo.getRecentEntries(SleepDefaults.WINDOW_DAYS, today)

        val dailyExerciseGoal = ExerciseDefaults.DEFAULT_GOAL_MINUTES / 2 // 30 min daily target
        val snapshot = DailyWellnessSnapshot(
            dateKey = today,
            waterTotalMl = waterSummary.totalMl,
            waterGoalMl = waterGoal,
            stepsTotal = stepsSummary.totalSteps,
            stepsGoal = stepsGoal,
            stepsDistanceKm = stepsSummary.distanceKm,
            exerciseMinutes = exerciseSummary.totalMinutes,
            exerciseGoalMinutes = dailyExerciseGoal,
            exerciseCount = exerciseSummary.exerciseCount,
            routineCount = routineSessionsToday + savedRoutineCount,
            lastExerciseType = lastExerciseType,
            sleepMinutes = sleepSummary.totalMinutes,
            sleepRoundedHalfHours = sleepSummary.roundedHalfHours,
            sleepSevenDayAvgHalfHours = sleepSummary.multiDayAverageHalfHours,
            sleepGoalHours = sleepGoal,
            sleepConsistencyLabel = sleepSummary.consistencyLabel
        )

        val waterByDate = allWater.groupBy { it.date }
        val stepsByDate = allSteps.groupBy { it.date }
        val exByDate = allExercises.groupBy { it.date }
        val sleepByDate = recentSleep.groupBy { it.dateKey }
        val sleepGoalMin = (sleepGoal * 60.0).toInt()

        val sevenDay = (6 downTo 0).map { offset ->
            val d = todayDate.minusDays(offset.toLong())
            val key = d.toString()
            val label = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US).take(3)
            val wMl = waterByDate[key].orEmpty().sumOf { if (it.isDrunk) it.amountMl else 0 }
            val sCount = stepsByDate[key].orEmpty().sumOf { it.steps }
            val exMin = exByDate[key].orEmpty().sumOf { it.minutes }
            val slMin = sleepByDate[key].orEmpty().sumOf { it.durationMinutes }

            DayBalancePoint(
                dateKey = key,
                dayLabel = label,
                waterRatio = if (waterGoal > 0) (wMl.toFloat() / waterGoal.toFloat()).coerceIn(0f, 1f) else 0f,
                stepsRatio = if (stepsGoal > 0) (sCount.toFloat() / stepsGoal.toFloat()).coerceIn(0f, 1f) else 0f,
                exerciseRatio = if (dailyExerciseGoal > 0) (exMin.toFloat() / dailyExerciseGoal.toFloat()).coerceIn(0f, 1f) else 0f,
                sleepRatio = if (sleepGoalMin > 0) (slMin.toFloat() / sleepGoalMin.toFloat()).coerceIn(0f, 1f) else 0f
            )
        }

        return snapshot to sevenDay
    }

    override fun onCleared() {
        super.onCleared()
        val healthApp = getApplication<Application>() as? HealthIndia360App
        InsightsBridge.close(healthApp?.downAiPool)
    }
}
