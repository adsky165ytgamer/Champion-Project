package com.healthindia360.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = PrimaryLight,
    onPrimary = OnPrimaryLight,
    primaryContainer = PrimaryContainerLight,
    onPrimaryContainer = OnPrimaryContainerLight,
    secondary = SecondaryLight,
    onSecondary = OnSecondaryLight,
    secondaryContainer = SecondaryContainerLight,
    onSecondaryContainer = OnSecondaryContainerLight,
    tertiary = TertiaryLight,
    onTertiary = OnTertiaryLight,
    tertiaryContainer = TertiaryContainerLight,
    onTertiaryContainer = OnTertiaryContainerLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceContainerHighest = SurfaceContainerHighestLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    error = ErrorLight,
    onError = OnErrorLight
)

private val DarkColors = darkColorScheme(
    primary = PrimaryDark,
    onPrimary = OnPrimaryDark,
    primaryContainer = PrimaryContainerDark,
    onPrimaryContainer = OnPrimaryContainerDark,
    secondary = SecondaryDark,
    onSecondary = OnSecondaryDark,
    secondaryContainer = SecondaryContainerDark,
    onSecondaryContainer = OnSecondaryContainerDark,
    tertiary = TertiaryDark,
    onTertiary = OnTertiaryDark,
    tertiaryContainer = TertiaryContainerDark,
    onTertiaryContainer = OnTertiaryContainerDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    surfaceContainerHighest = SurfaceContainerHighestDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    error = ErrorDark,
    onError = OnErrorDark
)

@Immutable
data class BentoAccentTokens(
    val fitnessAccent: Color,
    val fitnessContainer: Color,
    val onFitnessContainer: Color,
    val energyAccent: Color,
    val energyContainer: Color,
    val onEnergyContainer: Color,
    val medicineAccent: Color,
    val medicineContainer: Color,
    val onMedicineContainer: Color
)

private val LightBentoTokens = BentoAccentTokens(
    fitnessAccent = EmeraldAccentLight,
    fitnessContainer = PrimaryContainerLight,
    onFitnessContainer = OnPrimaryContainerLight,
    energyAccent = CoralAccentLight,
    energyContainer = TertiaryContainerLight,
    onEnergyContainer = OnTertiaryContainerLight,
    medicineAccent = CobaltAccentLight,
    medicineContainer = SecondaryContainerLight,
    onMedicineContainer = OnSecondaryContainerLight
)

private val DarkBentoTokens = BentoAccentTokens(
    fitnessAccent = EmeraldAccentDark,
    fitnessContainer = PrimaryContainerDark,
    onFitnessContainer = OnPrimaryContainerDark,
    energyAccent = CoralAccentDark,
    energyContainer = TertiaryContainerDark,
    onEnergyContainer = OnTertiaryContainerDark,
    medicineAccent = CobaltAccentDark,
    medicineContainer = SecondaryContainerDark,
    onMedicineContainer = OnSecondaryContainerDark
)

val LocalBentoColors = staticCompositionLocalOf { LightBentoTokens }

val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

/** Asymmetric hero shape: big top-start + bottom-end, tight elsewhere. */
val HeroShape = RoundedCornerShape(
    topStart = 32.dp,
    topEnd = 12.dp,
    bottomStart = 12.dp,
    bottomEnd = 32.dp
)

/** Mirrored asymmetric shape for secondary cards. */
val HeroShapeAlt = RoundedCornerShape(
    topStart = 12.dp,
    topEnd = 32.dp,
    bottomStart = 32.dp,
    bottomEnd = 12.dp
)

/** Tactile Bento tile shape. */
val BentoTileShape = RoundedCornerShape(24.dp)

@Composable
fun HealthIndia360Theme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    val bentoTokens = if (darkTheme) DarkBentoTokens else LightBentoTokens

    CompositionLocalProvider(LocalBentoColors provides bentoTokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = HealthIndiaTypography,
            shapes = ExpressiveShapes,
            content = content
        )
    }
}
