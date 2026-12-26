package com.healthindia360.app.ui.sections

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.data.NearbyPharmacy
import com.healthindia360.app.data.NearbyPharmacyService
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
 * Nearby Pharmacies sheet backed by real GPS/Network location, Geocoder locality,
 * OpenStreetMap Overpass API results sorted by Haversine distance, and single-owner sheet insets.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NearbyPharmaciesSheet(
    vm: MedicineViewModel,
    state: MedicineUiState,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val colors = MaterialTheme.colorScheme

    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        com.healthindia360.app.supercore.SuperCoreNotifyClient.syncPermissionSnapshot(context)
        vm.refreshNearbyLocation(permissionGranted = granted)
    }

    LaunchedEffect(Unit) {
        if (NearbyPharmacyService.hasLocationPermission(context) && !state.isLivePharmacyList) {
            vm.refreshNearbyLocation(permissionGranted = true)
        }
    }

    val filtered = remember(state.pharmacies, state.pharmacyQuery, state.only24Hours) {
        val q = state.pharmacyQuery.trim().lowercase(Locale.US)
        state.pharmacies.filter { ph ->
            (!state.only24Hours || ph.is24Hours) &&
                (q.isEmpty() ||
                    ph.name.lowercase(Locale.US).contains(q) ||
                    ph.address.lowercase(Locale.US).contains(q) ||
                    ph.services.lowercase(Locale.US).contains(q))
        }
    }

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
                .testTag("nearby_pharmacies_sheet"),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            Text(
                text = "Nearby pharmacies",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LocationOn,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = state.locationStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pharmacy_location_status")
                    )
                }
            }

            if (state.isLoadingPharmacies) {
                LinearWavyProgressIndicator(
                    color = colors.primary,
                    trackColor = colors.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                OutlinedButton(
                    onClick = {
                        HealthHaptics.selectionTick(view, hapticsEnabled)
                        if (NearbyPharmacyService.hasLocationPermission(context)) {
                            vm.refreshNearbyLocation(permissionGranted = true)
                        } else {
                            locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                    },
                    enabled = !state.isLoadingPharmacies,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("pharmacy_use_location_button")
                ) {
                    Text(if (state.isLivePharmacyList) "Refresh location" else "Use location", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        HealthHaptics.selectionTick(view, hapticsEnabled)
                        val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=pharmacy+near+me"))
                        val osmIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/search?query=pharmacy"))
                        runCatching { context.startActivity(geoIntent) }
                            .onFailure { runCatching { context.startActivity(osmIntent) } }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("pharmacy_open_maps_button")
                ) {
                    Text("Open Maps", maxLines = 1)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                OutlinedTextField(
                    value = state.pharmacyQuery,
                    onValueChange = vm::updatePharmacyQuery,
                    placeholder = { Text("Search name, area, service") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pharmacy_search_input")
                )
                FilterChip(
                    selected = state.only24Hours,
                    onClick = {
                        HealthHaptics.toggle(view, hapticsEnabled, !state.only24Hours)
                        vm.toggleOnly24Hours()
                    },
                    label = { Text("24x7") },
                    modifier = Modifier
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("pharmacy_24x7_filter")
                )
            }

            if (filtered.isEmpty()) {
                Text(
                    text = if (state.pharmacies.isEmpty() && state.isLivePharmacyList) {
                        "No OpenStreetMap pharmacies found in this radius. Try Open Maps for wider search."
                    } else {
                        "No pharmacies match your current filter."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = HealthSpacing.Lg)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)) {
                    filtered.forEach { ph ->
                        PharmacyDetailCard(
                            pharmacy = ph,
                            onDial = { phone ->
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
                                    )
                                }
                            },
                            onDirections = { target ->
                                val hasCoords = target.latitude != 0.0 || target.longitude != 0.0
                                val label = Uri.encode("${target.name} ${target.address}")
                                val geoUri = if (hasCoords) {
                                    Uri.parse("geo:${target.latitude},${target.longitude}?q=${target.latitude},${target.longitude}($label)")
                                } else {
                                    Uri.parse("geo:0,0?q=$label")
                                }
                                val osmUri = if (hasCoords) {
                                    Uri.parse("https://www.openstreetmap.org/?mlat=${target.latitude}&mlon=${target.longitude}#map=17/${target.latitude}/${target.longitude}")
                                } else {
                                    Uri.parse("https://www.openstreetmap.org/search?query=$label")
                                }
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, geoUri)) }
                                    .onFailure { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, osmUri)) } }
                            }
                        )
                    }
                }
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
private fun PharmacyDetailCard(
    pharmacy: NearbyPharmacy,
    onDial: (String) -> Unit,
    onDirections: (NearbyPharmacy) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val serviceTags = remember(pharmacy.services) {
        pharmacy.services.split("·").map { it.trim() }.filter { it.isNotEmpty() }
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
                    text = pharmacy.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = pharmacy.address,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.testTag("pharmacy_address_${pharmacy.id}")
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = String.format(Locale.US, "%.1f km", pharmacy.distanceKm),
                    style = TabularMonoStyle,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Text(
                    text = if (pharmacy.is24Hours) "Open 24x7" else if (pharmacy.isOpenNow) "Listed" else "Closed",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (pharmacy.isOpenNow) semantics.positive else colors.error
                )
            }
        }

        if (serviceTags.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)
            ) {
                serviceTags.forEach { tag ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.surfaceContainerHigh
                    ) {
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (pharmacy.phone.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.secondaryContainer)
                        .expressivePress(role = Role.Button, onClick = { onDial(pharmacy.phone) })
                        .padding(horizontal = 12.dp)
                        .testTag("pharmacy_phone_${pharmacy.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Call,
                        contentDescription = "Call ${pharmacy.name}",
                        tint = colors.onSecondaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = pharmacy.phone,
                        style = TabularMonoStyle,
                        color = colors.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedButton(
                onClick = { onDirections(pharmacy) },
                modifier = Modifier
                    .then(if (pharmacy.phone.isBlank()) Modifier.weight(1f) else Modifier)
                    .heightIn(min = HealthSpacing.TouchTarget)
            ) {
                Text("Directions", maxLines = 1)
            }
        }
    }
}
