@file:kotlin.OptIn(ExperimentalMaterial3Api::class)

package com.healthindia360.app.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.healthindia360.app.R
import com.healthindia360.app.ui.theme.LocalBentoColors
import java.util.concurrent.Executors

fun launchNearbyPharmacy(context: Context) {
    val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=pharmacy")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(geoIntent)
    } catch (_: ActivityNotFoundException) {
        val webIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.google.com/maps/search/?api=1&query=pharmacy")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(webIntent) }
    }
}

@Composable
fun MedicineOcrSheet(
    state: MedicineUiState,
    onDismiss: () -> Unit,
    onSampleStrip: () -> Unit,
    onOcrTextDetected: (String) -> Unit,
    onDraftChange: (name: String, dosage: String, expiry: String) -> Unit,
    onSaveMedicine: (name: String, dosage: String, expiry: String, addReminder: Boolean, slot: DoseSlot) -> Unit,
    onDeleteScan: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val bento = LocalBentoColors.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var liveScanActive by remember { mutableStateOf(true) }
    var addDailyReminder by remember { mutableStateOf(true) }
    var selectedSlot by remember { mutableStateOf(DoseSlot.MORNING) }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SheetHeaderRow(
                iconRes = R.drawable.ic_bento_ocr,
                title = "OCR Strip & Prescription Scanner",
                subtitle = "On-device ML Kit text extraction with instant strip demo",
                accent = bento.medicineAccent,
                container = bento.medicineContainer,
                onContainer = bento.onMedicineContainer
            )

            // KPI summary banner
            Card(
                colors = CardDefaults.cardColors(containerColor = bento.medicineContainer),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "${state.scannedMedicines.size} Saved Medicines",
                            style = MaterialTheme.typography.titleLarge,
                            color = bento.onMedicineContainer
                        )
                        Text(
                            if (state.scanDraft.name.isNotBlank()) "Draft ready: ${state.scanDraft.name}"
                            else "Point camera at medicine strip or tap Sample Strip Demo",
                            style = MaterialTheme.typography.bodyMedium,
                            color = bento.onMedicineContainer.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSampleStrip()
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("ocr_sample_strip_button")
                    ) {
                        Text("Sample Strip Demo", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // CameraX + ML Kit Text Recognition Viewfinder
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(188.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .border(
                        width = 1.5.dp,
                        color = bento.medicineAccent.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(22.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (hasCameraPermission && cameraError == null) {
                    CameraOcrPreview(
                        isScanning = liveScanActive,
                        onTextRecognized = onOcrTextDetected,
                        onCameraError = { cameraError = it },
                        modifier = Modifier.fillMaxSize()
                    )
                    // Crisp viewfinder corner tag
                    Surface(
                        color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f),
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                    ) {
                        Text(
                            if (liveScanActive) "ML Kit OCR Live" else "Scan Paused",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_bento_ocr),
                            contentDescription = null,
                            tint = bento.medicineAccent,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            cameraError ?: "Camera permission enables live strip scanning",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!hasCameraPermission) {
                                OutlinedButton(
                                    onClick = { cameraLauncher.launch(Manifest.permission.CAMERA) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Enable Camera")
                                }
                            }
                            FilledTonalButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onSampleStrip()
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Sample Strip Demo")
                            }
                        }
                    }
                }
            }

            if (hasCameraPermission && cameraError == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { liveScanActive = !liveScanActive },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text(if (liveScanActive) "Pause Scanner" else "Resume Scanner")
                    }
                    FilledTonalButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSampleStrip()
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text("Load Sample Strip")
                    }
                }
            }

            OutlinedTextField(
                value = state.scanDraft.name,
                onValueChange = { onDraftChange(it, state.scanDraft.dosage, state.scanDraft.expiryDate) },
                label = { Text("Medicine Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = state.scanDraft.dosage,
                    onValueChange = { onDraftChange(state.scanDraft.name, it, state.scanDraft.expiryDate) },
                    label = { Text("Dosage (e.g. 650 mg)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = state.scanDraft.expiryDate,
                    onValueChange = { onDraftChange(state.scanDraft.name, state.scanDraft.dosage, it) },
                    label = { Text("Expiry (MM/YYYY)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = addDailyReminder,
                    onClick = { addDailyReminder = !addDailyReminder },
                    label = { Text("Set Daily Reminder") },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
                if (addDailyReminder) {
                    DoseSlot.entries.forEach { slot ->
                        FilterChip(
                            selected = selectedSlot == slot,
                            onClick = { selectedSlot = slot },
                            label = { Text(slot.label) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSaveMedicine(
                        state.scanDraft.name,
                        state.scanDraft.dosage,
                        state.scanDraft.expiryDate,
                        addDailyReminder,
                        selectedSlot
                    )
                },
                enabled = state.scanDraft.name.isNotBlank(),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("ocr_save_medicine_button")
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Save Scanned Medicine", fontWeight = FontWeight.SemiBold)
            }

            if (state.scannedMedicines.isNotEmpty()) {
                Text("Scanned Strips", style = MaterialTheme.typography.titleMedium)
                state.scannedMedicines.take(5).forEach { med ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(med.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${med.dosage}  ·  Exp ${med.expiryDate}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onDeleteScan(med.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete scanned medicine")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraOcrPreview(
    isScanning: Boolean,
    onTextRecognized: (String) -> Unit,
    onCameraError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val recognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    val executor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(lifecycleOwner, isScanning) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        var boundProvider: ProcessCameraProvider? = null
        var lastProcessedMs = 0L

        cameraProviderFuture.addListener(
            {
                runCatching {
                    val provider = cameraProviderFuture.get()
                    boundProvider = provider
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()

                    analysis.setAnalyzer(executor) { imageProxy ->
                        val now = System.currentTimeMillis()
                        val mediaImage = imageProxy.image
                        if (!isScanning || mediaImage == null || now - lastProcessedMs < 750L) {
                            imageProxy.close()
                            return@setAnalyzer
                        }
                        lastProcessedMs = now
                        val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                        recognizer.process(image)
                            .addOnSuccessListener { visionText ->
                                if (visionText.text.isNotBlank()) {
                                    onTextRecognized(visionText.text)
                                }
                            }
                            .addOnCompleteListener {
                                imageProxy.close()
                            }
                    }

                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                }.onFailure {
                    onCameraError("Camera unavailable on this device. Use Sample Strip Demo.")
                }
            },
            ContextCompat.getMainExecutor(context)
        )

        onDispose {
            runCatching { boundProvider?.unbindAll() }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recognizer.close() }
            runCatching { executor.shutdown() }
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
fun MedicineRemindersSheet(
    state: MedicineUiState,
    onDismiss: () -> Unit,
    onToggleTaken: (String) -> Unit,
    onAddReminder: (name: String, dosage: String, slot: DoseSlot) -> Unit,
    onDeleteReminder: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val bento = LocalBentoColors.current

    var medName by remember { mutableStateOf("") }
    var dosage by remember { mutableStateOf("500 mg") }
    var selectedSlot by remember { mutableStateOf(DoseSlot.MORNING) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SheetHeaderRow(
                iconRes = R.drawable.ic_bento_pill,
                title = "Medicine Reminders",
                subtitle = "Morning, Afternoon, and Night daily dose schedule",
                accent = bento.medicineAccent,
                container = bento.medicineContainer,
                onContainer = bento.onMedicineContainer
            )

            Card(
                colors = CardDefaults.cardColors(containerColor = bento.medicineContainer),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            if (state.reminders.isEmpty()) "No doses scheduled"
                            else if (state.remainingDosesToday == 0) "All doses taken today"
                            else "${state.remainingDosesToday} doses remaining",
                            style = MaterialTheme.typography.titleLarge,
                            color = bento.onMedicineContainer
                        )
                        Text(
                            state.nextDueReminder?.let { "Next: ${it.timeLabel} · ${it.medicineName}" }
                                ?: "Add Morning, Afternoon, or Night schedules below",
                            style = MaterialTheme.typography.bodyMedium,
                            color = bento.onMedicineContainer.copy(alpha = 0.85f)
                        )
                    }
                }
            }

            // Add Reminder Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Add Dose Schedule", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = medName,
                        onValueChange = { medName = it.take(48) },
                        label = { Text("Medicine Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = dosage,
                        onValueChange = { dosage = it.take(24) },
                        label = { Text("Dosage") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DoseSlot.entries.forEach { slot ->
                            FilterChip(
                                selected = selectedSlot == slot,
                                onClick = { selectedSlot = slot },
                                label = { Text("${slot.label} (${slot.defaultTime})") },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    Button(
                        onClick = {
                            if (medName.isNotBlank()) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onAddReminder(medName, dosage, selectedSlot)
                                medName = ""
                            }
                        },
                        enabled = medName.isNotBlank(),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("reminder_add_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Add Schedule", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Text("Today's Schedule", style = MaterialTheme.typography.titleMedium)
            if (state.reminders.isEmpty()) {
                Text(
                    "No medicine reminders yet. Add one above or scan a strip.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                state.reminders.forEach { rem ->
                    val taken = rem.isTakenToday(state.todayKey)
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (taken) bento.fitnessContainer.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.surfaceContainerHigh
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rem.medicineName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${rem.slot.label} · ${rem.timeLabel} · ${rem.dosage}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onToggleTaken(rem.id)
                                },
                                colors = if (taken) {
                                    ButtonDefaults.filledTonalButtonColors(
                                        containerColor = bento.fitnessContainer,
                                        contentColor = bento.onFitnessContainer
                                    )
                                } else {
                                    ButtonDefaults.filledTonalButtonColors()
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                if (taken) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(if (taken) "Taken" else "Mark Taken")
                            }
                            IconButton(
                                onClick = { onDeleteReminder(rem.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Remove reminder")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun MedicineBillsPharmacySheet(
    state: MedicineUiState,
    onDismiss: () -> Unit,
    onAddBill: (storeName: String, amountInr: Int, notes: String) -> Unit,
    onDeleteBill: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val bento = LocalBentoColors.current

    var storeName by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SheetHeaderRow(
                iconRes = R.drawable.ic_bento_pharmacy,
                title = "Medicine Bills & Pharmacy",
                subtitle = "Track monthly INR spend and locate nearby medical stores",
                accent = bento.medicineAccent,
                container = bento.medicineContainer,
                onContainer = bento.onMedicineContainer
            )

            Card(
                colors = CardDefaults.cardColors(containerColor = bento.medicineContainer),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Monthly Spend",
                            style = MaterialTheme.typography.labelLarge,
                            color = bento.onMedicineContainer.copy(alpha = 0.8f)
                        )
                        Text(
                            "INR ${state.monthlySpendInr}",
                            style = MaterialTheme.typography.displaySmall,
                            color = bento.onMedicineContainer
                        )
                    }
                    Button(
                        onClick = { launchNearbyPharmacy(context) },
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("find_nearest_pharmacy_button")
                    ) {
                        Icon(Icons.Rounded.Place, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Find Nearest Pharmacy", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Log Pharmacy Bill", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = storeName,
                        onValueChange = { storeName = it.take(48) },
                        label = { Text("Pharmacy / Store Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { amountText = it.filter { c -> c.isDigit() }.take(6) },
                            label = { Text("Amount (INR)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it.take(50) },
                            label = { Text("Notes (optional)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    val amountVal = amountText.toIntOrNull() ?: 0
                    Button(
                        onClick = {
                            if (storeName.isNotBlank() && amountVal > 0) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onAddBill(storeName, amountVal, notes)
                                storeName = ""
                                amountText = ""
                                notes = ""
                            }
                        },
                        enabled = storeName.isNotBlank() && amountVal > 0,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("bill_save_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Save Bill", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Text("Recent Pharmacy Bills", style = MaterialTheme.typography.titleMedium)
            if (state.bills.isEmpty()) {
                Text(
                    "No bills recorded yet. Add a pharmacy receipt above.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                state.bills.forEach { bill ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bill.storeName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    buildString {
                                        append(bill.dateKey)
                                        if (bill.notes.isNotBlank()) append(" · ${bill.notes}")
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                "INR ${bill.amountInr}",
                                style = MaterialTheme.typography.titleMedium,
                                color = bento.medicineAccent,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                onClick = { onDeleteBill(bill.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete bill")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
internal fun SheetHeaderRow(
    iconRes: Int,
    title: String,
    subtitle: String,
    accent: androidx.compose.ui.graphics.Color,
    container: androidx.compose.ui.graphics.Color,
    onContainer: androidx.compose.ui.graphics.Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = container,
            contentColor = onContainer,
            modifier = Modifier.size(46.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(iconRes),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
