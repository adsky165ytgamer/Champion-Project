package com.healthindia360.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.sync.SyncMenuUiState
import com.healthindia360.app.sync.SyncStatus
import com.healthindia360.app.ui.theme.HeroShape
import com.healthindia360.app.ui.theme.HeroShapeAlt
import com.projectdown.stack.adaptive.DownAuthFeedbackEvent
import com.projectdown.stack.optimizer.AnimationBudget

@Composable
fun CloudSyncScreen(
    state: SyncMenuUiState,
    authFeedback: DownAuthFeedbackEvent?,
    animationBudget: AnimationBudget = AnimationBudget.FULL,
    onSignInClick: () -> Unit,
    onSwitchAccountClick: () -> Unit,
    onSyncNowClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onClearCloudCopyClick: () -> Unit,
    onAutoSyncToggle: (Boolean) -> Unit,
    onWifiOnlyToggle: (Boolean) -> Unit,
    onFcmNudgeToggle: (Boolean) -> Unit,
    onDismissAuthFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showClearConfirm by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }

    val useMotion = animationBudget != AnimationBudget.NONE
    val isBusy = state.status == SyncStatus.SYNCING

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Explicit Project Down v3 Auth Feedback Banner (zero crash, straight pipeline)
        AnimatedVisibility(
            visible = authFeedback != null,
            enter = if (useMotion) fadeIn(spring()) + scaleIn(initialScale = 0.96f) else fadeIn(tween(0)),
            exit = if (useMotion) fadeOut(tween(120)) + scaleOut(targetScale = 0.96f) else fadeOut(tween(0))
        ) {
            authFeedback?.let { feedback ->
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_feedback_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = feedback.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = feedback.nextStep?.detail
                                    ?: "${feedback.message} (code=${feedback.errorCode})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        IconButton(onClick = onDismissAuthFeedback) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Dismiss",
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
        }

        // Expressive Hero Account & Status Card
        Surface(
            shape = HeroShape,
            color = if (state.isSignedIn) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            tonalElevation = 3.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    AccountAvatarBadge(
                        displayName = state.accountName ?: state.accountEmail,
                        isSignedIn = state.isSignedIn
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (state.isSignedIn) {
                                state.accountName?.takeIf { it.isNotBlank() } ?: "Google Account"
                            } else {
                                "Cloud & Account Sync"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (state.isSignedIn) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                        Text(
                            text = if (state.isSignedIn) {
                                state.accountEmail ?: "Signed in with Credential Manager"
                            } else {
                                "Back up and merge your HealthIndia360 records across devices with Google Sign-In."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = if (state.isSignedIn) {
                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                if (state.isSignedIn) {
                    SyncStatusPill(status = state.status, useMotion = useMotion)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onSyncNowClick,
                            enabled = !isBusy,
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (isBusy) "Syncing..." else "Refresh")
                        }

                        FilledTonalButton(
                            onClick = onSwitchAccountClick,
                            enabled = !isBusy,
                            shape = CircleShape
                        ) {
                            Text("Switch")
                        }
                    }
                } else {
                    Button(
                        onClick = onSignInClick,
                        enabled = !isBusy,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("google_signin_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AccountCircle,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Continue with Google")
                    }
                }
            }
        }

        // Inline Sync Error Banner
        AnimatedVisibility(
            visible = !state.errorMessage.isNullOrBlank(),
            enter = if (useMotion) fadeIn(spring()) else fadeIn(tween(0)),
            exit = if (useMotion) fadeOut(tween(120)) else fadeOut(tween(0))
        ) {
            state.errorMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (state.status == SyncStatus.OFFLINE) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sync_error_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = if (state.status == SyncStatus.OFFLINE) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            }
                        )
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.status == SyncStatus.OFFLINE) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            }
                        )
                    }
                }
            }
        }

        // Sync Telemetry Grid (Tonal Expressive Cards)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SyncMetricCard(
                label = "Last synced",
                value = state.lastSyncedLabel,
                modifier = Modifier
                    .weight(1f)
                    .testTag("sync_last_synced_card")
            )
            SyncMetricCard(
                label = "Pending changes",
                value = state.pendingChangesCount.toString(),
                modifier = Modifier
                    .weight(1f)
                    .testTag("sync_pending_changes_card")
            )
        }

        SyncMetricCard(
            label = "Compressed cloud copy (GZIP)",
            value = state.cloudCopySizeLabel ?: "Not uploaded yet",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sync_cloud_size_card")
        )

        // Preferences Card
        Surface(
            shape = HeroShapeAlt,
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                SyncToggleRow(
                    title = "Auto-sync changes",
                    subtitle = "Push pre-compiled snapshots when records change",
                    checked = state.autoSyncEnabled,
                    enabled = state.isSignedIn,
                    onCheckedChange = onAutoSyncToggle
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SyncToggleRow(
                    title = "Wi-Fi only",
                    subtitle = "Pause cloud uploads on mobile data",
                    checked = state.wifiOnlyEnabled,
                    enabled = state.isSignedIn,
                    onCheckedChange = onWifiOnlyToggle
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SyncToggleRow(
                    title = "FCM wake-up nudge",
                    subtitle = "Pull updates silently when another device syncs",
                    checked = state.fcmNudgeEnabled,
                    enabled = state.isSignedIn,
                    onCheckedChange = onFcmNudgeToggle
                )
            }
        }

        // Account & Cloud Management Actions
        if (state.isSignedIn) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { showClearConfirm = true },
                    enabled = !isBusy,
                    shape = CircleShape,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Clear Cloud", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = { showSignOutConfirm = true },
                    enabled = !isBusy,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Sign Out", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear cloud copy?") },
            text = {
                Text("This removes the compressed cloud snapshot for this account. Your local HealthIndia360 records stay untouched on this device.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        onClearCloudCopyClick()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Clear Cloud")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = { Text("Sign out?") },
            text = {
                Text("Your local health records remain safe on this device. Signing back in with another account keeps every account's sync cursor isolated.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutConfirm = false
                        onSignOutClick()
                    }
                ) {
                    Text("Sign Out")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun AccountAvatarBadge(
    displayName: String?,
    isSignedIn: Boolean
) {
    val initial = displayName?.trim()?.firstOrNull()?.uppercaseChar()?.toString()
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(
                if (isSignedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
            )
    ) {
        if (isSignedIn && initial != null) {
            Text(
                text = initial,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary
            )
        } else {
            Icon(
                imageVector = Icons.Filled.AccountCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(34.dp)
            )
        }
    }
}

@Composable
private fun SyncStatusPill(
    status: SyncStatus,
    useMotion: Boolean
) {
    val spin = if (useMotion && status == SyncStatus.SYNCING) {
        val transition = rememberInfiniteTransition(label = "syncSpin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "syncSpinAngle"
        ).value
    } else {
        0f
    }

    val (label, containerColor, contentColor) = when (status) {
        SyncStatus.IDLE -> Triple(
            "Ready to sync",
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurface
        )
        SyncStatus.SYNCING -> Triple(
            "Syncing records...",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        SyncStatus.SYNCED -> Triple(
            "Up to date",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        SyncStatus.OFFLINE -> Triple(
            "Offline — queued locally",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        SyncStatus.ERROR -> Triple(
            "Sync needs attention",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
    }

    AnimatedContent(
        targetState = Triple(label, containerColor, contentColor),
        transitionSpec = {
            if (useMotion) {
                (fadeIn(spring()) + scaleIn(initialScale = 0.94f)) togetherWith
                    (fadeOut(tween(90)) + scaleOut(targetScale = 0.94f))
            } else {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            }
        },
        label = "syncStatusPill"
    ) { (text, bg, fg) ->
        Surface(
            shape = CircleShape,
            color = bg
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when (status) {
                    SyncStatus.SYNCED -> Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(16.dp)
                    )
                    SyncStatus.SYNCING -> Icon(
                        Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(16.dp).rotate(spin)
                    )
                    SyncStatus.ERROR, SyncStatus.OFFLINE -> Icon(
                        Icons.Filled.Warning,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(16.dp)
                    )
                    SyncStatus.IDLE -> Icon(
                        Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = fg
                )
            }
        }
    }
}

@Composable
private fun SyncMetricCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 1.dp,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SyncToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                }
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                    alpha = if (enabled) 1f else 0.5f
                )
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}
