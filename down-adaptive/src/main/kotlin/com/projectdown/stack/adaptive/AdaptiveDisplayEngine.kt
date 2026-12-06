package com.projectdown.stack.adaptive

import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import com.projectdown.stack.optimizer.AnimationBudget
import com.projectdown.stack.optimizer.DownOptimizer

data class AdaptiveUiSpec(
    val widthSizeClass: WindowWidthSizeClass,
    val animationBudget: AnimationBudget,
    val fontScale: Float,
    val isLargeFontScale: Boolean,
    val recommendedColumns: Int
)

/**
 * Adaptive Compose wrapper that propagates Part 2/3 [AnimationBudget],
 * Android 14+ non-linear font scale awareness, and multi-device [WindowWidthSizeClass].
 */
@Composable
fun DownAdaptiveRoot(
    widthSizeClass: WindowWidthSizeClass,
    optimizer: DownOptimizer,
    content: @Composable (AdaptiveUiSpec) -> Unit
) {
    val optConfig by optimizer.config.collectAsState()
    val fontScale = LocalConfiguration.current.fontScale

    val spec = AdaptiveUiSpec(
        widthSizeClass = widthSizeClass,
        animationBudget = optConfig.animationBudget,
        fontScale = fontScale,
        isLargeFontScale = fontScale >= 1.3f,
        recommendedColumns = when (widthSizeClass) {
            WindowWidthSizeClass.Compact -> 1
            WindowWidthSizeClass.Medium -> 2
            WindowWidthSizeClass.Expanded -> 3
            else -> 1
        }
    )

    content(spec)
}
