package com.healthindia360.app.widget

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.updateAll
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.data.MedicineRepository
import com.healthindia360.app.data.StepDefaults
import com.healthindia360.app.data.StepEntry
import com.healthindia360.app.data.StepsRepository
import com.healthindia360.app.data.TimeUtil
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
            // Prefer the next pending slot today; if all pending slots already passed earlier today,
            // surface the earliest pending slot still awaiting action.
            (parsedPending.firstOrNull { it.first >= currentMinuteOfDay } ?: parsedPending.first()).second
        }
        parsedAllActive.isNotEmpty() -> {
            parsedAllActive.first().second
        }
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

private val widgetUpdateScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/**
 * Rebuilds all active [HealthSummaryGlanceWidget] instances off the main thread
 * using cached local data whenever steps or reminders change.
 */
fun triggerWellnessWidgetUpdate(context: Context) {
    val appContext = context.applicationContext
    widgetUpdateScope.launch {
        runCatching {
            HealthSummaryGlanceWidget().updateAll(appContext)
        }.onFailure { err ->
            Log.d("WellnessWidget", "Skipped widget update: ${err.message}")
        }
    }
}
