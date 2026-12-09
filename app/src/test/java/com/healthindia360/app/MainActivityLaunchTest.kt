package com.healthindia360.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = HealthIndia360App::class)
class MainActivityLaunchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `MainActivity renders Bento home screen and opens Insights without crashing`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithText("HealthIndia360").assertIsDisplayed()
        composeRule.onNodeWithTag("hero_pulse_ring").assertIsDisplayed()
        composeRule.onNodeWithTag("load_demo_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("bento_tile_water").assertExists()
        composeRule.onNodeWithTag("bento_tile_steps").assertExists()
        composeRule.onNodeWithTag("bento_tile_exercise").assertExists()
        composeRule.onNodeWithTag("bento_tile_sleep").assertExists()
        composeRule.onNodeWithTag("bento_tile_insights").assertExists()
        composeRule.onNodeWithTag("bento_tile_streak").assertExists()
        composeRule.onNodeWithTag("bento_tile_ocr").assertExists()
        composeRule.onNodeWithTag("bento_tile_reminders").assertExists()
        composeRule.onNodeWithTag("bento_tile_bills").assertExists()

        composeRule.onNodeWithTag("quick_add_water_btn").performClick()
        repeat(2) { composeRule.mainClock.advanceTimeByFrame() }

        composeRule.onNodeWithTag("bento_tile_insights").performClick()
        repeat(3) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.onNodeWithTag("whatif_water_chip").assertExists()
        composeRule.onNodeWithTag("whatif_water_chip").performClick()
        repeat(2) { composeRule.mainClock.advanceTimeByFrame() }
    }
}
