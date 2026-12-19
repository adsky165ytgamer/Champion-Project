package com.healthindia360.app.ui.workspaces

import android.Manifest
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.res.painterResource
import com.healthindia360.app.R
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.data.MedicineBill
import com.healthindia360.app.data.NearbyPharmacy
import com.healthindia360.app.ui.MedicineUiState
import com.healthindia360.app.ui.MedicineViewModel
import com.healthindia360.app.ui.theme.HealthColors
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.HeroShape
import com.healthindia360.app.ui.theme.KpiNumericStyle
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.passiveGeminiGlow
import com.projectdown.stack.optimizer.AnimationBudget
import java.util.Locale

private val BILL_CATEGORIES = listOf("All", "Medicine", "Lab", "Doctor", "Device")

/**
 * Rebuilt Zero-White Dark M3 Expressive Records & Bills Workspace.
 * Includes tabular INR totals, bill ledger with category filtering, add-bill modal sheet,
 * and zero-billing pharmacy finder using coarse location + external geo:/OpenMaps intent fallback.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordsAndBillsWorkspace(
    vm: MedicineViewModel,
    state: MedicineUiState,
    animationBudget: AnimationBudget,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var selectedCategory by rememberSaveable { mutableStateOf("All") }
    var showAddBillSheet by rememberSaveable { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.refreshNearbyLocation(permissionGranted = granted)
    }

    val filteredBills = remember(state.bills, selectedCategory) {
        if (selectedCategory == "All") state.bills
        else state.bills.filter { it.category.equals(selectedCategory, ignoreCase = true) }
    }

    val filteredTotal = remember(filteredBills) {
        filteredBills.sumOf { it.amountInr }
    }

    val filteredPharmacies = remember(state.pharmacies, state.pharmacyQuery, state.only24Hours) {
        state.pharmacies.filter { pharmacy ->
            val matchesQuery = state.pharmacyQuery.isBlank() ||
                pharmacy.name.contains(state.pharmacyQuery, ignoreCase = true) ||
                pharmacy.address.contains(state.pharmacyQuery, ignoreCase = true)
            val matchesOpen = !state.only24Hours || pharmacy.is24Hours
            matchesQuery && matchesOpen
        }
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
            // 1. Tabular INR Ledger Hero
            item(key = "bills_hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(HeroShape)
                        .background(HealthColors.SurfaceLow)
                        .passiveGeminiGlow(
                            isPulsing = false,
                            intensity = 0.12f,
                            animationBudget = animationBudget,
                            accentA = HealthColors.AmberAccent,
                            accentB = HealthColors.GlowIndigo,
                            accentC = HealthColors.GlowIceBlue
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
                            iconRes = R.drawable.ic_bento_bill,
                            contentDescription = "Bills",
                            tint = HealthColors.AmberAccent,
                            container = HealthColors.AmberContainer
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Bills",
                                style = MaterialTheme.typography.labelLarge,
                                color = HealthColors.OnSurfaceVariant
                            )
                            Text(
                                text = formatInr(filteredTotal),
                                style = KpiNumericStyle.copy(
                                    fontSize = MaterialTheme.typography.headlineLarge.fontSize,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = HealthColors.OnSurface,
                                modifier = Modifier.testTag("records_total_inr")
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = HealthColors.SurfaceHighest
                        ) {
                            Text(
                                text = "${filteredBills.size} saved",
                                style = TabularMonoStyle,
                                color = HealthColors.AmberAccent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showAddBillSheet = true
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HealthColors.AmberContainer,
                                contentColor = HealthColors.AmberAccent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("records_add_bill_button")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Bill")
                        }
                    }
                }
            }

            // 2. Category Chips
            item(key = "bill_category_chips") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    BILL_CATEGORIES.forEach { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedCategory = category
                            },
                            label = { Text(category) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = HealthColors.SurfaceLow,
                                selectedContainerColor = HealthColors.AmberContainer,
                                labelColor = HealthColors.OnSurfaceVariant,
                                selectedLabelColor = HealthColors.AmberAccent
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selectedCategory == category,
                                borderColor = HealthColors.OutlineVariant,
                                selectedBorderColor = HealthColors.AmberAccent.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("records_category_${category.lowercase(Locale.ROOT)}")
                        )
                    }
                }
            }

            // 3. Bill Ledger Entries
            if (filteredBills.isEmpty()) {
                item(key = "empty_bills") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = HealthColors.SurfaceLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(16.dp))
                    ) {
                        Text(
                            text = "No bills",
                            style = MaterialTheme.typography.bodyMedium,
                            color = HealthColors.OnSurfaceVariant,
                            modifier = Modifier.padding(HealthSpacing.Lg)
                        )
                    }
                }
            } else {
                items(items = filteredBills, key = { it.id }) { bill ->
                    BillLedgerRow(
                        bill = bill,
                        onDelete = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            vm.removeBill(bill.id)
                        }
                    )
                }
            }

            // 4. Zero-Billing Pharmacy Finder (No Maps API Key Reused)
            item(key = "pharmacy_finder_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(HealthColors.SurfaceLow)
                        .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(20.dp))
                        .padding(HealthSpacing.Lg),
                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconTile40(
                            iconRes = R.drawable.ic_bento_pharmacy,
                            contentDescription = "Pharmacies",
                            tint = HealthColors.CyanAccent,
                            container = HealthColors.CyanContainer
                        )
                        Text(
                            text = "Pharmacies",
                            style = MaterialTheme.typography.titleMedium,
                            color = HealthColors.OnSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                        Surface(
                            shape = CircleShape,
                            color = HealthColors.MintContainer
                        ) {
                            Text(
                                text = "Free",
                                style = TabularMonoStyle,
                                color = HealthColors.MintAccent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                            },
                            border = androidx.compose.foundation.BorderStroke(1.dp, HealthColors.OutlineVariant),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = HealthColors.SurfaceContainer,
                                contentColor = HealthColors.Primary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("records_locate_button")
                        ) {
                            Icon(Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Use Location", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                openExternalMaps(context, "pharmacy near me")
                            },
                            border = androidx.compose.foundation.BorderStroke(1.dp, HealthColors.OutlineVariant),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = HealthColors.SurfaceContainer,
                                contentColor = HealthColors.CyanAccent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("records_open_external_maps")
                        ) {
                            Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open Maps", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = state.pharmacyQuery,
                            onValueChange = { vm.updatePharmacyQuery(it) },
                            placeholder = { Text("Search pharmacy or area") },
                            singleLine = true,
                            colors = darkTextFieldColors(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("records_pharmacy_search")
                        )
                        FilterChip(
                            selected = state.only24Hours,
                            onClick = { vm.toggleOnly24Hours() },
                            label = { Text("24x7") },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = HealthColors.SurfaceContainer,
                                selectedContainerColor = HealthColors.CyanContainer,
                                labelColor = HealthColors.OnSurfaceVariant,
                                selectedLabelColor = HealthColors.CyanAccent
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = state.only24Hours,
                                borderColor = HealthColors.OutlineVariant,
                                selectedBorderColor = HealthColors.CyanAccent.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("records_pharmacy_24h_chip")
                        )
                    }

                    filteredPharmacies.forEach { pharmacy ->
                        PharmacyFallbackRow(
                            pharmacy = pharmacy,
                            onOpenMaps = {
                                openExternalMaps(context, "${pharmacy.name}, ${pharmacy.address}")
                            }
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(92.dp)) }
        }
    }

    if (showAddBillSheet) {
        AddBillModalSheet(
            onDismiss = { showAddBillSheet = false },
            onSave = { title, pharmacy, amount, category ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                vm.addBill(title, pharmacy, amount, category)
                showAddBillSheet = false
            }
        )
    }
}

@Composable
private fun BillLedgerRow(
    bill: MedicineBill,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(HealthColors.SurfaceContainer)
            .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(16.dp))
            .padding(start = HealthSpacing.Lg, top = HealthSpacing.Md, bottom = HealthSpacing.Md, end = HealthSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = bill.title,
                style = MaterialTheme.typography.titleSmall,
                color = HealthColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${bill.pharmacyName} · ${bill.category} · ${bill.date}",
                style = MaterialTheme.typography.bodySmall,
                color = HealthColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = formatInr(bill.amountInr),
            style = TabularMonoStyle.copy(fontWeight = FontWeight.Bold),
            color = HealthColors.AmberAccent
        )
        IconButton(
            onClick = onDelete,
            modifier = Modifier.testTag("bill_delete_${bill.id}")
        ) {
            Icon(
                imageVector = Icons.Outlined.Delete,
                contentDescription = "Delete bill",
                tint = HealthColors.OnSurfaceVariant
            )
        }
    }
}

@Composable
private fun PharmacyFallbackRow(
    pharmacy: NearbyPharmacy,
    onOpenMaps: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(HealthColors.SurfaceContainer)
            .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(14.dp))
            .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(HealthColors.CyanContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_bento_pharmacy),
                contentDescription = null,
                tint = HealthColors.CyanAccent,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = pharmacy.name,
                style = MaterialTheme.typography.labelLarge,
                color = HealthColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${pharmacy.address} · ${pharmacy.distanceKm} km" + if (pharmacy.is24Hours) " · 24x7" else "",
                style = MaterialTheme.typography.bodySmall,
                color = HealthColors.OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onOpenMaps) {
            Icon(
                imageVector = Icons.Outlined.LocationOn,
                contentDescription = "Open ${pharmacy.name} in maps",
                tint = HealthColors.CyanAccent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddBillModalSheet(
    onDismiss: () -> Unit,
    onSave: (String, String, Double, String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by rememberSaveable { mutableStateOf("") }
    var pharmacy by rememberSaveable { mutableStateOf("") }
    var amountText by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("Medicine") }
    val amountValue = amountText.toDoubleOrNull() ?: 0.0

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
            Text(
                text = "Log Health Bill",
                style = MaterialTheme.typography.titleLarge,
                color = HealthColors.OnSurface
            )
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Bill title") },
                singleLine = true,
                colors = darkTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bill_title_input")
            )
            Row(horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                OutlinedTextField(
                    value = pharmacy,
                    onValueChange = { pharmacy = it },
                    label = { Text("Pharmacy / Clinic") },
                    singleLine = true,
                    colors = darkTextFieldColors(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("bill_pharmacy_input")
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("INR") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = darkTextFieldColors(),
                    modifier = Modifier
                        .width(120.dp)
                        .testTag("bill_amount_input")
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                BILL_CATEGORIES.filter { it != "All" }.forEach { item ->
                    FilterChip(
                        selected = category == item,
                        onClick = { category = item },
                        label = { Text(item) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = HealthColors.SurfaceContainer,
                            selectedContainerColor = HealthColors.AmberContainer,
                            labelColor = HealthColors.OnSurfaceVariant,
                            selectedLabelColor = HealthColors.AmberAccent
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = category == item,
                            borderColor = HealthColors.OutlineVariant,
                            selectedBorderColor = HealthColors.AmberAccent.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                    )
                }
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
                    onClick = { onSave(title, pharmacy, amountValue, category) },
                    enabled = title.isNotBlank() && amountValue > 0.0,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HealthColors.AmberAccent,
                        contentColor = HealthColors.SurfaceLowest
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("bill_save_button")
                ) {
                    Text("Save Bill")
                }
            }
        }
    }
}

private fun formatInr(amount: Double): String =
    String.format(Locale("en", "IN"), "₹%,.0f", amount)

private fun openExternalMaps(context: android.content.Context, query: String) {
    val encoded = Uri.encode(query)
    val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val launched = runCatching { context.startActivity(geoIntent) }.isSuccess
    if (!launched) {
        val osmFallback = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.openstreetmap.org/search?query=$encoded")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(osmFallback) }
    }
}
