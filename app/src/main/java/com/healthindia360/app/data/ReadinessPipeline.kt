package com.healthindia360.app.data

import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max

/**
 * Supported raw water input units normalized into canonical milliliters (`Long`).
 */
enum class WaterInputUnit(val toMlFactor: Double) {
    MILLILITERS(1.0),
    LITERS(1000.0),
    FLUID_OZ(29.5735295625),
    GLASSES(250.0)
}

/**
 * Stage 1: Locale-independent unit conversion into canonical integer base units (`Long`).
 *
 * Math in this object never parses strings with the device locale and never rounds ratios.
 */
object ReadinessUnitConverter {
    const val MINOR_UNITS_PER_MAJOR = 100.0
    const val MINUTES_PER_HOUR = 60.0

    fun waterToMl(value: Double, unit: WaterInputUnit): Long {
        if (!value.isFinite() || value <= 0.0) return 0L
        return floor(value * unit.toMlFactor + 0.5).toLong().coerceAtLeast(0L)
    }

    fun waterToMl(value: Int, unit: WaterInputUnit): Long =
        waterToMl(value.toDouble(), unit)

    fun stepsToCount(steps: Int): Long = max(0L, steps.toLong())

    fun minutesToCount(minutes: Int): Long = max(0L, minutes.toLong())

    fun sleepHoursToMinutes(hours: Double): Long {
        if (!hours.isFinite() || hours <= 0.0) return 0L
        return floor(hours * MINUTES_PER_HOUR + 0.5).toLong().coerceAtLeast(0L)
    }

    fun dosesToCount(doses: Int): Long = max(0L, doses.toLong())

    fun billsToCount(count: Int): Long = max(0L, count.toLong())

    fun currencyToMinorUnits(amountMajor: Double): Long {
        if (!amountMajor.isFinite() || amountMajor <= 0.0) return 0L
        return floor(amountMajor * MINOR_UNITS_PER_MAJOR + 0.5).toLong().coerceAtLeast(0L)
    }
}

/**
 * Active canonical daily targets (`Long` base units) for the 7-day readiness window.
 */
data class ReadinessTargets(
    val waterGoalMl: Long = Repository.DEFAULT_GOAL.toLong(),
    val stepsGoalCount: Long = StepDefaults.DEFAULT_GOAL.toLong(),
    val exerciseGoalMinutes: Long = (ExerciseDefaults.DEFAULT_GOAL_MINUTES / 2).toLong(),
    val sleepGoalMinutes: Long = ReadinessUnitConverter.sleepHoursToMinutes(SleepDefaults.DEFAULT_GOAL_HOURS),
    val dosesTargetCount: Long = 0L,
    val billsTargetCount: Long = 0L
)

/**
 * Stage 2: One day bucket expressed strictly in canonical integer base units (`Long`).
 *
 * Raw internal units (`mL`, `minorUnits`, counts) stay strictly inside the data/pipeline layer.
 */
data class ReadinessDayBucket(
    val dateKey: String,
    val waterMl: Long = 0L,
    val stepsCount: Long = 0L,
    val exerciseMinutes: Long = 0L,
    val sleepMinutes: Long = 0L,
    val hasRoutineBonus: Boolean = false,
    val dosesTaken: Long = 0L,
    val billsLoggedCount: Long = 0L,
    val billsMinorUnits: Long = 0L
)

/**
 * Stage 3: Unrounded clamped decimal ratios (`0.0..1.0`) for one day in the 7-day window.
 */
data class ReadinessDayRatio(
    val dateKey: String,
    val dayLabel: String,
    val waterRatio: Double,
    val stepsRatio: Double,
    val exerciseRatio: Double,
    val sleepRatio: Double,
    val overallRatio: Double
) {
    fun toDayBalancePoint(): DayBalancePoint = DayBalancePoint(
        dateKey = dateKey,
        dayLabel = dayLabel,
        waterRatio = waterRatio.toFloat().coerceIn(0f, 1f),
        stepsRatio = stepsRatio.toFloat().coerceIn(0f, 1f),
        exerciseRatio = exerciseRatio.toFloat().coerceIn(0f, 1f),
        sleepRatio = sleepRatio.toFloat().coerceIn(0f, 1f)
    )
}

/**
 * Output of the unified 6-stage 7-day readiness pipeline.
 *
 * [score] is rounded exactly once from [averageRatio] (`0.0..1.0` -> `0..100`).
 * Never expose [averageRatio] or raw base units in normal user-facing labels.
 */
