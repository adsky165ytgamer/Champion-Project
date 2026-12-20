package com.healthindia360.app.ui.workspaces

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.reminder.MedicineReminders
import com.healthindia360.app.ui.MedicineUiState
import com.healthindia360.app.ui.MedicineViewModel
import com.healthindia360.app.ui.components.ActionPill
import com.healthindia360.app.ui.components.ScreenAuraHeader
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePress
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.optimizer.AnimationBudget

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
 * Authoritative clinical Medications Workspace with full audit parity:
 * - `All / Due / Taken / Paused` filter chips + `Sort: Time / Name` toggle
 * - Dedicated **Paused** section so disabled reminders never vanish
 * - Expandable **Show all** toggles (zero silent `.take(5)` hiding)
 * - Inline `Taken` / `+15m` / `Undo` actions backed by `MedicineReminders` daily alarms
 * - Runtime `POST_NOTIFICATIONS` request on Android 13+ when adding/enabling reminders
 * - Extracted [StripScannerSheet] with full OCR metadata & raw text inspector
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MedicationsWorkspace(
    vm: MedicineViewModel,
    state: MedicineUiState,
    @Suppress("UNUSED_PARAMETER") animationBudget: AnimationBudget,
    onJumpToBills: () -> Unit
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val nowMs = System.currentTimeMillis()

    var filter by rememberSaveable { mutableStateOf(ReminderFilter.ALL) }
    var sortMode by rememberSaveable { mutableStateOf(ReminderSort.TIME) }
    var showScannerSheet by rememberSaveable { mutableStateOf(false) }
    var showEditorSheet by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var draftName by rememberSaveable { mutableStateOf("") }
    var draftDosage by rememberSaveable { mutableStateOf("") }
    var draftTime by rememberSaveable { mutableStateOf("08:30") }
    var draftNote by rememberSaveable { mutableStateOf("After food") }

    var showAllDue by rememberSaveable { mutableStateOf(true) }
    var showAllTaken by rememberSaveable { mutableStateOf(true) }
    var showAllPaused by rememberSaveable { mutableStateOf(true) }
    var notificationBanner by rememberSaveable { mutableStateOf<String?>(null) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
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

    fun openAddEditor(name: String = "", dosage: String = "1 tablet", note: String = "After food") {
        editingId = null
        draftName = name
        draftDosage = dosage
        draftTime = "08:30"
        draftNote = note
        showEditorSheet = true
    }

    fun openEditEditor(rem: MedicineReminder) {
        editingId = rem.id
        draftName = rem.medicineName
        draftDosage = rem.dosage
        draftTime = rem.time
        draftNote = rem.scheduleNote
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
                bottom = HealthSpacing.Xxl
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

            // Focal adherence summary card
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.surfaceContainer)
                        .border(1.dp, colors.outlineVariant, RoundedCornerShape(20.dp))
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
                    LinearWavyProgressIndicator(
                        progress = { adherenceRatio },
                        color = semantics.positive,
                        trackColor = colors.surfaceContainerHighest,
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

            // Paused section (disabled reminders always stay visible!)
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
        ReminderEditorSheet(
            isEditing = editingId != null,
            medicineName = draftName,
            dosage = draftDosage,
            time = draftTime,
            scheduleNote = draftNote,
            onNameChange = { draftName = it },
            onDosageChange = { draftDosage = it },
            onTimeChange = { draftTime = it },
            onNoteChange = { draftNote = it },
            onSave = {
                requestNotificationIfNeeded()
                val existingId = editingId
                if (existingId != null) {
                    vm.updateReminder(existingId, draftName, draftDosage, draftTime, draftNote)
                } else {
                    vm.addReminder(draftName, draftDosage, draftTime, draftNote)
                }
                showEditorSheet = false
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
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceContainer)
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(20.dp))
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
                color = colors.onSurface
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
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceContainerLow)
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(14.dp))
            ) {
                visibleItems.forEachIndexed { idx, rem ->
                    if (idx > 0) {
                        HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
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
                    reminder.takenToday -> semantics.positive
                    isSnoozed -> semantics.caution
                    else -> colors.primary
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
                        append(reminder.time)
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
                onCheckedChange = { onToggleEnabled() },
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
                        onClick = onToggleTaken,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    ActionPill(
                        label = "Taken",
                        accent = semantics.onPositiveContainer,
                        container = semantics.positiveContainer,
                        iconVector = Icons.Filled.Check,
                        onClick = onToggleTaken,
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReminderEditorSheet(
    isEditing: Boolean,
    medicineName: String,
    dosage: String,
    time: String,
    scheduleNote: String,
    onNameChange: (String) -> Unit,
    onDosageChange: (String) -> Unit,
    onTimeChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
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
                .padding(bottom = HealthSpacing.Xxl)
                .testTag("reminder_editor_sheet"),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isEditing) "Edit reminder" else "New reminder",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Delete reminder",
                            tint = colors.error
                        )
                    }
                }
            }

            OutlinedTextField(
                value = medicineName,
                onValueChange = onNameChange,
                label = { Text("Medicine name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                OutlinedTextField(
                    value = dosage,
                    onValueChange = onDosageChange,
                    label = { Text("Dosage") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = time,
                    onValueChange = onTimeChange,
                    label = { Text("Time (HH:mm)") },
                    singleLine = true,
                    textStyle = TabularMonoStyle.copy(color = colors.onSurface),
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                value = scheduleNote,
                onValueChange = onNoteChange,
                label = { Text("Schedule note") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = onSave,
                enabled = medicineName.isNotBlank(),
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = HealthSpacing.TouchTarget)
                    .testTag("reminder_save_button")
            ) {
                Text(if (isEditing) "Save changes" else "Create daily reminder")
            }
            Spacer(modifier = Modifier.height(HealthSpacing.Xs))
        }
    }
}
