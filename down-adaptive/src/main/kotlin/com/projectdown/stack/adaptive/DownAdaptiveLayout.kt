package com.projectdown.stack.adaptive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Edge-to-edge WindowInsets policy shared across Project Down adaptive hosts.
 */
object DownEdgeToEdgePolicy {
    @Composable
    fun safeDrawingInsets(): WindowInsets = WindowInsets.safeDrawing

    fun Modifier.downSystemBarsPadding(): Modifier =
        this.statusBarsPadding().navigationBarsPadding()
}

/**
 * Adaptive chrome switcher owned by `:down-adaptive`:
 * - Compact phones render the primary [content] full-bleed with a bottom bar/toolbar slot.
 * - Medium & Expanded tablets/foldables render a side [rail] beside the content pane.
 */
@Composable
fun DownAdaptiveNavigationContainer(
    widthSizeClass: WindowWidthSizeClass,
    rail: @Composable () -> Unit,
    content: @Composable (useRail: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val useRail = widthSizeClass != WindowWidthSizeClass.Compact
    if (useRail) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            Box(modifier = Modifier.fillMaxHeight()) {
                rail()
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                content(true)
            }
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            content(false)
        }
    }
}

/**
 * Responsive pane container constraining maximum reading width on wide displays
 * while staying full-width on compact handheld screens.
 */
@Composable
fun DownAdaptivePaneLayout(
    maxCompactWidth: Dp = 640.dp,
    maxWideWidth: Dp = 1040.dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        val cap = if (maxWidth >= 840.dp) maxWideWidth else maxCompactWidth
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = cap)
        ) {
            content()
        }
    }
}
