package com.projectdown.stack.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.projectdown.stack.optimizer.AnimationBudget
import kotlin.math.max

/**
 * Active theme polarity provided by [DownExpressiveTheme].
 * Always prefer this over [androidx.compose.foundation.isSystemInDarkTheme] inside
 * themed components so in-app theme overrides and tests render matching aurora polarity.
 */
val LocalDownIsDarkTheme = staticCompositionLocalOf { false }

/**
 * Polarity-calibrated aurora intensity parameters for Light and Dark modes.
 * Light mode stays luminous and airy so dark ink remains high-contrast;
 * Dark mode carries deeper glowing aurora saturation.
 */
@Immutable
data class DownAuroraParams(
    val linearAlpha: Float,
    val bloomPrimaryAlpha: Float,
    val bloomSecondaryAlpha: Float,
    val bloomTertiaryAlpha: Float
)

val LightAuroraParams = DownAuroraParams(
    linearAlpha = 0.14f,
    bloomPrimaryAlpha = 0.21f,
    bloomSecondaryAlpha = 0.16f,
    bloomTertiaryAlpha = 0.12f
)

val DarkAuroraParams = DownAuroraParams(
    linearAlpha = 0.20f,
    bloomPrimaryAlpha = 0.29f,
    bloomSecondaryAlpha = 0.23f,
    bloomTertiaryAlpha = 0.17f
)

/**
 * Soft multi-stop diagonal mesh brush calibrated separately for Light and Dark modes.
 */
fun expressiveMeshGradient(
    isDark: Boolean,
    accentA: Color,
    accentB: Color,
    accentC: Color,
    intensityMultiplier: Float = 1f
): Brush {
    val alpha = (if (isDark) 0.42f else 0.28f) * intensityMultiplier.coerceIn(0f, 1.4f)
    return Brush.linearGradient(
        colors = listOf(
            accentA.copy(alpha = (alpha).coerceIn(0f, 0.85f)),
            accentB.copy(alpha = (alpha * 0.85f).coerceIn(0f, 0.85f)),
            accentC.copy(alpha = (alpha * 0.70f).coerceIn(0f, 0.85f))
        )
    )
}

/**
 * Multi-stop gradient brush for active progress tracks, pills, and chart bars.
 */
fun downAuroraBarBrush(
    isDark: Boolean,
    accentA: Color,
    accentB: Color,
    accentC: Color = accentB,
    vertical: Boolean = false
): Brush {
    val stops = if (isDark) {
        listOf(
            accentA.copy(alpha = 0.96f),
            accentB.copy(alpha = 0.94f),
            accentC.copy(alpha = 0.90f)
        )
    } else {
        listOf(
            accentA,
            accentB.copy(alpha = 0.95f),
            accentC.copy(alpha = 0.90f)
        )
    }
    return if (vertical) {
        Brush.verticalGradient(colors = stops.reversed())
    } else {
        Brush.horizontalGradient(colors = stops)
    }
}

/**
 * Borderless tonal container for idle/empty cards tuned for clean Light & Dark separation.
 */
@Composable
@ReadOnlyComposable
fun downIdleCardColor(): Color {
    val isDark = LocalDownIsDarkTheme.current
    val colors = MaterialTheme.colorScheme
    return if (isDark) {
        colors.surfaceContainerLow.copy(alpha = 0.88f)
    } else {
        colors.surfaceContainerLow
    }
}

/**
 * Grounded base fill underneath an aurora mesh so text ink always stays crisp and legible.
 */
@Composable
@ReadOnlyComposable
fun downAuroraBaseColor(): Color {
    val isDark = LocalDownIsDarkTheme.current
    val colors = MaterialTheme.colorScheme
    return if (isDark) colors.surfaceContainer else colors.surfaceContainerLowest
}

/**
 * Lightweight GPU-friendly multi-point aurora mesh surface modifier.
 * Draws a grounded base container, a diagonal linear wash, and three soft radial
 * aurora blooms with zero blur shaders or offscreen bitmaps.
 *
 * When [active] is `false`, transitions smoothly to the borderless soft-dim idle surface
 * ([downIdleCardColor]) without any harsh outline.
 */
