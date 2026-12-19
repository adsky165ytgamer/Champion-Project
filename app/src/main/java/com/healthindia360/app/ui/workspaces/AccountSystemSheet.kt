package com.healthindia360.app.ui.workspaces

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.sdui.SduiSource
import com.healthindia360.app.sdui.SduiState
import com.healthindia360.app.sync.SyncMenuUiState
import com.healthindia360.app.sync.SyncStatus
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePress
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.adaptive.DownAuthFeedbackEvent
import com.projectdown.stack.optimizer.AnimationBudget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Authoritative clinical Account & System ModalBottomSheet with full parity:
 * - Real local JSON backup export (`CreateDocument("application/json")`, zero storage permission!)
 *   completely separated from `Refresh Config` (`onRefreshSdui()`)
 * - Displays `cloudCopySizeLabel` (GZIP snapshot size)
 * - Default-on `Haptics` preference toggle wired to `LocalHapticsEnabled`
 * - Confirmed `Reset Medicine Data`, `Clear Cloud Copy`, and `Sign Out` dialogs
 * - Isolated SDUI / Remote Config diagnostics & malformed fallback verifier
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AccountSystemSheet(
    syncState: SyncMenuUiState,
    sduiState: SduiState,
    authFeedback: DownAuthFeedbackEvent?,
    isPullSyncParked: Boolean,
    hapticsEnabled: Boolean,
    @Suppress("UNUSED_PARAMETER") animationBudget: AnimationBudget,
    onDismiss: () -> Unit,
    onSignInClick: () -> Unit,
    onSwitchAccountClick: () -> Unit,
    onSyncNowClick: () -> Unit,
    onClearCloudCopyClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onResetMedicineDataClick: () -> Unit,
    onExportBackupJson: () -> String,
    onAutoSyncToggle: (Boolean) -> Unit,
    onWifiOnlyToggle: (Boolean) -> Unit,
    onFcmNudgeToggle: (Boolean) -> Unit,
    onHapticsToggle: (Boolean) -> Unit,
    onDismissAuthFeedback: () -> Unit,
    onRefreshSdui: () -> Unit,
    onTestMalformedSdui: () -> Unit,
    onOpenHealthHub: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors

    var backupStatus by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmClearCloud by rememberSaveable { mutableStateOf(false) }
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    var confirmResetLocal by rememberSaveable { mutableStateOf(false) }

    val backupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) {
            backupStatus = "Backup canceled."
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val json = onExportBackupJson()
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open destination file.")
                }
            }
            backupStatus = if (result.isSuccess) {
                "Local JSON backup saved."
            } else {
                "Backup failed: ${result.exceptionOrNull()?.localizedMessage ?: "error"}"
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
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
            // Identity header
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
                        text = syncState.accountEmail ?: "Offline-first mode active",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isPullSyncParked) semantics.infoContainer else semantics.positiveContainer
                ) {
                    Text(
                        text = if (isPullSyncParked) "Local-only pull" else "Sync active",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isPullSyncParked) semantics.onInfoContainer else semantics.onPositiveContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (authFeedback != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = colors.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = authFeedback.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onDismissAuthFeedback) { Text("OK") }
                    }
                }
            }

            // 3 Quick Action Tiles: Sync / Backup (real JSON export!) / Health
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                QuickSheetTile(
                    icon = Icons.Outlined.Refresh,
                    label = "Sync",
                    accent = colors.primary,
                    container = colors.primaryContainer,
                    onClick = onSyncNowClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("account_tile_sync")
                )
                QuickSheetTile(
                    icon = Icons.Outlined.CheckCircle,
                    label = "Backup",
                    accent = semantics.positive,
                    container = semantics.positiveContainer,
                    onClick = { backupLauncher.launch("healthindia360-backup.json") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("account_tile_backup")
                )
                QuickSheetTile(
                    icon = Icons.Filled.Favorite,
                    label = "Health",
                    accent = semantics.info,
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

            if (backupStatus != null) {
                Text(
                    text = backupStatus.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = semantics.positive,
                    modifier = Modifier.testTag("account_backup_status")
                )
            }

            // Auth controls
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

            // Sync status & GZIP snapshot size
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(16.dp))
                    .padding(HealthSpacing.Lg),
                verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Cloud sync status", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (syncState.status == SyncStatus.SYNCING) {
                        LoadingIndicator(modifier = Modifier.size(28.dp))
                    } else {
                        Text(syncState.status.name, style = TabularMonoStyle, color = colors.onSurfaceVariant)
                    }
                }
                InfoKvRow("Last synced", syncState.lastSyncedLabel)
                InfoKvRow("Pending changes", "${syncState.pendingChangesCount}")
                InfoKvRow(
                    "Cloud snapshot (GZIP)",
                    syncState.cloudCopySizeLabel ?: "No cloud copy yet",
                    valueTag = "account_cloud_gzip_size"
                )
                if (!syncState.errorMessage.isNullOrBlank()) {
                    Text(
                        text = syncState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error
                    )
                }
            }

            // Preferences (Haptics + Sync toggles)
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
                    title = "Auto push sync",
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
                    title = "Sync nudge alerts",
                    checked = syncState.fcmNudgeEnabled,
                    onCheckedChange = onFcmNudgeToggle
                )
            }

            // Remote Config / SDUI Diagnostics (isolated from Backup!)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(16.dp))
                    .padding(HealthSpacing.Lg),
                verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("Remote Config (SDUI)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (sduiState.diagnostics.source == SduiSource.FALLBACK_AFTER_INVALID) {
                            semantics.cautionContainer
                        } else {
                            colors.surfaceContainerHigh
                        }
                    ) {
                        Text(
                            text = sduiState.diagnostics.source.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (sduiState.diagnostics.source == SduiSource.FALLBACK_AFTER_INVALID) {
                                semantics.onCautionContainer
                            } else {
                                colors.onSurfaceVariant
                            },
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("account_sdui_source_badge")
                        )
                    }
                }
                InfoKvRow("Schema version", "v${sduiState.diagnostics.schemaVersion}")
                InfoKvRow("Fetch status", sduiState.diagnostics.lastFetchStatus)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    OutlinedButton(
                        onClick = onRefreshSdui,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = HealthSpacing.TouchTarget)
                            .testTag("account_refresh_config_button")
                    ) {
                        Text("Refresh Config", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onTestMalformedSdui,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = HealthSpacing.TouchTarget)
                            .testTag("account_sdui_test_fallback_button")
                    ) {
                        Text("Test Fallback", maxLines = 1)
                    }
                }
            }

            // Destructive actions behind confirmation dialogs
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
            title = { Text("Clear cloud snapshot?") },
            text = { Text("Removes your compressed cloud snapshot. Local data on this device stays untouched.") },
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
            text = { Text("You can continue using Health India 360 locally. Cloud push sync pauses until you sign in again.") },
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
}

@Composable
private fun QuickSheetTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    container: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(container)
            .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
            .expressivePress(role = Role.Button, onClick = onClick)
            .padding(HealthSpacing.Md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = accent, modifier = Modifier.size(22.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface,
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
            onCheckedChange = onCheckedChange,
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}
