package com.projectdown.stack.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * Generic, battery-friendly alarm specification managed by `:down-stack-core`.
 * Contains zero domain-specific identifiers or payloads.
 */
data class DownAlarmSpec(
    val requestCode: Int,
    val triggerAtMillis: Long,
    val intervalMillis: Long = AlarmManager.INTERVAL_DAY,
    val repeating: Boolean = true,
    val wakeup: Boolean = true
)

/**
 * Reusable alarm scheduler contract enabling host apps to swap between Android [AlarmManager]
 * and deterministic JVM test fakes.
 */
interface DownAlarmScheduler {
    fun schedule(spec: DownAlarmSpec, targetIntent: Intent): Boolean
    fun cancel(requestCode: Int, targetIntent: Intent): Boolean
}

/**
 * Play-policy friendly inexact alarm scheduler using `AlarmManager.setInexactRepeating` / `set`
 * so apps never need `SCHEDULE_EXACT_ALARM` unless clinically critical.
 */
class AndroidInexactAlarmScheduler(
    context: Context
) : DownAlarmScheduler {
    private val appContext = context.applicationContext

    private fun alarmManager(): AlarmManager? =
        appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    override fun schedule(spec: DownAlarmSpec, targetIntent: Intent): Boolean {
        val manager = alarmManager() ?: return false
        val pending = PendingIntent.getBroadcast(
            appContext,
            spec.requestCode,
            targetIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val type = if (spec.wakeup) AlarmManager.RTC_WAKEUP else AlarmManager.RTC
        return runCatching {
            if (spec.repeating && spec.intervalMillis > 0L) {
                manager.setInexactRepeating(
                    type,
                    spec.triggerAtMillis,
                    spec.intervalMillis,
                    pending
                )
            } else {
                manager.set(type, spec.triggerAtMillis, pending)
            }
            true
        }.getOrDefault(false)
    }

    override fun cancel(requestCode: Int, targetIntent: Intent): Boolean {
        val manager = alarmManager() ?: return false
        val pending = PendingIntent.getBroadcast(
            appContext,
            requestCode,
            targetIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return false
        return runCatching {
            manager.cancel(pending)
            pending.cancel()
            true
        }.getOrDefault(false)
    }
}
