package com.healthindia360.app.ui.navigation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.projectdown.stack.adaptive.DownEdgeToEdgePolicy.downSingleSheetPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.LocalIsDarkTheme
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePress
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.optimizer.AnimationBudget

/**
 * Clean Material 3 Expressive vertical Sections launcher sheet replacing the boxy 3x2 grid.
 * Features M3 [ListItem] rows, paired container/onContainer icon contrast, live metadata,
 * and an anchored [DynamicSectionPinOverlay] tracking the active section.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SectionsLauncherSheet(
    currentKey: HealthNavKey,
    onDismiss: () -> Unit,
    onSelectRoute: (HealthNavKey) -> Unit,
    animationBudget: AnimationBudget = AnimationBudget.FULL,
    sectionMetadata: Map<String, String> = emptyMap()
) = AllAppsLauncherSheet(
    currentKey = currentKey,
    onDismiss = onDismiss,
    onSelectRoute = onSelectRoute,
    animationBudget = animationBudget,
    sectionMetadata = sectionMetadata
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllAppsLauncherSheet(
    currentKey: HealthNavKey,
    onDismiss: () -> Unit,
    onSelectRoute: (HealthNavKey) -> Unit,
    animationBudget: AnimationBudget = AnimationBudget.FULL,
    sectionMetadata: Map<String, String> = emptyMap()
) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        SectionsLauncherContent(
            currentKey = currentKey,
            onDismiss = onDismiss,
            onSelectRoute = onSelectRoute,
            animationBudget = animationBudget,
            sectionMetadata = sectionMetadata,
            modifier = Modifier
                .fillMaxWidth()
                .downSingleSheetPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = HealthSpacing.Lg)
                .padding(bottom = HealthSpacing.Xxl)
        )
    }
}

/**
 * Centered borderless frosted Sections sheet floating over the transformed backdrop page.
 * Slides and scales smoothly into center focus above the bottom navigation pill with crisp
 * readable rows, live metadata, and tap-outside / close-button dismissal.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CenteredSectionsOverlaySheet(
    visible: Boolean,
    currentKey: HealthNavKey,
    onDismiss: () -> Unit,
    onSelectRoute: (HealthNavKey) -> Unit,
    animationBudget: AnimationBudget = AnimationBudget.FULL,
    sectionMetadata: Map<String, String> = emptyMap(),
    bottomClearance: Dp = 88.dp,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val isDark = LocalIsDarkTheme.current
    val sheetContainer = colors.surfaceContainerHigh.copy(alpha = if (isDark) 0.92f else 0.96f)

    val scrimSpec: androidx.compose.animation.core.AnimationSpec<Float> = when (animationBudget) {
        AnimationBudget.NONE -> snap()
        AnimationBudget.REDUCED -> tween(120)
        AnimationBudget.FULL -> tween(if (visible) 180 else 140)
    }
    val sheetSpec: androidx.compose.animation.core.AnimationSpec<Float> = when (animationBudget) {
        AnimationBudget.NONE -> snap()
        AnimationBudget.REDUCED -> tween(130)
        AnimationBudget.FULL -> if (visible) motion.defaultSpatialSpec() else motion.fastSpatialSpec()
    }
    val scrimProgress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = scrimSpec,
        label = "sectionsOverlayScrim"
    )
    val sheetProgress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = sheetSpec,
        label = "sectionsOverlaySheet"
    )

    if (!visible && scrimProgress <= 0.001f && sheetProgress <= 0.001f) return

    val clampedAlpha = sheetProgress.coerceIn(0f, 1f)
    val sheetScale = if (animationBudget == AnimationBudget.FULL) {
        0.92f + 0.08f * sheetProgress
    } else {
        1f
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Sibling backdrop scrim: tapping outside dismisses without merging sheet semantics.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    colors.scrim.copy(
                        alpha = (if (isDark) 0.42f else 0.24f) * scrimProgress.coerceIn(0f, 1f)
                    )
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Dismiss sections",
                    onClick = onDismiss
                )
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = HealthSpacing.Lg)
                .padding(bottom = bottomClearance, top = HealthSpacing.Xxl),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = sheetContainer,
                contentColor = colors.onSurface,
                tonalElevation = 0.dp,
                shadowElevation = 18.dp,
                modifier = Modifier
                    .graphicsLayer {
                        alpha = clampedAlpha
                        scaleX = sheetScale
                        scaleY = sheetScale
                        translationY = if (animationBudget == AnimationBudget.FULL) {
                            (1f - sheetProgress) * 44.dp.toPx()
                        } else {
                            0f
                        }
                        transformOrigin = TransformOrigin(0.5f, 0.85f)
                    }
                    .fillMaxWidth()
                    .widthIn(max = 440.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { /* absorb taps on sheet card surface */ }
                    }
            ) {
                SectionsLauncherContent(
                    currentKey = currentKey,
                    onDismiss = onDismiss,
                    onSelectRoute = onSelectRoute,
                    animationBudget = animationBudget,
                    sectionMetadata = sectionMetadata,
                    showCloseButton = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(HealthSpacing.Lg)
                )
            }
        }
    }
}

