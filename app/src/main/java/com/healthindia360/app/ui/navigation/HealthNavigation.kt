package com.healthindia360.app.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.ui.theme.AppMotion
import com.healthindia360.app.ui.theme.HealthColors
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.LocalHealthMotionScheme
import com.healthindia360.app.ui.theme.expressivePressScale
import com.projectdown.stack.optimizer.AnimationBudget
import kotlinx.serialization.Serializable

/**
 * Navigation 3-style type-safe destination keys for Health India 360.
 * Kept strictly in the `:app` layer outside Project Down modules.
 */
@Serializable
sealed interface HealthNavKey {
    val label: String
    val shortLabel: String
    val iconRes: Int

    @Serializable
    data object CommandCenter : HealthNavKey {
        override val label = "Home"
        override val shortLabel = "Home"
        override val iconRes = R.drawable.ic_bento_home
    }

    @Serializable
    data object Medications : HealthNavKey {
        override val label = "Medications"
        override val shortLabel = "Meds"
        override val iconRes = R.drawable.ic_bento_reminder
    }

    @Serializable
    data object Records : HealthNavKey {
        override val label = "Bills"
        override val shortLabel = "Bills"
        override val iconRes = R.drawable.ic_bento_bill
    }

    @Serializable
    data object AiInsights : HealthNavKey {
        override val label = "AI"
        override val shortLabel = "AI"
        override val iconRes = R.drawable.ic_nav_insights
    }

    @Serializable
    data class Fitness(val subTab: Int = 0) : HealthNavKey {
        override val label: String
            get() = when (subTab) {
                0 -> "Water"
                1 -> "Steps"
                2 -> "Exercise"
                else -> "Sleep"
            }
        override val shortLabel: String
            get() = "Fitness"
        override val iconRes: Int
            get() = R.drawable.ic_nav_exercise
    }

    companion object {
        val primaryDestinations: List<HealthNavKey> = listOf(
            CommandCenter,
            Medications,
            Records,
            AiInsights
        )
    }
}

val HealthNavKey.accent: Color
    get() = when (this) {
        HealthNavKey.CommandCenter -> HealthColors.Primary
        HealthNavKey.Medications -> HealthColors.MintAccent
        HealthNavKey.Records -> HealthColors.AmberAccent
        HealthNavKey.AiInsights -> HealthColors.Tertiary
        is HealthNavKey.Fitness -> HealthColors.CyanAccent
    }

val HealthNavKey.accentContainer: Color
    get() = when (this) {
        HealthNavKey.CommandCenter -> HealthColors.PrimaryContainer
        HealthNavKey.Medications -> HealthColors.MintContainer
        HealthNavKey.Records -> HealthColors.AmberContainer
        HealthNavKey.AiInsights -> HealthColors.TertiaryContainer
        is HealthNavKey.Fitness -> HealthColors.CyanContainer
    }

