package com.healthindia360.app.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.projectdown.stack.optimizer.AnimationBudget

/**
 * Strict 4dp design grid tokens used across Health India 360 workspaces.
 */
object HealthSpacing {
    val Xs = 4.dp
    val Sm = 8.dp          // icon-to-label gap
    val Md = 12.dp         // card gap
    val Lg = 16.dp         // outer / card padding
    val Xl = 20.dp
    val Xxl = 24.dp
    val IconSize = 24.dp
    val IconContainerSize = 40.dp
    val TouchTarget = 48.dp
    val SidebarCollapsedWidth = 80.dp
    val SidebarExpandedWidth = 248.dp
}

private val ZeroWhiteDarkColorScheme = darkColorScheme(
    primary = HealthColors.Primary,
    onPrimary = HealthColors.OnPrimary,
    primaryContainer = HealthColors.PrimaryContainer,
    onPrimaryContainer = HealthColors.OnPrimaryContainer,
    secondary = HealthColors.Secondary,
    onSecondary = HealthColors.OnSecondary,
    secondaryContainer = HealthColors.SecondaryContainer,
    onSecondaryContainer = HealthColors.OnSecondaryContainer,
    tertiary = HealthColors.Tertiary,
    onTertiary = HealthColors.OnTertiary,
    tertiaryContainer = HealthColors.TertiaryContainer,
    onTertiaryContainer = HealthColors.OnTertiaryContainer,
    background = HealthColors.Background,
    onBackground = HealthColors.OnSurface,
    surface = HealthColors.Surface,
    onSurface = HealthColors.OnSurface,
    surfaceVariant = HealthColors.SurfaceHigh,
    onSurfaceVariant = HealthColors.OnSurfaceVariant,
    surfaceContainerLowest = HealthColors.SurfaceLowest,
    surfaceContainerLow = HealthColors.SurfaceLow,
    surfaceContainer = HealthColors.SurfaceContainer,
    surfaceContainerHigh = HealthColors.SurfaceHigh,
    surfaceContainerHighest = HealthColors.SurfaceHighest,
    outline = HealthColors.Outline,
    outlineVariant = HealthColors.OutlineVariant,
    error = HealthColors.Error,
    onError = HealthColors.OnError,
    errorContainer = HealthColors.ErrorContainer,
    onErrorContainer = HealthColors.OnErrorContainer
)

val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

/** Asymmetric expressive hero shape (rounded primary corners, tight opposite corners). */
val HeroShape = RoundedCornerShape(
    topStart = 28.dp,
    topEnd = 12.dp,
    bottomStart = 12.dp,
    bottomEnd = 28.dp
)

/** Mirrored asymmetric shape for secondary/timeline cards. */
val HeroShapeAlt = RoundedCornerShape(
    topStart = 12.dp,
    topEnd = 28.dp,
    bottomStart = 28.dp,
    bottomEnd = 12.dp
)

/**
 * Zero-white dark Material 3 Expressive root theme wrapper.
 * Ignores system light mode and dynamic light schemes so pure white never flashes or renders.
 */
@Composable
fun HealthTheme(
    motionScheme: HealthMotionScheme = HealthMotionScheme.Expressive,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalHealthMotionScheme provides motionScheme) {
        MaterialTheme(
            colorScheme = ZeroWhiteDarkColorScheme,
            typography = HealthTypography,
            shapes = ExpressiveShapes,
            content = content
        )
    }
}

/** Expressive theme alias mirroring MaterialExpressiveTheme(motionScheme = ...). */
@Composable
fun MaterialExpressiveTheme(
    motionScheme: HealthMotionScheme = HealthMotionScheme.Expressive,
    content: @Composable () -> Unit
) = HealthTheme(motionScheme = motionScheme, content = content)

/** Backwards-compatible wrapper that always enforces zero-white dark OLED mode. */
@Composable
fun HealthIndia360Theme(
    @Suppress("UNUSED_PARAMETER") darkTheme: Boolean = true,
    @Suppress("UNUSED_PARAMETER") dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) = HealthTheme(content = content)

/**
 * Renders a passive Gemini-style radial mesh ambient glow behind headers, active cards,
 * and AI composers at low alpha (0.10f-0.16f at rest) using native Compose Canvas drawing.
 * Pulses softly **only** while [isPulsing] is true (active AI/OCR generation).
 */
