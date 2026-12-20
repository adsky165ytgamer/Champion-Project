@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.projectdown.stack.ui

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import com.projectdown.stack.optimizer.AnimationBudget

/**
 * Default-on semantic haptics respecting [LocalHapticsEnabled].
 */
object DownHaptics {
    fun selectionTick(view: View, enabled: Boolean) {
        if (!enabled) return
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun confirm(haptics: HapticFeedback, enabled: Boolean) {
        if (!enabled) return
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun longPress(haptics: HapticFeedback, enabled: Boolean) {
        if (!enabled) return
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
}

@Composable
fun rememberDownHapticTriggers(): Pair<() -> Unit, () -> Unit> {
    val enabled = LocalHapticsEnabled.current
    val view = LocalView.current
    val haptics = LocalHapticFeedback.current
    return remember(enabled, view, haptics) {
        val tick: () -> Unit = { DownHaptics.selectionTick(view, enabled) }
        val confirm: () -> Unit = { DownHaptics.confirm(haptics, enabled) }
        tick to confirm
    }
}

/**
 * Expressive tactile press modifier driven by official [MaterialTheme.motionScheme.fastSpatialSpec].
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.expressivePress(
    enabled: Boolean = true,
    animationBudget: AnimationBudget = AnimationBudget.FULL,
    role: Role? = Role.Button,
    targetScale: Float = DownMotion.PRESS_SCALE_TARGET,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val indication = LocalIndication.current

    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && animationBudget != AnimationBudget.NONE) targetScale else 1f,
        animationSpec = if (animationBudget == AnimationBudget.NONE) {
            snap()
        } else {
            MaterialTheme.motionScheme.fastSpatialSpec()
        },
        label = "downExpressivePress"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .combinedClickable(
            enabled = enabled,
            role = role,
            interactionSource = interactionSource,
            indication = indication,
            onLongClick = if (onLongClick != null) {
                {
                    DownHaptics.longPress(haptics, hapticsEnabled)
                    onLongClick()
                }
            } else null,
            onClick = {
                DownHaptics.selectionTick(view, hapticsEnabled)
                onClick()
            }
        )
}

fun Modifier.expressivePressScale(
    pressed: Boolean,
    animationBudget: AnimationBudget = AnimationBudget.FULL,
    targetScale: Float = DownMotion.PRESS_SCALE_TARGET
): Modifier = composed {
    val scale by animateFloatAsState(
        targetValue = if (pressed && animationBudget != AnimationBudget.NONE) targetScale else 1f,
        animationSpec = if (animationBudget == AnimationBudget.NONE) {
            snap()
        } else {
            MaterialTheme.motionScheme.fastSpatialSpec()
        },
        label = "downExpressivePressScale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
