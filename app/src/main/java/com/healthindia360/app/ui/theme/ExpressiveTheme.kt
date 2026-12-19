@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.healthindia360.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * 4dp Material Design 3 Expressive spacing and density grid.
 */
object HealthSpacing {
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 20.dp
    val Xxl = 24.dp
    val IconSize = 24.dp
    val IconContainerSize = 40.dp
    val TouchTarget = 48.dp
    val SidebarCollapsedWidth = 80.dp
    val SidebarExpandedWidth = 248.dp
}

/**
 * Semantic clinical status tones tuned for accessible contrast in both light and dark modes.
 */
@Immutable
data class HealthSemanticColors(
    val positive: Color,
    val positiveContainer: Color,
    val onPositiveContainer: Color,
    val caution: Color,
    val cautionContainer: Color,
    val onCautionContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val onInfoContainer: Color
)

private val ClinicalLightSemanticColors = HealthSemanticColors(
    positive = Color(0xFF0F6B4F),
    positiveContainer = Color(0xFFCDEFE2),
    onPositiveContainer = Color(0xFF073828),
    caution = Color(0xFF8C5300),
    cautionContainer = Color(0xFFFFE5BD),
    onCautionContainer = Color(0xFF422600),
    info = Color(0xFF005C7A),
    infoContainer = Color(0xFFC9EAF6),
    onInfoContainer = Color(0xFF002E3E)
)

private val ClinicalDarkSemanticColors = HealthSemanticColors(
    positive = Color(0xFF6CD4B0),
    positiveContainer = Color(0xFF133329),
    onPositiveContainer = Color(0xFFBDF2DF),
    caution = Color(0xFFF0BE6F),
    cautionContainer = Color(0xFF382912),
    onCautionContainer = Color(0xFFFFE3B5),
    info = Color(0xFF6FCBE3),
    infoContainer = Color(0xFF11313D),
    onInfoContainer = Color(0xFFC3ECF7)
)

val LocalHealthSemanticColors = staticCompositionLocalOf { ClinicalLightSemanticColors }
val LocalHapticsEnabled = staticCompositionLocalOf { true }

val MaterialTheme.semanticColors: HealthSemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalHealthSemanticColors.current

/** Grounded clinical dark fallback color scheme (pre-API 31). */
private val ClinicalDarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF7AD2D9),
    onPrimary = Color(0xFF00363B),
    primaryContainer = Color(0xFF0D464C),
    onPrimaryContainer = Color(0xFFC4EEF2),
    secondary = Color(0xFFA4C1DE),
    onSecondary = Color(0xFF14314D),
    secondaryContainer = Color(0xFF284664),
    onSecondaryContainer = Color(0xFFD5E3F2),
    tertiary = Color(0xFFBFC5EB),
    onTertiary = Color(0xFF282E50),
    tertiaryContainer = Color(0xFF3E4468),
    onTertiaryContainer = Color(0xFFE0E3FA),
    background = Color(0xFF0E1117),
    onBackground = Color(0xFFE4E9F2),
    surface = Color(0xFF0E1117),
    onSurface = Color(0xFFE4E9F2),
    surfaceVariant = Color(0xFF232A36),
    onSurfaceVariant = Color(0xFF9AA5B8),
    surfaceContainerLowest = Color(0xFF090B0F),
    surfaceContainerLow = Color(0xFF141821),
    surfaceContainer = Color(0xFF1A1F2A),
    surfaceContainerHigh = Color(0xFF212734),
    surfaceContainerHighest = Color(0xFF293142),
    outline = Color(0xFF424C5E),
    outlineVariant = Color(0xFF2A3242),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF561519),
    onErrorContainer = Color(0xFFFFDAD6)
)

/** Grounded expressive light fallback using official [expressiveLightColorScheme] base. */
private val ClinicalLightColorScheme: ColorScheme = expressiveLightColorScheme().copy(
    primary = Color(0xFF0D5C63),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC2ECEF),
    onPrimaryContainer = Color(0xFF002022),
    secondary = Color(0xFF3B5A7A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD5E3F2),
    onSecondaryContainer = Color(0xFF0C243D),
    tertiary = Color(0xFF545184),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE2DFFF),
    onTertiaryContainer = Color(0xFF191547)
)

val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

val HeroShape = RoundedCornerShape(28.dp)
val HeroShapeAlt = RoundedCornerShape(24.dp)

/**
 * Real official Jetpack Compose [MaterialExpressiveTheme] configured with:
 * - Android 12+ Material You dynamic color ([dynamicDarkColorScheme] / [dynamicLightColorScheme])
 * - Official [MotionScheme.expressive] physics across all Material 3 Expressive components
 * - Bundled `PlusJakartaSans` + `JetBrainsMono` (`tnum`) typography
 * - Persisted default-on [LocalHapticsEnabled]
 */
@Composable
fun ExpressiveHealthTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    hapticsEnabled: Boolean = true,
    motionScheme: MotionScheme = MotionScheme.expressive(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> ClinicalDarkColorScheme
        else -> ClinicalLightColorScheme
    }
    val semantics = if (darkTheme) ClinicalDarkSemanticColors else ClinicalLightSemanticColors

    CompositionLocalProvider(
        LocalHealthSemanticColors provides semantics,
        LocalHapticsEnabled provides hapticsEnabled
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = motionScheme,
            typography = HealthTypography,
            shapes = ExpressiveShapes,
            content = content
        )
    }
}
