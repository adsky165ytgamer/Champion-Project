package com.healthindia360.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.ui.theme.HealthHaptics
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.LocalHapticsEnabled
import com.projectdown.stack.optimizer.AnimationBudget
import com.projectdown.stack.ui.auroraMeshBackground

/**
 * Authoritative clinical section header strip featuring a vibrant multi-point aurora mesh
 * calibrated for Light & Dark parity and a real Material 3 Expressive shape-morphing
 * [FilledTonalButton] (`ButtonDefaults.shapes()`) with default-on haptics, smooth loading
 * rotation, and spring settle on completion.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ScreenAuraHeader(
    title: String,
    actionLabel: String,
    actionAccent: Color,
    actionContainer: Color,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier,
    actionIconVector: ImageVector? = null,
    actionIconRes: Int? = null,
    actionTestTag: String? = null,
    actionEnabled: Boolean = true,
    actionRefreshing: Boolean = false,
    actionRefreshingLabel: String? = null,
    haloActive: Boolean = true,
    auroraAccentA: Color? = null,
    auroraAccentB: Color? = null,
    auroraAccentC: Color? = null,
    animationBudget: AnimationBudget = AnimationBudget.FULL
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val meshA = auroraAccentA ?: colors.primary
    val meshB = auroraAccentB ?: colors.tertiary
    val meshC = auroraAccentC ?: actionContainer

    val spinRotation = if (actionRefreshing && animationBudget != AnimationBudget.NONE) {
        val infiniteTransition = rememberInfiniteTransition(label = "headerActionSpin")
        val angle by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 750, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "headerActionSpinAngle"
        )
        angle
    } else {
        0f
    }

    val settleScale = remember { Animatable(1f) }
    var wasRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(actionRefreshing, animationBudget) {
        if (wasRefreshing && !actionRefreshing && animationBudget != AnimationBudget.NONE) {
            settleScale.snapTo(1f)
            settleScale.animateTo(1.18f, animationSpec = tween(durationMillis = 90))
            settleScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
        }
        wasRefreshing = actionRefreshing
    }

    val displayLabel = if (actionRefreshing && !actionRefreshingLabel.isNullOrBlank()) {
        actionRefreshingLabel
    } else {
        actionLabel
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .auroraMeshBackground(
                accentA = meshA,
                accentB = meshB,
                accentC = meshC,
                shape = RoundedCornerShape(24.dp),
                active = true,
                intensity = if (haloActive) 0.45f else 0.30f,
                animationBudget = animationBudget
            )
            .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Md),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.width(HealthSpacing.Sm))

        FilledTonalButton(
            onClick = {
                HealthHaptics.selectionTick(view, hapticsEnabled)
                onActionClick()
            },
            enabled = actionEnabled && !actionRefreshing,
            shapes = ButtonDefaults.shapes(),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = actionContainer,
                contentColor = actionAccent,
                disabledContainerColor = actionContainer.copy(alpha = 0.78f),
                disabledContentColor = actionAccent.copy(alpha = 0.88f)
            ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            modifier = Modifier
                .heightIn(min = HealthSpacing.TouchTarget)
                .graphicsLayer {
                    scaleX = settleScale.value
                    scaleY = settleScale.value
                }
                .let { if (actionTestTag != null) it.testTag(actionTestTag) else it }
        ) {
            val iconModifier = Modifier
                .size(18.dp)
                .graphicsLayer { rotationZ = spinRotation }
            if (actionIconVector != null) {
                Icon(
                    imageVector = actionIconVector,
                    contentDescription = displayLabel,
                    modifier = iconModifier
                )
                Spacer(modifier = Modifier.width(6.dp))
            } else if (actionIconRes != null) {
                Icon(
                    painter = painterResource(actionIconRes),
                    contentDescription = displayLabel,
                    modifier = iconModifier
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = displayLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

/**
 * Tactile action pill using real Material 3 Expressive [FilledTonalButton] / [OutlinedButton]
 * with shape-morphing `ButtonDefaults.shapes()` and default-on haptics.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ActionPill(
    label: String,
    accent: Color,
    container: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconVector: ImageVector? = null,
    outlined: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val wrappedOnClick = {
        HealthHaptics.selectionTick(view, hapticsEnabled)
        onClick()
    }

    if (outlined) {
        OutlinedButton(
            onClick = wrappedOnClick,
            shapes = ButtonDefaults.shapes(),
            border = BorderStroke(1.dp, colors.outlineVariant),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = modifier.heightIn(min = HealthSpacing.TouchTarget)
        ) {
            if (iconVector != null) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    } else {
        FilledTonalButton(
            onClick = wrappedOnClick,
            shapes = ButtonDefaults.shapes(),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = container,
                contentColor = accent
            ),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = modifier.heightIn(min = HealthSpacing.TouchTarget)
        ) {
            if (iconVector != null) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}