fun Modifier.passiveGeminiGlow(
    isPulsing: Boolean = false,
    intensity: Float = 0.13f,
    animationBudget: AnimationBudget = AnimationBudget.FULL,
    accentA: Color = HealthColors.GlowIceBlue,
    accentB: Color = HealthColors.GlowIndigo,
    accentC: Color = HealthColors.GlowViolet,
    accentD: Color = HealthColors.GlowCyan
): Modifier = composed {
    val safeIntensity = intensity.coerceIn(0.08f, 0.16f)
    val shouldPulse = isPulsing && animationBudget != AnimationBudget.NONE
    val pulseMultiplier = if (shouldPulse) {
        val transition = rememberInfiniteTransition(label = "geminiGlowPulse")
        val animated by transition.animateFloat(
            initialValue = 0.85f,
            targetValue = 1.25f,
            animationSpec = infiniteRepeatable(
                animation = tween(1500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "geminiGlowAlpha"
        )
        animated
    } else {
        1f
    }

    drawBehind {
        if (size.width <= 0f || size.height <= 0f) return@drawBehind
        val a1 = (safeIntensity * pulseMultiplier).coerceIn(0.06f, 0.18f)
        val a2 = (safeIntensity * 0.90f * pulseMultiplier).coerceIn(0.05f, 0.16f)
        val a3 = (safeIntensity * 0.82f * pulseMultiplier).coerceIn(0.05f, 0.15f)
        val a4 = (safeIntensity * 0.72f * pulseMultiplier).coerceIn(0.04f, 0.14f)

        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(accentA.copy(alpha = a1), Color.Transparent),
                center = Offset(size.width * 0.14f, size.height * 0.18f),
                radius = size.maxDimension * 0.75f
            )
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(accentB.copy(alpha = a2), Color.Transparent),
                center = Offset(size.width * 0.45f, size.height * 0.08f),
                radius = size.maxDimension * 0.70f
            )
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(accentC.copy(alpha = a3), Color.Transparent),
                center = Offset(size.width * 0.86f, size.height * 0.24f),
                radius = size.maxDimension * 0.72f
            )
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(accentD.copy(alpha = a4), Color.Transparent),
                center = Offset(size.width * 0.62f, size.height * 0.92f),
                radius = size.maxDimension * 0.68f
            )
        )
    }
}

/**
 * Blurred mesh ambient backdrop placed behind top headers, active hero cards, and AI composers.
 * Uses native Compose [Modifier.blur] so the glow sits cleanly behind surfaces without washing out text.
 */
@Composable
fun PassiveGeminiGlowBackdrop(
    isPulsing: Boolean = false,
    intensity: Float = 0.14f,
    animationBudget: AnimationBudget = AnimationBudget.FULL,
    modifier: Modifier = Modifier
) {
    val safeIntensity = intensity.coerceIn(0.10f, 0.16f)
    val shouldPulse = isPulsing && animationBudget != AnimationBudget.NONE
    val pulseMultiplier = if (shouldPulse) {
        val transition = rememberInfiniteTransition(label = "geminiBackdropPulse")
        val animated by transition.animateFloat(
            initialValue = 0.82f,
            targetValue = 1.24f,
            animationSpec = infiniteRepeatable(
                animation = tween(1600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "geminiBackdropAlpha"
        )
        animated
    } else {
        1f
    }

    androidx.compose.foundation.Canvas(
        modifier = modifier.then(
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                Modifier.blur(48.dp)
            } else {
                Modifier
            }
        )
    ) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val r = size.maxDimension * 0.56f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(HealthColors.GlowIceBlue.copy(alpha = (safeIntensity * pulseMultiplier).coerceAtMost(0.20f)), Color.Transparent),
                center = Offset(size.width * 0.15f, size.height * 0.28f),
                radius = r
            ),
            radius = r,
            center = Offset(size.width * 0.15f, size.height * 0.28f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(HealthColors.GlowIndigo.copy(alpha = (safeIntensity * 0.92f * pulseMultiplier).coerceAtMost(0.18f)), Color.Transparent),
                center = Offset(size.width * 0.44f, size.height * 0.16f),
                radius = r * 0.92f
            ),
            radius = r * 0.92f,
            center = Offset(size.width * 0.44f, size.height * 0.16f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(HealthColors.GlowViolet.copy(alpha = (safeIntensity * 0.95f * pulseMultiplier).coerceAtMost(0.18f)), Color.Transparent),
                center = Offset(size.width * 0.78f, size.height * 0.26f),
                radius = r
            ),
            radius = r,
            center = Offset(size.width * 0.78f, size.height * 0.26f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(HealthColors.GlowCyan.copy(alpha = (safeIntensity * 0.85f * pulseMultiplier).coerceAtMost(0.16f)), Color.Transparent),
                center = Offset(size.width * 0.60f, size.height * 0.85f),
                radius = r * 0.86f
            ),
            radius = r * 0.86f,
            center = Offset(size.width * 0.60f, size.height * 0.85f)
        )
    }
}

/**
 * Spatial spring press-scale (0.94f) for expressive cards, nav rail items, and bottom nav items.
 */
fun Modifier.expressivePressScale(
    pressed: Boolean,
    animationBudget: AnimationBudget = AnimationBudget.FULL,
    targetScale: Float = AppMotion.PRESS_SCALE_TARGET
): Modifier = composed {
    val scale by animateFloatAsState(
        targetValue = if (pressed && animationBudget != AnimationBudget.NONE) targetScale else 1f,
        animationSpec = if (animationBudget == AnimationBudget.NONE) {
            snap()
        } else {
            LocalHealthMotionScheme.current.fastSpatial()
        },
        label = "expressivePressScale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
