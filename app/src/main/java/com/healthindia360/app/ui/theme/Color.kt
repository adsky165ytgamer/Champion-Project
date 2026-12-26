package com.healthindia360.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Legacy dark tonal color tokens retained only for inactive screens.
 * Active sections use [androidx.compose.material3.MaterialTheme.colorScheme]
 * from [ExpressiveHealthTheme] with full Light and Dark theme parity.
 */
object HealthColors {
    // Core Dark Surfaces
    val SurfaceLowest = Color(0xFF0A0E12)
    val Background = Color(0xFF0F141A)
    val Surface = Color(0xFF0F141A)
    val SurfaceLow = Color(0xFF151B23)
    val SurfaceContainer = Color(0xFF1B222C)
    val SurfaceHigh = Color(0xFF222A36)
    val SurfaceHighest = Color(0xFF2B3442)

    // Ink & Hairline Outlines
    val OnSurface = Color(0xFFE2E7F0)
    val OnSurfaceVariant = Color(0xFF8C96A8)
    val Outline = Color(0xFF333D52)
    val OutlineVariant = Color(0xFF222938)

    // Muted Ice-Blue / Indigo / Violet / Cyan Accents
    val Primary = Color(0xFF8BB8F8)           // Muted ice-blue
    val OnPrimary = Color(0xFF0A1B36)
    val PrimaryContainer = Color(0xFF162742)
    val OnPrimaryContainer = Color(0xFFC8DCFA)

    val Secondary = Color(0xFF9AA4F8)         // Soft indigo
    val OnSecondary = Color(0xFF121840)
    val SecondaryContainer = Color(0xFF1E2447)
    val OnSecondaryContainer = Color(0xFFD0D6FB)

    val Tertiary = Color(0xFFB49EF8)          // Muted violet
    val OnTertiary = Color(0xFF211447)
    val TertiaryContainer = Color(0xFF261D46)
    val OnTertiaryContainer = Color(0xFFDDD2FC)

    val CyanAccent = Color(0xFF6AD3E8)        // Crisp cyan (hydration / AI pulse)
    val CyanContainer = Color(0xFF112A33)

    val MintAccent = Color(0xFF6CD4B0)        // Adherence / healthy status
    val MintContainer = Color(0xFF122B24)

    val AmberAccent = Color(0xFFE8B86B)       // Snooze / bills / cautions
    val AmberContainer = Color(0xFF2E2414)

    val Error = Color(0xFFEE8E9C)             // Muted rose
    val OnError = Color(0xFF3D0F18)
    val ErrorContainer = Color(0xFF33181F)
    val OnErrorContainer = Color(0xFFF5C9D0)

    // Passive Gemini Ambient Glow Stops (blended at 0.10f-0.16f alpha over #08090C)
    val GlowIceBlue = Color(0xFF3B82F6)
    val GlowIndigo = Color(0xFF6366F1)
    val GlowViolet = Color(0xFF8B5CF6)
    val GlowCyan = Color(0xFF06B6D4)
}
