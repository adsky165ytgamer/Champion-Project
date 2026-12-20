package com.healthindia360.app.reminder

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.healthindia360.app.MainActivity
import com.healthindia360.app.R
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.data.MedicineRepository
import java.util.Calendar

/**
 * Actionable daily medication reminders wired directly to the local
 * [MedicineRepository]. Uses battery-friendly inexact repeating alarms
 * (zero exact-alarm permission required) and re-arms enabled reminders on boot.
 */
object MedicineReminders {
    const val CHANNEL_ID = "medicine_reminders"
    const val ACTION_SHOW_REMINDER = "com.healthindia360.app.action.MED_SHOW"
    const val ACTION_MARK_TAKEN = "com.healthindia360.app.action.MED_MARK_TAKEN"
    const val ACTION_SNOOZE_15M = "com.healthindia360.app.action.MED_SNOOZE_15M"
    const val EXTRA_REMINDER_ID = "extra_reminder_id"

    private const val SNOOZE_MINUTES = 15

    fun canPost(context: Context): Boolean =
        com.projectdown.stack.core.PermissionBridge(context.applicationContext).canPostNotifications()

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Medication reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Daily dose reminders with Mark Taken and Snooze 15m actions"
            }
        )
    }

    fun notificationId(reminderId: String): Int =
        8200 + (reminderId.hashCode() and 0x0FFF)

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
        ensureChannel(app)
        val scheduler = com.projectdown.stack.core.AndroidInexactAlarmScheduler(app)
        scheduler.schedule(
            spec = com.projectdown.stack.core.DownAlarmSpec(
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
        val scheduler = com.projectdown.stack.core.AndroidInexactAlarmScheduler(app)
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
        val scheduler = com.projectdown.stack.core.AndroidInexactAlarmScheduler(app)
        scheduler.schedule(
            spec = com.projectdown.stack.core.DownAlarmSpec(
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
        NotificationManagerCompat.from(context.applicationContext)
            .cancel(notificationId(reminderId))
    }

    private fun showPendingIntent(context: Context, reminderId: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, MedicineReminderReceiver::class.java).apply {
                action = ACTION_SHOW_REMINDER
                putExtra(EXTRA_REMINDER_ID, reminderId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    @SuppressLint("MissingPermission")
    fun postDoseNotification(context: Context, reminder: MedicineReminder) {
        if (!canPost(context)) return
        ensureChannel(context)
        val id = notificationId(reminder.id)

        val openIntent = PendingIntent.getActivity(
            context,
            id,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val markTakenIntent = PendingIntent.getBroadcast(
            context,
            id + 1,
            Intent(context, MedicineReminderReceiver::class.java).apply {
                action = ACTION_MARK_TAKEN
                putExtra(EXTRA_REMINDER_ID, reminder.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val snoozeIntent = PendingIntent.getBroadcast(
            context,
            id + 2,
            Intent(context, MedicineReminderReceiver::class.java).apply {
                action = ACTION_SNOOZE_15M
                putExtra(EXTRA_REMINDER_ID, reminder.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("${reminder.medicineName} · ${reminder.time}")
            .setContentText(reminder.dosage)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(0, "Mark Taken", markTakenIntent)
            .addAction(0, "Snooze 15m", snoozeIntent)
            .build()

        NotificationManagerCompat.from(context).notify(id, notification)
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
                (context.applicationContext as? com.healthindia360.app.HealthIndia360App)
                    ?.syncManager
                    ?.notifyLocalMutation(namespace = "reminder", mutatedIds = listOf(reminderId))
            }
        }
    }
}
