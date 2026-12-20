package com.healthindia360.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import com.projectdown.stack.optimizer.AnimationBudget
import com.projectdown.stack.ui.DownHaptics
import com.projectdown.stack.ui.DownMotion
import com.projectdown.stack.ui.expressivePress as downExpressivePress
import com.projectdown.stack.ui.expressivePressScale as downExpressivePressScale
import com.projectdown.stack.ui.rememberDownHapticTriggers

/**
 * Delegates directly to `:down-ui`'s default-on haptics and expressive spring press modifiers.
 */
typealias HealthHaptics = DownHaptics

@Composable
fun rememberHapticTriggers(): Pair<() -> Unit, () -> Unit> = rememberDownHapticTriggers()

fun Modifier.expressivePress(
    enabled: Boolean = true,
    animationBudget: AnimationBudget = AnimationBudget.FULL,
    role: Role? = Role.Button,
    targetScale: Float = DownMotion.PRESS_SCALE_TARGET,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = this.downExpressivePress(
    enabled = enabled,
    animationBudget = animationBudget,
    role = role,
    targetScale = targetScale,
    onLongClick = onLongClick,
    onClick = onClick
)

fun Modifier.expressivePressScale(
    pressed: Boolean,
    animationBudget: AnimationBudget = AnimationBudget.FULL,
    targetScale: Float = DownMotion.PRESS_SCALE_TARGET
): Modifier = this.downExpressivePressScale(
    pressed = pressed,
    animationBudget = animationBudget,
    targetScale = targetScale
)
