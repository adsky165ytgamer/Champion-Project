package com.healthindia360.app.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.data.MedicineRepository
import com.healthindia360.app.supercore.SuperCoreNotifyClient
import com.healthindia360.app.widget.triggerWellnessWidgetUpdate
import com.projectdown.stack.core.AndroidInexactAlarmScheduler
import com.projectdown.stack.core.DownAlarmSpec
import com.projectdown.stack.core.PermissionBridge
import java.util.Calendar
import java.util.Locale

/**
 * Actionable daily medication reminders wired directly to the local
 * [MedicineRepository]. Uses `:down-stack-core`'s [AndroidInexactAlarmScheduler]
 * (zero exact-alarm permission required), re-arms enabled reminders on boot,
 * and routes notification delivery/cancellation exclusively through [SuperCoreNotifyClient].
 */
object MedicineReminders {
    const val ACTION_SHOW_REMINDER = "com.healthindia360.app.action.MED_SHOW"
    const val ACTION_MARK_TAKEN = "com.healthindia360.app.action.MED_MARK_TAKEN"
    const val ACTION_SNOOZE_15M = "com.healthindia360.app.action.MED_SNOOZE_15M"
    const val EXTRA_REMINDER_ID = "extra_reminder_id"

    private const val SNOOZE_MINUTES = 15

    fun canPost(context: Context): Boolean =
        PermissionBridge(context.applicationContext).canPostNotifications()

    fun notificationId(reminderId: String): Int =
        8200 + (reminderId.hashCode() and 0x0FFF)

    fun reminderNotificationTag(reminderId: String): String =
        "med_dose_$reminderId"

    private fun dailyRequestCode(reminderId: String): Int =
        12200 + (reminderId.hashCode() and 0x0FFF)

    private fun snoozeRequestCode(reminderId: String): Int =
        16200 + (reminderId.hashCode() and 0x0FFF)

    private fun alarmIntent(context: Context, reminderId: String): Intent =
        Intent(context, MedicineReminderReceiver::class.java).apply {
            action = ACTION_SHOW_REMINDER
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }

    /** Parses HH:mm (24h) into minutes since midnight, returning null if invalid. */
    fun parseMinuteOfDay(time: String): Int? {
        val parts = time.trim().split(":")
        if (parts.size != 2) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour * 60 + minute
    }

    /** Formats a 24h HH:mm string into human-friendly 12-hour AM/PM text (e.g. 08:30 -> 8:30 AM). */
    fun formatTime12h(time: String): String {
        val mins = parseMinuteOfDay(time) ?: return time
        val hour24 = mins / 60
        val minute = mins % 60
        val suffix = if (hour24 < 12) "AM" else "PM"
        val hour12 = when (val h = hour24 % 12) {
            0 -> 12
            else -> h
        }
        return String.format(Locale.US, "%d:%02d %s", hour12, minute, suffix)
    }

