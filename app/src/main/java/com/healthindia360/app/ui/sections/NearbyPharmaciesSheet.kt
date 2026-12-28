package com.healthindia360.app.ui.sections

import android.content.Intent
import android.net.Uri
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
import com.healthindia360.app.supercore.BrokerUiState
import com.healthindia360.app.supercore.SuperCoreBrokerClient
import com.healthindia360.app.supercore.SuperCoreErrorAction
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

private val CarePlaceCategories = listOf(
    "pharmacy" to "Pharmacy",
    "hospital" to "Hospital",
    "clinic" to "Clinic",
    "doctor" to "Doctor",
    "healthcare" to "Healthcare",
    "all" to "All"
)

/**
 * Nearby Healthcare & Address Lookup sheet powered exclusively by SuperCore
 * (`Supercore_location_access`: status, fresh/last location, forward/reverse geocode, and nearby places),
 * with explicit `Loading`, `Success`, and `Error` states and zero client-side location permissions.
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

    LaunchedEffect(Unit) {
        if (!state.isLivePharmacyList) {
            vm.refreshNearbyPlaces(useLastLocation = false)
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
                text = "Nearby healthcare",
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

            if (state.isLoadingPharmacies || state.nearbyPlacesState is BrokerUiState.Loading) {
                LinearWavyProgressIndicator(
                    color = colors.primary,
                    trackColor = colors.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)
            ) {
                CarePlaceCategories.forEach { (key, label) ->
                    FilterChip(
                        selected = state.selectedPlaceCategory == key,
                        onClick = {
                            HealthHaptics.selectionTick(view, hapticsEnabled)
                            vm.selectPlaceCategory(key)
                        },
                        label = { Text(label) },
                        modifier = Modifier
                            .heightIn(min = HealthSpacing.TouchTarget)
                            .testTag("place_category_$key")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                OutlinedButton(
                    onClick = {
                        HealthHaptics.selectionTick(view, hapticsEnabled)
                        vm.refreshNearbyPlaces(useLastLocation = false)
                    },
                    enabled = !state.isLoadingPharmacies,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("pharmacy_use_location_button")
                ) {
                    Text(if (state.isLivePharmacyList) "Refresh" else "Locate", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        HealthHaptics.selectionTick(view, hapticsEnabled)
                        vm.refreshNearbyPlaces(useLastLocation = true)
                    },
                    enabled = !state.isLoadingPharmacies,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("pharmacy_use_last_button")
                ) {
                    Text("Last known", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        HealthHaptics.selectionTick(view, hapticsEnabled)
                        val q = Uri.encode("${state.selectedPlaceCategory} near me")
                        val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q"))
                        val osmIntent = Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://www.openstreetmap.org/search?query=$q")
                        )
                        runCatching { context.startActivity(geoIntent) }
                            .onFailure { runCatching { context.startActivity(osmIntent) } }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("pharmacy_open_maps_button")
                ) {
                    Text("Maps", maxLines = 1)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                OutlinedTextField(
                    value = state.addressLookupQuery,
                    onValueChange = vm::updateAddressLookupQuery,
                    placeholder = { Text("Enter area, city, or PIN code") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("geocode_query_input")
                )
                Button(
                    onClick = {
                        HealthHaptics.selectionTick(view, hapticsEnabled)
                        vm.lookupAddressQuery()
                    },
                    enabled = state.addressLookupQuery.isNotBlank() && !state.isLoadingPharmacies,
                    modifier = Modifier
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("geocode_lookup_button")
                ) {
                    Text("Lookup")
                }
            }

            when (val geo = state.geocodeState) {
                is BrokerUiState.Success -> {
                    val primary = geo.data.primary
                    if (primary != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colors.secondaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("geocode_result_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = primary.shortLabel(),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSecondaryContainer
                                )
                                if (primary.addressLine.isNotBlank()) {
                                    Text(
                                        text = primary.addressLine,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSecondaryContainer
                                    )
                                }
                                val coordText = if (primary.latitude != null && primary.longitude != null) {
                                    String.format(Locale.US, "%.4f, %.4f", primary.latitude, primary.longitude)
                                } else null
                                val meta = listOfNotNull(primary.postalCode, primary.countryName, coordText)
                                    .joinToString(" · ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        style = TabularMonoStyle,
                                        color = colors.onSecondaryContainer.copy(alpha = 0.85f)
                                    )
                                }
                            }
                        }
                    }
                }
                is BrokerUiState.Error -> {
                    Text(
                        text = geo.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error
                    )
                }
                BrokerUiState.Loading, null -> Unit
            }

            when (val placesState = state.nearbyPlacesState) {
                is BrokerUiState.Loading -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Fetching nearby ${state.selectedPlaceCategory} places through SuperCore…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(HealthSpacing.Lg)
                        )
                    }
                }

                is BrokerUiState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pharmacy_broker_error_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(HealthSpacing.Lg),
                            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                        ) {
                            Text(
                                text = placesState.code.wireCode,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.onErrorContainer
                            )
                            Text(
                                text = placesState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onErrorContainer
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                            ) {
                                when (placesState.action) {
                                    SuperCoreErrorAction.OPEN_SUPERCORE_SETTINGS,
                                    SuperCoreErrorAction.OPEN_SUPERCORE_PERMISSIONS -> {
                                        Button(
                                            onClick = {
                                                SuperCoreBrokerClient.openSuperCoreManageIntent(context)
                                            },
                                            modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                                        ) {
                                            Text("Open SuperCore")
                                        }
                                        OutlinedButton(
                                            onClick = { vm.refreshNearbyPlaces(useLastLocation = false) },
                                            modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                                        ) {
                                            Text("Retry")
                                        }
                                    }
                                    SuperCoreErrorAction.RETRY_OR_USE_LAST -> {
                                        Button(
                                            onClick = { vm.refreshNearbyPlaces(useLastLocation = true) },
                                            modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                                        ) {
                                            Text("Use last location")
                                        }
                                        OutlinedButton(
                                            onClick = { vm.refreshNearbyPlaces(useLastLocation = false) },
                                            modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                                        ) {
                                            Text("Retry")
                                        }
                                    }
                                    SuperCoreErrorAction.RETRY -> {
                                        Button(
                                            onClick = { vm.refreshNearbyPlaces(useLastLocation = false) },
                                            modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                                        ) {
                                            Text("Retry")
                                        }
                                    }
                                    SuperCoreErrorAction.NONE -> Unit
                                }
                            }
                        }
                    }
                }

                is BrokerUiState.Success -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        OutlinedTextField(
                            value = state.pharmacyQuery,
                            onValueChange = vm::updatePharmacyQuery,
                            placeholder = { Text("Filter results by name or street") },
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
                            text = if (state.pharmacies.isEmpty()) {
                                "No ${state.selectedPlaceCategory} places returned in this radius. Try another category, address lookup, or Open Maps."
                            } else {
                                "No places match your current filter."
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
