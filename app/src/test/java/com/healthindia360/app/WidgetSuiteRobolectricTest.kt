package com.healthindia360.app

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import com.healthindia360.app.widget.CareToolsWidgetReceiver
import com.healthindia360.app.widget.CustomFocusWidgetReceiver
import com.healthindia360.app.widget.HealthSummaryWidgetReceiver
import com.healthindia360.app.widget.HydrationStepsWidgetReceiver
import com.healthindia360.app.widget.WidgetAccent
import com.healthindia360.app.widget.WidgetConfigActivity
import com.healthindia360.app.widget.WidgetConfigStore
import com.healthindia360.app.widget.WidgetCornerStyle
import com.healthindia360.app.widget.WidgetKind
import com.healthindia360.app.widget.WidgetVisualTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = HealthIndia360App::class)
class WidgetSuiteRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun allFourWidgetProvidersAndConfigActivityAreRegisteredInManifest() {
        val context = composeRule.activity.applicationContext
        val pm = context.packageManager
        val expectedReceivers = listOf(
            HealthSummaryWidgetReceiver::class.java.name,
            CustomFocusWidgetReceiver::class.java.name,
            HydrationStepsWidgetReceiver::class.java.name,
            CareToolsWidgetReceiver::class.java.name
        )

        expectedReceivers.forEach { className ->
            val info = pm.getReceiverInfo(ComponentName(context.packageName, className), 0)
            assertNotNull("Missing manifest receiver $className", info)
        }

        val configIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
            setPackage(context.packageName)
        }
        val resolvedConfig = pm.queryIntentActivities(configIntent, 0)
        assertTrue(
            "WidgetConfigActivity must resolve ACTION_APPWIDGET_CONFIGURE",
            resolvedConfig.any { it.activityInfo.name == WidgetConfigActivity::class.java.name }
        )
    }

    @Test
    fun accountSheetOpensHomeWidgetsStudioWithAllFourCustomizableWidgets() {
        composeRule.onNodeWithTag("home_status_pill", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("account_open_widgets_button")
            .performScrollTo()
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("home_widgets_studio_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("widget_studio_card_custom_focus").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("widget_studio_card_wellness_hub").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("widget_studio_card_fitness_live").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("widget_studio_card_care_tools").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun widgetConfigStorePersistsPerInstanceCustomizations() {
        val context = composeRule.activity.applicationContext
        val store = WidgetConfigStore(context)
        val widgetId = 4242

        val launchIntent = Intent(context, WidgetConfigActivity::class.java).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            putExtra(WidgetConfigActivity.EXTRA_WIDGET_KIND, WidgetKind.CUSTOM_FOCUS.key)
        }
        val controller = Robolectric.buildActivity(WidgetConfigActivity::class.java, launchIntent).setup()
        val configActivity = controller.get()
        assertNotNull(configActivity)

        val customConfig = store.getConfig(widgetId, WidgetKind.CUSTOM_FOCUS).copy(
            customTitle = "Evening Check",
            theme = WidgetVisualTheme.MIDNIGHT,
            accent = WidgetAccent.VIOLET,
            cornerStyle = WidgetCornerStyle.PILL
        )
        store.saveConfig(widgetId, customConfig)

        val reloaded = store.getConfig(widgetId, WidgetKind.CUSTOM_FOCUS)
        assertEquals("Evening Check", reloaded.customTitle)
        assertEquals(WidgetVisualTheme.MIDNIGHT, reloaded.theme)
        assertEquals(WidgetAccent.VIOLET, reloaded.accent)
        assertEquals(WidgetCornerStyle.PILL, reloaded.cornerStyle)

        store.deleteConfig(widgetId)
    }

    @Test
    fun widgetStyleConfigRoundTripsAndAllMultiWidgetRoutesResolveCleanly() {
        val original = com.healthindia360.app.widget.WidgetStyleConfig(
            kind = WidgetKind.CUSTOM_FOCUS,
            customTitle = "Morning Pulse",
            theme = WidgetVisualTheme.MIDNIGHT,
            accent = WidgetAccent.VIOLET,
            cornerStyle = WidgetCornerStyle.PILL,
            metrics = listOf(
                com.healthindia360.app.widget.WidgetMetricSlot.READINESS,
                com.healthindia360.app.widget.WidgetMetricSlot.WATER,
                com.healthindia360.app.widget.WidgetMetricSlot.SLEEP
            ),
            quickActions = listOf(
                com.healthindia360.app.widget.WidgetQuickAction.LOG_WATER_250,
                com.healthindia360.app.widget.WidgetQuickAction.OPEN_AI_COACH,
                com.healthindia360.app.widget.WidgetQuickAction.OPEN_UTILITIES
            ),
            showProgressBars = false,
            showActionDock = true,
            showHeaderBadge = false
        )

        val restored = com.healthindia360.app.widget.WidgetStyleConfig.fromJson(
            original.toJson().toString(),
            WidgetKind.WELLNESS_HUB
        )
        assertEquals(original, restored)

        val pkg = composeRule.activity.packageName
        val expected = mapOf(
            "home" to com.healthindia360.app.supercore.DeepLinkTarget.CommandCenter,
            "water" to com.healthindia360.app.supercore.DeepLinkTarget.Fitness(0),
            "steps" to com.healthindia360.app.supercore.DeepLinkTarget.Fitness(1),
            "exercise" to com.healthindia360.app.supercore.DeepLinkTarget.Fitness(2),
            "sleep" to com.healthindia360.app.supercore.DeepLinkTarget.Fitness(3),
            "meds" to com.healthindia360.app.supercore.DeepLinkTarget.Medications,
            "bills" to com.healthindia360.app.supercore.DeepLinkTarget.Records,
            "insights" to com.healthindia360.app.supercore.DeepLinkTarget.AiInsights,
            "utilities" to com.healthindia360.app.supercore.DeepLinkTarget.OtherUtilities
        )
        for ((route, target) in expected) {
            val parsed = com.healthindia360.app.supercore.SuperCoreDeepLinkRouter.parse("$pkg://open/$route", pkg)
            assertEquals("Route $route mismatch", target, parsed?.target)
        }
    }
}
