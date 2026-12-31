package com.healthindia360.app.ui.sections

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.supercore.AuthSyncState
import com.healthindia360.app.supercore.BrokerDiagnostic
import com.healthindia360.app.supercore.SuperCoreDataHostState
import com.healthindia360.app.sync.SyncMenuUiState
import com.healthindia360.app.sync.SyncStatus
import com.healthindia360.app.ui.theme.HealthHaptics
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.LocalHapticsEnabled
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePress
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.adaptive.DownAuthFeedbackEvent
import com.projectdown.stack.adaptive.DownEdgeToEdgePolicy.downSingleSheetPadding
import com.projectdown.stack.optimizer.AnimationBudget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Clinical Account & Sync ModalBottomSheet with paired `on*Container` icon & label contrast.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AccountSystemSheet(
    syncState: SyncMenuUiState,
    authFeedback: DownAuthFeedbackEvent?,
    brokerAuthState: AuthSyncState = AuthSyncState.Idle,
    brokerDiagnostic: BrokerDiagnostic? = null,
    hapticsEnabled: Boolean,
    @Suppress("UNUSED_PARAMETER") animationBudget: AnimationBudget,
    onDismiss: () -> Unit,
    onSignInClick: () -> Unit,
    onSwitchAccountClick: () -> Unit,
    onSyncNowClick: () -> Unit,
    onClearCloudCopyClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onResetMedicineDataClick: () -> Unit,
    dataHostState: SuperCoreDataHostState,
    onAutoSyncToggle: (Boolean) -> Unit,
    onWifiOnlyToggle: (Boolean) -> Unit,
    onFcmNudgeToggle: (Boolean) -> Unit,
    onHapticsToggle: (Boolean) -> Unit,
    onDismissAuthFeedback: () -> Unit,
    onDismissBrokerDiagnostic: () -> Unit = {},
    onOpenHealthHub: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors

    var confirmClearCloud by rememberSaveable { mutableStateOf(false) }
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    var confirmResetLocal by rememberSaveable { mutableStateOf(false) }
    var showHomeWidgetsSheet by rememberSaveable { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .downSingleSheetPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = HealthSpacing.Lg)
                .padding(bottom = HealthSpacing.Xxl),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(MaterialShapes.Cookie9Sided.toShape())
                        .background(colors.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AccountCircle,
                        contentDescription = "Account",
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = syncState.accountName ?: if (syncState.isSignedIn) "Signed in" else "Local account",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = syncState.accountEmail ?: "Sign in with Google to sync across devices",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (brokerAuthState is AuthSyncState.Brokering ||
                brokerAuthState is AuthSyncState.ExchangingWithApp
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("account_auth_progress_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        LoadingIndicator(modifier = Modifier.size(22.dp))
                        Text(
                            text = when {
                                brokerAuthState is AuthSyncState.ExchangingWithApp ->
                                    "Completing Firebase sign-in..."
                                brokerDiagnostic?.usedFallback == true ->
                                    "Using Google Sign-In fallback..."
                                else ->
                                    "Opening SuperCore sign-in..."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onPrimaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (brokerDiagnostic != null && (brokerDiagnostic.usedFallback || authFeedback == null)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("account_broker_diagnostic_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = "SuperCore broker diagnostic",
                            tint = colors.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (brokerDiagnostic.usedFallback) {
                                "SuperCore fallback [${brokerDiagnostic.code}]: ${brokerDiagnostic.detail}"
                            } else {
                                "SuperCore [${brokerDiagnostic.code}]: ${brokerDiagnostic.detail}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onDismissBrokerDiagnostic,
                            modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                        ) { Text("OK", color = colors.onSecondaryContainer) }
                    }
                }
            }

            if (authFeedback != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("account_auth_feedback_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = "Authentication feedback",
                            tint = colors.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = authFeedback.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onDismissAuthFeedback,
                            modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                        ) { Text("OK", color = colors.onErrorContainer) }
                    }
                }
            }

            // 3 Quick Action Tiles: Sync / Data / Health (guaranteed container/onContainer contrast)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                QuickSheetTile(
                    icon = Icons.Outlined.Refresh,
                    label = "Sync",
                    onContainer = colors.onPrimaryContainer,
                    container = colors.primaryContainer,
                    onClick = {
                        if (syncState.isSignedIn) onSyncNowClick() else onSignInClick()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("account_tile_sync")
                )
                QuickSheetTile(
                    icon = Icons.Outlined.CheckCircle,
                    label = "Data",
                    onContainer = semantics.onPositiveContainer,
                    container = semantics.positiveContainer,
                    onClick = { dataHostState.openSheet() },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("account_tile_data")
                )
                QuickSheetTile(
                    icon = Icons.Filled.Favorite,
                    label = "Health",
                    onContainer = semantics.onInfoContainer,
                    container = semantics.infoContainer,
                    onClick = {
                        onDismiss()
                        onOpenHealthHub()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("account_tile_health")
                )
            }

            if (dataHostState.statusMessage != null) {
                Text(
                    text = dataHostState.statusMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (dataHostState.isErrorStatus) colors.error else semantics.positive,
                    modifier = Modifier.testTag("account_data_status")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                if (!syncState.isSignedIn) {
                    Button(
                        onClick = onSignInClick,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = HealthSpacing.TouchTarget)
                            .testTag("account_signin_button")
                    ) {
                        Text("Sign in with Google")
                    }
                } else {
                    OutlinedButton(
                        onClick = onSwitchAccountClick,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = HealthSpacing.TouchTarget)
                            .testTag("account_switch_button")
                    ) {
                        Text("Switch account")
                    }
                    OutlinedButton(
                        onClick = { confirmSignOut = true },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .heightIn(min = HealthSpacing.TouchTarget)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ExitToApp,
                            contentDescription = "Sign out",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.size(4.dp))
                        Text("Sign out")
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(16.dp))
                    .padding(HealthSpacing.Lg),
                verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                val syncStatusText = when {
                    !syncState.isSignedIn -> "Local only"
                    syncState.status == SyncStatus.SYNCING -> "Syncing"
                    syncState.status == SyncStatus.SYNCED -> "Synced"
                    syncState.status == SyncStatus.OFFLINE -> "Offline"
                    syncState.status == SyncStatus.ERROR -> "Sync error"
                    else -> "Ready"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Cloud sync", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (syncState.status == SyncStatus.SYNCING) {
                        LoadingIndicator(modifier = Modifier.size(28.dp))
                    } else {
                        Text(
                            text = syncStatusText,
                            style = TabularMonoStyle,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.testTag("account_sync_status_text")
                        )
                    }
                }
                InfoKvRow("Last synced", syncState.lastSyncedLabel)
                InfoKvRow("Pending changes", "${syncState.pendingChangesCount}")
                if (!syncState.errorMessage.isNullOrBlank()) {
                    Text(
                        text = syncState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(16.dp))
            ) {
                SettingToggleRow(
                    title = "Tactile haptics",
                    checked = hapticsEnabled,
                    onCheckedChange = onHapticsToggle,
                    testTag = "account_toggle_haptics"
                )
                HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
                SettingToggleRow(
                    title = "Auto sync",
                    checked = syncState.autoSyncEnabled,
                    onCheckedChange = onAutoSyncToggle
                )
                HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
                SettingToggleRow(
                    title = "Wi-Fi only sync",
                    checked = syncState.wifiOnlyEnabled,
                    onCheckedChange = onWifiOnlyToggle
                )
                HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
                SettingToggleRow(
                    title = "Background sync alerts",
                    checked = syncState.fcmNudgeEnabled,
                    onCheckedChange = onFcmNudgeToggle
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                OutlinedButton(
                    onClick = {
                        com.healthindia360.app.supercore.SuperCoreNotifyClient.openChannelSettings(
                            context,
                            com.healthindia360.app.supercore.SuperCoreNotifyClient.SLUG_MED_REMINDERS
                        )
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("account_notification_channels_button")
                ) {
                    Text("Notification channels", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = {
                        coroutineScope.launch {
                            val (declared, synced) = withContext(Dispatchers.IO) {
                                val d = com.healthindia360.app.supercore.SuperCoreNotifyClient.declareAppChannels(context)
                                val s = com.healthindia360.app.supercore.SuperCoreNotifyClient.syncPermissionSnapshot(context)
                                d to s
                            }
                            dataHostState.setStatus(
                                message = if (declared || synced) {
                                    "SuperCore channels & permissions synced."
                                } else {
                                    "SuperCore Hub not active on this device."
                                },
                                isError = false
                            )
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("account_sync_permissions_button")
                ) {
                    Text("Sync permissions", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            OutlinedButton(
                onClick = { showHomeWidgetsSheet = true },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = HealthSpacing.TouchTarget)
                    .testTag("account_open_widgets_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.size(6.dp))
                Text("Home screen widgets (4)", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                OutlinedButton(
                    onClick = { confirmResetLocal = true },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("account_reset_medicine_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = null,
                        tint = colors.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.size(4.dp))
                    Text("Reset meds", color = colors.error, maxLines = 1)
                }
                OutlinedButton(
                    onClick = { confirmClearCloud = true },
                    enabled = syncState.isSignedIn,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                ) {
                    Text("Clear cloud", maxLines = 1)
                }
            }

            Spacer(modifier = Modifier.height(HealthSpacing.Xs))
        }
    }

    if (confirmResetLocal) {
        AlertDialog(
            onDismissRequest = { confirmResetLocal = false },
            title = { Text("Reset local medicine data?") },
            text = { Text("This clears saved bills, reminders, and cancels all scheduled dose alarms on this device.") },
            confirmButton = {
                Button(onClick = {
                    confirmResetLocal = false
                    onResetMedicineDataClick()
                }) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { confirmResetLocal = false }) { Text("Cancel") }
            }
        )
    }

    if (confirmClearCloud) {
        AlertDialog(
            onDismissRequest = { confirmClearCloud = false },
            title = { Text("Clear cloud data?") },
            text = { Text("Removes your synced cloud copy. Local data on this device stays untouched.") },
            confirmButton = {
                Button(onClick = {
                    confirmClearCloud = false
                    onClearCloudCopyClick()
                }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearCloud = false }) { Text("Cancel") }
            }
        )
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Sign out?") },
            text = { Text("You can continue using Health India 360 locally. Cloud sync pauses until you sign in again.") },
            confirmButton = {
                Button(onClick = {
                    confirmSignOut = false
                    onSignOutClick()
                }) { Text("Sign out") }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") }
            }
        )
    }

    if (showHomeWidgetsSheet) {
        com.healthindia360.app.widget.HomeScreenWidgetsSheet(
            onDismiss = { showHomeWidgetsSheet = false }
        )
    }
}

@Composable
private fun QuickSheetTile(
    icon: ImageVector,
    label: String,
    onContainer: Color,
    container: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(container)
            .border(1.dp, onContainer.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
            .expressivePress(role = Role.Button, onClick = onClick)
            .padding(HealthSpacing.Md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = onContainer, modifier = Modifier.size(22.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = onContainer,
            maxLines = 1
        )
    }
}

@Composable
private fun InfoKvRow(label: String, value: String, valueTag: String? = null) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Text(
            text = value,
            style = TabularMonoStyle,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (valueTag != null) Modifier.testTag(valueTag) else Modifier
        )
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = HealthSpacing.Lg, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = { next ->
                HealthHaptics.toggle(view, hapticsEnabled || next, next)
                onCheckedChange(next)
            },
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}
