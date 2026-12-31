package com.healthindia360.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import com.healthindia360.app.data.DailyWellnessSnapshot
import com.healthindia360.app.data.ExerciseDefaults
import com.healthindia360.app.data.ExerciseEntry
import com.healthindia360.app.data.ExerciseRepository
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.data.MedicineRepository
import com.healthindia360.app.data.ReadinessPipeline
import com.healthindia360.app.data.Repository
import com.healthindia360.app.data.SleepDefaults
import com.healthindia360.app.data.SleepEntry
import com.healthindia360.app.data.SleepMath
import com.healthindia360.app.data.SleepRepository
import com.healthindia360.app.data.StepDefaults
import com.healthindia360.app.data.StepEntry
import com.healthindia360.app.data.StepsRepository
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.data.WaterEntry
import com.healthindia360.app.reminder.MedicineReminders
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Privacy-safe, non-sensitive home-screen widget snapshot.
 * Never holds medication names, dosages, medical bill titles/amounts, or OCR text.
 */
data class WellnessWidgetSnapshot(
    val todaySteps: Int,
    val stepsGoal: Int,
    val stepsProgressPercent: Int,
    val activeReminderCount: Int,
    val dueReminderCount: Int,
    val nextReminderTimeLabel: String?,
    val reminderSummaryText: String,
    val stepsSummaryText: String
)

/**
 * Extended privacy-safe snapshot across all non-sensitive daily wellness pillars
 * for the customizable multi-widget Glance suite.
 */
data class ExtendedWellnessWidgetSnapshot(
    val base: WellnessWidgetSnapshot,
    val waterMl: Int,
    val waterGoalMl: Int,
    val waterPercent: Int,
    val waterSummaryText: String,
    val waterShortText: String,
    val exerciseMinutes: Int,
    val exerciseGoalMinutes: Int,
    val exercisePercent: Int,
    val exerciseSessions: Int,
    val exerciseSummaryText: String,
    val exerciseShortText: String,
    val sleepMinutes: Int,
    val sleepGoalMinutes: Int,
    val sleepPercent: Int,
    val sleepHoursLabel: String,
    val sleepSummaryText: String,
    val readinessScore: Int,
    val readinessStatus: String
)

/**
 * Pure Kotlin projection mapping raw step entries and reminders into non-sensitive
 * widget display data. Suitable for direct JVM unit testing and cold widget wakes.
 */
fun mapToWellnessWidgetSnapshot(
    stepEntries: List<StepEntry>,
    stepsGoal: Int,
    reminders: List<MedicineReminder>,
    todayDate: String,
    currentMinuteOfDay: Int
): WellnessWidgetSnapshot {
    val safeGoal = stepsGoal.coerceAtLeast(100)
    val todaySteps = stepEntries
        .asSequence()
        .filter { it.date == todayDate }
        .sumOf { it.steps.coerceAtLeast(0) }
    val progressPercent = ((todaySteps.toDouble() / safeGoal.toDouble()) * 100.0)
        .roundToInt()
        .coerceIn(0, 100)

    val activeReminders = reminders.filter { it.enabled }
    val pendingToday = activeReminders.filter { !it.takenToday }

    val parsedPending = pendingToday.mapNotNull { reminder ->
        val minute = MedicineReminders.parseMinuteOfDay(reminder.time) ?: return@mapNotNull null
        minute to MedicineReminders.formatTime12h(reminder.time)
    }.sortedBy { it.first }

    val parsedAllActive = activeReminders.mapNotNull { reminder ->
        val minute = MedicineReminders.parseMinuteOfDay(reminder.time) ?: return@mapNotNull null
        minute to MedicineReminders.formatTime12h(reminder.time)
    }.sortedBy { it.first }

    val nextTimeLabel = when {
        parsedPending.isNotEmpty() -> {
            (parsedPending.firstOrNull { it.first >= currentMinuteOfDay } ?: parsedPending.first()).second
        }
        parsedAllActive.isNotEmpty() -> parsedAllActive.first().second
        else -> null
    }

    val reminderSummaryText = when {
        activeReminders.isEmpty() -> "No active reminders"
        pendingToday.isEmpty() -> "All ${activeReminders.size} done today"
        nextTimeLabel != null -> "${pendingToday.size} due · Next $nextTimeLabel"
        else -> "${pendingToday.size} due today"
    }

    val stepsSummaryText = String.format(
        Locale.US,
        "%,d / %,d steps",
        todaySteps,
        safeGoal
    )

    return WellnessWidgetSnapshot(
        todaySteps = todaySteps,
        stepsGoal = safeGoal,
        stepsProgressPercent = progressPercent,
        activeReminderCount = activeReminders.size,
        dueReminderCount = pendingToday.size,
        nextReminderTimeLabel = nextTimeLabel,
        reminderSummaryText = reminderSummaryText,
        stepsSummaryText = stepsSummaryText
    )
}

/**
 * Pure Kotlin projection aggregating Water, Steps, Exercise, Sleep, Readiness, and
 * non-sensitive reminder counts/time for all Glance home widgets.
 */
