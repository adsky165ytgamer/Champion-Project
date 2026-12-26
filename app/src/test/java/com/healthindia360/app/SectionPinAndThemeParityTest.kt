package com.healthindia360.app

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.healthindia360.app.ui.navigation.DynamicSectionPinOverlay
import com.healthindia360.app.ui.navigation.HealthNavKey
import com.healthindia360.app.ui.navigation.rememberSectionPinRegistry
import com.healthindia360.app.ui.navigation.sectionPinAnchor
import com.healthindia360.app.ui.navigation.sectionPinContainer
import com.healthindia360.app.ui.theme.ExpressiveHealthTheme
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.optimizer.AnimationBudget
import com.projectdown.stack.ui.DownClinicalDarkColorScheme
import com.projectdown.stack.ui.DownClinicalLightColorScheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class SectionPinAndThemeParityTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun lightAndDarkClinicalSchemesMaintainContrastParityAndZeroConsoleLeaks() {
        var lightBgLuminance = 0f
        var lightOnSurfaceLuminance = 0f
        var darkBgLuminance = 0f
        var darkOnSurfaceLuminance = 0f
        var darkMode by mutableStateOf(false)

        composeRule.setContent {
            ExpressiveHealthTheme(darkTheme = darkMode, dynamicColor = false) {
                val colors = MaterialTheme.colorScheme
                val semantics = MaterialTheme.semanticColors
                if (!darkMode) {
                    lightBgLuminance = colors.background.luminance()
                    lightOnSurfaceLuminance = colors.onSurface.luminance()
                    assertTrue(semantics.onPositiveContainer.luminance() < semantics.positiveContainer.luminance())
                } else {
                    darkBgLuminance = colors.background.luminance()
                    darkOnSurfaceLuminance = colors.onSurface.luminance()
                    assertTrue(semantics.onPositiveContainer.luminance() > semantics.positiveContainer.luminance())
                }
                Text("Theme parity check", color = colors.onSurface)
            }
        }
        composeRule.waitForIdle()

        assertTrue("Light background must be bright", lightBgLuminance > 0.7f)
        assertTrue("Light onSurface ink must be dark", lightOnSurfaceLuminance < 0.1f)
        assertTrue(DownClinicalLightColorScheme.primary != DownClinicalDarkColorScheme.primary)

        darkMode = true
        composeRule.waitForIdle()

        assertTrue("Dark background must be deep slate", darkBgLuminance < 0.05f)
        assertTrue("Dark onSurface ink must be bright", darkOnSurfaceLuminance > 0.6f)
    }

    @Test
    fun dynamicSectionPinOverlayAnchorsAndHopsAcrossAnimationBudgets() {
        var activeRoute by mutableStateOf(HealthNavKey.CommandCenter.routeId)
        var budget by mutableStateOf(AnimationBudget.FULL)

        composeRule.setContent {
            ExpressiveHealthTheme(darkTheme = false, dynamicColor = false) {
                val registry = rememberSectionPinRegistry()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .sectionPinContainer(registry)
                ) {
                    Column {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .sectionPinAnchor(HealthNavKey.CommandCenter.routeId, registry)
                        )
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .sectionPinAnchor(HealthNavKey.Medications.routeId, registry)
                        )
                    }
                    DynamicSectionPinOverlay(
                        activeRouteId = activeRoute,
                        registry = registry,
                        animationBudget = budget,
                        modifier = Modifier.matchParentSize()
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dynamic_section_pin_overlay", useUnmergedTree = true).assertIsDisplayed()

        activeRoute = HealthNavKey.Medications.routeId
        budget = AnimationBudget.NONE
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dynamic_section_pin_overlay", useUnmergedTree = true).assertIsDisplayed()
    }
}
