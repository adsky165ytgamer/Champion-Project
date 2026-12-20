package com.projectdown.stack.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * 4dp Material 3 Expressive spacing, icon, and touch-target grid shared by all
 * Project Down UI hosts.
 */
object DownSpacing {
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
 * Accessible semantic status palette paired with Material 3 Expressive light/dark schemes.
 */
@Immutable
data class DownSemanticColors(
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

val DownLightSemanticColors = DownSemanticColors(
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

val DownDarkSemanticColors = DownSemanticColors(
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

val LocalDownSemanticColors = staticCompositionLocalOf { DownLightSemanticColors }

/** Default-on tactile haptics preference propagated by [DownExpressiveTheme]. */
val LocalHapticsEnabled = staticCompositionLocalOf { true }

val MaterialTheme.downSemanticColors: DownSemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalDownSemanticColors.current

val DownExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

val DownHeroShape = RoundedCornerShape(28.dp)
val DownHeroShapeAlt = RoundedCornerShape(24.dp)
