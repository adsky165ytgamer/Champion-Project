package com.projectdown.stack.adaptive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Edge-to-edge WindowInsets policy shared across Project Down adaptive hosts.
 * Enforces single-owner IME and navigation-bar padding so keyboards never double-push content.
 */
object DownEdgeToEdgePolicy {
    val FloatingPillClearance: Dp = 92.dp

    @Composable
    fun safeDrawingInsets(): WindowInsets = WindowInsets.safeDrawing

    @Composable
    fun isImeVisible(): Boolean {
        val density = LocalDensity.current
        val imeBottom = WindowInsets.ime.getBottom(density)
        val navBottom = WindowInsets.navigationBars.getBottom(density)
        return imeBottom > navBottom
    }

    @Composable
    fun floatingBottomClearance(
        railActive: Boolean,
        pillClearance: Dp = FloatingPillClearance
    ): Dp {
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        return if (railActive) navBottom else navBottom + pillClearance
    }

    fun Modifier.downSystemBarsPadding(): Modifier =
        this.statusBarsPadding().navigationBarsPadding()

    /**
     * Single-owner bottom inset for docked composers and scrollable screens with an optional
     * floating pill overlay. Computes `max(ime, navigationBars + floatingBarClearance)` in a
     * single `windowInsetsPadding` pass so the bar never stacks on top of the keyboard.
     */
    fun Modifier.downSingleImeComposerPadding(
        floatingBarClearance: Dp = 0.dp
    ): Modifier = composed {
        val navClearance = if (floatingBarClearance > 0.dp) {
            WindowInsets.navigationBars.add(WindowInsets(bottom = floatingBarClearance))
        } else {
            WindowInsets.navigationBars
        }
        windowInsetsPadding(WindowInsets.ime.union(navClearance))
    }

    /**
     * Single-owner bottom inset for ModalBottomSheet body content when the sheet disables
     * M3's default `contentWindowInsets` (`WindowInsets(0, 0, 0, 0)`).
     */
    fun Modifier.downSingleSheetPadding(): Modifier = composed {
        windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
    }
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