fun mapToExtendedWellnessWidgetSnapshot(
    waterEntries: List<WaterEntry>,
    waterGoalMl: Int,
    stepEntries: List<StepEntry>,
    stepsGoal: Int,
    exerciseEntries: List<ExerciseEntry>,
    exerciseGoalMinutes: Int = ExerciseDefaults.DEFAULT_GOAL_MINUTES / 2,
    sleepEntries: List<SleepEntry>,
    sleepGoalHours: Double = SleepDefaults.DEFAULT_GOAL_HOURS,
    reminders: List<MedicineReminder>,
    todayDate: String,
    currentMinuteOfDay: Int
): ExtendedWellnessWidgetSnapshot {
    val base = mapToWellnessWidgetSnapshot(
        stepEntries = stepEntries,
        stepsGoal = stepsGoal,
        reminders = reminders,
        todayDate = todayDate,
        currentMinuteOfDay = currentMinuteOfDay
    )

    val safeWaterGoal = waterGoalMl.coerceAtLeast(250)
    val waterMl = waterEntries
        .asSequence()
        .filter { it.date == todayDate && it.isDrunk }
        .sumOf { it.amountMl.coerceAtLeast(0) }
    val waterPercent = ((waterMl.toDouble() / safeWaterGoal.toDouble()) * 100.0)
        .roundToInt()
        .coerceIn(0, 100)
    val waterSummaryText = String.format(Locale.US, "%,d / %,d ml", waterMl, safeWaterGoal)
    val waterShortText = String.format(Locale.US, "%,d ml", waterMl)

    val safeExerciseGoal = exerciseGoalMinutes.coerceAtLeast(10)
    val todayExercise = exerciseEntries.filter { it.date == todayDate }
    val exerciseMinutes = todayExercise.sumOf { it.minutes.coerceAtLeast(0) }
    val exerciseSessions = todayExercise.size
    val exercisePercent = ((exerciseMinutes.toDouble() / safeExerciseGoal.toDouble()) * 100.0)
        .roundToInt()
        .coerceIn(0, 100)
    val exerciseSummaryText = "$exerciseMinutes / $safeExerciseGoal min"
    val exerciseShortText = "$exerciseMinutes min"

    val safeSleepGoalHours = SleepMath.validateGoalHours(sleepGoalHours)
    val sleepGoalMinutes = (safeSleepGoalHours * 60.0).roundToInt().coerceAtLeast(60)
    val sleepMinutes = sleepEntries
        .asSequence()
        .filter { it.dateKey == todayDate }
        .sumOf { it.durationMinutes.coerceAtLeast(0) }
    val sleepPercent = ((sleepMinutes.toDouble() / sleepGoalMinutes.toDouble()) * 100.0)
        .roundToInt()
        .coerceIn(0, 100)
    val sleepHoursRounded = (sleepMinutes / 60.0)
    val sleepHoursLabel = if (sleepMinutes == 0) {
        "0h"
    } else {
        String.format(Locale.US, "%.1fh", sleepHoursRounded)
    }
    val sleepGoalLabel = String.format(Locale.US, "%.0fh", safeSleepGoalHours)
    val sleepSummaryText = "$sleepHoursLabel / $sleepGoalLabel sleep"

    val dailySnapshot = DailyWellnessSnapshot(
        dateKey = todayDate,
        waterTotalMl = waterMl,
        waterGoalMl = safeWaterGoal,
        stepsTotal = base.todaySteps,
        stepsGoal = base.stepsGoal,
        stepsDistanceKm = base.todaySteps * 0.00075,
        exerciseMinutes = exerciseMinutes,
        exerciseGoalMinutes = safeExerciseGoal,
        exerciseCount = exerciseSessions,
        routineCount = 0,
        lastExerciseType = null,
        sleepMinutes = sleepMinutes,
        sleepRoundedHalfHours = (sleepMinutes / 30.0).roundToInt() / 2.0,
        sleepSevenDayAvgHalfHours = (sleepMinutes / 30.0).roundToInt() / 2.0,
        sleepGoalHours = safeSleepGoalHours,
        sleepConsistencyLabel = if (sleepMinutes >= sleepGoalMinutes) "On Track" else "Building"
    )
    val readiness = ReadinessPipeline.evaluateSnapshot(dailySnapshot)

    return ExtendedWellnessWidgetSnapshot(
        base = base,
        waterMl = waterMl,
        waterGoalMl = safeWaterGoal,
        waterPercent = waterPercent,
        waterSummaryText = waterSummaryText,
        waterShortText = waterShortText,
        exerciseMinutes = exerciseMinutes,
        exerciseGoalMinutes = safeExerciseGoal,
        exercisePercent = exercisePercent,
        exerciseSessions = exerciseSessions,
        exerciseSummaryText = exerciseSummaryText,
        exerciseShortText = exerciseShortText,
        sleepMinutes = sleepMinutes,
        sleepGoalMinutes = sleepGoalMinutes,
        sleepPercent = sleepPercent,
        sleepHoursLabel = sleepHoursLabel,
        sleepSummaryText = sleepSummaryText,
        readinessScore = readiness.score,
        readinessStatus = readiness.statusLabel
    )
}