data class ReadinessResult(
    val score: Int = 0,
    val statusLabel: String = "Fresh Start",
    val pillarScores: PillarScores = PillarScores(),
    val averageRatio: Double = 0.0,
    val waterAvgRatio: Double = 0.0,
    val stepsAvgRatio: Double = 0.0,
    val exerciseAvgRatio: Double = 0.0,
    val sleepAvgRatio: Double = 0.0,
    val windowDays: Int = ReadinessPipeline.WINDOW_DAYS,
    val loggedDayCount: Int = 0,
    val days: List<ReadinessDayRatio> = emptyList()
) {
    fun toDayBalancePoints(): List<DayBalancePoint> = days.map { it.toDayBalancePoint() }
}

/**
 * Single deterministic, locale-free 7-day readiness pipeline shared by every screen,
 * insight report, and AI summary payload in HealthIndia360.
 *
 * Pipeline stages:
 * 1. Unit Conversion (`ReadinessUnitConverter`)
 * 2. Canonical Integer (`Long` in `ReadinessDayBucket`)
 * 3. Decimal Ratio (`Double` clamped to `0.0..1.0`)
 * 4. Sum & Average across a zero-padded 7-day window
 * 5. Round once to integer (`0..100`, half-up for non-negative values)
 * 6. i18n formatting at display time (`ReadinessFormatter`)
 */
object ReadinessPipeline {
    const val WINDOW_DAYS = 7
    const val ROUTINE_BONUS_RATIO = 0.05
    private const val CORE_PILLAR_COUNT = 4.0

    fun emptyResult(): ReadinessResult = ReadinessResult(
        score = 0,
        statusLabel = "Fresh Start",
        pillarScores = PillarScores(),
        averageRatio = 0.0,
        windowDays = WINDOW_DAYS,
        loggedDayCount = 0,
        days = emptyList()
    )

    /**
     * Stage 3: Clamped decimal ratio in `[0.0, 1.0]`, safe against zero/negative targets.
     */
    fun computeRatio(completed: Long, target: Long): Double {
        if (target <= 0L || completed <= 0L) return 0.0
        return (completed.toDouble() / target.toDouble()).coerceIn(0.0, 1.0)
    }

    /**
     * Stage 5: Round once at the boundary (`0.0..1.0` -> `0..100`) using half-up semantics
     * identical to `floor(x + 0.5)` across Kotlin and Python.
     */
    fun roundRatioToScore(ratio: Double): Int {
        if (!ratio.isFinite()) return 0
        val clamped = ratio.coerceIn(0.0, 1.0)
        return floor(clamped * 100.0 + 0.5).toInt().coerceIn(0, 100)
    }

    /**
     * Evaluate the 7-day window ending on [endDate] (inclusive).
     * Duplicate entries for the same `dateKey` are summed in canonical `Long` units first.
     * Missing days inside the 7-day window are zero-padded.
     */
    fun evaluate(
        endDate: LocalDate,
        buckets: List<ReadinessDayBucket>,
        targets: ReadinessTargets,
        labelLocale: Locale = Locale.getDefault()
    ): ReadinessResult {
        val groupedByDate = buckets.groupBy { it.dateKey }
        val dayRatios = ArrayList<ReadinessDayRatio>(WINDOW_DAYS)

        var waterSum = 0.0
        var stepsSum = 0.0
        var exerciseSum = 0.0
        var sleepSum = 0.0
        var loggedDays = 0

        for (offset in (WINDOW_DAYS - 1) downTo 0) {
            val day = endDate.minusDays(offset.toLong())
            val key = day.toString()
            val label = day.dayOfWeek.getDisplayName(TextStyle.SHORT, labelLocale).take(3)
            val entries = groupedByDate[key].orEmpty()

            var waterMl = 0L
            var stepsCount = 0L
            var exerciseMin = 0L
            var sleepMin = 0L
            var hasRoutineBonus = false

            for (entry in entries) {
                waterMl = safeAddNonNegative(waterMl, entry.waterMl)
                stepsCount = safeAddNonNegative(stepsCount, entry.stepsCount)
                exerciseMin = safeAddNonNegative(exerciseMin, entry.exerciseMinutes)
                sleepMin = safeAddNonNegative(sleepMin, entry.sleepMinutes)
                if (entry.hasRoutineBonus) hasRoutineBonus = true
            }

            if (waterMl > 0L || stepsCount > 0L || exerciseMin > 0L || sleepMin > 0L) {
                loggedDays++
            }

            val waterRatio = computeRatio(waterMl, targets.waterGoalMl)
            val stepsRatio = computeRatio(stepsCount, targets.stepsGoalCount)
            val baseExerciseRatio = computeRatio(exerciseMin, targets.exerciseGoalMinutes)
            val exerciseRatio = if (hasRoutineBonus && exerciseMin > 0L && targets.exerciseGoalMinutes > 0L) {
                (baseExerciseRatio + ROUTINE_BONUS_RATIO).coerceIn(0.0, 1.0)
            } else {
                baseExerciseRatio
            }
            val sleepRatio = computeRatio(sleepMin, targets.sleepGoalMinutes)
            val overallRatio = (waterRatio + stepsRatio + exerciseRatio + sleepRatio) / CORE_PILLAR_COUNT

            waterSum += waterRatio
            stepsSum += stepsRatio
            exerciseSum += exerciseRatio
            sleepSum += sleepRatio

            dayRatios += ReadinessDayRatio(
                dateKey = key,
                dayLabel = label,
                waterRatio = waterRatio,
                stepsRatio = stepsRatio,
                exerciseRatio = exerciseRatio,
                sleepRatio = sleepRatio,
                overallRatio = overallRatio
            )
        }

        val windowDouble = WINDOW_DAYS.toDouble()
        val waterAvg = (waterSum / windowDouble).coerceIn(0.0, 1.0)
        val stepsAvg = (stepsSum / windowDouble).coerceIn(0.0, 1.0)
        val exerciseAvg = (exerciseSum / windowDouble).coerceIn(0.0, 1.0)
        val sleepAvg = (sleepSum / windowDouble).coerceIn(0.0, 1.0)
        val averageRatio = ((waterAvg + stepsAvg + exerciseAvg + sleepAvg) / CORE_PILLAR_COUNT)
            .coerceIn(0.0, 1.0)

        val finalScore = roundRatioToScore(averageRatio)
        val pillarScores = PillarScores(
            water = roundRatioToScore(waterAvg),
            steps = roundRatioToScore(stepsAvg),
            exercise = roundRatioToScore(exerciseAvg),
            sleep = roundRatioToScore(sleepAvg)
        )
        val status = statusLabelFor(finalScore, hasAnyActivity = loggedDays > 0)

        return ReadinessResult(
            score = finalScore,
            statusLabel = status,
            pillarScores = pillarScores,
            averageRatio = averageRatio,
            waterAvgRatio = waterAvg,
            stepsAvgRatio = stepsAvg,
            exerciseAvgRatio = exerciseAvg,
            sleepAvgRatio = sleepAvg,
            windowDays = WINDOW_DAYS,
            loggedDayCount = loggedDays,
            days = dayRatios
        )
    }

