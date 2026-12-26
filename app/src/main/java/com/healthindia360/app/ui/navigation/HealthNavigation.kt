package com.healthindia360.app.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.ui.theme.HealthHaptics
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.LocalHapticsEnabled
import com.healthindia360.app.ui.theme.expressivePress
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.optimizer.AnimationBudget
import kotlinx.serialization.Serializable

/**
 * Type-safe destination keys for Health India 360.
 * Kept strictly in the `:app` layer outside Project Down modules.
 */
@Serializable
sealed interface HealthNavKey {
    val routeId: String
    val label: String
    val shortLabel: String
    val iconRes: Int?

    @Serializable
    data object CommandCenter : HealthNavKey {
        override val routeId = "home"
        override val label = "Home"
        override val shortLabel = "Home"
        override val iconRes = R.drawable.ic_bento_home
    }

    @Serializable
    data object Medications : HealthNavKey {
        override val routeId = "meds"
        override val label = "Medications"
        override val shortLabel = "Meds"
        override val iconRes = R.drawable.ic_bento_reminder
    }

    @Serializable
    data object Records : HealthNavKey {
        override val routeId = "bills"
        override val label = "Bills"
        override val shortLabel = "Bills"
        override val iconRes = R.drawable.ic_bento_bill
    }

    @Serializable
    data object AiInsights : HealthNavKey {
        override val routeId = "ai"
        override val label = "Insights"
        override val shortLabel = "Insights"
        override val iconRes = R.drawable.ic_nav_insights
    }

    @Serializable
    data object System : HealthNavKey {
        override val routeId = "system"
        override val label = "Account"
        override val shortLabel = "Account"
        override val iconRes = null
    }

    @Serializable
    data class Fitness(val subTab: Int = 0) : HealthNavKey {
        override val routeId: String
            get() = "fitness"
        override val label: String
            get() = when (subTab) {
                0 -> "Water"
                1 -> "Steps"
                2 -> "Exercise"
                else -> "Sleep"
            }
        override val shortLabel: String
            get() = "Health"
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

        val allLauncherDestinations: List<HealthNavKey> = listOf(
            CommandCenter,
            Medications,
            Records,
            AiInsights,
            Fitness(0),
            System
        )

        fun fromRouteId(id: String): HealthNavKey? = when (id) {
            "home" -> CommandCenter
            "meds" -> Medications
            "bills" -> Records
            "ai" -> AiInsights
            "system" -> System
            "fitness" -> Fitness(0)
            else -> null
        }
    }
}

@Composable
internal fun HealthNavKey.themedAccent(): Color = when (this) {
    HealthNavKey.CommandCenter -> MaterialTheme.colorScheme.primary
    HealthNavKey.Medications -> MaterialTheme.semanticColors.positive
    HealthNavKey.Records -> MaterialTheme.semanticColors.caution
    HealthNavKey.AiInsights -> MaterialTheme.colorScheme.tertiary
    HealthNavKey.System -> MaterialTheme.colorScheme.secondary
    is HealthNavKey.Fitness -> MaterialTheme.semanticColors.info
}

@Composable
internal fun HealthNavKey.themedContainer(): Color = when (this) {
    HealthNavKey.CommandCenter -> MaterialTheme.colorScheme.primaryContainer
    HealthNavKey.Medications -> MaterialTheme.semanticColors.positiveContainer
    HealthNavKey.Records -> MaterialTheme.semanticColors.cautionContainer
    HealthNavKey.AiInsights -> MaterialTheme.colorScheme.tertiaryContainer
    HealthNavKey.System -> MaterialTheme.colorScheme.secondaryContainer
    is HealthNavKey.Fitness -> MaterialTheme.semanticColors.infoContainer
}

@Composable
internal fun HealthNavKey.themedOnContainer(): Color = when (this) {
    HealthNavKey.CommandCenter -> MaterialTheme.colorScheme.onPrimaryContainer
    HealthNavKey.Medications -> MaterialTheme.semanticColors.onPositiveContainer
    HealthNavKey.Records -> MaterialTheme.semanticColors.onCautionContainer
    HealthNavKey.AiInsights -> MaterialTheme.colorScheme.onTertiaryContainer
    HealthNavKey.System -> MaterialTheme.colorScheme.onSecondaryContainer
    is HealthNavKey.Fitness -> MaterialTheme.semanticColors.onInfoContainer
}

@Composable
internal fun HealthNavIcon(
    destination: HealthNavKey,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val iconRes = destination.iconRes
    if (iconRes != null) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = destination.shortLabel,
            tint = tint,
            modifier = modifier
        )
    } else {
        Icon(
            imageVector = Icons.Outlined.Settings,
            contentDescription = destination.shortLabel,
            tint = tint,
            modifier = modifier
        )
    }
}

