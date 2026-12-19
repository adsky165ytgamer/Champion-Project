package com.healthindia360.app.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.expressivePress
import com.healthindia360.app.ui.theme.semanticColors

/**
 * Clean Material 3 destination launcher sheet for secondary shortcuts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllAppsLauncherSheet(
    currentKey: HealthNavKey,
    onDismiss: () -> Unit,
    onSelectRoute: (HealthNavKey) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HealthSpacing.Lg)
                .padding(bottom = HealthSpacing.Xxl)
                .testTag("all_apps_sheet"),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Workspaces",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.surfaceContainerHigh)
                        .border(1.dp, colors.outlineVariant, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${HealthNavKey.allLauncherDestinations.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            val rows = HealthNavKey.allLauncherDestinations.chunked(3)
            Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        rowItems.forEach { dest ->
                            val selected = (dest::class == currentKey::class)
                            LauncherGridTile(
                                destination = dest,
                                selected = selected,
                                onClick = {
                                    onDismiss()
                                    onSelectRoute(dest)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("apps_tile_${dest.routeId}")
                            )
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LauncherGridTile(
    destination: HealthNavKey,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val accent = destination.themedAccent()
    val container = destination.themedContainer()
    Column(
        modifier = modifier
            .heightIn(min = 96.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.surfaceContainerHighest else colors.surfaceContainer)
            .border(
                width = 1.dp,
                color = if (selected) accent.copy(alpha = 0.5f) else colors.outlineVariant,
                shape = RoundedCornerShape(16.dp)
            )
            .expressivePress(role = Role.Button, onClick = onClick)
            .padding(HealthSpacing.Md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(container),
            contentAlignment = Alignment.Center
        ) {
            HealthNavIcon(
                destination = destination,
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = destination.shortLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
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
    onSyncOrAccount: () -> Unit,
    onRefreshRemoteConfig: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val routeAccent = route.themedAccent()
    val routeContainer = route.themedContainer()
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
            QuickAction("Account & Sync", Icons.AutoMirrored.Filled.KeyboardArrowRight, routeAccent, onSyncOrAccount),
            QuickAction("Refresh Config", Icons.Filled.Refresh, colors.secondary, onRefreshRemoteConfig)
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
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
                        tint = routeAccent,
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
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(16.dp))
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
