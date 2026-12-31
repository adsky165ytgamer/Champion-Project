package com.healthindia360.app.ui.sections

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import com.healthindia360.app.R
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.reminder.MedicineReminders
import com.healthindia360.app.ui.MedicineUiState
import com.healthindia360.app.ui.MedicineViewModel
import com.healthindia360.app.ui.components.ActionPill
import com.healthindia360.app.ui.components.ScreenAuraHeader
import com.healthindia360.app.ui.theme.HealthHaptics
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.LocalHapticsEnabled
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePress
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.optimizer.AnimationBudget
import com.projectdown.stack.ui.DownAuroraProgressBar
import com.projectdown.stack.ui.auroraMeshBackground
import com.projectdown.stack.ui.downIdleCardColor

private enum class ReminderFilter(val label: String) {
    ALL("All"),
    DUE("Due"),
    TAKEN("Taken"),
    PAUSED("Paused")
}

private enum class ReminderSort(val label: String) {
    TIME("Sort: Time"),
    NAME("Sort: Name")
}

/**
 * Authoritative clinical Medications Section with full audit parity:
 * - `All / Due / Taken / Paused` filter chips + `Sort: Time / Name` toggle
 * - Dedicated **Paused** section so disabled reminders never vanish
 * - Expandable **Show all** toggles
 * - Inline `Taken` / `+15m` / `Undo` actions backed by `MedicineReminders`
 * - Runtime `POST_NOTIFICATIONS` request on Android 13+ when adding/enabling reminders
 * - Extracted [StripScannerSheet] with full OCR metadata & raw text inspector
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MedicationsSection(
    vm: MedicineViewModel,
    state: MedicineUiState,
    animationBudget: AnimationBudget,
    onJumpToBills: () -> Unit,
    bottomContentPadding: Dp = HealthSpacing.Xxl
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val lifecycleOwner = LocalLifecycleOwner.current
    val nowMs by produceState(initialValue = System.currentTimeMillis(), lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(60_000L)
            }
        }
    }

    var filter by rememberSaveable { mutableStateOf(ReminderFilter.ALL) }
    var sortMode by rememberSaveable { mutableStateOf(ReminderSort.TIME) }
    var showScannerSheet by rememberSaveable { mutableStateOf(false) }
    var showEditorSheet by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var draftName by rememberSaveable { mutableStateOf("") }
    var draftDosage by rememberSaveable { mutableStateOf("1 tablet") }
    var draftTime by rememberSaveable { mutableStateOf("08:00") }
    var draftNote by rememberSaveable { mutableStateOf("After food") }
    var draftInitialSlot by remember { mutableStateOf<DoseSlot?>(null) }

    var showAllDue by rememberSaveable { mutableStateOf(true) }
    var showAllTaken by rememberSaveable { mutableStateOf(true) }
    var showAllPaused by rememberSaveable { mutableStateOf(true) }
    var notificationBanner by rememberSaveable { mutableStateOf<String?>(null) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        com.healthindia360.app.supercore.SuperCoreNotifyClient.syncPermissionSnapshot(context)
        notificationBanner = if (granted) {
            null
        } else {
            "Notifications are off — reminders stay visible in-app."
        }
    }

    fun requestNotificationIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !MedicineReminders.canPost(context)) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val sorted = remember(state.reminders, sortMode) {
        when (sortMode) {
            ReminderSort.TIME -> state.reminders.sortedBy { it.time }
            ReminderSort.NAME -> state.reminders.sortedBy { it.medicineName.lowercase() }
        }
    }

    val dueList = remember(sorted) { sorted.filter { it.enabled && !it.takenToday } }
    val takenList = remember(sorted) { sorted.filter { it.enabled && it.takenToday } }
    val pausedList = remember(sorted) { sorted.filter { !it.enabled } }
    val enabledCount = dueList.size + takenList.size
    val adherenceRatio = if (enabledCount > 0) takenList.size.toFloat() / enabledCount.toFloat() else 0f

    fun openAddEditor(
        name: String = "",
        dosage: String = "1 tablet",
        note: String = "After food",
        slot: DoseSlot? = null
    ) {
        editingId = null
        draftName = name
        draftDosage = dosage
        draftTime = slot?.defaultTime24h ?: "08:00"
        draftNote = note
        draftInitialSlot = slot
        showEditorSheet = true
    }

    fun openEditEditor(rem: MedicineReminder) {
        editingId = rem.id
        draftName = rem.medicineName
        draftDosage = rem.dosage
        draftTime = rem.time
        draftNote = rem.scheduleNote
        draftInitialSlot = DoseSlot.fromTime24h(rem.time)
        showEditorSheet = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp),
            contentPadding = PaddingValues(
                start = HealthSpacing.Lg,
                end = HealthSpacing.Lg,
                top = HealthSpacing.Md,
                bottom = maxOf(HealthSpacing.Xxl, bottomContentPadding + 16.dp)
            ),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            item {
                ScreenAuraHeader(
                    title = "Medications",
                    actionLabel = "Scan",
                    actionAccent = semantics.onPositiveContainer,
                    actionContainer = semantics.positiveContainer,
                    actionIconRes = R.drawable.ic_bento_ocr,
                    actionTestTag = "meds_ocr_camera_button",
                    auroraAccentA = semantics.positive,
                    auroraAccentB = colors.primary,
                    auroraAccentC = semantics.info,
                    animationBudget = animationBudget,
                    onActionClick = { showScannerSheet = true }
                )
            }

            if (notificationBanner != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = semantics.cautionContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = notificationBanner.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = semantics.onCautionContainer,
                            modifier = Modifier.padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm)
                        )
                    }
                }
            }

            // Focal adherence summary card with vibrant aurora mesh & multi-stop progress bar
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .auroraMeshBackground(
                            accentA = semantics.positive,
                            accentB = colors.primary,
                            accentC = semantics.info,
                            shape = RoundedCornerShape(24.dp),
                            active = adherenceRatio > 0f,
                            intensity = if (adherenceRatio >= 1f) 0.90f else 0.78f,
                            animationBudget = animationBudget
                        )
                        .padding(HealthSpacing.Lg),
                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Today's adherence",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurfaceVariant
                            )
                            Text(
                                text = if (enabledCount > 0) "${takenList.size}/$enabledCount doses" else "No active doses",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface
                            )
                        }
                        ActionPill(
                            label = "Add dose",
                            accent = colors.onPrimaryContainer,
                            container = colors.primaryContainer,
                            iconVector = Icons.Filled.Add,
                            onClick = { openAddEditor() },
                            modifier = Modifier.testTag("meds_add_reminder_button")
                        )
                    }
                    DownAuroraProgressBar(
                        progress = adherenceRatio,
                        accentA = semantics.positive,
                        accentB = colors.primary,
                        accentC = semantics.info,
                        height = 10.dp,
                        animationBudget = animationBudget,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${dueList.size} due · ${takenList.size} taken · ${pausedList.size} paused",
                            style = TabularMonoStyle,
                            color = colors.onSurfaceVariant
                        )
                        TextButton(
                            onClick = onJumpToBills,
                            modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                        ) {
                            Text(
                                text = "Bills →",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primary
                            )
                        }
                    }
                }
            }

            // Real M3 Expressive Connected Button Group + Sort toggle
            item {
                Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val filters = ReminderFilter.entries
                        filters.forEachIndexed { idx, f ->
                            val count = when (f) {
                                ReminderFilter.ALL -> sorted.size
                                ReminderFilter.DUE -> dueList.size
                                ReminderFilter.TAKEN -> takenList.size
                                ReminderFilter.PAUSED -> pausedList.size
                            }
                            ToggleButton(
                                checked = filter == f,
                                onCheckedChange = { filter = f },
                                colors = ToggleButtonDefaults.tonalToggleButtonColors(),
                                shapes = when (idx) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    filters.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                                modifier = Modifier
                                    .heightIn(min = HealthSpacing.TouchTarget)
                                    .semantics { role = Role.RadioButton }
                                    .testTag("meds_filter_${f.name.lowercase()}")
                            ) {
                                Text("${f.label} ($count)", maxLines = 1)
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            sortMode = if (sortMode == ReminderSort.TIME) ReminderSort.NAME else ReminderSort.TIME
                        },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .heightIn(min = HealthSpacing.TouchTarget)
                            .testTag("meds_sort_toggle")
                    ) {
                        Text(sortMode.label, maxLines = 1)
                    }
                }
            }

            // Due Now section
            if (filter == ReminderFilter.ALL || filter == ReminderFilter.DUE) {
                item {
                    ReminderSectionCard(
                        title = "Due now",
                        items = dueList,
                        expanded = showAllDue,
                        onToggleExpand = { showAllDue = !showAllDue },
                        emptyMessage = if (enabledCount == 0) {
                            "No active reminders yet. Tap Add dose or Scan strip."
                        } else {
                            "All active doses are marked taken today."
                        },
                        sectionTag = "meds_section_due",
                        showAllTag = "meds_show_all_due",
                        nowMs = nowMs,
                        onEdit = ::openEditEditor,
                        onToggleTaken = { vm.toggleReminderTaken(it) },
                        onSnooze15m = { vm.snoozeReminder(it, 15) },
                        onToggleEnabled = { rem ->
                            if (!rem.enabled) requestNotificationIfNeeded()
                            vm.toggleReminder(rem.id)
                        }
                    )
                }
            }

            // Taken Today section
            if ((filter == ReminderFilter.ALL && takenList.isNotEmpty()) || filter == ReminderFilter.TAKEN) {
                item {
                    ReminderSectionCard(
                        title = "Taken today",
                        items = takenList,
                        expanded = showAllTaken,
                        onToggleExpand = { showAllTaken = !showAllTaken },
                        emptyMessage = "No doses marked taken yet today.",
                        sectionTag = "meds_section_taken",
                        showAllTag = "meds_show_all_taken",
                        nowMs = nowMs,
                        onEdit = ::openEditEditor,
                        onToggleTaken = { vm.toggleReminderTaken(it) },
                        onSnooze15m = { vm.snoozeReminder(it, 15) },
                        onToggleEnabled = { rem ->
                            if (!rem.enabled) requestNotificationIfNeeded()
                            vm.toggleReminder(rem.id)
                        }
                    )
                }
            }

            // Paused section
            if ((filter == ReminderFilter.ALL && pausedList.isNotEmpty()) || filter == ReminderFilter.PAUSED) {
                item {
                    ReminderSectionCard(
                        title = "Paused",
                        items = pausedList,
                        expanded = showAllPaused,
                        onToggleExpand = { showAllPaused = !showAllPaused },
                        emptyMessage = "No paused reminders.",
                        sectionTag = "meds_section_paused",
                        showAllTag = "meds_show_all_paused",
                        nowMs = nowMs,
                        onEdit = ::openEditEditor,
                        onToggleTaken = { vm.toggleReminderTaken(it) },
                        onSnooze15m = { vm.snoozeReminder(it, 15) },
                        onToggleEnabled = { rem ->
                            if (!rem.enabled) requestNotificationIfNeeded()
                            vm.toggleReminder(rem.id)
                        }
                    )
                }
            }

            // Daily Schedule Table for quick slot configuration
            item {
                DailyScheduleTableCard(
                    reminders = state.reminders,
                    onAddForSlot = { slot -> openAddEditor(slot = slot) },
                    onEditReminder = ::openEditEditor,
                    onConfigureClick = { openAddEditor() }
                )
            }
        }
    }

    if (showScannerSheet) {
        StripScannerSheet(
            vm = vm,
            state = state,
            onDismiss = { showScannerSheet = false },
            onScheduleFromScan = { medName, dosage, note ->
                showScannerSheet = false
                openAddEditor(name = medName, dosage = dosage, note = note)
            }
        )
    }

    if (showEditorSheet) {
        ReminderConfigurationSheet(
            isEditing = editingId != null,
            initialName = draftName,
            initialDosage = draftDosage,
            initialTime24h = draftTime,
            initialNote = draftNote,
            initialSlot = draftInitialSlot,
            onCreateMultiple = { name, dosage, times24h, note ->
                vm.addRemindersForTimes(name, dosage, times24h, note)
                showEditorSheet = false
                requestNotificationIfNeeded()
            },
            onUpdateSingle = { name, dosage, time24h, note ->
                editingId?.let { id ->
                    vm.updateReminder(id, name, dosage, time24h, note)
                }
                showEditorSheet = false
                requestNotificationIfNeeded()
            },
            onDelete = editingId?.let { id ->
                {
                    vm.removeReminder(id)
                    showEditorSheet = false
                }
            },
            onDismiss = { showEditorSheet = false }
        )
    }
}

@Composable
private fun ReminderSectionCard(
    title: String,
    items: List<MedicineReminder>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    emptyMessage: String,
    sectionTag: String,
    showAllTag: String,
    nowMs: Long,
    onEdit: (MedicineReminder) -> Unit,
    onToggleTaken: (String) -> Unit,
    onSnooze15m: (String) -> Unit,
    onToggleEnabled: (MedicineReminder) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val visibleItems = if (expanded || items.size <= 5) items else items.take(5)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(if (items.isEmpty()) downIdleCardColor() else colors.surfaceContainer)
            .padding(HealthSpacing.Lg)
            .testTag(sectionTag),
        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (items.isEmpty()) colors.onSurfaceVariant else colors.onSurface
            )
            Text(
                text = "${items.size}",
                style = TabularMonoStyle,
                color = colors.onSurfaceVariant
            )
        }

        if (items.isEmpty()) {
            Text(
                text = emptyMessage,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(vertical = HealthSpacing.Xs)
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceContainerLow)
            ) {
                visibleItems.forEachIndexed { idx, rem ->
                    if (idx > 0) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = colors.outlineVariant.copy(alpha = 0.45f)
                        )
                    }
                    ReminderRow(
                        reminder = rem,
                        nowMs = nowMs,
                        onEdit = { onEdit(rem) },
                        onToggleTaken = { onToggleTaken(rem.id) },
                        onSnooze15m = { onSnooze15m(rem.id) },
                        onToggleEnabled = { onToggleEnabled(rem) }
                    )
                }
            }

            if (items.size > 5) {
                TextButton(
                    onClick = onToggleExpand,
                    modifier = Modifier
                        .align(Alignment.End)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag(showAllTag)
                ) {
                    Text(if (expanded) "Show less" else "Show all (${items.size})")
                }
            }
        }
    }
}

@Composable
private fun ReminderRow(
    reminder: MedicineReminder,
    nowMs: Long,
    onEdit: () -> Unit,
    onToggleTaken: () -> Unit,
    onSnooze15m: () -> Unit,
    onToggleEnabled: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val isSnoozed = reminder.enabled && !reminder.takenToday && reminder.snoozedUntilMillis > nowMs
    val snoozeMins = ((reminder.snoozedUntilMillis - nowMs) / 60_000L).coerceAtLeast(1L)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .expressivePress(role = Role.Button, onClick = onEdit)
            .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            IconTile40(
                iconRes = R.drawable.ic_bento_reminder,
                contentDescription = reminder.medicineName,
                tint = when {
                    !reminder.enabled -> colors.onSurfaceVariant
                    reminder.takenToday -> semantics.onPositiveContainer
                    isSnoozed -> semantics.onCautionContainer
                    else -> colors.onPrimaryContainer
                },
                container = when {
                    !reminder.enabled -> colors.surfaceContainerHigh
                    reminder.takenToday -> semantics.positiveContainer
                    isSnoozed -> semantics.cautionContainer
                    else -> colors.primaryContainer
                },
                shape = if (reminder.takenToday) MaterialShapes.Clover4Leaf.toShape() else MaterialShapes.Pill.toShape()
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = reminder.medicineName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (reminder.enabled) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(MedicineReminders.formatTime12h(reminder.time))
                        append(" · ")
                        append(reminder.dosage)
                        if (isSnoozed) append(" · Snoozed ${snoozeMins}m")
                    },
                    style = TabularMonoStyle,
                    color = if (isSnoozed) semantics.caution else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = reminder.enabled,
                onCheckedChange = { checked ->
                    HealthHaptics.toggle(view, hapticsEnabled, checked)
                    onToggleEnabled()
                },
                modifier = Modifier.testTag("reminder_switch_${reminder.id}")
            )
        }

        if (reminder.enabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                if (reminder.takenToday) {
                    ActionPill(
                        label = "Undo",
                        accent = colors.onSurfaceVariant,
                        container = colors.surfaceContainerHigh,
                        outlined = true,
                        onClick = {
                            HealthHaptics.selectionTick(view, hapticsEnabled)
                            onToggleTaken()
                        },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    ActionPill(
                        label = "Taken",
                        accent = semantics.onPositiveContainer,
                        container = semantics.positiveContainer,
                        iconVector = Icons.Filled.Check,
                        onClick = {
                            HealthHaptics.confirm(view, hapticsEnabled)
                            onToggleTaken()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    ActionPill(
                        label = "+15m",
                        accent = semantics.onCautionContainer,
                        container = semantics.cautionContainer,
                        iconVector = Icons.Filled.Refresh,
                        onClick = onSnooze15m,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