fun loadWellnessWidgetSnapshot(context: Context): WellnessWidgetSnapshot {
    val appContext = context.applicationContext
    val stepsRepo = StepsRepository(appContext)
    val medicineRepo = MedicineRepository(appContext)
    val cal = Calendar.getInstance()
    val currentMinuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    return mapToWellnessWidgetSnapshot(
        stepEntries = runCatching { stepsRepo.getEntries() }.getOrDefault(emptyList()),
        stepsGoal = runCatching { stepsRepo.getGoal() }.getOrDefault(StepDefaults.DEFAULT_GOAL),
        reminders = runCatching { medicineRepo.getReminders() }.getOrDefault(emptyList()),
        todayDate = TimeUtil.todayStr(),
        currentMinuteOfDay = currentMinuteOfDay
    )
}

fun loadExtendedWellnessWidgetSnapshot(context: Context): ExtendedWellnessWidgetSnapshot {
    val appContext = context.applicationContext
    val waterRepo = Repository(appContext)
    val stepsRepo = StepsRepository(appContext)
    val exerciseRepo = ExerciseRepository(appContext)
    val sleepRepo = SleepRepository(appContext)
    val medicineRepo = MedicineRepository(appContext)
    val cal = Calendar.getInstance()
    val currentMinuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

    return mapToExtendedWellnessWidgetSnapshot(
        waterEntries = runCatching { waterRepo.getEntries() }.getOrDefault(emptyList()),
        waterGoalMl = runCatching { waterRepo.getGoalMl() }.getOrDefault(Repository.DEFAULT_GOAL),
        stepEntries = runCatching { stepsRepo.getEntries() }.getOrDefault(emptyList()),
        stepsGoal = runCatching { stepsRepo.getGoal() }.getOrDefault(StepDefaults.DEFAULT_GOAL),
        exerciseEntries = runCatching { exerciseRepo.getEntries() }.getOrDefault(emptyList()),
        sleepEntries = runCatching { sleepRepo.getEntries() }.getOrDefault(emptyList()),
        sleepGoalHours = runCatching { sleepRepo.getGoalHours() }.getOrDefault(SleepDefaults.DEFAULT_GOAL_HOURS),
        reminders = runCatching { medicineRepo.getReminders() }.getOrDefault(emptyList()),
        todayDate = TimeUtil.todayStr(),
        currentMinuteOfDay = currentMinuteOfDay
    )
}

private val widgetUpdateScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/**
 * Rebuilds all active Glance home-screen widgets off the main thread
 * using cached local data whenever any health metric or reminder changes.
 */
fun triggerWellnessWidgetUpdate(context: Context) {
    val appContext = context.applicationContext
    widgetUpdateScope.launch {
        updateAllWellnessWidgetsSuspend(appContext)
    }
}

suspend fun updateAllWellnessWidgetsSuspend(context: Context) {
    val appContext = context.applicationContext
    val widgets: List<GlanceAppWidget> = listOf(
        HealthSummaryGlanceWidget(),
        CustomFocusGlanceWidget(),
        HydrationStepsGlanceWidget(),
        CareToolsGlanceWidget()
    )
    for (widget in widgets) {
        runCatching {
            widget.updateAll(appContext)
        }.onFailure { err ->
            Log.d("WellnessWidget", "Skipped ${widget::class.java.simpleName} update: ${err.message}")
        }
    }
}

suspend fun updateSpecificAppWidgetSuspend(context: Context, appWidgetId: Int) {
    if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
    val appContext = context.applicationContext
    val kind = resolveWidgetKindForAppWidgetId(appContext, appWidgetId)
    val manager = GlanceAppWidgetManager(appContext)
    val glanceId = runCatching { manager.getGlanceIdBy(appWidgetId) }.getOrNull()
    if (glanceId != null && kind != null) {
        runCatching {
            createGlanceWidgetForKind(kind).update(appContext, glanceId)
            return
        }
    }
    updateAllWellnessWidgetsSuspend(appContext)
}

fun resolveWidgetKindForAppWidgetId(context: Context, appWidgetId: Int): WidgetKind? {
    if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return null
    val provider = runCatching {
        AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId)?.provider?.className
    }.getOrNull() ?: return null
    return WidgetKind.entries.firstOrNull { it.receiverClassName == provider }
}

fun createGlanceWidgetForKind(kind: WidgetKind): GlanceAppWidget = when (kind) {
    WidgetKind.CUSTOM_FOCUS -> CustomFocusGlanceWidget()
    WidgetKind.WELLNESS_HUB -> HealthSummaryGlanceWidget()
    WidgetKind.FITNESS_LIVE -> HydrationStepsGlanceWidget()
    WidgetKind.CARE_TOOLS -> CareToolsGlanceWidget()
}
