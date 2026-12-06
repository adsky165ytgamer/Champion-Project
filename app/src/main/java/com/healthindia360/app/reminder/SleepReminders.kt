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
import com.healthindia360.app.data.SleepDefaults
import com.healthindia360.app.data.SleepMath
import com.healthindia360.app.data.SleepRepository
import java.util.Calendar

/**
 * Optional daily sleep reminders: a bedtime wind-down (30 min before the typical bedtime)
 * and a morning check-in (30 min after the typical wake-up).
 *
 * Uses inexact repeating alarms (no exact-alarm permission, battery friendly) and is OFF
 * until the user turns the switch on. On Android 13+ it also needs POST_NOTIFICATIONS.
 */
object SleepReminders {
    const val CHANNEL_ID = "sleep_reminders"
    const val ACTION_WIND_DOWN = "com.healthindia360.app.action.SLEEP_WIND_DOWN"
    const val ACTION_CHECK_IN = "com.healthindia360.app.action.SLEEP_CHECK_IN"
    private const val REQ_WIND_DOWN = 7101
    private const val REQ_CHECK_IN = 7102
    private const val LEAD_MINUTES = 30

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Sleep reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Bedtime wind-down and morning sleep check-in"
            }
        )
    }

    /** (Re)schedule both reminders from the user's typical sleep window (or sensible defaults). */
    fun schedule(context: Context) {
        val app = context.applicationContext
        val window = SleepRepository(app).quietWindow()
        val bed = window?.first ?: SleepMath.minutesOfDay(SleepDefaults.DEFAULT_BEDTIME) ?: (23 * 60)
        val wake = window?.second ?: SleepMath.minutesOfDay(SleepDefaults.DEFAULT_WAKE) ?: (7 * 60)
        ensureChannel(app)
        val alarms = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        alarms.setInexactRepeating(
            AlarmManager.RTC, nextOccurrence((bed - LEAD_MINUTES + 1440) % 1440),
            AlarmManager.INTERVAL_DAY, pendingIntent(app, ACTION_WIND_DOWN, REQ_WIND_DOWN)
        )
        alarms.setInexactRepeating(
            AlarmManager.RTC, nextOccurrence((wake + LEAD_MINUTES) % 1440),
            AlarmManager.INTERVAL_DAY, pendingIntent(app, ACTION_CHECK_IN, REQ_CHECK_IN)
        )
    }

    fun cancel(context: Context) {
        val app = context.applicationContext
        val alarms = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        alarms.cancel(pendingIntent(app, ACTION_WIND_DOWN, REQ_WIND_DOWN))
        alarms.cancel(pendingIntent(app, ACTION_CHECK_IN, REQ_CHECK_IN))
    }

    internal fun rescheduleIfEnabled(context: Context) {
        if (SleepRepository(context).isRemindersEnabled()) schedule(context)
    }

    private fun pendingIntent(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, SleepReminderReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun nextOccurrence(minuteOfDay: Int): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
            set(Calendar.MINUTE, minuteOfDay % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= System.currentTimeMillis()) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    @SuppressLint("MissingPermission")
    internal fun post(context: Context, title: String, text: String, id: Int) {
        if (!canPost(context)) return
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context, id, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }
}

/** Receives the two daily alarms, and re-arms them after a reboot (alarms do not survive one). */
class SleepReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> SleepReminders.rescheduleIfEnabled(context)
            SleepReminders.ACTION_WIND_DOWN ->
                SleepReminders.post(context, "Time to wind down", "Bedtime is coming up. Put screens away and get ready for sleep.", 7101)
            SleepReminders.ACTION_CHECK_IN ->
                SleepReminders.post(context, "Good morning", "How did you sleep? Log last night to keep your 7-day average accurate.", 7102)
        }
    }
}
