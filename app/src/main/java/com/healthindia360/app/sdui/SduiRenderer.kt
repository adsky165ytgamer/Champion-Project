package com.healthindia360.app.sdui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.ui.theme.HealthColors
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePressScale
import com.healthindia360.app.ui.theme.passiveGeminiGlow
import com.projectdown.stack.optimizer.AnimationBudget

/**
 * Pure Jetpack Compose SDUI registry renderer.
 * Only renders allowlisted component types and routes allowlisted [SduiActionId]s.
 */
@Composable
fun SduiSlotRenderer(
    payload: SduiPayload,
    animationBudget: AnimationBudget,
    onAction: (SduiActionId) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
    ) {
        payload.components.forEach { component ->
            val type = SduiComponentType.fromKey(component.type) ?: return@forEach
            val action = SduiActionId.fromKey(component.actionId)
            when (type) {
                SduiComponentType.BANNER_GLOW,
                SduiComponentType.INSIGHT_CALLOUT -> SduiInsightBanner(
                    component = component,
                    glowing = type == SduiComponentType.BANNER_GLOW,
                    animationBudget = animationBudget,
                    onClick = action?.let { act -> { onAction(act) } }
                )
                SduiComponentType.ALERT_PILL,
                SduiComponentType.STATUS_STRIP -> SduiStatusStrip(
                    component = component,
                    animationBudget = animationBudget,
                    onClick = action?.let { act -> { onAction(act) } }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SduiInsightBanner(
    component: SduiComponent,
    glowing: Boolean,
    animationBudget: AnimationBudget,
    onClick: (() -> Unit)?
) {
    val haptic = LocalHapticFeedback.current
    val (accent, container) = toneColors(SduiTone.fromKey(component.props.tone))
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val shape = RoundedCornerShape(20.dp)

    val clickModifier = if (onClick != null) {
        Modifier
            .expressivePressScale(pressed, animationBudget)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                }
            )
    } else {
        Modifier
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(clickModifier)
            .clip(shape)
            .background(HealthColors.SurfaceLow)
            .passiveGeminiGlow(
                isPulsing = glowing,
                intensity = if (glowing) 0.14f else 0.09f,
                animationBudget = animationBudget,
                accentA = accent,
                accentB = HealthColors.GlowIndigo
            )
            .border(1.dp, HealthColors.OutlineVariant, shape)
            .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Md)
            .testTag("sdui_${component.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(HealthSpacing.IconContainerSize)
                .clip(RoundedCornerShape(12.dp))
                .background(container)
        ) {
            SduiIcon(iconKey = component.props.icon, tint = accent)
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                Text(
                    text = component.props.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = HealthColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (component.props.badge.isNotBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = container
                    ) {
                        Text(
                            text = component.props.badge,
                            style = TabularMonoStyle,
                            color = accent,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            if (component.props.subtitle.isNotBlank()) {
                Text(
                    text = component.props.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = HealthColors.OnSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (component.props.ctaLabel.isNotBlank() && onClick != null) {
            Surface(
                shape = CircleShape,
                color = container,
                modifier = Modifier.heightIn(min = 32.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = component.props.ctaLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SduiStatusStrip(
    component: SduiComponent,
    animationBudget: AnimationBudget,
    onClick: (() -> Unit)?
) {
    val haptic = LocalHapticFeedback.current
    val (accent, container) = toneColors(SduiTone.fromKey(component.props.tone))
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val shape = CircleShape

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .expressivePressScale(pressed, animationBudget)
                        .combinedClickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onClick()
                            }
                        )
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .background(container.copy(alpha = 0.72f))
            .border(1.dp, HealthColors.OutlineVariant, shape)
            .padding(horizontal = HealthSpacing.Lg, vertical = 10.dp)
            .testTag("sdui_${component.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
    ) {
        SduiIcon(iconKey = component.props.icon, tint = accent)
        Text(
            text = component.props.title,
            style = MaterialTheme.typography.labelLarge,
            color = HealthColors.OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (component.props.badge.isNotBlank()) {
            Text(
                text = component.props.badge,
                style = TabularMonoStyle,
                color = accent,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SduiIcon(iconKey: String, tint: Color) {
    when (iconKey) {
        "warning", "alert" -> Icon(
            imageVector = Icons.Filled.Warning,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        "check", "shield" -> Icon(
            imageVector = Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        "insights", "ai" -> Icon(
            painter = painterResource(R.drawable.ic_nav_insights),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        "pill", "reminder" -> Icon(
            painter = painterResource(R.drawable.ic_bento_reminder),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        "scan", "ocr" -> Icon(
            painter = painterResource(R.drawable.ic_bento_ocr),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        else -> Icon(
            imageVector = Icons.Filled.Info,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

private fun toneColors(tone: SduiTone): Pair<Color, Color> = when (tone) {
    SduiTone.ICE_BLUE -> HealthColors.Primary to HealthColors.PrimaryContainer
    SduiTone.INDIGO -> HealthColors.Secondary to HealthColors.SecondaryContainer
    SduiTone.VIOLET -> HealthColors.Tertiary to HealthColors.TertiaryContainer
    SduiTone.CYAN -> HealthColors.CyanAccent to HealthColors.CyanContainer
    SduiTone.MINT -> HealthColors.MintAccent to HealthColors.MintContainer
    SduiTone.AMBER -> HealthColors.AmberAccent to HealthColors.AmberContainer
}
