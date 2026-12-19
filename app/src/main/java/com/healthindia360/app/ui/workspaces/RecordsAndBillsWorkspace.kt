package com.healthindia360.app.ui.workspaces

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.data.MedicineBill
import com.healthindia360.app.ui.MedicineUiState
import com.healthindia360.app.ui.MedicineViewModel
import com.healthindia360.app.ui.components.ScreenAuraHeader
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.KpiNumericStyle
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePress
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.optimizer.AnimationBudget
import java.util.Locale

private val BillCategories = listOf("All", "Medicine", "Lab", "Doctor", "Device")

/**
 * Authoritative clinical Bills & Records Workspace:
 * - Segmented Compose/Canvas category breakdown chart with tabular INR totals
 * - Category filter chips (`All`, `Medicine`, `Lab`, `Doctor`, `Device`)
 * - Full expandable ledger (zero silent `.take(5)` hiding)
 * - Bill detail sheet, Add bill modal, and extracted [NearbyPharmaciesSheet]
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecordsAndBillsWorkspace(
    vm: MedicineViewModel,
    state: MedicineUiState,
    @Suppress("UNUSED_PARAMETER") animationBudget: AnimationBudget
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors

    var selectedCategory by rememberSaveable { mutableStateOf("All") }
    var showAddBillSheet by rememberSaveable { mutableStateOf(false) }
    var showPharmaciesSheet by rememberSaveable { mutableStateOf(false) }
    var selectedBillId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAllBills by rememberSaveable { mutableStateOf(false) }

    val filteredBills = remember(state.bills, selectedCategory) {
        if (selectedCategory == "All") {
            state.bills
        } else {
            state.bills.filter { it.category.equals(selectedCategory, ignoreCase = true) }
        }
    }
    val filteredTotal = remember(filteredBills) { filteredBills.sumOf { it.amountInr } }
    val visibleBills = if (showAllBills || filteredBills.size <= 5) filteredBills else filteredBills.take(5)
    val selectedBill = remember(state.bills, selectedBillId) {
        state.bills.firstOrNull { it.id == selectedBillId }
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
                bottom = HealthSpacing.Xxl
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
                    onActionClick = { showAddBillSheet = true }
                )
            }

            // Total spend + Canvas category distribution bar
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.surfaceContainer)
                        .border(1.dp, colors.outlineVariant, RoundedCornerShape(20.dp))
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
                            onClick = { showPharmaciesSheet = true },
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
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

            // Real M3 Expressive Connected Button Group for categories
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                ) {
                    BillCategories.forEachIndexed { idx, cat ->
                        ToggleButton(
                            checked = selectedCategory == cat,
                            onCheckedChange = { selectedCategory = cat },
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
            }

            // Full ledger card (expandable Show all, zero silent truncation)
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
                            text = "No bills recorded for this category yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = HealthSpacing.Sm)
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceContainerLow)
                                .border(1.dp, colors.outlineVariant, RoundedCornerShape(14.dp))
                        ) {
                            visibleBills.forEachIndexed { idx, bill ->
                                if (idx > 0) {
                                    HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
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
        AddBillModalSheet(
            onDismiss = { showAddBillSheet = false },
            onSave = { title, pharmacy, amount, category ->
                vm.addBill(title, pharmacy, amount, category)
                showAddBillSheet = false
            }
        )
    }

    if (selectedBill != null) {
        BillDetailSheet(
            bill = selectedBill,
            onDelete = {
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
            tint = semantics.caution,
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
    onDelete: () -> Unit,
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
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = "Delete bill",
                        tint = colors.error
                    )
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
private fun AddBillModalSheet(
    onDismiss: () -> Unit,
    onSave: (title: String, pharmacy: String, amount: Double, category: String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var title by rememberSaveable { mutableStateOf("") }
    var pharmacy by rememberSaveable { mutableStateOf("") }
    var amountText by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("Medicine") }
    val parsedAmount = amountText.toDoubleOrNull() ?: 0.0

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
                .testTag("add_bill_sheet"),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            Text(
                text = "Add medical bill",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface
            )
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
                        onCheckedChange = { category = cat },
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
                onClick = { onSave(title, pharmacy, parsedAmount, category) },
                enabled = title.isNotBlank() && parsedAmount > 0.0,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = HealthSpacing.TouchTarget)
                    .testTag("add_bill_save_button")
            ) {
                Text("Save bill")
            }
        }
    }
}