/**
 * Collapsible/expandable Navigation Rail sidebar (`80.dp` ↔ `248.dp`) on solid tonal `#151922`.
 * Driven by M3 Expressive spatial spring physics and haptic feedback.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CollapsibleExpressiveSidebar(
    currentKey: HealthNavKey,
    expanded: Boolean,
    animationBudget: AnimationBudget,
    onToggleExpanded: () -> Unit,
    onNavigate: (HealthNavKey) -> Unit,
    onOpenAccountSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val motion = LocalHealthMotionScheme.current
    val targetWidth = if (expanded) HealthSpacing.SidebarExpandedWidth else HealthSpacing.SidebarCollapsedWidth
    val width by animateDpAsState(
        targetValue = targetWidth,
        animationSpec = if (animationBudget == AnimationBudget.NONE) snap() else motion.sidebarWidthSpring(),
        label = "expressiveSidebarWidth"
    )

    Row(modifier = modifier.fillMaxHeight()) {
        Column(
            modifier = Modifier
                .width(width)
                .fillMaxHeight()
                .background(HealthColors.SurfaceContainer)
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Lg),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm),
            horizontalAlignment = if (expanded) Alignment.Start else Alignment.CenterHorizontally
        ) {
            // Brand / collapse handle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = HealthSpacing.TouchTarget)
                    .clip(RoundedCornerShape(12.dp))
                    .combinedClickable(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleExpanded()
                        },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleExpanded()
                        }
                    )
                    .padding(horizontal = HealthSpacing.Xs)
                    .testTag("sidebar_toggle_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (expanded) Arrangement.SpaceBetween else Arrangement.Center
            ) {
                if (expanded) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(HealthSpacing.IconContainerSize)
                                .clip(RoundedCornerShape(12.dp))
                                .background(HealthColors.SurfaceHighest),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "H",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = HealthColors.Primary
                            )
                        }
                        Text(
                            text = "Health 360",
                            style = MaterialTheme.typography.titleSmall,
                            color = HealthColors.OnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) {
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft
                    } else {
                        Icons.AutoMirrored.Filled.KeyboardArrowRight
                    },
                    contentDescription = if (expanded) "Collapse rail" else "Expand rail",
                    tint = HealthColors.OnSurfaceVariant,
                    modifier = Modifier.size(HealthSpacing.IconSize)
                )
            }

            Spacer(modifier = Modifier.height(HealthSpacing.Sm))

            val railItems = HealthNavKey.primaryDestinations + HealthNavKey.Fitness(0)
            railItems.forEach { dest ->
                val selected = (dest::class == currentKey::class)
                SidebarNavItem(
                    destination = dest,
                    selected = selected,
                    expanded = expanded,
                    animationBudget = animationBudget,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onNavigate(dest)
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleExpanded()
                    }
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            // Account trigger
            val accInteraction = remember { MutableInteractionSource() }
            val accPressed by accInteraction.collectIsPressedAsState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = HealthSpacing.TouchTarget)
                    .expressivePressScale(accPressed, animationBudget, AppMotion.PRESS_SCALE_TARGET)
                    .clip(RoundedCornerShape(14.dp))
                    .background(HealthColors.SurfaceHigh)
                    .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(14.dp))
                    .combinedClickable(
                        interactionSource = accInteraction,
                        indication = null,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenAccountSheet()
                        }
                    )
                    .padding(horizontal = HealthSpacing.Xs, vertical = HealthSpacing.Xs)
                    .testTag("sidebar_account_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (expanded) Arrangement.spacedBy(HealthSpacing.Sm) else Arrangement.Center
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(HealthSpacing.IconContainerSize)
                        .clip(RoundedCornerShape(12.dp))
                        .background(HealthColors.SurfaceHighest)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AccountCircle,
                        contentDescription = "Account",
                        tint = HealthColors.Primary,
                        modifier = Modifier.size(HealthSpacing.IconSize)
                    )
                }
                AnimatedVisibility(visible = expanded, enter = fadeIn(), exit = fadeOut()) {
                    Text(
                        text = "Account",
                        style = MaterialTheme.typography.labelLarge,
                        color = HealthColors.OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(HealthColors.OutlineVariant)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SidebarNavItem(
    destination: HealthNavKey,
    selected: Boolean,
    expanded: Boolean,
    animationBudget: AnimationBudget,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pillColor by animateColorAsState(
        targetValue = if (selected) HealthColors.SurfaceHighest else Color.Transparent,
        animationSpec = if (animationBudget == AnimationBudget.NONE) snap() else AppMotion.fastSpatialSpec(),
        label = "railIndicatorColor"
    )
    val iconTint by animateColorAsState(
        targetValue = if (selected) HealthColors.OnSurface else HealthColors.OnSurfaceVariant,
        animationSpec = if (animationBudget == AnimationBudget.NONE) snap() else AppMotion.fastSpatialSpec(),
        label = "railIconTint"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = HealthSpacing.TouchTarget)
            .expressivePressScale(pressed, animationBudget, AppMotion.PRESS_SCALE_TARGET)
            .clip(CircleShape)
            .background(pillColor)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = if (expanded) HealthSpacing.Md else 0.dp, vertical = 10.dp)
            .testTag("nav_rail_${destination.shortLabel.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.spacedBy(HealthSpacing.Md) else Arrangement.Center
    ) {
        Icon(
            painter = painterResource(destination.iconRes),
            contentDescription = destination.shortLabel,
            tint = iconTint,
            modifier = Modifier.size(HealthSpacing.IconSize)
        )
        AnimatedVisibility(visible = expanded, enter = fadeIn(), exit = fadeOut()) {
            Text(
                text = destination.shortLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = iconTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * True Material 3 Expressive Android Bottom Navigation Bar.
 * Solid tonal `#151922` container, `#222938` 1dp top border, animated `#242B3A` pill
 * active indicator (`64.dp × 32.dp`), exact `24.dp` glyphs, short 1-word labels
 * (`Home`, `Meds`, `Bills`, `AI`), `fastSpatialSpec()` indicator & `0.94f` press-scale,
 * and haptic feedback on tap.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FloatingExpressiveBottomDock(
    currentKey: HealthNavKey,
    animationBudget: AnimationBudget,
    onNavigate: (HealthNavKey) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(HealthColors.SurfaceContainer)
    ) {
        HorizontalDivider(thickness = 1.dp, color = HealthColors.OutlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .heightIn(min = 80.dp)
                .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HealthNavKey.primaryDestinations.forEach { dest ->
                val selected = (dest::class == currentKey::class)
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()

                val indicatorWidth by animateDpAsState(
                    targetValue = if (selected) 64.dp else 32.dp,
                    animationSpec = if (animationBudget == AnimationBudget.NONE) snap() else AppMotion.fastSpatialSpec(),
                    label = "m3NavPillWidth"
                )
                val indicatorScale by animateFloatAsState(
                    targetValue = if (selected) 1f else 0.72f,
                    animationSpec = if (animationBudget == AnimationBudget.NONE) snap() else AppMotion.fastSpatialSpec(),
                    label = "m3NavPillScale"
                )
                val indicatorColor by animateColorAsState(
                    targetValue = if (selected) HealthColors.SurfaceHighest else Color.Transparent,
                    animationSpec = if (animationBudget == AnimationBudget.NONE) snap() else AppMotion.fastSpatialSpec(),
                    label = "m3NavPillColor"
                )
                val contentTint by animateColorAsState(
                    targetValue = if (selected) HealthColors.OnSurface else HealthColors.OnSurfaceVariant,
                    animationSpec = if (animationBudget == AnimationBudget.NONE) snap() else AppMotion.fastSpatialSpec(),
                    label = "m3NavContentTint"
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .expressivePressScale(pressed, animationBudget, AppMotion.PRESS_SCALE_TARGET)
                        .combinedClickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNavigate(dest)
                            }
                        )
                        .testTag("nav_tab_${dest.shortLabel.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(indicatorWidth)
                            .height(32.dp)
                            .graphicsLayer {
                                scaleX = indicatorScale
                                scaleY = indicatorScale
                            }
                            .clip(CircleShape)
                            .background(indicatorColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(dest.iconRes),
                            contentDescription = dest.shortLabel,
                            tint = contentTint,
                            modifier = Modifier.size(HealthSpacing.IconSize)
                        )
                    }
                    Text(
                        text = dest.shortLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = contentTint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
