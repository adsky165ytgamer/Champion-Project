package com.healthindia360.app.ui.sections

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.data.MedicineBill
import com.healthindia360.app.ui.MedicineUiState
import com.healthindia360.app.ui.MedicineViewModel
import com.healthindia360.app.ui.components.ScreenAuraHeader
import com.healthindia360.app.ui.theme.HealthHaptics
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.KpiNumericStyle
import com.healthindia360.app.ui.theme.LocalHapticsEnabled
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePress
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.adaptive.DownEdgeToEdgePolicy.downSingleSheetPadding
import com.projectdown.stack.ui.auroraMeshBackground
import com.projectdown.stack.ui.downIdleCardColor
import com.projectdown.stack.optimizer.AnimationBudget
import java.util.Locale

private val BillCategories = listOf("All", "Medicine", "Lab", "Doctor", "Device")

/**
 * Authoritative clinical Bills & Records Section:
 * - Segmented Compose/Canvas category breakdown chart with tabular INR totals
 * - Category filter chips + search bar
 * - Full expandable ledger with Edit & Delete
 * - Receipt camera/gallery AI extraction inside Add/Edit Bill modal
 * - Single-owner sheet insets & strong tactile haptics
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecordsAndBillsSection(
    vm: MedicineViewModel,
    state: MedicineUiState,
    @Suppress("UNUSED_PARAMETER") animationBudget: AnimationBudget,
    bottomContentPadding: Dp = HealthSpacing.Xxl
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current

    var selectedCategory by rememberSaveable { mutableStateOf("All") }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showAddBillSheet by rememberSaveable { mutableStateOf(false) }
    var editingBillId by rememberSaveable { mutableStateOf<String?>(null) }
    var showPharmaciesSheet by rememberSaveable { mutableStateOf(false) }
    var selectedBillId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAllBills by rememberSaveable { mutableStateOf(true) }

    val filteredBills = remember(state.bills, selectedCategory, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.US)
        state.bills.filter { bill ->
            val matchesCategory = selectedCategory == "All" ||
                bill.category.equals(selectedCategory, ignoreCase = true)
            val matchesQuery = q.isEmpty() ||
                bill.title.lowercase(Locale.US).contains(q) ||
                bill.pharmacyName.lowercase(Locale.US).contains(q) ||
                bill.category.lowercase(Locale.US).contains(q)
            matchesCategory && matchesQuery
        }
    }
    val filteredTotal = remember(filteredBills) { filteredBills.sumOf { it.amountInr } }
    val visibleBills = if (showAllBills || filteredBills.size <= 5) filteredBills else filteredBills.take(5)
    val selectedBill = remember(state.bills, selectedBillId) {
        state.bills.firstOrNull { it.id == selectedBillId }
    }
    val editingBill = remember(state.bills, editingBillId) {
        state.bills.firstOrNull { it.id == editingBillId }
    }

    val categoryTotals = remember(state.bills) {
        listOf("Medicine", "Lab", "Doctor", "Device").map { cat ->
            cat to state.bills.filter { it.category.equals(cat, ignoreCase = true) }.sumOf { it.amountInr }
        }
    }
    val categoryColors = listOf(
        colors.primary,
        semantics.info,
        semantics.positive,
        semantics.caution
    )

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
                    title = "Bills",
                    actionLabel = "Add",
                    actionAccent = semantics.onCautionContainer,
                    actionContainer = semantics.cautionContainer,
                    actionIconVector = Icons.Outlined.Add,
                    actionTestTag = "bills_add_button",
                    auroraAccentA = semantics.caution,
                    auroraAccentB = colors.secondary,
                    auroraAccentC = colors.tertiary,
                    onActionClick = {
                        editingBillId = null
                        vm.clearBillScanDraft()
                        showAddBillSheet = true
                    }
                )
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .auroraMeshBackground(
                            accentA = semantics.caution,
                            accentB = colors.secondary,
                            accentC = colors.tertiary,
                            shape = RoundedCornerShape(24.dp),
                            active = filteredTotal > 0.0,
                            intensity = 0.82f
                        )
                        .padding(HealthSpacing.Lg),
                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text(
                                text = if (selectedCategory == "All") "Total medical spend" else "$selectedCategory spend",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurfaceVariant
                            )
                            Text(
                                text = "₹${String.format(Locale.US, "%.2f", filteredTotal)}",
                                style = KpiNumericStyle,
                                color = colors.onSurface,
                                modifier = Modifier.testTag("records_total_inr")
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                HealthHaptics.selectionTick(view, hapticsEnabled)
                                showPharmaciesSheet = true
                            },
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("bills_open_pharmacies_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LocationOn,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.size(4.dp))
                            Text("Pharmacies", maxLines = 1)
                        }
                    }

                    val overallTotal = state.totalBillsInr.coerceAtLeast(0.0)
                    val trackColor = colors.surfaceContainerHighest
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(CircleShape)
                            .semantics {
                                contentDescription = "Category spend breakdown bar across Medicine, Lab, Doctor, and Device bills"
                            }
                            .testTag("bills_category_chart")
                    ) {
                        drawRect(color = trackColor, size = size)
                        if (overallTotal > 0.0) {
                            var startX = 0f
                            categoryTotals.forEachIndexed { idx, (_, amount) ->
                                if (amount > 0.0) {
                                    val segW = (amount / overallTotal).toFloat() * size.width
                                    drawRect(
                                        color = categoryColors.getOrElse(idx) { trackColor },
                                        topLeft = Offset(startX, 0f),
                                        size = Size(segW, size.height)
                                    )
                                    startX += segW
                                }
                            }
                        }
                    }

                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Lg),
                        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        categoryTotals.forEachIndexed { idx, (label, amount) ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(categoryColors[idx])
                                    )
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "₹${String.format(Locale.US, "%.0f", amount)}",
                                    style = TabularMonoStyle,
                                    color = colors.onSurface
                                )
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                    ) {
                        BillCategories.forEachIndexed { idx, cat ->
                            ToggleButton(
                                checked = selectedCategory == cat,
                                onCheckedChange = {
                                    HealthHaptics.selectionTick(view, hapticsEnabled)
                                    selectedCategory = cat
                                },
                                colors = ToggleButtonDefaults.tonalToggleButtonColors(),
                                shapes = when (idx) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    BillCategories.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                                modifier = Modifier
                                    .heightIn(min = HealthSpacing.TouchTarget)
                                    .semantics { role = Role.RadioButton }
                                    .testTag("bills_filter_${cat.lowercase()}")
                            ) {
                                Text(cat, maxLines = 1)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search bills or pharmacy") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bills_search_input")
                    )
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (filteredBills.isEmpty()) downIdleCardColor() else colors.surfaceContainer)
                        .padding(HealthSpacing.Lg),
                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Ledger",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Text(
                            text = "${filteredBills.size} entries",
                            style = TabularMonoStyle,
                            color = colors.onSurfaceVariant
                        )
                    }

                    if (filteredBills.isEmpty()) {
                        Text(
                            text = if (searchQuery.isNotBlank()) {
                                "No bills match \"$searchQuery\"."
                            } else {
                                "No bills recorded for this category yet."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = HealthSpacing.Sm)
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.surfaceContainerLow)
                        ) {
                            visibleBills.forEachIndexed { idx, bill ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = colors.outlineVariant.copy(alpha = 0.45f)
                                    )
                                }
                                BillLedgerRow(
                                    bill = bill,
                                    onClick = { selectedBillId = bill.id }
                                )
                            }
                        }

                        if (filteredBills.size > 5) {
                            TextButton(
                                onClick = { showAllBills = !showAllBills },
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .heightIn(min = HealthSpacing.TouchTarget)
                                    .testTag("bills_show_all_button")
                            ) {
                                Text(if (showAllBills) "Show less" else "Show all (${filteredBills.size})")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddBillSheet) {
        AddOrEditBillModalSheet(
            vm = vm,
            state = state,
            editingBill = editingBill,
            onDismiss = {
                vm.clearBillScanDraft()
                editingBillId = null
                showAddBillSheet = false
            },
            onSave = { title, pharmacy, amount, category ->
                val targetId = editingBill?.id
                if (targetId != null) {
                    vm.updateBill(targetId, title, pharmacy, amount, category)
                } else {
                    vm.addBill(title, pharmacy, amount, category)
                }
                vm.clearBillScanDraft()
                editingBillId = null
                showAddBillSheet = false
            }
        )
    }

    if (selectedBill != null) {
        BillDetailSheet(
            bill = selectedBill,
            onEdit = {
                editingBillId = selectedBill.id
                selectedBillId = null
                vm.clearBillScanDraft()
                showAddBillSheet = true
            },
            onDelete = {
                HealthHaptics.reject(view, hapticsEnabled)
                vm.removeBill(selectedBill.id)
                selectedBillId = null
            },
            onDismiss = { selectedBillId = null }
        )
    }

    if (showPharmaciesSheet) {
        NearbyPharmaciesSheet(
            vm = vm,
            state = state,
            onDismiss = { showPharmaciesSheet = false }
        )
    }
}

@Composable
private fun BillLedgerRow(
    bill: MedicineBill,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .expressivePress(role = Role.Button, onClick = onClick)
            .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
    ) {
        IconTile40(
            iconRes = R.drawable.ic_bento_bill,
            contentDescription = bill.category,
            tint = semantics.onCautionContainer,
            container = semantics.cautionContainer,
            shape = MaterialShapes.Cookie9Sided.toShape()
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = bill.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${bill.pharmacyName} · ${bill.category} · ${bill.date}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = "₹${String.format(Locale.US, "%.0f", bill.amountInr)}",
            style = TabularMonoStyle,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BillDetailSheet(
    bill: MedicineBill,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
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
                    text = bill.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Row {
                    IconButton(onClick = onEdit, modifier = Modifier.testTag("bill_edit_button")) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "Edit bill",
                            tint = colors.primary
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.testTag("bill_delete_button")) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = "Delete bill",
                            tint = colors.error
                        )
                    }
                }
            }
            Text(
                text = "₹${String.format(Locale.US, "%.2f", bill.amountInr)}",
                style = KpiNumericStyle,
                color = colors.primary
            )
            HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
            BillMetaRow("Pharmacy / Provider", bill.pharmacyName)
            BillMetaRow("Category", bill.category)
            BillMetaRow("Date", bill.date)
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
private fun BillMetaRow(label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AddOrEditBillModalSheet(
    vm: MedicineViewModel,
    state: MedicineUiState,
    editingBill: MedicineBill?,
    onDismiss: () -> Unit,
    onSave: (title: String, pharmacy: String, amount: Double, category: String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current

    var title by rememberSaveable(editingBill?.id) { mutableStateOf(editingBill?.title.orEmpty()) }
    var pharmacy by rememberSaveable(editingBill?.id) { mutableStateOf(editingBill?.pharmacyName.orEmpty()) }
    var amountText by rememberSaveable(editingBill?.id) {
        mutableStateOf(
            if (editingBill != null && editingBill.amountInr > 0.0) {
                String.format(Locale.US, "%.2f", editingBill.amountInr)
            } else ""
        )
    }
    var category by rememberSaveable(editingBill?.id) {
        mutableStateOf(editingBill?.category?.takeIf { it in BillCategories } ?: "Medicine")
    }

    LaunchedEffect(state.billScanDraft) {
        val draft = state.billScanDraft ?: return@LaunchedEffect
        title = draft.title
        pharmacy = draft.pharmacyName
        if (draft.amountInr > 0.0) {
            amountText = String.format(Locale.US, "%.2f", draft.amountInr)
        }
        category = draft.category
    }

    val receiptCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        vm.scanBillReceipt(bitmap)
    }

    val receiptPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        vm.scanBillReceiptUri(uri)
    }

    val parsedAmount = amountText.toDoubleOrNull() ?: 0.0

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
                .testTag("add_bill_sheet"),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            Text(
                text = if (editingBill != null) "Edit medical bill" else "Add medical bill",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                OutlinedButton(
                    onClick = {
                        HealthHaptics.selectionTick(view, hapticsEnabled)
                        receiptCameraLauncher.launch(null)
                    },
                    enabled = !state.isScanningBill,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("bill_scan_camera_button")
                ) {
                    Text("Scan receipt", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        HealthHaptics.selectionTick(view, hapticsEnabled)
                        receiptPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !state.isScanningBill,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("bill_scan_gallery_button")
                ) {
                    Text("From gallery", maxLines = 1)
                }
            }

            if (state.isScanningBill) {
                LinearWavyProgressIndicator(
                    color = colors.primary,
                    trackColor = colors.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (state.billScanError != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = state.billScanError,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onErrorContainer,
                        modifier = Modifier.padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm)
                    )
                }
            }

            state.billScanPreview?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Receipt photo preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, colors.outlineVariant, RoundedCornerShape(14.dp))
                )
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Description") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = pharmacy,
                onValueChange = { pharmacy = it },
                label = { Text("Pharmacy or clinic") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = { Text("Amount (INR)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = TabularMonoStyle.copy(color = colors.onSurface),
                modifier = Modifier.fillMaxWidth()
            )
            val editableCats = BillCategories.filterNot { it == "All" }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
            ) {
                editableCats.forEachIndexed { idx, cat ->
                    ToggleButton(
                        checked = category == cat,
                        onCheckedChange = {
                            HealthHaptics.selectionTick(view, hapticsEnabled)
                            category = cat
                        },
                        colors = ToggleButtonDefaults.tonalToggleButtonColors(),
                        shapes = when (idx) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            editableCats.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        modifier = Modifier
                            .heightIn(min = HealthSpacing.TouchTarget)
                            .semantics { role = Role.RadioButton }
                    ) {
                        Text(cat, maxLines = 1)
                    }
                }
            }
            Button(
                onClick = {
                    HealthHaptics.confirm(view, hapticsEnabled)
                    onSave(title, pharmacy, parsedAmount, category)
                },
                enabled = title.isNotBlank() && parsedAmount > 0.0,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = HealthSpacing.TouchTarget)
                    .testTag("add_bill_save_button")
            ) {
                Text(if (editingBill != null) "Update bill" else "Save bill")
            }
        }
    }
}
