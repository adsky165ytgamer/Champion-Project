package com.healthindia360.app.ui.workspaces

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.ui.res.painterResource
import com.healthindia360.app.R
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.data.MedicineStripParser
import com.healthindia360.app.ui.MedicineUiState
import com.healthindia360.app.ui.MedicineViewModel
import com.healthindia360.app.ui.theme.HealthColors
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.HeroShape
import com.healthindia360.app.ui.theme.KpiNumericStyle
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePressScale
import com.healthindia360.app.ui.theme.passiveGeminiGlow
import com.projectdown.stack.optimizer.AnimationBudget
import java.util.Locale

private enum class ReminderFilter(val label: String) {
    ALL("All"),
    DUE("Due"),
    TAKEN("Taken"),
    ACTIVE("Active")
}

/**
 * Rebuilt Zero-White Dark M3 Expressive Medications & OCR Workspace.
 * Combines strip capture/parsing, structured prescription preview, filter/sort adherence
 * timeline, and a scrollable dark time-picker modal sheet for new dose reminders.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MedicationsWorkspace(
    vm: MedicineViewModel,
    state: MedicineUiState,
    animationBudget: AnimationBudget,
    onJumpToBills: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var selectedFilter by rememberSaveable { mutableStateOf(ReminderFilter.ALL) }
    var sortByTime by rememberSaveable { mutableStateOf(true) }
    var showRawParser by rememberSaveable { mutableStateOf(false) }
    var rawStripInput by rememberSaveable { mutableStateOf("") }
    var showTimePickerSheet by rememberSaveable { mutableStateOf(false) }
    var prefillMedicineName by rememberSaveable { mutableStateOf("") }
    var prefillDosage by rememberSaveable { mutableStateOf("1 tablet") }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        vm.handleCapturedBitmap(bitmap)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        vm.handlePickedImage(uri != null)
    }

    val filteredReminders = remember(state.reminders, selectedFilter, sortByTime) {
        val base = when (selectedFilter) {
            ReminderFilter.ALL -> state.reminders
            ReminderFilter.DUE -> state.reminders.filter { it.enabled && !it.takenToday }
            ReminderFilter.TAKEN -> state.reminders.filter { it.takenToday }
            ReminderFilter.ACTIVE -> state.reminders.filter { it.enabled }
        }
        if (sortByTime) base.sortedBy { it.time } else base.sortedBy { it.medicineName.lowercase(Locale.ROOT) }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(HealthColors.Background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(
                horizontal = HealthSpacing.Lg,
                vertical = HealthSpacing.Md
            ),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            // 1. OCR Strip Scanner Card
            item(key = "ocr_scanner_hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(HeroShape)
                        .background(HealthColors.SurfaceLow)
                        .passiveGeminiGlow(
                            isPulsing = false,
                            intensity = 0.14f,
                            animationBudget = animationBudget,
                            accentA = HealthColors.MintAccent,
                            accentB = HealthColors.GlowIceBlue,
                            accentC = HealthColors.GlowCyan
                        )
                        .border(1.dp, HealthColors.OutlineVariant, HeroShape)
                        .padding(HealthSpacing.Lg),
                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconTile40(
                            iconRes = R.drawable.ic_bento_ocr,
                            contentDescription = "OCR Scan",
                            tint = HealthColors.MintAccent,
                            container = HealthColors.MintContainer
                        )
                        Text(
                            text = "OCR Scan",
                            style = MaterialTheme.typography.titleMedium,
                            color = HealthColors.OnSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                        Surface(
                            shape = CircleShape,
                            color = HealthColors.SurfaceHighest
                        ) {
                            Text(
                                text = "Local",
                                style = TabularMonoStyle,
                                color = HealthColors.MintAccent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Primary Capture Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        val camInteraction = remember { MutableInteractionSource() }
                        val camPressed by camInteraction.collectIsPressedAsState()
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                cameraLauncher.launch(null)
                            },
                            interactionSource = camInteraction,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HealthColors.PrimaryContainer,
                                contentColor = HealthColors.Primary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .expressivePressScale(camPressed, animationBudget)
                                .testTag("meds_ocr_camera_button")
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_bento_ocr),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Camera", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        val galInteraction = remember { MutableInteractionSource() }
                        val galPressed by galInteraction.collectIsPressedAsState()
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            interactionSource = galInteraction,
                            shape = RoundedCornerShape(14.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, HealthColors.OutlineVariant),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = HealthColors.SurfaceContainer,
                                contentColor = HealthColors.OnSurface
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .expressivePressScale(galPressed, animationBudget)
                                .testTag("meds_ocr_gallery_button")
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_bento_home),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Gallery", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    // Sample Strips & Raw Text Toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        MedicineStripParser.sampleStrips.forEachIndexed { idx, sample ->
                            FilterChip(
                                selected = state.ocrResult.medicineName == sample.medicineName,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    vm.loadSampleStrip(idx)
                                },
                                label = {
                                    Text(
                                        text = sample.medicineName.substringBefore(" "),
                                        maxLines = 1
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = HealthColors.SurfaceContainer,
                                    selectedContainerColor = HealthColors.MintContainer,
                                    labelColor = HealthColors.OnSurfaceVariant,
                                    selectedLabelColor = HealthColors.MintAccent
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = state.ocrResult.medicineName == sample.medicineName,
                                    borderColor = HealthColors.OutlineVariant,
                                    selectedBorderColor = HealthColors.MintAccent.copy(alpha = 0.4f)
                                ),
                                modifier = Modifier
                                    .heightIn(min = HealthSpacing.TouchTarget)
                                    .testTag("meds_sample_strip_$idx")
                            )
                        }
                        FilterChip(
                            selected = showRawParser,
                            onClick = { showRawParser = !showRawParser },
                            label = { Text("Paste Text") },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = HealthColors.SurfaceContainer,
                                selectedContainerColor = HealthColors.SecondaryContainer,
                                labelColor = HealthColors.OnSurfaceVariant,
                                selectedLabelColor = HealthColors.Secondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = showRawParser,
                                borderColor = HealthColors.OutlineVariant,
                                selectedBorderColor = HealthColors.Secondary.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("meds_toggle_raw_parser")
                        )
                    }

                    AnimatedVisibility(visible = showRawParser, enter = fadeIn(), exit = fadeOut()) {
                        Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                            OutlinedTextField(
                                value = rawStripInput,
                                onValueChange = { rawStripInput = it },
                                label = { Text("Paste medicine strip text") },
                                placeholder = { Text("e.g., Dolo 650mg Paracetamol Exp 11/2027") },
                                singleLine = false,
                                maxLines = 3,
                                colors = darkTextFieldColors(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("meds_raw_text_input")
                            )
                            Button(
                                onClick = {
                                    vm.parseStripText(rawStripInput)
                                    showRawParser = false
                                },
                                enabled = rawStripInput.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = HealthColors.PrimaryContainer,
                                    contentColor = HealthColors.Primary
                                ),
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .heightIn(min = HealthSpacing.TouchTarget)
                                    .testTag("meds_parse_text_button")
                            ) {
                                Text("Parse Strip")
                            }
                        }
                    }
                }
            }

            // 2. Parsed Prescription Card
            item(key = "parsed_prescription_card") {
                val parsed = state.ocrResult
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(HealthColors.SurfaceContainer)
                        .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(20.dp))
                        .padding(HealthSpacing.Lg),
                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = parsed.sourceLabel.uppercase(Locale.ROOT),
                                style = MaterialTheme.typography.labelSmall,
                                color = HealthColors.MintAccent
                            )
                            Text(
                                text = parsed.medicineName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = HealthColors.OnSurface
                            )
                            Text(
                                text = parsed.composition,
                                style = MaterialTheme.typography.bodySmall,
                                color = HealthColors.OnSurfaceVariant
                            )
                        }
                        if (state.ocrPreviewBitmap != null) {
                            Image(
                                bitmap = state.ocrPreviewBitmap.asImageBitmap(),
                                contentDescription = "Captured medicine strip preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(12.dp))
                            )
                        } else {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = HealthColors.SurfaceHigh
                            ) {
                                Text(
                                    text = parsed.strength,
                                    style = TabularMonoStyle,
                                    color = HealthColors.Primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
                    ) {
                        MetadataPill(label = "Maker", value = parsed.manufacturer, modifier = Modifier.weight(1f))
                        MetadataPill(label = "Expiry", value = parsed.expiryDate, modifier = Modifier.weight(1f))
                        MetadataPill(
                            label = "MRP",
                            value = String.format(Locale("en", "IN"), "₹%.0f", parsed.mrpInr),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text(
                        text = parsed.usageNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = HealthColors.AmberAccent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(HealthColors.AmberContainer.copy(alpha = 0.7f))
                            .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                prefillMedicineName = parsed.medicineName
                                prefillDosage = if (parsed.strength.isNotBlank()) "1 unit (${parsed.strength})" else "1 tablet"
                                showTimePickerSheet = true
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HealthColors.MintContainer,
                                contentColor = HealthColors.MintAccent
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("meds_add_reminder_from_ocr")
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_bento_reminder),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Schedule Dose", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onJumpToBills()
                            },
                            border = androidx.compose.foundation.BorderStroke(1.dp, HealthColors.OutlineVariant),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = HealthColors.AmberAccent),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("meds_jump_to_bills")
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_bento_bill),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Bills")
                        }
                    }
                }
            }

            // 3. Adherence Header + Filter/Sort Chips
            item(key = "adherence_header") {
                Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Adherence Timeline",
                                style = MaterialTheme.typography.titleMedium,
                                color = HealthColors.OnSurface
                            )
                            Text(
                                text = "${state.takenTodayCount}/${state.activeReminderCount} taken today",
                                style = KpiNumericStyle.copy(
                                    fontSize = MaterialTheme.typography.bodySmall.fontSize,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = HealthColors.OnSurfaceVariant
                            )
                        }
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                prefillMedicineName = ""
                                prefillDosage = "1 tablet"
                                showTimePickerSheet = true
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HealthColors.PrimaryContainer,
                                contentColor = HealthColors.Primary
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("meds_add_reminder_fab")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add Dose")
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        ReminderFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = selectedFilter == filter,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedFilter = filter
                                },
                                label = { Text(filter.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = HealthColors.SurfaceLow,
                                    selectedContainerColor = HealthColors.PrimaryContainer,
                                    labelColor = HealthColors.OnSurfaceVariant,
                                    selectedLabelColor = HealthColors.Primary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selectedFilter == filter,
                                    borderColor = HealthColors.OutlineVariant,
                                    selectedBorderColor = HealthColors.Primary.copy(alpha = 0.4f)
                                ),
                                modifier = Modifier
                                    .heightIn(min = HealthSpacing.TouchTarget)
                                    .testTag("meds_filter_${filter.name.lowercase(Locale.ROOT)}")
                            )
                        }
                        FilterChip(
                            selected = !sortByTime,
                            onClick = { sortByTime = !sortByTime },
                            label = { Text(if (sortByTime) "Sort: Time" else "Sort: Name") },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = HealthColors.SurfaceLow,
                                selectedContainerColor = HealthColors.TertiaryContainer,
                                labelColor = HealthColors.OnSurfaceVariant,
                                selectedLabelColor = HealthColors.Tertiary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = !sortByTime,
                                borderColor = HealthColors.OutlineVariant,
                                selectedBorderColor = HealthColors.Tertiary.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("meds_sort_toggle")
                        )
                    }
                }
            }

            // 4. Reminder Cards
            if (filteredReminders.isEmpty()) {
                item(key = "empty_reminders") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = HealthColors.SurfaceLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(16.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(HealthSpacing.Lg),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
                        ) {
                            IconTile40(
                                iconRes = R.drawable.ic_bento_reminder,
                                contentDescription = "No doses",
                                tint = HealthColors.OnSurfaceVariant,
                                container = HealthColors.SurfaceHigh
                            )
                            Text(
                                text = "No doses",
                                style = MaterialTheme.typography.titleSmall,
                                color = HealthColors.OnSurface
                            )
                        }
                    }
                }
            } else {
                items(items = filteredReminders, key = { it.id }) { reminder ->
                    ReminderTimelineRow(
                        reminder = reminder,
                        animationBudget = animationBudget,
                        onToggleTaken = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            vm.toggleReminderTaken(reminder.id)
                        },
                        onToggleEnabled = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            vm.toggleReminder(reminder.id)
                        },
                        onDelete = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            vm.removeReminder(reminder.id)
                        }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(92.dp)) }
        }
    }

    if (showTimePickerSheet) {
        AddReminderTimePickerSheet(
            initialMedicine = prefillMedicineName,
            initialDosage = prefillDosage,
            onDismiss = { showTimePickerSheet = false },
            onSave = { name, dosage, time, note ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                vm.addReminder(name, dosage, time, note)
                showTimePickerSheet = false
            }
        )
    }
}

@Composable
private fun MetadataPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(HealthColors.SurfaceLow)
            .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(12.dp))
            .padding(horizontal = HealthSpacing.Sm, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = HealthColors.OnSurfaceVariant
        )
        Text(
            text = value,
            style = TabularMonoStyle,
            color = HealthColors.OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReminderTimelineRow(
    reminder: MedicineReminder,
    animationBudget: AnimationBudget,
    onToggleTaken: () -> Unit,
    onToggleEnabled: () -> Unit,
    onDelete: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val accent = if (reminder.takenToday) HealthColors.MintAccent else HealthColors.Primary
    val accentBg = if (reminder.takenToday) HealthColors.MintContainer else HealthColors.PrimaryContainer

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .expressivePressScale(pressed, animationBudget)
            .clip(RoundedCornerShape(18.dp))
            .background(HealthColors.SurfaceContainer)
            .border(
                width = 1.dp,
                color = if (reminder.takenToday) HealthColors.MintAccent.copy(alpha = 0.28f) else HealthColors.OutlineVariant,
                shape = RoundedCornerShape(18.dp)
            )
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onToggleTaken,
                onLongClick = onToggleEnabled
            )
            .padding(HealthSpacing.Lg)
            .testTag("reminder_row_${reminder.id}"),
        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accentBg
            ) {
                Text(
                    text = reminder.time,
                    style = TabularMonoStyle.copy(fontWeight = FontWeight.Bold),
                    color = accent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = reminder.medicineName,
                    style = MaterialTheme.typography.titleSmall,
                    color = HealthColors.OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${reminder.dosage} · ${reminder.scheduleNote}",
                    style = MaterialTheme.typography.bodySmall,
                    color = HealthColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = reminder.enabled,
                onCheckedChange = { onToggleEnabled() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = HealthColors.OnPrimary,
                    checkedTrackColor = HealthColors.Primary,
                    uncheckedThumbColor = HealthColors.OnSurfaceVariant,
                    uncheckedTrackColor = HealthColors.SurfaceHigh,
                    uncheckedBorderColor = HealthColors.Outline
                ),
                modifier = Modifier.testTag("reminder_switch_${reminder.id}")
            )
        }
        HorizontalDivider(color = HealthColors.OutlineVariant.copy(alpha = 0.7f))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onToggleTaken,
                shape = CircleShape,
                color = accentBg,
                modifier = Modifier
                    .heightIn(min = HealthSpacing.TouchTarget)
                    .testTag("reminder_take_${reminder.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (reminder.takenToday) "Taken Today" else "Mark Taken",
                        style = MaterialTheme.typography.labelLarge,
                        color = accent
                    )
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("reminder_delete_${reminder.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = "Delete reminder",
                    tint = HealthColors.Error
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddReminderTimePickerSheet(
    initialMedicine: String,
    initialDosage: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var medicineName by rememberSaveable { mutableStateOf(initialMedicine) }
    var dosage by rememberSaveable { mutableStateOf(initialDosage) }
    var scheduleNote by rememberSaveable { mutableStateOf("After food") }
    var selectedHour by rememberSaveable { mutableIntStateOf(8) }
    var selectedMinute by rememberSaveable { mutableIntStateOf(30) }

    val hours = remember { (0..23).toList() }
    val minutes = remember { listOf(0, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55) }
    val formattedTime = remember(selectedHour, selectedMinute) {
        String.format(Locale.US, "%02d:%02d", selectedHour, selectedMinute)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = HealthColors.SurfaceLow,
        contentColor = HealthColors.OnSurface,
        scrimColor = HealthColors.SurfaceLowest.copy(alpha = 0.72f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HealthSpacing.Lg)
                .padding(bottom = HealthSpacing.Xxl),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Schedule Medication",
                    style = MaterialTheme.typography.titleLarge,
                    color = HealthColors.OnSurface
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = HealthColors.PrimaryContainer
                ) {
                    Text(
                        text = formattedTime,
                        style = TabularMonoStyle.copy(fontWeight = FontWeight.Bold),
                        color = HealthColors.Primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            // Expressive dark scrollable time wheel columns
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(HealthColors.SurfaceContainer)
                    .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(16.dp))
                    .padding(HealthSpacing.Sm),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                ScrollWheelColumn(
                    label = "HOUR",
                    values = hours,
                    selected = selectedHour,
                    onSelect = { selectedHour = it },
                    modifier = Modifier.weight(1f)
                )
                ScrollWheelColumn(
                    label = "MIN",
                    values = minutes,
                    selected = selectedMinute,
                    onSelect = { selectedMinute = it },
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = medicineName,
                onValueChange = { medicineName = it },
                label = { Text("Medicine name") },
                singleLine = true,
                colors = darkTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sheet_medicine_name_input")
            )
            Row(horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                OutlinedTextField(
                    value = dosage,
                    onValueChange = { dosage = it },
                    label = { Text("Dosage") },
                    singleLine = true,
                    colors = darkTextFieldColors(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sheet_medicine_dosage_input")
                )
                OutlinedTextField(
                    value = scheduleNote,
                    onValueChange = { scheduleNote = it },
                    label = { Text("Note") },
                    singleLine = true,
                    colors = darkTextFieldColors(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("sheet_medicine_note_input")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                ) {
                    Text("Cancel", color = HealthColors.OnSurfaceVariant)
                }
                Button(
                    onClick = { onSave(medicineName, dosage, formattedTime, scheduleNote) },
                    enabled = medicineName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HealthColors.Primary,
                        contentColor = HealthColors.OnPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("sheet_save_reminder_button")
                ) {
                    Text("Save Dose")
                }
            }
        }
    }
}

@Composable
private fun ScrollWheelColumn(
    label: String,
    values: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = values.indexOf(selected).coerceAtLeast(0)
    )
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = HealthColors.OnSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            items(values) { value ->
                val isSelected = value == selected
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) HealthColors.PrimaryContainer else Color.Transparent)
                        .clickable { onSelect(value) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = String.format(Locale.US, "%02d", value),
                        style = TabularMonoStyle.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isSelected) HealthColors.Primary else HealthColors.OnSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
internal fun darkTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = HealthColors.Primary,
    unfocusedBorderColor = HealthColors.OutlineVariant,
    focusedTextColor = HealthColors.OnSurface,
    unfocusedTextColor = HealthColors.OnSurface,
    focusedLabelColor = HealthColors.Primary,
    unfocusedLabelColor = HealthColors.OnSurfaceVariant,
    focusedPlaceholderColor = HealthColors.OnSurfaceVariant,
    unfocusedPlaceholderColor = HealthColors.OnSurfaceVariant,
    cursorColor = HealthColors.Primary,
    focusedContainerColor = HealthColors.SurfaceContainer,
    unfocusedContainerColor = HealthColors.SurfaceContainer
)
