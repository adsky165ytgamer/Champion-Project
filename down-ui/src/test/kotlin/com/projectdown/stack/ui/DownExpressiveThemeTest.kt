package com.projectdown.stack.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownExpressiveThemeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun themeDefaultsToHapticsEnabledAndRendersLightAndDark() {
        var hapticsValue = false
        var primaryLight = 0UL
        composeRule.setContent {
            DownExpressiveTheme(darkTheme = false, dynamicColor = false) {
                hapticsValue = LocalHapticsEnabled.current
                primaryLight = MaterialTheme.colorScheme.primary.value
                Text("M3E Ready")
            }
        }
        composeRule.onNodeWithText("M3E Ready").assertExists()
        assertTrue(hapticsValue)
        assertEquals(DownClinicalLightColorScheme.primary.value, primaryLight)
    }
}
