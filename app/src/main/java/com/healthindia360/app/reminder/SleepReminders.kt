package com.healthindia360.app.reminder

import android.Manifest
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.healthindia360.app.data.SleepDefaults
import com.healthindia360.app.data.SleepMath
import com.healthindia360.app.data.SleepRepository
import com.healthindia360.app.supercore.SuperCoreNotifyClient
import com.projectdown.stack.core.AndroidInexactAlarmScheduler
import com.projectdown.stack.core.DownAlarmSpec
import java.util.Calendar

/**
 * Optional daily sleep reminders: a bedtime wind-down (30 min before the typical bedtime)
 * and a morning check-in (30 min after the typical wake-up).
 *
 * Uses `:down-stack-core`'s [AndroidInexactAlarmScheduler] (no exact-alarm permission, battery
 * friendly) and routes notifications through [SuperCoreNotifyClient].
 */
object SleepReminders {
    const val ACTION_WIND_DOWN = "com.healthindia360.app.action.SLEEP_WIND_DOWN"
    const val ACTION_CHECK_IN = "com.healthindia360.app.action.SLEEP_CHECK_IN"
    private const val REQ_WIND_DOWN = 7101
    private const val REQ_CHECK_IN = 7102
    private const val LEAD_MINUTES = 30

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /** (Re)schedule both reminders from the user's typical sleep window (or sensible defaults). */
    fun schedule(context: Context) {
        val app = context.applicationContext
        val window = SleepRepository(app).quietWindow()
        val bed = window?.first ?: SleepMath.minutesOfDay(SleepDefaults.DEFAULT_BEDTIME) ?: (23 * 60)
        val wake = window?.second ?: SleepMath.minutesOfDay(SleepDefaults.DEFAULT_WAKE) ?: (7 * 60)
        val scheduler = AndroidInexactAlarmScheduler(app)
        scheduler.schedule(
            spec = DownAlarmSpec(
                requestCode = REQ_WIND_DOWN,
                triggerAtMillis = nextOccurrence((bed - LEAD_MINUTES + 1440) % 1440),
                intervalMillis = AlarmManager.INTERVAL_DAY,
                repeating = true,
                wakeup = false
            ),
            targetIntent = alarmIntent(app, ACTION_WIND_DOWN)
        )
        scheduler.schedule(
            spec = DownAlarmSpec(
                requestCode = REQ_CHECK_IN,
                triggerAtMillis = nextOccurrence((wake + LEAD_MINUTES) % 1440),
                intervalMillis = AlarmManager.INTERVAL_DAY,
                repeating = true,
                wakeup = false
            ),
            targetIntent = alarmIntent(app, ACTION_CHECK_IN)
        )
    }

    fun notificationTag(id: Int): String = "sleep_$id"

    fun cancel(context: Context) {
        val app = context.applicationContext
        val scheduler = AndroidInexactAlarmScheduler(app)
        scheduler.cancel(REQ_WIND_DOWN, alarmIntent(app, ACTION_WIND_DOWN))
        scheduler.cancel(REQ_CHECK_IN, alarmIntent(app, ACTION_CHECK_IN))
        SuperCoreNotifyClient.cancelByTag(app, notificationTag(REQ_WIND_DOWN))
        SuperCoreNotifyClient.cancelByTag(app, notificationTag(REQ_CHECK_IN))
        SuperCoreNotifyClient.cancelLocalFallback(app, REQ_WIND_DOWN)
        SuperCoreNotifyClient.cancelLocalFallback(app, REQ_CHECK_IN)
    }

    internal fun rescheduleIfEnabled(context: Context) {
        if (SleepRepository(context).isRemindersEnabled()) schedule(context)
    }

    private fun alarmIntent(context: Context, action: String): Intent =
        Intent(context, SleepReminderReceiver::class.java).setAction(action)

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

    internal fun post(context: Context, title: String, text: String, id: Int) {
        if (!canPost(context)) return
        val app = context.applicationContext
        val routeUri = "${app.packageName}://open/sleep"
        val tag = notificationTag(id)
        val relayResult = SuperCoreNotifyClient.postWithOutcome(
            context = app,
            title = title,
            body = text,
            channelSlug = SuperCoreNotifyClient.SLUG_SLEEP_REMINDERS,
            shape = SuperCoreNotifyClient.Shape.EXPANDED_TEXT,
            routeUri = routeUri,
            tag = tag,
            collapseKey = tag,
            messageId = "${tag}_${System.currentTimeMillis()}",
            groupKey = SuperCoreNotifyClient.SLUG_SLEEP_REMINDERS,
            priority = "default"
        )
        when (relayResult) {
            SuperCoreNotifyClient.NotificationRelayResult.Relayed,
            is SuperCoreNotifyClient.NotificationRelayResult.PolicyBlocked -> return
            is SuperCoreNotifyClient.NotificationRelayResult.FallbackAllowed -> Unit
        }

        SuperCoreNotifyClient.postLocalFallback(
            context = app,
            notificationId = id,
            title = title,
            body = text,
            routeUri = routeUri,
            highPriority = false
        )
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
