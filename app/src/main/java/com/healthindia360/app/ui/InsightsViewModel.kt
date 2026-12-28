package com.healthindia360.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.ai.type.content
import com.healthindia360.app.HealthIndia360App
import com.healthindia360.app.ai.CoachModelMode
import com.healthindia360.app.ai.GeminiWellnessCoach
import com.healthindia360.app.cache.ViewCache
import com.healthindia360.app.data.DailyWellnessSnapshot
import com.healthindia360.app.data.DayBalancePoint
import com.healthindia360.app.data.ExerciseDefaults
import com.healthindia360.app.data.ExerciseEntry
import com.healthindia360.app.data.ExerciseRepository
import com.healthindia360.app.data.ExerciseType
import com.healthindia360.app.data.InsightRecommendation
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
import java.util.Locale
import java.util.UUID

private const val TAG = "InsightsViewModel"
private const val CHAT_IMAGE_MAX_EDGE = 1280

sealed interface GeminiCoachUiState {
    data object Idle : GeminiCoachUiState
    data object Loading : GeminiCoachUiState
    data class Streaming(val text: String) : GeminiCoachUiState
    data class Success(val text: String) : GeminiCoachUiState
    data class Error(val message: String) : GeminiCoachUiState
}

data class CoachMessage(
    val role: String, // "user" or "model"
    val text: String,
    val id: String = UUID.randomUUID().toString(),
    val mode: CoachModelMode = CoachModelMode.SMART,
    val attachedBitmap: Bitmap? = null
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
    val coachMode: CoachModelMode = CoachModelMode.SMART,
    val attachedCoachBitmap: Bitmap? = null,
    val attachmentError: String? = null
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
 * with Standard / Smart mode switching, multimodal image input, and streaming structured replies.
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

    fun setCoachMode(mode: CoachModelMode) {
        _state.update { it.copy(coachMode = mode) }
    }

    fun setAttachedCoachBitmap(bitmap: Bitmap?) {
        if (bitmap == null) {
            _state.update { it.copy(attachedCoachBitmap = null, attachmentError = null) }
            return
        }
        viewModelScope.launch {
            val scaled = withContext(Dispatchers.Default) {
                GeminiWellnessCoach.downscaleBitmap(bitmap, CHAT_IMAGE_MAX_EDGE)
            }
            _state.update { it.copy(attachedCoachBitmap = scaled, attachmentError = null) }
        }
    }

    fun attachImageFromUri(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            val decoded = withContext(Dispatchers.IO) {
                decodeScaledBitmapFromUri(uri, CHAT_IMAGE_MAX_EDGE)
            }
            if (decoded != null) {
                _state.update { it.copy(attachedCoachBitmap = decoded, attachmentError = null) }
            } else {
                _state.update {
                    it.copy(attachmentError = "Unable to read selected image. Try another photo.")
                }
            }
        }
    }

    fun clearAttachedCoachBitmap() {
        _state.update { it.copy(attachedCoachBitmap = null, attachmentError = null) }
    }

    fun clearAttachmentError() {
        _state.update { it.copy(attachmentError = null) }
    }

    fun stopCoachStreaming() {
        val currentState = _state.value.coachState
        coachJob?.cancel()
        coachJob = null
        if (currentState is GeminiCoachUiState.Streaming && currentState.text.isNotBlank()) {
            val partial = currentState.text.trim()
            val mode = _state.value.coachMode
            _state.update { current ->
                current.copy(
                    coachMessages = current.coachMessages + CoachMessage(
                        role = "model",
                        text = partial,
                        mode = mode
                    ),
                    coachState = GeminiCoachUiState.Success(partial)
                )
            }
        } else {
            _state.update { it.copy(coachState = GeminiCoachUiState.Idle) }
        }
    }

    fun askCoachAboutRecommendation(rec: InsightRecommendation) {
        val prompt = rec.coachPrompt.ifBlank {
            "Build a practical, structured plan and schedule table for \"${rec.title}\" (${rec.pillar.label}: ${rec.guidance})."
        }
        askCoach(rawQuestion = prompt, bitmap = null)
    }

    fun askCoach(rawQuestion: String, bitmap: Bitmap? = _state.value.attachedCoachBitmap) {
        val question = rawQuestion.trim()
        if (question.isBlank() && bitmap == null) return

        val promptText = question.ifBlank {
            "Analyze this attached image in the context of my health metrics and give a structured summary table."
        }
        coachJob?.cancel()
        coachJob = viewModelScope.launch {
            val currentSnapshot = _state.value.snapshot
            val currentReport = _state.value.report
            val currentMode = _state.value.coachMode
            val historySnapshot = _state.value.coachMessages.map { msg ->
                content(msg.role) { text(msg.text) }
            }
            val userMsg = CoachMessage(
                role = "user",
                text = promptText,
                mode = currentMode,
                attachedBitmap = bitmap
            )

            // Add the user's message immediately so chat feels responsive while streaming
            _state.update { current ->
                current.copy(
                    coachMessages = current.coachMessages + userMsg,
                    coachState = GeminiCoachUiState.Loading,
                    attachedCoachBitmap = null,
                    attachmentError = null
                )
            }

            val medContext = withContext(Dispatchers.IO) {
                val reminders = medicineRepo.getReminders()
                val bills = medicineRepo.getBills()
                val active = reminders.count { it.enabled }
                val taken = reminders.count { it.takenToday }
                val reminderSummary = reminders.take(8).joinToString("; ") { rem ->
                    val status = when {
                        !rem.enabled -> "paused"
                        rem.takenToday -> "taken"
                        else -> "due"
                    }
                    "${rem.medicineName} ${rem.dosage} @ ${rem.time} ($status)"
                }.ifBlank { "none scheduled" }
                val totalBills = bills.sumOf { it.amountInr }
                val recentBillsSummary = bills.take(3).joinToString("; ") { b ->
                    "${b.title} (${b.category}, INR ${String.format(Locale.US, "%.0f", b.amountInr)})"
                }
                val extra = buildString {
                    appendLine("- Medicine schedule: $reminderSummary")
                    appendLine("- Logged medical bills: ${bills.size} totaling INR ${String.format(Locale.US, "%.0f", totalBills)}")
                    if (recentBillsSummary.isNotBlank()) {
                        appendLine("- Recent bills: $recentBillsSummary")
                    }
                }
                Triple(active, taken, extra)
            }

            try {
                val reply = geminiCoach.streamCoachReply(
                    snapshot = currentSnapshot,
                    report = currentReport,
                    activeRemindersCount = medContext.first,
                    takenTodayCount = medContext.second,
                    history = historySnapshot,
                    userQuestion = promptText,
                    mode = currentMode,
                    attachedBitmap = bitmap,
                    extraContext = medContext.third,
                    onPartialReply = { partial ->
                        _state.update { it.copy(coachState = GeminiCoachUiState.Streaming(partial)) }
                    }
                )
                _state.update { current ->
                    current.copy(
                        coachMessages = current.coachMessages + CoachMessage(
                            role = "model",
                            text = reply,
                            mode = currentMode
                        ),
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

    fun retryLastCoachPrompt() {
        val lastUser = _state.value.coachMessages.lastOrNull { it.role == "user" } ?: return
        // Avoid duplicating the user message on retry by popping the failed trailing user turn if un-answered
        val messages = _state.value.coachMessages
        if (messages.lastOrNull()?.id == lastUser.id) {
            _state.update { it.copy(coachMessages = messages.dropLast(1)) }
        }
        askCoach(rawQuestion = lastUser.text, bitmap = lastUser.attachedBitmap)
    }

    fun clearCoachChat() {
        coachJob?.cancel()
        coachJob = null
        _state.update {
            it.copy(
                coachMessages = emptyList(),
                coachState = GeminiCoachUiState.Idle,
                attachedCoachBitmap = null,
                attachmentError = null
            )
        }
    }

    private fun decodeScaledBitmapFromUri(uri: Uri, maxEdgePx: Int): Bitmap? {
        val resolver = getApplication<Application>().contentResolver
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            var sampleSize = 1
            if (srcW > 0 && srcH > 0) {
                var halfW = srcW / 2
                var halfH = srcH / 2
                while ((halfW / sampleSize) >= maxEdgePx && (halfH / sampleSize) >= maxEdgePx) {
                    sampleSize *= 2
                }
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@runCatching null
            GeminiWellnessCoach.downscaleBitmap(decoded, maxEdgePx)
        }.getOrNull()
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
