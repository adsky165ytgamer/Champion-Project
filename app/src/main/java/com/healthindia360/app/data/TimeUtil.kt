package com.healthindia360.app.data

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Date/time helpers shared by the ViewModels, repositories and UI.
 *
 * These deliberately use java.time directly instead of asking Python: the
 * interpreter starts in the background, so before it was ready every
 * "current time" lookup silently fell back to a hard-coded "08:00" and new
 * entries were stamped with the wrong time.
 */
object TimeUtil {
    private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val TIME_REGEX = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

    fun todayStr(): String = LocalDate.now().toString()

    fun nowTime(): String = LocalTime.now().format(HHMM)

    /** True for a zero-padded 24h "HH:MM" string. */
    fun isValidTime(value: String): Boolean = TIME_REGEX.matches(value)

    /** Keep only digits and ':' and cap the length, for HH:MM text fields. */
    fun sanitizeTime(raw: String): String = raw.filter { it.isDigit() || it == ':' }.take(5)

    fun toMinutes(time: String): Int = time.substring(0, 2).toInt() * 60 + time.substring(3, 5).toInt()

    fun fromMinutes(minutes: Int): String = String.format(Locale.US, "%02d:%02d", minutes / 60, minutes % 60)
}
