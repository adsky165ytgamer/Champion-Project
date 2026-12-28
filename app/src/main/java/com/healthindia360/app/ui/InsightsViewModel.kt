package com.healthindia360.app.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.ai.type.content
import com.healthindia360.app.HealthIndia360App
import com.healthindia360.app.ai.GeminiWellnessCoach
import com.healthindia360.app.cache.ViewCache
import com.healthindia360.app.data.DailyWellnessSnapshot
import com.healthindia360.app.data.DayBalancePoint
import com.healthindia360.app.data.ExerciseDefaults
import com.healthindia360.app.data.ExerciseEntry
import com.healthindia360.app.data.ExerciseRepository
import com.healthindia360.app.data.ExerciseType
import com.healthindia360.app.data.InsightSource
import com.healthindia360.app.data.InsightsReport
import com.healthindia360.app.data.MedicineRepository
import com.healthindia360.app.data.ReadinessDayBucket
import com.healthindia360.app.data.ReadinessPipeline
import com.healthindia360.app.data.ReadinessResult
import com.healthindia360.app.data.ReadinessTargets
import com.healthindia360.app.data.ReadinessUnitConverter
import com.healthindia360.app.data.Repository
import com.healthindia360.app.data.SleepDefaults
import com.healthindia360.app.data.SleepRepository
import com.healthindia360.app.data.StepDefaults
import com.healthindia360.app.data.StepsRepository
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.data.WaterInputUnit
import com.healthindia360.app.python.DeterministicInsightsEngine
import com.healthindia360.app.python.InsightsBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private const val TAG = "InsightsViewModel"

sealed interface GeminiCoachUiState {
    data object Idle : GeminiCoachUiState
    data object Loading : GeminiCoachUiState
    data class Streaming(val text: String) : GeminiCoachUiState
    data class Success(val text: String) : GeminiCoachUiState
    data class Error(val message: String) : GeminiCoachUiState
}

data class CoachMessage(
    val role: String, // "user" or "model"
    val text: String
)

