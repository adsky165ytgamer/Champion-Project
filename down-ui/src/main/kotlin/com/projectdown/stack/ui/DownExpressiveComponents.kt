@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.projectdown.stack.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.projectdown.stack.optimizer.AnimationBudget

/**
 * Reusable 40dp Material 3 Expressive icon badge supporting morphed [MaterialShapes] or rounded squares.
 */
@Composable
fun DownShapeBadge40(
    icon: ImageVector,
    contentDescription: String?,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    shape: Shape = MaterialShapes.Cookie9Sided.toShape(),
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(DownSpacing.IconContainerSize)
            .clip(shape)
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(DownSpacing.IconSize)
        )
    }
}

/**
 * Official Material 3 Expressive header strip with 1 optional back action,
 * animated title slot, and 1 primary action slot (no decorative glow overlays).
 */
@Composable
fun DownExpressiveHeaderCard(
    title: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    onBack: (() -> Unit)? = null,
    backTestTag: String = "down_header_back",
    primaryActionLabel: String? = null,
    primaryActionIcon: ImageVector? = null,
    primaryActionTestTag: String = "down_header_primary_action",
    onPrimaryAction: (() -> Unit)? = null,
    animationBudget: AnimationBudget = AnimationBudget.FULL
) {
    val (tick, _) = rememberDownHapticTriggers()
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .auroraMeshBackground(
                accentA = colors.primary,
                accentB = colors.tertiary,
                accentC = colors.secondary,
                shape = DownHeroShapeAlt,
                intensity = 0.42f,
                animationBudget = animationBudget
            ),
        shape = DownHeroShapeAlt,
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DownSpacing.Md, vertical = DownSpacing.Sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DownSpacing.Sm)
        ) {
            if (onBack != null) {
                IconButton(
                    onClick = {
                        tick()
                        onBack()
                    },
                    modifier = Modifier.testTag(backTestTag)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            } else if (leadingIcon != null) {
                DownShapeBadge40(
                    icon = leadingIcon,
                    contentDescription = null,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = title,
                    transitionSpec = { DownMotion.titleTransform(animationBudget) },
                    label = "downHeaderTitle"
                ) { animatedTitle ->
                    Text(
                        text = animatedTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (primaryActionLabel != null && onPrimaryAction != null) {
                DownExpressiveActionPill(
                    label = primaryActionLabel,
                    icon = primaryActionIcon,
                    onClick = onPrimaryAction,
                    modifier = Modifier.testTag(primaryActionTestTag)
                )
            }
        }
    }
}

/**
 * Tactile 48dp-minimum pill action built on real Material 3 Expressive button shapes
 * with default-on haptic feedback.
 */
@Composable
fun DownExpressiveActionPill(
    label: String,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tonal: Boolean = true,
    enabled: Boolean = true
) {
    val (tick, _) = rememberDownHapticTriggers()
    val content: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    if (tonal) {
        FilledTonalButton(
            onClick = {
                tick()
                onClick()
            },
            enabled = enabled,
            shapes = ButtonDefaults.shapes(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = modifier.defaultMinSize(minHeight = DownSpacing.TouchTarget)
        ) {
            content()
        }
    } else {
        OutlinedButton(
            onClick = {
                tick()
                onClick()
            },
            enabled = enabled,
            shapes = ButtonDefaults.shapes(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = modifier.defaultMinSize(minHeight = DownSpacing.TouchTarget)
        ) {
            content()
        }
    }
}

/**
 * Official Material 3 Expressive Connected Button Group using [ToggleButton] + [ButtonGroupDefaults].
 */
@Composable
fun <T> DownConnectedToggleGroup(
    items: List<T>,
    selectedItem: T,
    labelProvider: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    testTagProvider: ((T) -> String)? = null
) {
    val (tick, _) = rememberDownHapticTriggers()
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        items.forEachIndexed { index, item ->
            val checked = item == selectedItem
            val shapes = when {
                items.size == 1 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == items.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            ToggleButton(
                checked = checked,
                onCheckedChange = {
                    tick()
                    onSelect(item)
                },
                shapes = shapes,
                colors = ToggleButtonDefaults.toggleButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = DownSpacing.TouchTarget)
                    .semantics { role = Role.RadioButton }
                    .let { base ->
                        val tag = testTagProvider?.invoke(item)
                        if (tag != null) base.testTag(tag) else base
                    }
            ) {
                Text(
                    text = labelProvider(item),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
