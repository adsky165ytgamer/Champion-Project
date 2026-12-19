package com.healthindia360.app.ui.workspaces

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.sdui.SduiSource
import com.healthindia360.app.sdui.SduiState
import com.healthindia360.app.sync.SyncMenuUiState
import com.healthindia360.app.sync.SyncStatus
import com.healthindia360.app.ui.theme.HealthColors
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePressScale
import com.healthindia360.app.ui.theme.passiveGeminiGlow
import com.projectdown.stack.adaptive.DownAuthFeedbackEvent
import com.projectdown.stack.optimizer.AnimationBudget

/**
 * Zero-white dark Account & System Bottom Sheet.
 * Replaces light account dialogs with a tactile tonal sheet displaying:
 * - Avatar ring & account status pill
 * - 3-tile quick row (Sync / Backup / Diagnostics)
 * - Grouped hairline settings toggles
 * - Explicit Parked Pull Sync (Local-Only) isolation status
 * - Remote Config / SDUI diagnostics + Refresh + Invalid-Payload Fallback verifier
 * - Haptic Google Sign-In / Switch / Clear Cloud / Sign Out actions
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSystemSheet(
    syncState: SyncMenuUiState,
    sduiState: SduiState,
    authFeedback: DownAuthFeedbackEvent?,
    isPullSyncParked: Boolean,
    animationBudget: AnimationBudget,
    onDismiss: () -> Unit,
    onSignInClick: () -> Unit,
    onSwitchAccountClick: () -> Unit,
    onSyncNowClick: () -> Unit,
    onClearCloudCopyClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onAutoSyncToggle: (Boolean) -> Unit,
    onWifiOnlyToggle: (Boolean) -> Unit,
    onFcmNudgeToggle: (Boolean) -> Unit,
    onDismissAuthFeedback: () -> Unit,
    onRefreshSdui: () -> Unit,
    onTestMalformedSdui: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showDiagnostics by rememberSaveable { mutableStateOf(true) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = HealthColors.SurfaceLow,
        contentColor = HealthColors.OnSurface,
        scrimColor = HealthColors.SurfaceLowest.copy(alpha = 0.78f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = HealthSpacing.Lg)
                .padding(bottom = HealthSpacing.Xxl),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            // 1. Account Hero with Avatar Ring & Status Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(HealthColors.SurfaceContainer)
                    .passiveGeminiGlow(
                        isPulsing = syncState.status == SyncStatus.SYNCING,
                        intensity = 0.14f,
                        animationBudget = animationBudget
                    )
                    .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(20.dp))
                    .padding(HealthSpacing.Lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(HealthColors.GlowIceBlue, HealthColors.GlowViolet)
                            )
                        )
                        .padding(2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(HealthColors.SurfaceLowest),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = (syncState.accountName?.takeIf { it.isNotBlank() } ?: "H").take(1).uppercase(),
                            style = MaterialTheme.typography.titleLarge,
                            color = HealthColors.Primary
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (syncState.isSignedIn) {
                            syncState.accountName?.takeIf { it.isNotBlank() } ?: "Account"
                        } else {
                            "Guest"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = HealthColors.OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (syncState.isSignedIn) {
                            syncState.accountEmail?.takeIf { it.isNotBlank() } ?: "Google"
                        } else {
                            "Local-first"
                        },
                        style = TabularMonoStyle,
                        color = HealthColors.OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    StatusBadge(syncState = syncState, isPullSyncParked = isPullSyncParked)
                }
            }

            // 2. Auth / Sync Diagnostic Error Banner
            if (authFeedback != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(HealthColors.ErrorContainer)
                        .border(1.dp, HealthColors.Error.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        .padding(HealthSpacing.Md),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Auth Notice · ${authFeedback.errorCode}",
                            style = MaterialTheme.typography.labelLarge,
                            color = HealthColors.Error
                        )
                        TextButton(onClick = onDismissAuthFeedback) {
                            Text("Dismiss", color = HealthColors.OnErrorContainer)
                        }
                    }
                    Text(
                        text = authFeedback.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = HealthColors.OnErrorContainer
                    )
                }
            } else if (!syncState.errorMessage.isNullOrBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(HealthColors.AmberContainer)
                        .border(1.dp, HealthColors.AmberAccent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        .padding(HealthSpacing.Md),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Sync Diagnostic",
                        style = MaterialTheme.typography.labelLarge,
                        color = HealthColors.AmberAccent
                    )
                    Text(
                        text = syncState.errorMessage,
                        style = TabularMonoStyle,
                        color = HealthColors.OnSurface
                    )
                }
            }

            // 3. 3-Tile Quick Row (Sync / Backup / Diagnostics)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                QuickSystemTile(
                    icon = Icons.Outlined.Refresh,
                    label = if (syncState.status == SyncStatus.SYNCING) "Syncing" else "Push Sync",
                    accent = HealthColors.Primary,
                    container = HealthColors.PrimaryContainer,
                    animationBudget = animationBudget,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (syncState.isSignedIn) onSyncNowClick() else onSignInClick()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("account_tile_sync")
                )
                QuickSystemTile(
                    icon = Icons.Outlined.Settings,
                    label = "RC Refresh",
                    accent = HealthColors.CyanAccent,
                    container = HealthColors.CyanContainer,
                    animationBudget = animationBudget,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRefreshSdui()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("account_tile_rc_refresh")
                )
                QuickSystemTile(
                    icon = Icons.Outlined.Info,
                    label = "Diagnostics",
                    accent = HealthColors.Tertiary,
                    container = HealthColors.TertiaryContainer,
                    animationBudget = animationBudget,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showDiagnostics = !showDiagnostics
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("account_tile_diagnostics")
                )
            }

            // 4. Sync Status & Grouped Hairline Settings
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(HealthColors.SurfaceContainer)
                    .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(18.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(HealthSpacing.Lg),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Last synced",
                            style = MaterialTheme.typography.labelSmall,
                            color = HealthColors.OnSurfaceVariant
                        )
                        Text(
                            text = syncState.lastSyncedLabel,
                            style = TabularMonoStyle,
                            color = HealthColors.OnSurface
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "Pending",
                            style = MaterialTheme.typography.labelSmall,
                            color = HealthColors.OnSurfaceVariant
                        )
                        Text(
                            text = "${syncState.pendingChangesCount}",
                            style = TabularMonoStyle,
                            color = if (syncState.pendingChangesCount > 0) HealthColors.AmberAccent else HealthColors.MintAccent
                        )
                    }
                }
                HorizontalDivider(color = HealthColors.OutlineVariant)
                HairlineToggleRow(
                    title = "Auto Sync",
                    subtitle = "",
                    checked = syncState.autoSyncEnabled,
                    onCheckedChange = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAutoSyncToggle(it)
                    },
                    testTag = "account_toggle_autosync"
                )
                HorizontalDivider(color = HealthColors.OutlineVariant)
                HairlineToggleRow(
                    title = "Wi-Fi Only",
                    subtitle = "",
                    checked = syncState.wifiOnlyEnabled,
                    onCheckedChange = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onWifiOnlyToggle(it)
                    },
                    testTag = "account_toggle_wifi"
                )
                HorizontalDivider(color = HealthColors.OutlineVariant)
                HairlineToggleRow(
                    title = "FCM Nudge",
                    subtitle = "Parked",
                    checked = syncState.fcmNudgeEnabled,
                    onCheckedChange = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onFcmNudgeToggle(it)
                    },
                    testTag = "account_toggle_fcm"
                )
            }

            // 5. SDUI / Remote Config & Parked Pull Sync Diagnostics
            if (showDiagnostics) {
                val diag = sduiState.diagnostics
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(HealthColors.SurfaceLowest)
                        .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(18.dp))
                        .padding(HealthSpacing.Lg),
                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SDUI & Remote Config",
                            style = MaterialTheme.typography.titleSmall,
                            color = HealthColors.OnSurface
                        )
                        val sourceColor = when (diag.source) {
                            SduiSource.REMOTE_CONFIG -> HealthColors.MintAccent
                            SduiSource.LOCAL_COMPILED_DEFAULT -> HealthColors.Primary
                            SduiSource.FALLBACK_AFTER_INVALID -> HealthColors.AmberAccent
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = sourceColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = diag.source.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = sourceColor,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .testTag("account_sdui_source_badge")
                            )
                        }
                    }

                    DiagnosticKvRow("Key", "hi360_command_sdui_v1 (v${diag.schemaVersion})")
                    DiagnosticKvRow("Preset", "${diag.layoutPreset} · ${diag.componentCount} slots")
                    DiagnosticKvRow("Pull Sync", if (isPullSyncParked) "PARKED_LOCAL_ONLY" else "ENABLED")
                    DiagnosticKvRow("Status", diag.lastFetchStatus)
                    if (!diag.fallbackReason.isNullOrBlank()) {
                        DiagnosticKvRow("Fallback Reason", diag.fallbackReason)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        OutlinedButton(
                            onClick = onRefreshSdui,
                            enabled = !sduiState.isFetching,
                            border = androidx.compose.foundation.BorderStroke(1.dp, HealthColors.OutlineVariant),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = HealthColors.CyanAccent),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("account_sdui_refresh_button")
                        ) {
                            if (sduiState.isFetching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = HealthColors.CyanAccent
                                )
                            } else {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Fetch RC", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onTestMalformedSdui()
                            },
                            border = androidx.compose.foundation.BorderStroke(1.dp, HealthColors.OutlineVariant),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = HealthColors.AmberAccent),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("account_sdui_test_fallback_button")
                        ) {
                            Text("Verify Fallback", maxLines = 1)
                        }
                    }
                }
            }

            // 6. Haptic Account Actions
            if (!syncState.isSignedIn) {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSignInClick()
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HealthColors.Primary,
                        contentColor = HealthColors.OnPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("account_signin_google_button")
                ) {
                    Icon(Icons.Outlined.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sign in with Google")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    OutlinedButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSwitchAccountClick()
                        },
                        border = androidx.compose.foundation.BorderStroke(1.dp, HealthColors.OutlineVariant),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = HealthColors.OnSurface),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = HealthSpacing.TouchTarget)
                            .testTag("account_switch_button")
                    ) {
                        Text("Switch Account", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onClearCloudCopyClick()
                        },
                        border = androidx.compose.foundation.BorderStroke(1.dp, HealthColors.OutlineVariant),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = HealthColors.AmberAccent),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = HealthSpacing.TouchTarget)
                            .testTag("account_clear_cloud_button")
                    ) {
                        Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clear Cloud", maxLines = 1)
                    }
                }
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSignOutClick()
                    },
                    border = androidx.compose.foundation.BorderStroke(1.dp, HealthColors.Error.copy(alpha = 0.4f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = HealthColors.Error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("account_signout_button")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sign Out")
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(
    syncState: SyncMenuUiState,
    isPullSyncParked: Boolean
) {
    val label = when {
        syncState.status == SyncStatus.SYNCING -> "Pushing snapshot…"
        syncState.status == SyncStatus.SYNCED -> "Push OK · Pull Parked"
        syncState.status == SyncStatus.OFFLINE -> "Offline Local-First"
        syncState.status == SyncStatus.ERROR -> "Sync Needs Attention"
        isPullSyncParked -> "Local-First · Pull Parked"
        else -> "Ready"
    }
    val color = when (syncState.status) {
        SyncStatus.SYNCED -> HealthColors.MintAccent
        SyncStatus.ERROR -> HealthColors.Error
        SyncStatus.OFFLINE -> HealthColors.AmberAccent
        else -> HealthColors.Primary
    }
    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.14f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = color, modifier = Modifier.size(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickSystemTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    container: Color,
    animationBudget: AnimationBudget,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Column(
        modifier = modifier
            .heightIn(min = 76.dp)
            .expressivePressScale(pressed, animationBudget)
            .clip(RoundedCornerShape(16.dp))
            .background(container)
            .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = HealthSpacing.Md, horizontal = HealthSpacing.Sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = HealthColors.OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HairlineToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = HealthColors.OnSurface)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = TabularMonoStyle, color = HealthColors.OnSurfaceVariant)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = HealthColors.OnPrimary,
                checkedTrackColor = HealthColors.Primary,
                uncheckedThumbColor = HealthColors.OnSurfaceVariant,
                uncheckedTrackColor = HealthColors.SurfaceHigh,
                uncheckedBorderColor = HealthColors.Outline
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun DiagnosticKvRow(key: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = key,
            style = MaterialTheme.typography.bodySmall,
            color = HealthColors.OnSurfaceVariant,
            modifier = Modifier.padding(end = HealthSpacing.Sm)
        )
        Text(
            text = value,
            style = TabularMonoStyle.copy(fontWeight = FontWeight.Medium),
            color = HealthColors.OnSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