    /**
     * Convenience helper for a single-day snapshot (e.g., initial state or legacy callers),
     * padded to 7 days with zero prior activity so every caller uses one exact formula.
     */
    fun evaluateSnapshot(snapshot: DailyWellnessSnapshot): ReadinessResult {
        val endDate = runCatching { LocalDate.parse(snapshot.dateKey) }.getOrElse { LocalDate.now() }
        val targets = ReadinessTargets(
            waterGoalMl = max(0L, snapshot.waterGoalMl.toLong()),
            stepsGoalCount = max(0L, snapshot.stepsGoal.toLong()),
            exerciseGoalMinutes = max(0L, snapshot.exerciseGoalMinutes.toLong()),
            sleepGoalMinutes = ReadinessUnitConverter.sleepHoursToMinutes(snapshot.sleepGoalHours)
        )
        val bucket = ReadinessDayBucket(
            dateKey = endDate.toString(),
            waterMl = max(0L, snapshot.waterTotalMl.toLong()),
            stepsCount = max(0L, snapshot.stepsTotal.toLong()),
            exerciseMinutes = max(0L, snapshot.exerciseMinutes.toLong()),
            sleepMinutes = max(0L, snapshot.sleepMinutes.toLong()),
            hasRoutineBonus = snapshot.routineCount > 0
        )
        return evaluate(endDate = endDate, buckets = listOf(bucket), targets = targets)
    }

    fun statusLabelFor(score: Int, hasAnyActivity: Boolean): String = when {
        !hasAnyActivity -> "Fresh Start"
        score >= 80 -> "Peak Balance"
        score >= 50 -> "Steady Momentum"
        else -> "Building Up"
    }

    private fun safeAddNonNegative(a: Long, b: Long): Long {
        val safeB = max(0L, b)
        return if (Long.MAX_VALUE - a < safeB) Long.MAX_VALUE else a + safeB
    }
}

/**
 * Stage 6: Locale-aware display formatting strictly separated from pipeline math.
 */
object ReadinessFormatter {

    fun formatScore(score: Int, locale: Locale = Locale.getDefault()): String {
        val clamped = score.coerceIn(0, 100)
        return NumberFormat.getIntegerInstance(locale).apply {
            isGroupingUsed = false
        }.format(clamped)
    }

    fun formatPercent(score: Int, locale: Locale = Locale.getDefault()): String {
        val clamped = score.coerceIn(0, 100)
        return NumberFormat.getPercentInstance(locale).apply {
            maximumFractionDigits = 0
        }.format(clamped / 100.0)
    }

    fun formatScoreOutOf100(score: Int, locale: Locale = Locale.getDefault()): String {
        val nf = NumberFormat.getIntegerInstance(locale).apply { isGroupingUsed = false }
        return "${nf.format(score.coerceIn(0, 100))}/${nf.format(100)}"
    }
}