/**
 * Shared borderless Sections list used inside both [CenteredSectionsOverlaySheet]
 * and [AllAppsLauncherSheet].
 */
@Composable
internal fun SectionsLauncherContent(
    currentKey: HealthNavKey,
    onDismiss: () -> Unit,
    onSelectRoute: (HealthNavKey) -> Unit,
    animationBudget: AnimationBudget = AnimationBudget.FULL,
    sectionMetadata: Map<String, String> = emptyMap(),
    showCloseButton: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val pinRegistry = rememberSectionPinRegistry()

    Column(
        modifier = modifier.testTag("all_apps_sheet"),
        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                Text(
                    text = stringResource(R.string.sections_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.secondaryContainer.copy(alpha = 0.78f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${HealthNavKey.allLauncherDestinations.size}",
                        style = TabularMonoStyle,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSecondaryContainer
                    )
                }
            }
            if (showCloseButton) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(HealthSpacing.TouchTarget)
                        .clip(CircleShape)
                        .background(colors.surfaceContainerHighest.copy(alpha = 0.72f))
                        .testTag("sections_sheet_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close sections",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .sectionPinContainer(pinRegistry)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.surfaceContainerLowest.copy(alpha = 0.76f))
            ) {
                HealthNavKey.allLauncherDestinations.forEachIndexed { idx, dest ->
                    if (idx > 0) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = colors.outlineVariant.copy(alpha = 0.24f)
                        )
                    }
                    val selected = (dest::class == currentKey::class)
                    val subtitle = sectionMetadata[dest.routeId] ?: defaultSectionSubtitle(dest)
                    SectionListRow(
                        destination = dest,
                        subtitle = subtitle,
                        selected = selected,
                        animationBudget = animationBudget,
                        pinRegistry = pinRegistry,
                        onClick = {
                            onDismiss()
                            onSelectRoute(dest)
                        },
                        modifier = Modifier.testTag("apps_tile_${dest.routeId}")
                    )
                }
            }

            DynamicSectionPinOverlay(
                activeRouteId = currentKey.routeId,
                registry = pinRegistry,
                animationBudget = animationBudget,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}

