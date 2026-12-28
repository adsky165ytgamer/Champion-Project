@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.healthindia360.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import com.projectdown.stack.ui.DownExpressiveShapes
import com.projectdown.stack.ui.DownExpressiveTheme
import com.projectdown.stack.ui.DownHeroShape
import com.projectdown.stack.ui.DownHeroShapeAlt
import com.projectdown.stack.ui.DownSemanticColors
import com.projectdown.stack.ui.DownSpacing
import com.projectdown.stack.ui.LocalDownIsDarkTheme
import com.projectdown.stack.ui.LocalDownSemanticColors
import com.projectdown.stack.ui.LocalHapticsEnabled as DownLocalHapticsEnabled

/**
 * Delegates directly to `:down-ui` so Health India 360 has zero duplicated theme/token definitions.
 */
typealias HealthSpacing = DownSpacing
typealias HealthSemanticColors = DownSemanticColors

val LocalHealthSemanticColors = LocalDownSemanticColors
val LocalHapticsEnabled = DownLocalHapticsEnabled
val LocalIsDarkTheme = LocalDownIsDarkTheme

val MaterialTheme.semanticColors: HealthSemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalDownSemanticColors.current

val ExpressiveShapes: Shapes = DownExpressiveShapes
val HeroShape = DownHeroShape
val HeroShapeAlt = DownHeroShapeAlt

@Composable
fun ExpressiveHealthTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    hapticsEnabled: Boolean = true,
    motionScheme: MotionScheme = MotionScheme.expressive(),
    content: @Composable () -> Unit
) = DownExpressiveTheme(
    darkTheme = darkTheme,
    dynamicColor = dynamicColor,
    hapticsEnabled = hapticsEnabled,
    motionScheme = motionScheme,
    content = content
)
