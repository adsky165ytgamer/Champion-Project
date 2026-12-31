package com.healthindia360.app

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.healthindia360.app.ai.CoachModelMode
import com.healthindia360.app.ai.GeminiWellnessCoach
import com.healthindia360.app.ui.InsightsViewModel
import com.healthindia360.app.ui.MedicineUiState
import com.healthindia360.app.ui.components.CoachMarkdownBlock
import com.healthindia360.app.ui.components.CoachMarkdownParser
import com.healthindia360.app.ui.components.StructuredAiResponse
import com.healthindia360.app.ui.components.TableAlignment
import com.healthindia360.app.ui.sections.AiChatInsightsSection
import com.healthindia360.app.ui.theme.ExpressiveHealthTheme
import com.projectdown.stack.adaptive.AdaptiveUiSpec
import com.projectdown.stack.optimizer.AnimationBudget
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = HealthIndia360App::class)
class AiCoachExperienceTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun markdownParserParsesHeadingsCalloutsListsAndAlignedTables() {
        val sample = """
            > **Key Takeaway:** Hydrate steadily before 7 PM and close your 1,500-step gap.

            ### Today's Routine Table

            | Window | Action | Target |
            | :--- | :---: | ---: |
            | **Morning** | Water + Vitamin D3 | `500 ml` |
            | **Evening** | Brisk walk | `1,500 steps` |

            ### Next Steps
            - Drink **250 ml** now
            - Keep sleep steady

            1. Finish steps before dinner
            2. Wind down by 10:30 PM
        """.trimIndent()

        val blocks = CoachMarkdownParser.parse(sample)
        assertTrue(blocks[0] is CoachMarkdownBlock.Callout)
        assertTrue(blocks[1] is CoachMarkdownBlock.Heading)
        val table = blocks[2] as CoachMarkdownBlock.Table
        assertEquals(listOf("Window", "Action", "Target"), table.headers)
        assertEquals(
            listOf(TableAlignment.START, TableAlignment.CENTER, TableAlignment.END),
            table.alignments
        )
        assertEquals(2, table.rows.size)
        assertEquals("**Morning**", table.rows[0][0])
        assertEquals("`1,500 steps`", table.rows[1][2])
        assertTrue(blocks.any { it is CoachMarkdownBlock.BulletItem })
        assertTrue(blocks.any { it is CoachMarkdownBlock.NumberedItem })
    }

    @Test
    fun structuredAiResponseRendersMarkdownTableAndFormatting() {
        val markdown = """
            ## Daily Plan

            | Time | Focus | Amount |
            | --- | --- | --- |
            | 8:00 AM | Hydration | 500 ml |
            | 6:30 PM | Walk | 2,000 steps |
        """.trimIndent()

        composeRule.setContent {
            ExpressiveHealthTheme(darkTheme = false, dynamicColor = false) {
                StructuredAiResponse(markdown = markdown, isUser = false)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Daily Plan").assertIsDisplayed()
        composeRule.onNodeWithTag("coach_markdown_table").assertIsDisplayed()
        composeRule.onNodeWithText("Hydration").assertIsDisplayed()
        composeRule.onNodeWithText("2,000 steps").assertIsDisplayed()
    }

    @Test
    fun viewModelModeSwitchAndBitmapDownscalingWorkCleanly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = InsightsViewModel(app)
        assertEquals(CoachModelMode.SMART, vm.state.value.coachMode)

        vm.setCoachMode(CoachModelMode.STANDARD)
        assertEquals(CoachModelMode.STANDARD, vm.state.value.coachMode)

        vm.setCoachMode(CoachModelMode.SMART)
        assertEquals(CoachModelMode.SMART, vm.state.value.coachMode)

        val largeBitmap = Bitmap.createBitmap(2560, 1920, Bitmap.Config.ARGB_8888)
        val scaled = GeminiWellnessCoach.downscaleBitmap(largeBitmap, maxEdgePx = 1280)
        assertEquals(1280, scaled.width)
        assertEquals(960, scaled.height)
    }

    @Test
    fun aiChatInsightsSectionShowsModeSwitcherMultimodalComposerAndRecommendationCoachAction() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = InsightsViewModel(app)
        val spec = AdaptiveUiSpec(
            widthSizeClass = WindowWidthSizeClass.Compact,
            animationBudget = AnimationBudget.FULL,
            fontScale = 1.0f,
            isLargeFontScale = false,
            recommendedColumns = 1
        )

        composeRule.setContent {
            ExpressiveHealthTheme(darkTheme = false, dynamicColor = false) {
                AiChatInsightsSection(
                    vm = vm,
                    medicineState = MedicineUiState(),
                    adaptiveSpec = spec,
                    onNavigateToFitness = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Multimodal composer buttons & input
        composeRule.onNodeWithTag("gemini_coach_pick_photo").assertIsDisplayed()
        composeRule.onNodeWithTag("gemini_coach_take_photo").assertIsDisplayed()
        composeRule.onNodeWithTag("gemini_coach_input").assertIsDisplayed()
        composeRule.onNodeWithTag("gemini_coach_send_button").assertIsDisplayed()

        // Standard <-> Smart AI mode switching (scroll LazyColumn item into composition first)
        composeRule.onNodeWithTag("insights_lazy_list").performScrollToNode(hasTestTag("coach_mode_standard"))
        composeRule.onNodeWithTag("coach_mode_standard").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(CoachModelMode.STANDARD, vm.state.value.coachMode)

        composeRule.onNodeWithTag("insights_lazy_list").performScrollToNode(hasTestTag("coach_mode_smart"))
        composeRule.onNodeWithTag("coach_mode_smart").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(CoachModelMode.SMART, vm.state.value.coachMode)

        // Recommendation card shows Ask Coach CTA
        val firstRec = vm.state.value.report.recommendations.first()
        composeRule.onNodeWithTag("insights_lazy_list").performScrollToNode(hasTestTag("insight_rec_coach_${firstRec.id}"))
        composeRule.onNodeWithTag("insight_rec_coach_${firstRec.id}").assertIsDisplayed()
    }
}