@Composable
fun Modifier.auroraMeshBackground(
    accentA: Color,
    accentB: Color,
    accentC: Color,
    shape: Shape = DownHeroShapeAlt,
    active: Boolean = true,
    intensity: Float = 1f,
    baseColor: Color = if (active) downAuroraBaseColor() else downIdleCardColor(),
    animationBudget: AnimationBudget = AnimationBudget.FULL
): Modifier {
    val isDark = LocalDownIsDarkTheme.current
    val params = if (isDark) DarkAuroraParams else LightAuroraParams
    val targetFactor = if (active) intensity.coerceIn(0f, 1.35f) else 0f
    val meshAlpha by animateFloatAsState(
        targetValue = targetFactor,
        animationSpec = when (animationBudget) {
            AnimationBudget.NONE -> snap()
            AnimationBudget.REDUCED -> spring(stiffness = 500f, dampingRatio = 0.9f)
            AnimationBudget.FULL -> spring(stiffness = 260f, dampingRatio = 0.84f)
        },
        label = "auroraMeshAlpha"
    )
    val idleFill = downIdleCardColor()

    return this
        .clip(shape)
        .background(if (meshAlpha > 0.02f) baseColor else idleFill)
        .drawBehind {
            if (meshAlpha <= 0.005f) return@drawBehind
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@drawBehind
            val maxDim = max(w, h)

            // 1. Diagonal base wash
            val linAlpha = (params.linearAlpha * meshAlpha).coerceIn(0f, 0.72f)
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        accentA.copy(alpha = linAlpha),
                        accentB.copy(alpha = linAlpha * 0.78f),
                        accentC.copy(alpha = linAlpha * 0.62f)
                    ),
                    start = Offset.Zero,
                    end = Offset(w, h)
                )
            )

            // 2. Top-start primary aurora bloom
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentA.copy(alpha = (params.bloomPrimaryAlpha * meshAlpha).coerceIn(0f, 0.78f)),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.14f, h * 0.10f),
                    radius = maxDim * 0.82f
                )
            )

            // 3. Top-end secondary aurora bloom
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentB.copy(alpha = (params.bloomSecondaryAlpha * meshAlpha).coerceIn(0f, 0.72f)),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.92f, h * 0.18f),
                    radius = maxDim * 0.78f
                )
            )

            // 4. Bottom-center tertiary aurora bloom
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentC.copy(alpha = (params.bloomTertiaryAlpha * meshAlpha).coerceIn(0f, 0.62f)),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.48f, h * 1.05f),
                    radius = maxDim * 0.74f
                )
            )
        }
}

/**
 * Pill-shaped multi-stop aurora gradient progress bar.
 * Renders a vibrant gradient fill when [progress] > 0f and settles cleanly into a calm,
 * borderless neutral track when idle (`0f`).
 */
@Composable
fun DownAuroraProgressBar(
    progress: Float,
    accentA: Color,
    accentB: Color,
    modifier: Modifier = Modifier,
    accentC: Color = accentB,
    height: Dp = 8.dp,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(
        alpha = if (LocalDownIsDarkTheme.current) 0.72f else 0.78f
    ),
    animationBudget: AnimationBudget = AnimationBudget.FULL
) {
    val isDark = LocalDownIsDarkTheme.current
    val clamped = progress.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = when (animationBudget) {
            AnimationBudget.NONE -> snap()
            AnimationBudget.REDUCED -> spring(stiffness = 480f, dampingRatio = 0.9f)
            AnimationBudget.FULL -> spring(stiffness = 220f, dampingRatio = 0.8f)
        },
        label = "auroraProgressBar"
    )
    val barBrush = downAuroraBarBrush(
        isDark = isDark,
        accentA = accentA,
        accentB = accentB,
        accentC = accentC
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(50))
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f)
            }
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            // Idle neutral track
            drawRoundRect(
                color = trackColor,
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = radius
            )
            // Active multi-stop aurora fill
            val fillFraction = animatedProgress.coerceIn(0f, 1f)
            if (fillFraction > 0.005f) {
                val fillW = (size.width * fillFraction).coerceAtLeast(size.height)
                    .coerceAtMost(size.width)
                drawRoundRect(
                    brush = barBrush,
                    topLeft = Offset.Zero,
                    size = Size(fillW, size.height),
                    cornerRadius = radius
                )
            }
        }
    }
}
