package com.healthindia360.app.data

import com.healthindia360.app.python.DeterministicInsightsEngine
import com.healthindia360.app.python.InsightsBridge
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReadinessPipelineTest {

    @Test
    fun `unit converter normalizes water, sleep, counts, and currency into canonical Long`() {
        assertEquals(2000L, ReadinessUnitConverter.waterToMl(2.0, WaterInputUnit.LITERS))
        assertEquals(250L, ReadinessUnitConverter.waterToMl(1.0, WaterInputUnit.GLASSES))
        assertEquals(237L, ReadinessUnitConverter.waterToMl(8.0, WaterInputUnit.FLUID_OZ))
        assertEquals(480L, ReadinessUnitConverter.sleepHoursToMinutes(8.0))
        assertEquals(450L, ReadinessUnitConverter.sleepHoursToMinutes(7.5))
        assertEquals(12550L, ReadinessUnitConverter.currencyToMinorUnits(125.50))
        assertEquals(0L, ReadinessUnitConverter.waterToMl(-5.0, WaterInputUnit.LITERS))
        assertEquals(0L, ReadinessUnitConverter.waterToMl(Double.NaN, WaterInputUnit.FLUID_OZ))
        assertEquals(0L, ReadinessUnitConverter.currencyToMinorUnits(Double.POSITIVE_INFINITY))
        assertEquals(0L, ReadinessUnitConverter.stepsToCount(-10))
    }

    @Test
    fun `7-day window zero-pads missing days, sums duplicates, clamps over-targets, and ignores out-of-window entries`() {
        val endDate = LocalDate.of(2026, 12, 23)
        val targets = ReadinessTargets(
            waterGoalMl = 2000L,
            stepsGoalCount = 10000L,
            exerciseGoalMinutes = 30L,
            sleepGoalMinutes = 480L
        )

        val buckets = listOf(
            // Duplicate entries on endDate summed in canonical Long units (1000 + 1500 = 2500 -> clamped to 1.0)
            ReadinessDayBucket(dateKey = endDate.toString(), waterMl = 1000L, stepsCount = 5000L, exerciseMinutes = 15L, sleepMinutes = 240L),
            ReadinessDayBucket(dateKey = endDate.toString(), waterMl = 1500L, stepsCount = 5000L, exerciseMinutes = 15L, sleepMinutes = 240L),
            // Day 3 inside window (100% water only)
            ReadinessDayBucket(dateKey = endDate.minusDays(3).toString(), waterMl = 2000L),
            // Outside window (8 days ago) -> must be ignored
            ReadinessDayBucket(dateKey = endDate.minusDays(7).toString(), waterMl = 5000L, stepsCount = 20000L, exerciseMinutes = 90L, sleepMinutes = 600L)
        )

        val result = ReadinessPipeline.evaluate(endDate, buckets, targets, Locale.US)

        assertEquals(7, result.days.size)
        assertEquals(7, result.windowDays)
        assertEquals(2, result.loggedDayCount)
        assertEquals(endDate.minusDays(6).toString(), result.days.first().dateKey)
        assertEquals(endDate.toString(), result.days.last().dateKey)

        // Expected averages over 7 days:
        // water: (1.0 + 1.0) / 7 = 2/7
        // steps: 1/7, exercise: 1/7, sleep: 1/7
        // overall average ratio = (5/7) / 4 = 5/28 = 0.1785714... -> rounded once = 18
        assertEquals(5.0 / 28.0, result.averageRatio, 1e-12)
        assertEquals(18, result.score)
        assertEquals(29, result.pillarScores.water)
        assertEquals(14, result.pillarScores.steps)
        assertEquals(14, result.pillarScores.exercise)
        assertEquals(14, result.pillarScores.sleep)
    }

    @Test
    fun `rounds only once at the final boundary instead of mid-pipeline truncation`() {
        val endDate = LocalDate.of(2026, 12, 23)
        val targets = ReadinessTargets(
            waterGoalMl = 3000L,
            stepsGoalCount = 3000L,
            exerciseGoalMinutes = 30L,
            sleepGoalMinutes = 300L
        )
        // Every day hits exactly 2/3 across all 4 pillars.
        // Mid-pipeline integer truncation would give 66; exact round-once gives round(66.6666...) = 67.
        val buckets = (0L..6L).map { offset ->
            ReadinessDayBucket(
                dateKey = endDate.minusDays(offset).toString(),
                waterMl = 2000L,
                stepsCount = 2000L,
                exerciseMinutes = 20L,
                sleepMinutes = 200L
            )
        }

        val result = ReadinessPipeline.evaluate(endDate, buckets, targets, Locale.US)

        assertEquals(2.0 / 3.0, result.averageRatio, 1e-12)
        assertEquals(67, result.score)
        assertEquals(67, result.pillarScores.water)
        assertEquals(67, result.pillarScores.steps)
        assertEquals(67, result.pillarScores.exercise)
        assertEquals(67, result.pillarScores.sleep)
        assertEquals("Steady Momentum", result.statusLabel)
    }

    @Test
    fun `pipeline math is strictly identical across comma-decimal and non-Latin locales`() {
        val originalLocale = Locale.getDefault()
        val endDate = LocalDate.of(2026, 12, 23)
        val targets = ReadinessTargets(
            waterGoalMl = 2000L,
            stepsGoalCount = 10000L,
            exerciseGoalMinutes = 30L,
            sleepGoalMinutes = 480L
        )
        val buckets = (0L..6L).map { offset ->
            ReadinessDayBucket(
                dateKey = endDate.minusDays(offset).toString(),
                waterMl = 1500L,
                stepsCount = 8500L,
                exerciseMinutes = 25L,
                sleepMinutes = 420L,
                hasRoutineBonus = offset % 2L == 0L
            )
        }

        try {
            val locales = listOf(Locale.US, Locale.GERMANY, Locale.FRANCE, Locale.forLanguageTag("hi-IN"), Locale.forLanguageTag("ar-EG"))
            val baseline = ReadinessPipeline.evaluate(endDate, buckets, targets, Locale.US)
            for (locale in locales) {
                Locale.setDefault(locale)
                val evaluated = ReadinessPipeline.evaluate(endDate, buckets, targets, locale)
                assertEquals(baseline.score, evaluated.score)
                assertEquals(baseline.averageRatio, evaluated.averageRatio, 1e-15)
                assertEquals(baseline.pillarScores, evaluated.pillarScores)
                assertEquals(baseline.statusLabel, evaluated.statusLabel)
                assertTrue(ReadinessFormatter.formatScore(evaluated.score, locale).isNotBlank())
                assertTrue(ReadinessFormatter.formatPercent(evaluated.score, locale).isNotBlank())
            }
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun `zero or negative targets return safe 0 ratio without division errors`() {
        val endDate = LocalDate.of(2026, 12, 23)
        val targets = ReadinessTargets(0L, -10L, 0L, 0L)
        val buckets = listOf(
            ReadinessDayBucket(endDate.toString(), waterMl = 2000L, stepsCount = 5000L, exerciseMinutes = 30L, sleepMinutes = 480L, hasRoutineBonus = true)
        )
        val result = ReadinessPipeline.evaluate(endDate, buckets, targets, Locale.US)
        assertEquals(0, result.score)
        assertEquals(0.0, result.averageRatio, 0.0)
        assertEquals(PillarScores(0, 0, 0, 0), result.pillarScores)
    }

    @Test
    fun `DeterministicInsightsEngine and InsightsBridge JSON payload match the unified pipeline score`() {
        val endDate = LocalDate.of(2026, 12, 23)
        val snapshot = DailyWellnessSnapshot(
            dateKey = endDate.toString(),
            waterTotalMl = 2000,
            waterGoalMl = 2000,
            stepsTotal = 10000,
            stepsGoal = 10000,
            stepsDistanceKm = 7.5,
            exerciseMinutes = 30,
            exerciseGoalMinutes = 30,
            exerciseCount = 1,
            routineCount = 1,
            lastExerciseType = "Walk",
            sleepMinutes = 480,
            sleepRoundedHalfHours = 8.0,
            sleepSevenDayAvgHalfHours = 8.0,
            sleepGoalHours = 8.0,
            sleepConsistencyLabel = "Consistent"
        )
        val targets = ReadinessTargets(2000L, 10000L, 30L, 480L)
        val buckets = (0L..6L).map { offset ->
            ReadinessDayBucket(
                dateKey = endDate.minusDays(offset).toString(),
                waterMl = 2000L,
                stepsCount = 10000L,
                exerciseMinutes = 30L,
                sleepMinutes = 480L
            )
        }
        val pipelineResult = ReadinessPipeline.evaluate(endDate, buckets, targets, Locale.US)
        val report = DeterministicInsightsEngine.compute(snapshot, pipelineResult)
        val bridgeJson = JSONObject(InsightsBridge.snapshotToJson(snapshot, pipelineResult))

        assertEquals(100, pipelineResult.score)
        assertEquals(pipelineResult.score, report.readinessScore)
        assertEquals(pipelineResult.pillarScores, report.pillarScores)
        assertEquals(pipelineResult.statusLabel, report.statusLabel)
        assertEquals(pipelineResult.windowDays, report.windowDays)
        assertEquals(pipelineResult.averageRatio, report.averageRatio, 1e-15)
        assertEquals(pipelineResult.score, bridgeJson.getInt("readinessScoreOverride"))
        assertEquals(7, bridgeJson.getJSONArray("sevenDayRatios").length())
    }
}
