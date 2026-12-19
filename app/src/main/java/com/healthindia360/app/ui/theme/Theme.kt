@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.healthindia360.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.projectdown.stack.optimizer.AnimationBudget

/**
 * Compatibility wrappers delegating directly to [ExpressiveHealthTheme]
 * (real Material 3 Expressive theme + official MotionScheme.expressive()).
 */
@Composable
fun HealthTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    hapticsEnabled: Boolean = true,
    motionScheme: MotionScheme = MotionScheme.expressive(),
    content: @Composable () -> Unit
) = ExpressiveHealthTheme(
    darkTheme = darkTheme,
    dynamicColor = dynamicColor,
    hapticsEnabled = hapticsEnabled,
    motionScheme = motionScheme,
    content = content
)

@Composable
fun HealthIndia360Theme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) = ExpressiveHealthTheme(
    darkTheme = darkTheme,
    dynamicColor = dynamicColor,
    content = content
)

/**
 * No-op compatibility stub retained only for inactive legacy screens.
 */
@Suppress("UNUSED_PARAMETER")
fun Modifier.passiveGeminiGlow(
    isPulsing: Boolean = false,
    intensity: Float = 0f,
    animationBudget: AnimationBudget = AnimationBudget.FULL,
    accentA: Color = Color.Transparent,
    accentB: Color = Color.Transparent,
    accentC: Color = Color.Transparent,
    accentD: Color = Color.Transparent
): Modifier = this

@Suppress("UNUSED_PARAMETER")
@Composable
fun PassiveGeminiGlowBackdrop(
    isPulsing: Boolean = false,
    intensity: Float = 0f,
    animationBudget: AnimationBudget = AnimationBudget.FULL,
    modifier: Modifier = Modifier
) {
    // Intentionally empty: real Material 3 Expressive uses tonal surfaces & motion, not neon halos.
}
