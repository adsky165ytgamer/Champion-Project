package com.healthindia360.app.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role

/**
 * Backwards-compatible token holder for inactive legacy screens.
 * Active workspaces use [androidx.compose.material3.MaterialTheme.colorScheme]
 * and [androidx.compose.material3.MaterialTheme.semanticColors].
 */
object HealthTokens {
    val BgObsidian = Color(0xFF0E1117)
    val SurfaceLow = Color(0xFF141821)
    val Surface = Color(0xFF1A1F2A)
    val SurfaceHigh = Color(0xFF212734)
    val SurfaceHighest = Color(0xFF293142)
    val OnSurface = Color(0xFFE4E9F2)
    val OnSurfaceVariant = Color(0xFF9AA5B8)
    val Outline = Color(0xFF2A3242)

    val GlowBlue = Color(0xFF3B5A7A)
    val GlowIndigo = Color(0xFF4F557D)
    val GlowViolet = Color(0xFF4F557D)
    val GlowCyan = Color(0xFF0D5C63)
}

/**
 * Neutralized legacy glow helper: zero neon radial halo spam.
 */
@Suppress("UNUSED_PARAMETER")
fun Modifier.geminiAmbientGlow(
    active: Boolean = false,
    idleAlpha: Float = 0f,
    activeAlpha: Float = 0f
): Modifier = this

/**
 * Delegates legacy tactile press calls to the unified clinical [expressivePress] modifier.
 */
fun Modifier.tactilePress(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    pressedScale: Float = AppMotion.PRESS_SCALE_TARGET
): Modifier = expressivePress(
    role = Role.Button,
    targetScale = pressedScale,
    onLongClick = onLongClick,
    onClick = onClick
)