@Composable
private fun SectionListRow(
    destination: HealthNavKey,
    subtitle: String,
    selected: Boolean,
    animationBudget: AnimationBudget,
    pinRegistry: SectionPinRegistry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val containerColor = destination.themedContainer()
    val iconColor = destination.themedOnContainer()

    ListItem(
        colors = ListItemDefaults.colors(
            containerColor = if (selected) colors.surfaceContainerHighest else Color.Transparent,
            headlineColor = colors.onSurface,
            supportingColor = colors.onSurfaceVariant
        ),
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .sectionPinAnchor(destination.routeId, pinRegistry)
                    .clip(RoundedCornerShape(12.dp))
                    .background(containerColor),
                contentAlignment = Alignment.Center
            ) {
                HealthNavIcon(
                    destination = destination,
                    tint = iconColor,
                    modifier = Modifier.size(22.dp)
                )
            }
        },
        headlineContent = {
            Text(
                text = destination.label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        supportingContent = {
            Text(
                text = subtitle,
                style = TabularMonoStyle,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        trailingContent = {
            if (selected) {
                Surface(
                    shape = CircleShape,
                    color = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer
                ) {
                    Text(
                        text = "Active",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = destination.label,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .expressivePress(
                animationBudget = animationBudget,
                role = Role.Button,
                onClick = onClick
            )
    )
}

private fun defaultSectionSubtitle(destination: HealthNavKey): String = when (destination) {
    HealthNavKey.CommandCenter -> "Readiness, KPIs & today's schedule"
    HealthNavKey.Medications -> "Dose slots, reminders & strip scanner"
    HealthNavKey.Records -> "Medical bills, categories & pharmacies"
    HealthNavKey.AiInsights -> "AI coach & Your Activity Table"
    is HealthNavKey.Fitness -> "Water, steps, exercise & sleep"
    HealthNavKey.OtherUtilities -> "Body Mass Index & Calorie calculators"
    HealthNavKey.System -> "Cloud sync, data & preferences"
}

/**
 * Contextual long-press action menu for sidebar destinations using Material 3 tonal surfaces.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouteQuickActionsSheet(
    route: HealthNavKey,
    onDismiss: () -> Unit,
    onOpenRoute: (HealthNavKey) -> Unit,
    onQuickAddWater: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenFitnessTab: (Int) -> Unit,
    onRefreshInsights: () -> Unit,
    onSyncOrAccount: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val routeAccent = route.themedAccent()
    val routeContainer = route.themedContainer()
    val routeOnContainer = route.themedOnContainer()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    data class QuickAction(val label: String, val icon: ImageVector, val tint: Color, val action: () -> Unit)

    val actions = when (route) {
        HealthNavKey.Medications -> listOf(
            QuickAction("Open Meds", Icons.AutoMirrored.Filled.KeyboardArrowRight, routeAccent) { onOpenRoute(HealthNavKey.Medications) },
            QuickAction("Scan Strip", Icons.Filled.Search, semantics.info, onOpenScanner)
        )
        HealthNavKey.Records -> listOf(
            QuickAction("Open Bills", Icons.AutoMirrored.Filled.KeyboardArrowRight, routeAccent) { onOpenRoute(HealthNavKey.Records) },
            QuickAction("Scan Strip / Receipt", Icons.Filled.Search, colors.primary, onOpenScanner)
        )
        HealthNavKey.AiInsights -> listOf(
            QuickAction("Open Insights", Icons.AutoMirrored.Filled.KeyboardArrowRight, routeAccent) { onOpenRoute(HealthNavKey.AiInsights) },
            QuickAction("Refresh Insights", Icons.Filled.Refresh, semantics.info, onRefreshInsights)
        )
        HealthNavKey.System -> listOf(
            QuickAction("Account & Sync", Icons.AutoMirrored.Filled.KeyboardArrowRight, routeAccent, onSyncOrAccount)
        )
        is HealthNavKey.Fitness -> listOf(
            QuickAction("+250 ml Water", Icons.Filled.Add, semantics.info, onQuickAddWater),
            QuickAction("Steps", Icons.AutoMirrored.Filled.KeyboardArrowRight, colors.primary) { onOpenFitnessTab(1) },
            QuickAction("Sleep", Icons.AutoMirrored.Filled.KeyboardArrowRight, colors.tertiary) { onOpenFitnessTab(3) }
        )
        HealthNavKey.CommandCenter -> listOf(
            QuickAction("+250 ml Water", Icons.Filled.Add, semantics.info, onQuickAddWater),
            QuickAction("Open Fitness", Icons.AutoMirrored.Filled.KeyboardArrowRight, colors.primary) { onOpenFitnessTab(0) }
        )
        HealthNavKey.OtherUtilities -> listOf(
            QuickAction("Open Calculators", Icons.AutoMirrored.Filled.KeyboardArrowRight, routeAccent) { onOpenRoute(HealthNavKey.OtherUtilities) }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .downSingleSheetPadding()
                .padding(horizontal = HealthSpacing.Lg)
                .padding(bottom = HealthSpacing.Xxl)
                .testTag("route_quick_actions_sheet"),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(routeContainer),
                    contentAlignment = Alignment.Center
                ) {
                    HealthNavIcon(
                        destination = route,
                        tint = routeOnContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Text(
                    text = route.label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surfaceContainerLowest.copy(alpha = 0.76f))
            ) {
                actions.forEachIndexed { idx, item ->
                    if (idx > 0) {
                        HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .expressivePress(
                                role = Role.Button,
                                onClick = {
                                    onDismiss()
                                    item.action()
                                }
                            )
                            .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Md)
                            .testTag("quick_action_${route.routeId}_$idx"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = item.tint,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