    fun nextOccurrenceMillis(time: String, nowMillis: Long = System.currentTimeMillis()): Long {
        val minuteOfDay = parseMinuteOfDay(time) ?: (8 * 60 + 30)
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
            set(Calendar.MINUTE, minuteOfDay % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMillis) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    /** Schedules (or replaces) a daily inexact repeating alarm for [reminder] via `:down-stack-core`. */
    fun scheduleDaily(context: Context, reminder: MedicineReminder) {
        val app = context.applicationContext
        if (!reminder.enabled) {
            cancel(app, reminder.id)
            return
        }
        val scheduler = AndroidInexactAlarmScheduler(app)
        scheduler.schedule(
            spec = DownAlarmSpec(
                requestCode = dailyRequestCode(reminder.id),
                triggerAtMillis = nextOccurrenceMillis(reminder.time),
                intervalMillis = AlarmManager.INTERVAL_DAY,
                repeating = true,
                wakeup = true
            ),
            targetIntent = alarmIntent(app, reminder.id)
        )
    }

    /** Cancels both daily and snooze alarms plus any active notification for [reminderId]. */
    fun cancel(context: Context, reminderId: String) {
        val app = context.applicationContext
        val scheduler = AndroidInexactAlarmScheduler(app)
        val intent = alarmIntent(app, reminderId)
        scheduler.cancel(dailyRequestCode(reminderId), intent)
        scheduler.cancel(snoozeRequestCode(reminderId), intent)
        cancelNotification(app, reminderId)
    }

    /** Re-arms daily alarms for all enabled medication reminders (e.g., after device reboot). */
    fun rescheduleAllEnabled(context: Context) {
        val app = context.applicationContext
        val repo = MedicineRepository(app)
        repo.getReminders().forEach { reminder ->
            if (reminder.enabled) scheduleDaily(app, reminder)
        }
    }

    /** Cancels all medication reminder alarms (e.g., when local records are reset). */
    fun cancelAll(context: Context, reminderIds: List<String>) {
        reminderIds.forEach { cancel(context, it) }
    }

    fun scheduleSnooze(context: Context, reminder: MedicineReminder, delayMinutes: Int = SNOOZE_MINUTES) {
        val app = context.applicationContext
        val scheduler = AndroidInexactAlarmScheduler(app)
        scheduler.schedule(
            spec = DownAlarmSpec(
                requestCode = snoozeRequestCode(reminder.id),
                triggerAtMillis = System.currentTimeMillis() + (delayMinutes * 60_000L),
                intervalMillis = 0L,
                repeating = false,
                wakeup = true
            ),
            targetIntent = alarmIntent(app, reminder.id)
        )
    }

    fun cancelNotification(context: Context, reminderId: String) {
        val app = context.applicationContext
        SuperCoreNotifyClient.cancelByTag(app, reminderNotificationTag(reminderId))
        SuperCoreNotifyClient.cancelLocalFallback(app, notificationId(reminderId))
    }

    fun postDoseNotification(context: Context, reminder: MedicineReminder) {
        if (!canPost(context)) return
        val app = context.applicationContext
        val baseRoute = "${app.packageName}://open/reminders/${reminder.id}"
        val tag = reminderNotificationTag(reminder.id)
        val displayTime = formatTime12h(reminder.time)
        val relayResult = SuperCoreNotifyClient.postWithOutcome(
            context = app,
            title = "${reminder.medicineName} · $displayTime",
            body = reminder.dosage,
            channelSlug = SuperCoreNotifyClient.SLUG_MED_REMINDERS,
            shape = SuperCoreNotifyClient.Shape.EXPANDED_TEXT,
            subtext = reminder.scheduleNote.takeIf { it.isNotBlank() },
            routeUri = baseRoute,
            tag = tag,
            collapseKey = tag,
            messageId = "${tag}_${System.currentTimeMillis()}",
            groupKey = SuperCoreNotifyClient.SLUG_MED_REMINDERS,
            priority = "high",
            actions = listOf(
                SuperCoreNotifyClient.ActionButton("Mark Taken", "$baseRoute/taken"),
                SuperCoreNotifyClient.ActionButton("Snooze 15m", "$baseRoute/snooze")
            )
        )
        when (relayResult) {
            SuperCoreNotifyClient.NotificationRelayResult.Relayed,
            is SuperCoreNotifyClient.NotificationRelayResult.PolicyBlocked -> return
            is SuperCoreNotifyClient.NotificationRelayResult.FallbackAllowed -> Unit
        }

        val id = notificationId(reminder.id)
        val markTakenIntent = PendingIntent.getBroadcast(
            app,
            id + 1,
            Intent(app, MedicineReminderReceiver::class.java).apply {
                action = ACTION_MARK_TAKEN
                putExtra(EXTRA_REMINDER_ID, reminder.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val snoozeIntent = PendingIntent.getBroadcast(
            app,
            id + 2,
            Intent(app, MedicineReminderReceiver::class.java).apply {
                action = ACTION_SNOOZE_15M
                putExtra(EXTRA_REMINDER_ID, reminder.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        SuperCoreNotifyClient.postLocalFallback(
            context = app,
            notificationId = id,
            title = "${reminder.medicineName} · $displayTime",
            body = reminder.dosage,
            routeUri = baseRoute,
            highPriority = true,
            actions = listOf(
                SuperCoreNotifyClient.LocalFallbackAction("Mark Taken", markTakenIntent),
                SuperCoreNotifyClient.LocalFallbackAction("Snooze 15m", snoozeIntent)
            )
        )
    }
}

/**
 * Handles daily alarm firing, reboot rescheduling, and notification-shade
 * **Mark Taken** / **Snooze 15m** actions using the exact same [MedicineRepository] mutations.
 */
class MedicineReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                MedicineReminders.rescheduleAllEnabled(context)
                triggerWellnessWidgetUpdate(context)
                return
            }
        }
        val reminderId = intent.getStringExtra(MedicineReminders.EXTRA_REMINDER_ID) ?: return
        val repo = MedicineRepository(context.applicationContext)
        when (intent.action) {
            MedicineReminders.ACTION_SHOW_REMINDER -> {
                val reminder = repo.getReminders().firstOrNull { it.id == reminderId } ?: return
                if (reminder.enabled && !reminder.takenToday) {
                    MedicineReminders.postDoseNotification(context, reminder)
                }
            }
            MedicineReminders.ACTION_MARK_TAKEN -> {
                repo.markReminderTaken(reminderId, taken = true)
                MedicineReminders.cancelNotification(context, reminderId)
                triggerWellnessWidgetUpdate(context)
                (context.applicationContext as? com.healthindia360.app.HealthIndia360App)
                    ?.syncManager
                    ?.notifyLocalMutation(namespace = "reminder", mutatedIds = listOf(reminderId))
            }
            MedicineReminders.ACTION_SNOOZE_15M -> {
                val updated = repo.snoozeReminder(reminderId, minutes = 15)
                MedicineReminders.cancelNotification(context, reminderId)
                if (updated != null) {
                    MedicineReminders.scheduleSnooze(context, updated, delayMinutes = 15)
                }
                triggerWellnessWidgetUpdate(context)
                (context.applicationContext as? com.healthindia360.app.HealthIndia360App)
                    ?.syncManager
                    ?.notifyLocalMutation(namespace = "reminder", mutatedIds = listOf(reminderId))
            }
        }
    }
}
