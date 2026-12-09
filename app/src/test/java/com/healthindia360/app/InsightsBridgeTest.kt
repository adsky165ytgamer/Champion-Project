package com.healthindia360.app

import com.healthindia360.app.data.DailyWellnessSnapshot
import com.healthindia360.app.data.InsightSource
import com.healthindia360.app.python.DeterministicInsightsEngine
import com.healthindia360.app.python.InsightsBridge
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = HealthIndia360App::class)
class InsightsBridgeTest {

    @Test
    fun `deterministic engine computes valid baseline on empty snapshot`() {
        val snapshot = DailyWellnessSnapshot(
            dateKey = "2026-12-08",
            waterTotalMl = 0,
            waterGoalMl = 2000,
            stepsTotal = 0,
            stepsGoal = 10000,
            stepsDistanceKm = 0.0,
            exerciseMinutes = 0,
            exerciseGoalMinutes = 30,
            exerciseCount = 0,
            routineCount = 0,
            sleepMinutes = 0,
            sleepRoundedHalfHours = 0.0,
            sleepSevenDayAvgHalfHours = 0.0,
            sleepGoalHours = 8.0,
            sleepConsistencyLabel = "No Data"
        )
        val report = DeterministicInsightsEngine.compute(snapshot)
        assertEquals(0, report.readinessScore)
        assertEquals("Fresh Start", report.statusLabel)
        assertEquals(InsightSource.LOCAL_ENGINE, report.source)
        assertTrue(report.recommendations.isNotEmpty())
    }

    @Test
    fun `generateInsights falls back cleanly when no model file or AICore is present`() = runBlocking {
        val app = RuntimeEnvironment.getApplication() as HealthIndia360App
        val snapshot = DailyWellnessSnapshot(
            dateKey = "2026-12-08",
            waterTotalMl = 1500,
            waterGoalMl = 2000,
            stepsTotal = 7500,
            stepsGoal = 10000,
            stepsDistanceKm = 5.6,
            exerciseMinutes = 25,
            exerciseGoalMinutes = 30,
            exerciseCount = 1,
            routineCount = 1,
            sleepMinutes = 450,
            sleepRoundedHalfHours = 7.5,
            sleepSevenDayAvgHalfHours = 7.5,
            sleepGoalHours = 8.0,
            sleepConsistencyLabel = "On Target"
        )
        val report = InsightsBridge.generateInsights(app, snapshot, app.downOptimizer)
        assertEquals(InsightSource.LOCAL_ENGINE, report.source)
        assertTrue(report.readinessScore in 70..95)
        assertTrue(report.recommendations.isNotEmpty())
    }
}