/**
 * Authentic Material 3 Expressive [HorizontalFloatingToolbar] paired with a companion
 * [FloatingToolbarDefaults.VibrantFloatingActionButton] for compact screens.
 * Wrapped cleanly inside a bottom bar slot so `Scaffold` reserves exact space above it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HealthNavigationBar(
    currentKey: HealthNavKey,
    onNavigate: (HealthNavKey) -> Unit,
    onLongPressRoute: (HealthNavKey) -> Unit = {},
    onOpenAllApps: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = HealthSpacing.Md, vertical = 12.dp)
            .testTag("command_thumb_toolbar"),
        contentAlignment = Alignment.Center
    ) {
        HorizontalFloatingToolbar(
            expanded = true,
            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
            expandedShadowElevation = 10.dp,
            collapsedShadowElevation = 10.dp,
            modifier = Modifier.height(FloatingToolbarDefaults.ContainerSize),
            floatingActionButton = {
                FloatingToolbarDefaults.VibrantFloatingActionButton(
                    onClick = {
                        HealthHaptics.confirm(view, hapticsEnabled)
                        onOpenAllApps()
                    },
                    containerColor = colors.tertiaryContainer,
                    contentColor = colors.onTertiaryContainer,
                    modifier = Modifier.testTag("toolbar_apps_fab")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Menu,
                        contentDescription = stringResource(R.string.sections_all_content_description),
                        modifier = Modifier.size(22.dp)
                    )
                }
            },
            content = {
                HealthNavKey.primaryDestinations.forEach { dest ->
                    val selected = currentKey::class == dest::class
                    val tag = when (dest) {
                        HealthNavKey.CommandCenter -> "nav_tab_home"
                        HealthNavKey.Medications -> "nav_tab_meds"
                        HealthNavKey.Records -> "nav_tab_bills"
                        HealthNavKey.AiInsights -> "thumb_action_ai"
                        else -> "nav_tab_${dest.routeId}"
                    }
                    val pillBg by animateColorAsState(
                        targetValue = if (selected) colors.primary else Color.Transparent,
                        animationSpec = motion.fastEffectsSpec(),
                        label = "floatingToolbarPillBg"
                    )
                    val tint by animateColorAsState(
                        targetValue = if (selected) colors.onPrimary else colors.onPrimaryContainer.copy(alpha = 0.88f),
                        animationSpec = motion.fastEffectsSpec(),
                        label = "floatingToolbarTint"
                    )
                    Surface(
                        shape = CircleShape,
                        color = pillBg,
                        modifier = Modifier
                            .heightIn(min = HealthSpacing.TouchTarget)
                            .clip(CircleShape)
                            .expressivePress(
                                role = Role.Tab,
                                onLongClick = { onLongPressRoute(dest) },
                                onClick = { onNavigate(dest) }
                            )
                            .testTag(tag)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(
                                horizontal = if (selected) 14.dp else 12.dp,
                                vertical = 10.dp
                            )
                        ) {
                            HealthNavIcon(
                                destination = dest,
                                tint = tint,
                                modifier = Modifier.size(22.dp)
                            )
                            AnimatedVisibility(visible = selected) {
                                Text(
                                    text = dest.shortLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = tint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        )
    }
}

/**
 * Collapsible/expandable Material 3 Expressive Navigation Rail (`80.dp` ↔ `248.dp`)
 * driven by official [MaterialTheme.motionScheme] springs and [MaterialShapes.Cookie9Sided].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CollapsibleExpressiveSidebar(
    currentKey: HealthNavKey,
    expanded: Boolean,
    animationBudget: AnimationBudget,
    onToggleExpanded: () -> Unit,
    onNavigate: (HealthNavKey) -> Unit,
    onLongPressRoute: (HealthNavKey) -> Unit,
    onOpenAccountSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val targetWidth = if (expanded) HealthSpacing.SidebarExpandedWidth else HealthSpacing.SidebarCollapsedWidth
    val width by animateDpAsState(
        targetValue = targetWidth,
        animationSpec = if (animationBudget == AnimationBudget.NONE) snap() else motion.defaultSpatialSpec(),
        label = "adaptiveRailWidth"
    )

    val pinRegistry = rememberSectionPinRegistry()

    Box(
        modifier = modifier
            .fillMaxHeight()
            .sectionPinContainer(pinRegistry)
    ) {
        Row(modifier = Modifier.fillMaxHeight()) {
            Column(
                modifier = Modifier
                    .width(width)
                    .fillMaxHeight()
                    .background(colors.surfaceContainerLow)
                    .statusBarsPadding()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Lg),
                verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm),
                horizontalAlignment = if (expanded) Alignment.Start else Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = HealthSpacing.TouchTarget),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (expanded) Arrangement.SpaceBetween else Arrangement.Center
                ) {
                    if (expanded) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(MaterialShapes.Cookie9Sided.toShape())
                                    .background(colors.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "H",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onPrimaryContainer
                                )
                            }
                            Text(
                                text = "Health 360",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(HealthSpacing.TouchTarget)
                            .clip(CircleShape)
                            .background(colors.surfaceContainerHigh)
                            .expressivePress(
                                animationBudget = animationBudget,
                                role = Role.Button,
                                onClick = onToggleExpanded
                            )
                            .testTag("sidebar_toggle_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (expanded) {
                                Icons.AutoMirrored.Filled.KeyboardArrowLeft
                            } else {
                                Icons.AutoMirrored.Filled.KeyboardArrowRight
                            },
                            contentDescription = if (expanded) "Collapse navigation" else "Expand navigation",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(HealthSpacing.Xs))

                val railItems = HealthNavKey.primaryDestinations + HealthNavKey.Fitness(0)
                railItems.forEach { dest ->
                    val selected = currentKey::class == dest::class
                    SidebarNavItem(
                        destination = dest,
                        selected = selected,
                        expanded = expanded,
                        animationBudget = animationBudget,
                        pinRegistry = pinRegistry,
                        onClick = { onNavigate(dest) },
                        onLongClick = { onLongPressRoute(dest) }
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
                Spacer(modifier = Modifier.height(HealthSpacing.Xs))

                val accountSelected = currentKey is HealthNavKey.System
                val accountBg by animateColorAsState(
                    targetValue = if (accountSelected) colors.secondaryContainer else Color.Transparent,
                    animationSpec = if (animationBudget == AnimationBudget.NONE) snap() else motion.fastEffectsSpec(),
                    label = "railAccountBg"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .clip(RoundedCornerShape(16.dp))
                        .background(accountBg)
                        .expressivePress(
                            animationBudget = animationBudget,
                            role = Role.Button,
                            onLongClick = { onLongPressRoute(HealthNavKey.System) },
                            onClick = onOpenAccountSheet
                        )
                        .padding(horizontal = if (expanded) HealthSpacing.Md else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (expanded) Arrangement.spacedBy(HealthSpacing.Md) else Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .sectionPinAnchor(HealthNavKey.System.routeId, pinRegistry),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AccountCircle,
                            contentDescription = "Account & System",
                            tint = if (accountSelected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                            modifier = Modifier.size(HealthSpacing.IconSize)
                        )
                    }
                    AnimatedVisibility(
                        visible = expanded,
                        enter = fadeIn(motion.defaultEffectsSpec()),
                        exit = fadeOut(motion.defaultEffectsSpec())
                    ) {
                        Text(
                            text = "Account",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (accountSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (accountSelected) colors.onSecondaryContainer else colors.onSurface,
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
                    .background(colors.outlineVariant)
            )
        }

        DynamicSectionPinOverlay(
            activeRouteId = currentKey.routeId,
            registry = pinRegistry,
            animationBudget = animationBudget,
            modifier = Modifier.matchParentSize()
        )
    }
}

@Composable
private fun SidebarNavItem(
    destination: HealthNavKey,
    selected: Boolean,
    expanded: Boolean,
    animationBudget: AnimationBudget,
    pinRegistry: SectionPinRegistry,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val bg by animateColorAsState(
        targetValue = if (selected) colors.secondaryContainer else Color.Transparent,
        animationSpec = if (animationBudget == AnimationBudget.NONE) snap() else motion.fastEffectsSpec(),
        label = "railItemBg"
    )
    val iconTint by animateColorAsState(
        targetValue = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
        animationSpec = if (animationBudget == AnimationBudget.NONE) snap() else motion.fastEffectsSpec(),
        label = "railItemTint"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = HealthSpacing.TouchTarget)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .expressivePress(
                animationBudget = animationBudget,
                role = Role.Tab,
                onLongClick = onLongClick,
                onClick = onClick
            )
            .padding(horizontal = if (expanded) HealthSpacing.Md else 0.dp)
            .testTag("sidebar_item_${destination.routeId}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.spacedBy(HealthSpacing.Md) else Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .sectionPinAnchor(destination.routeId, pinRegistry),
            contentAlignment = Alignment.Center
        ) {
            HealthNavIcon(
                destination = destination,
                tint = iconTint,
                modifier = Modifier.size(HealthSpacing.IconSize)
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(motion.defaultEffectsSpec()),
            exit = fadeOut(motion.defaultEffectsSpec())
        ) {
            Text(
                text = destination.shortLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) colors.onSecondaryContainer else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
