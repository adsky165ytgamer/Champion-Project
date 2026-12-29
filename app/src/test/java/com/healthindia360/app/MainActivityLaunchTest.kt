package com.healthindia360.app

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import com.healthindia360.app.data.DailyWellnessSnapshot
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.data.MedicineRepository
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
    fun commandCenterAndSectionsNavigateCleanlyWithClinicalM3Shell() {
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
        composeRule.onNodeWithTag("home_status_pill", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_summary_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("kpi_tile_doses").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("kpi_tile_activity").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("kpi_tile_hydration").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("kpi_tile_bills").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("seven_day_report_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("command_thumb_toolbar").assertIsDisplayed()

        // Verify Edit Layout mode enters cleanly, shows Reset/Done, and exits cleanly
        composeRule.onNodeWithTag("home_layout_edit_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_layout_reset_button").assertIsDisplayed()
        composeRule.onNodeWithTag("home_layout_done_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_layout_edit_button").assertIsDisplayed()

        // 7-Day Report Card opens breakdown sheet
        composeRule.onNodeWithTag("seven_day_report_card").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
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

        // 4. Navigate to AI Insights via M3 NavigationBar & check Your Activity Table + clean composer
        composeRule.onNodeWithTag("thumb_action_ai").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("insights_hero_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("insights_refresh_ai_button").assertIsDisplayed()
        composeRule.onNodeWithTag("insights_readiness_table_button")
            .assertIsDisplayed()
            .assertTextEquals("Your Activity Table")
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("insights_readiness_table_sheet").assertIsDisplayed()
        composeRule.onNode(
            hasText("Your Activity Table") and hasAnyAncestor(hasTestTag("insights_readiness_table_sheet"))
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("insights_table_total_score").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("insights_chip_doses").assertDoesNotExist()
        composeRule.onNodeWithTag("insights_chip_bills").assertDoesNotExist()
        composeRule.onNodeWithTag("insights_chip_sleep").assertDoesNotExist()
        composeRule.onNodeWithTag("insights_chip_checks").assertDoesNotExist()
        composeRule.onNodeWithTag("gemini_coach_input").assertIsDisplayed()
        composeRule.onNodeWithTag("gemini_coach_send_button").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_meds").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_bills").assertIsDisplayed()

        // 4b. Open Sections Launcher Sheet & verify vertical ListItem layout + DynamicSectionPinOverlay
        composeRule.onNodeWithTag("toolbar_apps_fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("all_apps_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Sections").assertIsDisplayed()
        composeRule.onNodeWithTag("apps_tile_home").assertIsDisplayed()
        composeRule.onNodeWithTag("apps_tile_meds").assertIsDisplayed()
        composeRule.onNodeWithTag("apps_tile_bills").assertIsDisplayed()
        composeRule.onNodeWithTag("apps_tile_ai").assertIsDisplayed()
        composeRule.onNodeWithTag("apps_tile_fitness").assertIsDisplayed()
        composeRule.onNodeWithTag("apps_tile_system").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dynamic_section_pin_overlay", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("apps_tile_home").performScrollTo().performClick()
        composeRule.waitForIdle()

        // 5. Open Account & System sheet and verify Sync, Data, Health tiles, clean status, Data sheet & Haptics toggle
        composeRule.onNodeWithTag("top_open_cloud_sync").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("account_tile_sync").assertIsDisplayed()
        composeRule.onNodeWithTag("account_tile_data").assertIsDisplayed()
        composeRule.onNodeWithTag("account_tile_health").assertIsDisplayed()
        composeRule.onNodeWithTag("account_sync_status_text")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextEquals("Local only")
        composeRule.onNodeWithTag("account_toggle_haptics").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("account_tile_data").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("data_action_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Export data").assertIsDisplayed()
        composeRule.onNodeWithText("Import data").assertIsDisplayed()
        composeRule.onNodeWithTag("data_sheet_close_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("data_action_sheet").assertDoesNotExist()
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
        assertEquals("8:00 AM", MedicineReminders.formatTime12h("08:00"))
        assertEquals("1:05 PM", MedicineReminders.formatTime12h("13:05"))
        assertEquals("9:30 PM", MedicineReminders.formatTime12h("21:30"))
        assertEquals("12:15 AM", MedicineReminders.formatTime12h("00:15"))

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

    @Test
    fun onNewIntentDeepLinkMarksReminderTakenAndOpensMedications() {
        val context = composeRule.activity.applicationContext
        val repo = MedicineRepository(context)
        repo.saveReminders(
            listOf(
                MedicineReminder(
                    id = "dl_rem_1",
                    medicineName = "Vitamin D3",
                    dosage = "1 capsule",
                    time = "09:00",
                    scheduleNote = "Morning",
                    enabled = true,
                    takenToday = false
                )
            )
        )

        val deepLinkIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("${context.packageName}://open/reminders/dl_rem_1/taken"),
            composeRule.activity,
            MainActivity::class.java
        )
        composeRule.activityRule.scenario.onActivity { activity ->
            assertTrue(activity.handleDeepLinkIntent(deepLinkIntent))
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("meds_section_due").assertIsDisplayed()
        assertTrue(repo.getReminders().first { it.id == "dl_rem_1" }.takenToday)
    }

    @Test
    fun scheduleTableConfiguresMultipleDailySlotsWithoutHhMmTyping() {
        val context = composeRule.activity.applicationContext
        val repo = MedicineRepository(context)
        repo.clearAllLocalRecords()

        composeRule.onNodeWithTag("nav_tab_meds").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("meds_schedule_table").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("schedule_table_add_morning").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("reminder_editor_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("reminder_config_table").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("reminder_name_input").performScrollTo().performTextInput("Metformin 500mg")
        composeRule.onNodeWithTag("slot_toggle_night").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("reminder_save_button").performScrollTo().assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reminder_editor_sheet").assertDoesNotExist()
        repeat(40) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            if (repo.getReminders().count { it.medicineName == "Metformin 500mg" } == 2) return@repeat
            Thread.sleep(50)
        }

        val saved = repo.getReminders().filter { it.medicineName == "Metformin 500mg" }
        assertEquals("Expected 2 reminders in repo", 2, saved.size)
        assertEquals(setOf("08:00", "21:30"), saved.map { it.time }.toSet())
    }

    @Test
    fun sectionsOpensOtherUtilitiesWithBmiAndCalorieCalculatorsAndWidgetRoutesValid() {
        val context = composeRule.activity.applicationContext
        val stepsIntent = com.healthindia360.app.widget.HealthSummaryGlanceWidget.openAppRouteIntent(context, "steps")
        val medsIntent = com.healthindia360.app.widget.HealthSummaryGlanceWidget.openAppRouteIntent(context, "meds")
        assertEquals(
            com.healthindia360.app.supercore.DeepLinkTarget.Fitness(1),
            com.healthindia360.app.supercore.SuperCoreDeepLinkRouter.parseIntent(stepsIntent, context.packageName)?.target
        )
        assertEquals(
            com.healthindia360.app.supercore.DeepLinkTarget.Medications,
            com.healthindia360.app.supercore.SuperCoreDeepLinkRouter.parseIntent(medsIntent, context.packageName)?.target
        )

        composeRule.onNodeWithTag("toolbar_apps_fab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("apps_tile_utilities").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("other_utilities_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("bmi_calculator_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Body Mass Index").assertIsDisplayed()
        composeRule.onNodeWithTag("bmi_result_value").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bmi_disclaimer").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("utilities_unit_imperial").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bmi_height_ft_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bmi_weight_lbs_input").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("calorie_calculator_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("calorie_age_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("calorie_result_value").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("calorie_disclaimer").performScrollTo().assertIsDisplayed()
    }
}
