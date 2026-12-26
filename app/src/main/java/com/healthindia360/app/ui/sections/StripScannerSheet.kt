package com.healthindia360.app.ui.sections

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.data.MedicineStripParser
import com.healthindia360.app.ui.MedicineUiState
import com.healthindia360.app.ui.MedicineViewModel
import com.healthindia360.app.ui.theme.HealthHaptics
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.LocalHapticsEnabled
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePress
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.adaptive.DownEdgeToEdgePolicy.downSingleSheetPadding
import java.util.Locale

/**
 * Extracted Medicine Strip Scanner sheet backed by Gemini Vision, single-owner sheet insets,
 * and strong tactile haptics.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StripScannerSheet(
    vm: MedicineViewModel,
    state: MedicineUiState,
    onDismiss: () -> Unit,
    onScheduleFromScan: (medicineName: String, dosage: String, scheduleNote: String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val ocr = state.ocrResult
    var rawDraft by rememberSaveable(ocr.rawText) { mutableStateOf(ocr.rawText) }
    var showRawText by rememberSaveable { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        vm.handleCapturedBitmap(bitmap)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        vm.handlePickedImage(uri)
    }

    val isSampleSource = ocr.sourceLabel.contains("sample", ignoreCase = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .downSingleSheetPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = HealthSpacing.Lg)
                .padding(bottom = HealthSpacing.Xxl)
                .testTag("strip_scanner_sheet"),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Scan medicine strip",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSampleSource) semantics.cautionContainer else semantics.positiveContainer
                ) {
                    Text(
                        text = if (isSampleSource) "Sample preset" else ocr.sourceLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSampleSource) semantics.onCautionContainer else semantics.onPositiveContainer,
                        maxLines = 1,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .testTag("ocr_source_badge")
                    )
                }
            }

            Text(
                text = state.ocrStatusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.testTag("ocr_status_message")
            )

            if (state.isScanningOcr) {
                LinearWavyProgressIndicator(
                    color = colors.primary,
                    trackColor = colors.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ocr_scanning_progress")
                )
            }

            if (state.ocrErrorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = state.ocrErrorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onErrorContainer,
                        modifier = Modifier.padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                Button(
                    onClick = {
                        HealthHaptics.selectionTick(view, hapticsEnabled)
                        cameraLauncher.launch(null)
                    },
                    enabled = !state.isScanningOcr,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("scanner_camera_button")
                ) {
                    Text("Camera", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        HealthHaptics.selectionTick(view, hapticsEnabled)
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !state.isScanningOcr,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("scanner_gallery_button")
                ) {
                    Text("Gallery", maxLines = 1)
                }
            }

            state.ocrPreviewBitmap?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Captured medicine strip preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, colors.outlineVariant, RoundedCornerShape(16.dp))
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)) {
                Text(
                    text = "Sample presets",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    MedicineStripParser.sampleStrips.forEachIndexed { idx, sample ->
                        val selected = ocr.medicineName == sample.medicineName && isSampleSource
                        FilterChip(
                            selected = selected,
                            onClick = {
                                HealthHaptics.selectionTick(view, hapticsEnabled)
                                vm.loadSampleStrip(idx)
                            },
                            label = { Text(sample.medicineName, maxLines = 1) },
                            modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                        )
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ocr.medicineName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface
                        )
                        Text(
                            text = ocr.strength,
                            style = TabularMonoStyle,
                            color = colors.primary
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = if (ocr.mrpInr > 0.0) {
                                "MRP ₹${String.format(Locale.US, "%.2f", ocr.mrpInr)}"
                            } else {
                                "MRP —"
                            },
                            style = TabularMonoStyle,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Text(
                            text = "EXP ${ocr.expiryDate}",
                            style = TabularMonoStyle,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)

                DetailLine(label = "Composition", value = ocr.composition)
                DetailLine(label = "Manufacturer", value = ocr.manufacturer, testTag = "ocr_manufacturer")
                DetailLine(label = "Usage guidance", value = ocr.usageNote, testTag = "ocr_usage_note")
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .expressivePress(role = Role.Button, onClick = { showRawText = !showRawText })
                        .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Sm)
                        .testTag("ocr_raw_text_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Raw text inspector & parser",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface
                    )
                    Icon(
                        imageVector = if (showRawText) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = if (showRawText) "Collapse raw text" else "Expand raw text",
                        tint = colors.onSurfaceVariant
                    )
                }

                AnimatedVisibility(visible = showRawText) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HealthSpacing.Lg)
                            .padding(bottom = HealthSpacing.Lg),
                        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        OutlinedTextField(
                            value = rawDraft,
                            onValueChange = { rawDraft = it },
                            label = { Text("Strip text") },
                            minLines = 3,
                            maxLines = 6,
                            textStyle = TabularMonoStyle.copy(color = colors.onSurface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ocr_raw_text_field")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            OutlinedButton(
                                onClick = {
                                    HealthHaptics.confirm(view, hapticsEnabled)
                                    vm.parseStripText(rawDraft)
                                },
                                modifier = Modifier
                                    .heightIn(min = HealthSpacing.TouchTarget)
                                    .testTag("ocr_parse_text_button")
                            ) {
                                Text("Parse text")
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    HealthHaptics.confirm(view, hapticsEnabled)
                    onScheduleFromScan(
                        ocr.medicineName,
                        ocr.strength,
                        ocr.usageNote
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = HealthSpacing.TouchTarget)
                    .testTag("ocr_schedule_dose_button")
            ) {
                Text("Schedule daily dose")
            }

            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .heightIn(min = HealthSpacing.TouchTarget)
            ) {
                Text("Close")
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String, testTag: String? = null) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
            overflow = TextOverflow.Ellipsis,
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}