data class InsightsUiState(
    val report: InsightsReport = DeterministicInsightsEngine.compute(emptySnapshot()),
    val snapshot: DailyWellnessSnapshot = emptySnapshot(),
    val sevenDayBalance: List<DayBalancePoint> = emptyList(),
    val readinessResult: ReadinessResult = ReadinessPipeline.emptyResult(),
    val isRefreshing: Boolean = false,
    val isGeminiInsightsLoading: Boolean = false,
    val geminiSummary: String = "",
    val geminiError: String? = null,
    val coachState: GeminiCoachUiState = GeminiCoachUiState.Idle,
    val coachMessages: List<CoachMessage> = emptyList(),
    val coachMode: com.healthindia360.app.ai.CoachModelMode = com.healthindia360.app.ai.CoachModelMode.SMART,
    val attachedCoachBitmap: android.graphics.Bitmap? = null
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
 * ViewModel for Daily Insights & Gemini Wellness Coach.
 *
 * Aggregates all local trackers on [Dispatchers.IO], emits an immediate
 * deterministic baseline (launch 1 ready with zero blocking), caches derived
 * reports in [ViewCache], and calls Gemini via Firebase AI Logic ([GeminiWellnessCoach])
 * when the Insights tab is active or refreshed, plus interactive streaming Q&A.
 */
class InsightsViewModel(app: Application) : AndroidViewModel(app) {

    private val waterRepo = Repository(app)
    private val stepsRepo = StepsRepository(app)
    private val exerciseRepo = ExerciseRepository(app)
    private val sleepRepo = SleepRepository(app)
    private val medicineRepo = MedicineRepository(app)
    private val geminiCoach = GeminiWellnessCoach()

    private val _state = MutableStateFlow(InsightsUiState())
    val state: StateFlow<InsightsUiState> = _state.asStateFlow()

    private var refreshJob: Job? = null
    private var coachJob: Job? = null

    init {
        refresh(allowAiRefinement = false)
    }

    fun forceRefresh() {
        if (_state.value.isRefreshing || _state.value.isGeminiInsightsLoading) return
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

    fun cancelInFlightRefresh() {
        refreshJob?.cancel()
        refreshJob = null
        _state.update {
            it.copy(
                isRefreshing = false,
                isGeminiInsightsLoading = false
            )
        }
    }

    fun setCoachMode(mode: com.healthindia360.app.ai.CoachModelMode) {
        _state.update { it.copy(coachMode = mode) }
    }

    fun setAttachedCoachBitmap(bitmap: android.graphics.Bitmap?) {
        _state.update { it.copy(attachedCoachBitmap = bitmap) }
    }

    fun clearAttachedCoachBitmap() {
        _state.update { it.copy(attachedCoachBitmap = null) }
    }

    fun askCoach(rawQuestion: String, bitmap: android.graphics.Bitmap? = _state.value.attachedCoachBitmap) {
        val question = rawQuestion.trim()
        if (question.isBlank() && bitmap == null) return

        val promptText = question.ifBlank { "Please analyze this attached image for my health and wellness." }
        coachJob?.cancel()
        coachJob = viewModelScope.launch {
            val currentSnapshot = _state.value.snapshot
            val currentReport = _state.value.report
            val currentMode = _state.value.coachMode
            val historySnapshot = _state.value.coachMessages.map { msg ->
                content(msg.role) { text(msg.text) }
            }
            val (activeReminders, takenToday) = withContext(Dispatchers.IO) {
                val reminders = medicineRepo.getReminders()
                val active = reminders.count { it.enabled }
                val taken = reminders.count { it.takenToday }
                active to taken
            }

            _state.update { it.copy(coachState = GeminiCoachUiState.Loading, attachedCoachBitmap = null) }
            try {
                val reply = geminiCoach.streamCoachReply(
                    snapshot = currentSnapshot,
                    report = currentReport,
                    activeRemindersCount = activeReminders,
                    takenTodayCount = takenToday,
                    history = historySnapshot,
                    userQuestion = promptText,
                    mode = currentMode,
                    attachedBitmap = bitmap,
                    onPartialReply = { partial ->
                        _state.update { it.copy(coachState = GeminiCoachUiState.Streaming(partial)) }
                    }
                )
                _state.update { current ->
                    current.copy(
                        coachMessages = current.coachMessages +
                            CoachMessage(role = "user", text = promptText) +
                            CoachMessage(role = "model", text = reply),
                        coachState = GeminiCoachUiState.Success(reply)
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini coach request timed out after fallback attempt", e)
                _state.update {
                    it.copy(coachState = GeminiCoachUiState.Error("Gemini Coach timed out. Please try again."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini coach request failed", e)
                _state.update {
                    it.copy(
                        coachState = GeminiCoachUiState.Error(
                            e.localizedMessage ?: "Gemini Coach could not complete the request."
                        )
                    )
                }
            }
        }
    }

    fun clearCoachChat() {
        coachJob?.cancel()
        _state.update {
            it.copy(
                coachMessages = emptyList(),
                coachState = GeminiCoachUiState.Idle
            )
        }
    }

    private suspend fun loadInsights(allowAiRefinement: Boolean) {
        _state.update { it.copy(isRefreshing = true) }

        val snapshotData = withContext(Dispatchers.IO) {
            buildSnapshotAndHistory()
        }
        val snapshot = snapshotData.snapshot
        val readinessResult = snapshotData.readinessResult
        val sevenDay = snapshotData.sevenDayBalance
        val activeReminders = snapshotData.activeRemindersCount
        val takenToday = snapshotData.takenTodayCount

        val cacheKey = "insights:report:${snapshot.hashCode()}:${readinessResult.score}:${readinessResult.days.hashCode()}:$activeReminders:$takenToday"
        val summaryCacheKey = "$cacheKey:summary"
        val cachedReport = withContext(Dispatchers.IO) {
            ViewCache.getOrNull<InsightsReport>(cacheKey)
        }
        val cachedSummary = withContext(Dispatchers.IO) {
            ViewCache.getOrNull<String>(summaryCacheKey).orEmpty()
        }

        if (cachedReport != null && (!allowAiRefinement || cachedReport.source == InsightSource.GEMINI_AI)) {
            _state.update {
                it.copy(
                    report = cachedReport,
                    snapshot = snapshot,
                    sevenDayBalance = sevenDay,
                    readinessResult = readinessResult,
                    geminiSummary = if (cachedReport.source == InsightSource.GEMINI_AI) cachedSummary else "",
                    geminiError = null,
                    isGeminiInsightsLoading = false,
                    isRefreshing = false
                )
            }
            return
        }

        val baseReport = cachedReport ?: withContext(Dispatchers.IO) {
            InsightsBridge.computeBaseReport(snapshot, readinessResult).also { computed ->
                ViewCache.put(cacheKey, computed)
            }
        }

        _state.update {
            it.copy(
                report = baseReport,
                snapshot = snapshot,
                sevenDayBalance = sevenDay,
                readinessResult = readinessResult,
                isGeminiInsightsLoading = allowAiRefinement,
                geminiError = if (allowAiRefinement) null else it.geminiError,
                isRefreshing = allowAiRefinement
            )
        }

        if (!allowAiRefinement) {
            return
        }

        try {
            val geminiOutcome = geminiCoach.generateStructuredInsights(
                snapshot = snapshot,
                baseReport = baseReport,
                activeRemindersCount = activeReminders,
                takenTodayCount = takenToday
            )
            withContext(Dispatchers.IO) {
                ViewCache.put(cacheKey, geminiOutcome.report)
                ViewCache.put(summaryCacheKey, geminiOutcome.aiSummary)
            }
            _state.update {
                it.copy(
                    report = geminiOutcome.report,
                    snapshot = snapshot,
                    sevenDayBalance = sevenDay,
                    readinessResult = readinessResult,
                    geminiSummary = geminiOutcome.aiSummary,
                    geminiError = null,
                    isGeminiInsightsLoading = false,
                    isRefreshing = false
                )
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini structured insights timed out after fallback attempt", e)
            _state.update {
                it.copy(
                    geminiError = "Gemini AI timed out. Tap Refresh or Retry to try again.",
                    isGeminiInsightsLoading = false,
                    isRefreshing = false
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini structured insights failed", e)
            _state.update {
                it.copy(
                    geminiError = e.localizedMessage ?: "Unable to connect to Gemini AI.",
                    isGeminiInsightsLoading = false,
                    isRefreshing = false
                )
            }
        }
    }

    private data class SnapshotBundle(
        val snapshot: DailyWellnessSnapshot,
        val readinessResult: ReadinessResult,
        val sevenDayBalance: List<DayBalancePoint>,
        val activeRemindersCount: Int,
        val takenTodayCount: Int
    )

    private fun buildSnapshotAndHistory(): SnapshotBundle {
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

        val reminders = medicineRepo.getReminders()
        val activeRemindersCount = reminders.count { it.enabled }
        val takenTodayCount = reminders.count { it.takenToday }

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
        val billsByDate = medicineRepo.getBills().groupBy { it.date }

        val targets = ReadinessTargets(
            waterGoalMl = ReadinessUnitConverter.waterToMl(waterGoal, WaterInputUnit.MILLILITERS),
            stepsGoalCount = ReadinessUnitConverter.stepsToCount(stepsGoal),
            exerciseGoalMinutes = ReadinessUnitConverter.minutesToCount(dailyExerciseGoal),
            sleepGoalMinutes = ReadinessUnitConverter.sleepHoursToMinutes(sleepGoal),
            dosesTargetCount = ReadinessUnitConverter.dosesToCount(activeRemindersCount)
        )

        val buckets = ((ReadinessPipeline.WINDOW_DAYS - 1) downTo 0).map { offset ->
            val key = todayDate.minusDays(offset.toLong()).toString()
            val wMl = waterByDate[key].orEmpty().sumOf { entry ->
                if (entry.isDrunk) ReadinessUnitConverter.waterToMl(entry.amountMl, WaterInputUnit.MILLILITERS) else 0L
            }
            val sCount = stepsByDate[key].orEmpty().sumOf { entry ->
                ReadinessUnitConverter.stepsToCount(entry.steps)
            }
            val dayExercises = exByDate[key].orEmpty()
            val exMin = dayExercises.sumOf { entry ->
                ReadinessUnitConverter.minutesToCount(entry.minutes)
            }
            val hasRoutine = dayExercises.any { it.type == ExerciseEntry.EntryType.ROUTINE } || savedRoutineCount > 0
            val slMin = sleepByDate[key].orEmpty().sumOf { entry ->
                ReadinessUnitConverter.minutesToCount(entry.durationMinutes)
            }
            val dayBills = billsByDate[key].orEmpty()
            val billsMinor = dayBills.sumOf { bill ->
                ReadinessUnitConverter.currencyToMinorUnits(bill.amountInr)
            }

            ReadinessDayBucket(
                dateKey = key,
                waterMl = wMl,
                stepsCount = sCount,
                exerciseMinutes = exMin,
                sleepMinutes = slMin,
                hasRoutineBonus = hasRoutine,
                dosesTaken = if (key == today) ReadinessUnitConverter.dosesToCount(takenTodayCount) else 0L,
                billsLoggedCount = ReadinessUnitConverter.billsToCount(dayBills.size),
                billsMinorUnits = billsMinor
            )
        }

        val readinessResult = ReadinessPipeline.evaluate(
            endDate = todayDate,
            buckets = buckets,
            targets = targets,
            labelLocale = Locale.getDefault()
        )
        val sevenDay = readinessResult.toDayBalancePoints()

        return SnapshotBundle(
            snapshot = snapshot,
            readinessResult = readinessResult,
            sevenDayBalance = sevenDay,
            activeRemindersCount = activeRemindersCount,
            takenTodayCount = takenTodayCount
        )
    }

    override fun onCleared() {
        super.onCleared()
        val healthApp = getApplication<Application>() as? HealthIndia360App
        InsightsBridge.close(healthApp?.downAiPool)
    }
}
