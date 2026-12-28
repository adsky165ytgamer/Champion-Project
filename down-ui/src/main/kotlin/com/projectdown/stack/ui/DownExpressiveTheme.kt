@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.projectdown.stack.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/**
 * Grounded clinical dark fallback scheme used on API < 31 or when dynamic color is disabled.
 */
val DownClinicalDarkColorScheme: ColorScheme = darkColorScheme(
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
    background = Color(0xFF0F141A),
    onBackground = Color(0xFFE6ECF4),
    surface = Color(0xFF0F141A),
    onSurface = Color(0xFFE6ECF4),
    surfaceVariant = Color(0xFF232B36),
    onSurfaceVariant = Color(0xFFA2AEBF),
    surfaceContainerLowest = Color(0xFF0A0E12),
    surfaceContainerLow = Color(0xFF151B23),
    surfaceContainer = Color(0xFF1B222C),
    surfaceContainerHigh = Color(0xFF222A36),
    surfaceContainerHighest = Color(0xFF2B3442),
    outline = Color(0xFF475366),
    outlineVariant = Color(0xFF2D3646),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF561519),
    onErrorContainer = Color(0xFFFFDAD6)
)

/**
 * Grounded clinical expressive light fallback scheme built on official
 * [expressiveLightColorScheme] with crisp surface hierarchy and high-contrast ink.
 */
val DownClinicalLightColorScheme: ColorScheme = expressiveLightColorScheme().copy(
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
    onTertiaryContainer = Color(0xFF191547),
    background = Color(0xFFF6F9FB),
    onBackground = Color(0xFF101820),
    surface = Color(0xFFF6F9FB),
    onSurface = Color(0xFF101820),
    surfaceVariant = Color(0xFFDDE5ED),
    onSurfaceVariant = Color(0xFF435060),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F4F8),
    surfaceContainer = Color(0xFFE8EEF4),
    surfaceContainerHigh = Color(0xFFDFE7EF),
    surfaceContainerHighest = Color(0xFFD4DEE8),
    outline = Color(0xFF6D7B8D),
    outlineVariant = Color(0xFFC2CEDB),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

/**
 * Canonical Project Down theme wrapping the real Jetpack Compose [MaterialExpressiveTheme].
 * - Uses Material You dynamic color on API 31+ (`dynamicDarkColorScheme` / `dynamicLightColorScheme`).
 * - Falls back to grounded clinical light/dark palettes below API 31.
 * - Uses official [MotionScheme.expressive] and bundled `PlusJakartaSans` / `JetBrainsMono` (`tnum`).
 * - Keeps [LocalHapticsEnabled] default-on (`true`).
 */
@Composable
fun DownExpressiveTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    hapticsEnabled: Boolean = true,
    motionScheme: MotionScheme = MotionScheme.expressive(),
    lightFallbackScheme: ColorScheme = DownClinicalLightColorScheme,
    darkFallbackScheme: ColorScheme = DownClinicalDarkColorScheme,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> darkFallbackScheme
        else -> lightFallbackScheme
    }
    val semantics = if (darkTheme) DownDarkSemanticColors else DownLightSemanticColors

    CompositionLocalProvider(
        LocalDownSemanticColors provides semantics,
        LocalHapticsEnabled provides hapticsEnabled,
        LocalDownIsDarkTheme provides darkTheme
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = motionScheme,
            typography = DownTypography,
            shapes = DownExpressiveShapes,
            content = content
        )
    }
}
