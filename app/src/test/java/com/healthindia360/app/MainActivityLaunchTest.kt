package com.healthindia360.app

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.healthindia360.app.data.DailyWellnessSnapshot
import com.healthindia360.app.data.MedicineStripParser
import com.healthindia360.app.python.DeterministicInsightsEngine
import com.healthindia360.app.python.InsightsBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = HealthIndia360App::class)
class MainActivityLaunchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun bentoGridRendersAllNineTilesAndNavigatesCleanlyAcrossFitnessMedicineAndInsights() {
        val activity = composeRule.activity
        val pm = activity.packageManager
        val launchIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setPackage(activity.packageName)
        }
        val resolved = pm.queryIntentActivities(launchIntent, 0)
        assertTrue(
            "MainActivity must resolve ACTION_MAIN + CATEGORY_LAUNCHER",
            resolved.any { it.activityInfo.name == MainActivity::class.java.name }
        )

        // Cold start shows 3x3 Bento Grid Home (scroll lower tiles into viewport on small screens)
        composeRule.onNodeWithText("HealthIndia360").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_summary_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bento_tile_water").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bento_tile_steps").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bento_tile_exercise").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bento_tile_sleep").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bento_tile_insights").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bento_tile_ocr").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bento_tile_bills").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bento_tile_reminders").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bento_tile_pharmacies").performScrollTo().assertIsDisplayed()

        // 1. Water via Bento tile + quick increment
        composeRule.onNodeWithTag("bento_tile_water").performScrollTo().performClick()
        composeRule.onNodeWithText("Fitness · Water").assertIsDisplayed()
        composeRule.onNodeWithTag("water_quick_250").performScrollTo().performClick()
        composeRule.onNodeWithTag("top_back_to_bento").performClick()

        // 2. Steps, Exercise, Sleep via Fitness subtabs
        composeRule.onNodeWithTag("bento_tile_steps").performScrollTo().performClick()
        composeRule.onNodeWithText("Fitness · Steps").assertIsDisplayed()
        composeRule.onNodeWithTag("fitness_subtab_exercise").performClick()
        composeRule.onNodeWithText("Fitness · Exercise").assertIsDisplayed()
        composeRule.onNodeWithTag("fitness_subtab_sleep").performClick()
        composeRule.onNodeWithText("Fitness · Sleep").assertIsDisplayed()
        composeRule.onNodeWithTag("top_back_to_bento").performClick()

        // 3. Insights (Gemini AI Insights + Interactive Gemini Health Coach)
        composeRule.onNodeWithTag("bento_tile_insights").performScrollTo().performClick()
        composeRule.onNodeWithText("HealthIndia360 · Insights").assertIsDisplayed()
        composeRule.onNodeWithTag("insights_hero_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("insights_refresh_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("gemini_coach_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("gemini_coach_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("gemini_coach_send_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("top_back_to_bento").performClick()

        // 4. Medicine OCR Scan -> sample strip -> Bills -> Reminders -> Pharmacies
        composeRule.onNodeWithTag("bento_tile_ocr").performScrollTo().performClick()
        composeRule.onNodeWithText("Medicine · OCR Scan").assertIsDisplayed()
        composeRule.onNodeWithTag("ocr_result_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("ocr_add_bill_button").performScrollTo().performClick()

        composeRule.onNodeWithTag("medicine_subtab_bills").performClick()
        composeRule.onNodeWithText("Medicine · Bill Tracker").assertIsDisplayed()
        composeRule.onNodeWithTag("bills_total_card").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("medicine_subtab_alerts").performClick()
        composeRule.onNodeWithText("Medicine · Reminders").assertIsDisplayed()
        composeRule.onNodeWithTag("reminders_hero_card").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("medicine_subtab_map").performClick()
        composeRule.onNodeWithText("Medicine · Pharmacies").assertIsDisplayed()
        composeRule.onNodeWithText("Apollo Pharmacy 24x7").performScrollTo().assertIsDisplayed()

        // 5. Cloud & Account Sync screen opens cleanly from TopAppBar and backs out cleanly
        composeRule.onNodeWithTag("top_open_cloud_sync").performClick()
        composeRule.onNodeWithTag("google_signin_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("top_back_to_bento").performClick()
        composeRule.onNodeWithText("Medicine · Pharmacies").assertIsDisplayed()
        composeRule.onNodeWithTag("top_back_to_bento").performClick()
        composeRule.onNodeWithText("HealthIndia360").assertIsDisplayed()
    }

    @Test
    fun deterministicInsightsParserAndMissingModelGuardBehaveSafely() {
        val context = composeRule.activity.applicationContext
        assertNull(InsightsBridge.findLocalTaskModelSpec(context))

        val parsed = MedicineStripParser.parse(
            "AZITHRAL 500\nAzithromycin IP 500 mg\nAlembic Pharma\nEXP 08/2027 MRP Rs.119.00"
        )
        assertEquals("AZITHRAL 500", parsed.medicineName)
        assertEquals("500 mg", parsed.strength)
        assertEquals("08/2027", parsed.expiryDate)
        assertEquals(119.0, parsed.mrpInr, 0.01)

        val snapshot = DailyWellnessSnapshot(
            dateKey = "2026-12-09",
            waterTotalMl = 1250,
            waterGoalMl = 2500,
            stepsTotal = 4500,
            stepsGoal = 8000,
            stepsDistanceKm = 3.2,
            exerciseMinutes = 20,
            exerciseGoalMinutes = 30,
            exerciseCount = 1,
            routineCount = 1,
            lastExerciseType = "Walk",
            sleepMinutes = 420,
            sleepRoundedHalfHours = 7.0,
            sleepSevenDayAvgHalfHours = 7.0,
            sleepGoalHours = 8.0,
            sleepConsistencyLabel = "Consistent"
        )
        val report = DeterministicInsightsEngine.compute(snapshot)
        assertTrue(report.readinessScore in 1..100)
        assertNotNull(report.recommendations.firstOrNull())
    }
}
