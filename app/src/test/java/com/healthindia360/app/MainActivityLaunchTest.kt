package com.healthindia360.app

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import com.healthindia360.app.data.DailyWellnessSnapshot
import com.healthindia360.app.data.MedicineStripParser
import com.healthindia360.app.python.DeterministicInsightsEngine
import com.healthindia360.app.python.InsightsBridge
import com.healthindia360.app.reminder.MedicineReminders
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
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = HealthIndia360App::class)
class MainActivityLaunchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun commandCenterAndWorkspacesNavigateCleanlyWithClinicalM3Shell() {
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

        // 1. Command Center cold start renders offline defaults, KPI 2x2 grid, 7-Day Report Card & M3 Floating Toolbar
        composeRule.onNodeWithTag("dashboard_summary_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("kpi_tile_doses").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("kpi_tile_activity").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("kpi_tile_hydration").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("kpi_tile_bills").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("seven_day_report_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("command_thumb_toolbar").assertIsDisplayed()

        // 7-Day Report Card opens breakdown sheet
        composeRule.onNodeWithTag("seven_day_report_card").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("seven_day_breakdown_sheet").assertIsDisplayed()
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        // Quick +250ml hydration action works offline
        composeRule.onNodeWithTag("quick_add_water_chip").performScrollTo().performClick()

        // 2. Navigate to Medications via KPI tile & verify filter chips, sort toggle & StripScannerSheet
        composeRule.onNodeWithTag("kpi_tile_doses").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("meds_section_due").assertIsDisplayed()
        composeRule.onNodeWithTag("meds_filter_paused").assertIsDisplayed()
        composeRule.onNodeWithTag("meds_sort_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("meds_ocr_camera_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("strip_scanner_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("ocr_manufacturer").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("ocr_usage_note").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Close").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("top_back_to_command").performClick()

        // 3. Navigate to Bills via KPI tile & verify Category Canvas Chart & NearbyPharmaciesSheet
        composeRule.onNodeWithTag("kpi_tile_bills").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("records_total_inr").assertIsDisplayed()
        composeRule.onNodeWithTag("bills_category_chart").assertIsDisplayed()
        composeRule.onNodeWithTag("bills_open_pharmacies_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nearby_pharmacies_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("pharmacy_location_status").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Close").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("top_back_to_command").performClick()

        // 4. Navigate to AI Insights via M3 NavigationBar
        composeRule.onNodeWithTag("thumb_action_ai").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("insights_hero_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("insights_refresh_ai_button").assertIsDisplayed()
        composeRule.onNodeWithTag("gemini_coach_input").assertIsDisplayed()
        composeRule.onNodeWithTag("gemini_coach_send_button").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_meds").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_bills").assertIsDisplayed()

        // 5. Open Account & System sheet and verify Backup, GZIP size, Haptics toggle & SDUI fallback badge
        composeRule.onNodeWithTag("top_open_cloud_sync").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("account_tile_sync").assertIsDisplayed()
        composeRule.onNodeWithTag("account_tile_backup").assertIsDisplayed()
        composeRule.onNodeWithTag("account_tile_health").assertIsDisplayed()
        composeRule.onNodeWithTag("account_cloud_gzip_size").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("account_toggle_haptics").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("account_sdui_test_fallback_button")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.activity.let { act ->
                (act.application as HealthIndia360App).sduiRepository.state.value.diagnostics.source ==
                    com.healthindia360.app.sdui.SduiSource.FALLBACK_AFTER_INVALID
            }
        }
        composeRule.onNodeWithTag("account_sdui_source_badge", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextEquals("Fallback (Invalid RC)")
    }

    @Test
    fun deterministicInsightsParserAndDailyAlarmHelperBehaveSafely() {
        val context = composeRule.activity.applicationContext
        assertNull(InsightsBridge.findLocalTaskModelSpec(context))

        val parsed = MedicineStripParser.parse(
            "AZITHRAL 500\nAzithromycin IP 500 mg\nAlembic Pharma\nEXP 08/2027 MRP Rs.119.00"
        )
        assertEquals("AZITHRAL 500", parsed.medicineName)
        assertEquals("500 mg", parsed.strength)
        assertEquals("08/2027", parsed.expiryDate)
        assertEquals(119.0, parsed.mrpInr, 0.01)

        // Verify daily alarm parser & next occurrence helper
        assertEquals(8 * 60 + 30, MedicineReminders.parseMinuteOfDay("08:30"))
        assertNull(MedicineReminders.parseMinuteOfDay("25:99"))
        val now = 1_700_000_000_000L
        assertTrue(MedicineReminders.nextOccurrenceMillis("08:30", now) > now)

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
