package com.healthindia360.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.healthindia360.app.HealthIndia360App
import com.healthindia360.app.ai.MedicineVisionScanner
import com.healthindia360.app.ai.ensureAppCheckConfigured
import com.healthindia360.app.data.MedicineBill
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.data.MedicineRepository
import com.healthindia360.app.data.MedicineStripParser
import com.healthindia360.app.data.NearbyPharmacy
import com.healthindia360.app.data.NearbyPharmacyService
import com.healthindia360.app.data.OcrStripResult
import com.healthindia360.app.data.ScannedBillDraft
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.supercore.BrokerGeocodeResponse
import com.healthindia360.app.supercore.BrokerLocationFix
import com.healthindia360.app.supercore.BrokerNearbyPlacesResponse
import com.healthindia360.app.supercore.BrokerResult
import com.healthindia360.app.supercore.BrokerUiState
import com.healthindia360.app.supercore.LocationPermissionState
import com.healthindia360.app.supercore.SuperCoreBrokerClient
import com.healthindia360.app.supercore.SuperCoreBrokerErrorCode
import com.healthindia360.app.supercore.SuperCoreErrorAction
import com.healthindia360.app.supercore.toUiState
import com.healthindia360.app.sync.HealthSyncManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

data class MedicineUiState(
    val ocrResult: OcrStripResult = MedicineStripParser.sampleStrips.first(),
    val ocrPreviewBitmap: Bitmap? = null,
    val ocrStatusMessage: String = "Ready to scan strip or load a sample.",
    val isScanningOcr: Boolean = false,
    val ocrErrorMessage: String? = null,
    val isScanningBill: Boolean = false,
    val billScanDraft: ScannedBillDraft? = null,
    val billScanError: String? = null,
    val billScanPreview: Bitmap? = null,
    val bills: List<MedicineBill> = emptyList(),
    val totalBillsInr: Double = 0.0,
    val reminders: List<MedicineReminder> = emptyList(),
    val activeReminderCount: Int = 0,
    val takenTodayCount: Int = 0,
    val pharmacies: List<NearbyPharmacy> = emptyList(),
    val nearbyPlacesState: BrokerUiState<BrokerNearbyPlacesResponse> = BrokerUiState.Loading,
    val geocodeState: BrokerUiState<BrokerGeocodeResponse>? = null,
    val currentLocationFix: BrokerLocationFix? = null,
    val selectedPlaceCategory: String = "pharmacy",
    val addressLookupQuery: String = "",
    val locationStatus: String = "Checking SuperCore location…",
    val isLoadingPharmacies: Boolean = false,
    val isLivePharmacyList: Boolean = false,
    val pharmacyQuery: String = "",
    val only24Hours: Boolean = false
)

/**
 * Coordinates Medicine features: Gemini Vision Strip & Receipt Scan, Bill Tracker,
 * Medication Reminders, and live Nearby Pharmacies with safe local persistence and cloud sync.
 */
class MedicineViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = MedicineRepository(app)
    private val visionScanner by lazy { MedicineVisionScanner() }
    internal var brokerClient: SuperCoreBrokerClient = SuperCoreBrokerClient.default

    private val _state = MutableStateFlow(MedicineUiState())
    val state: StateFlow<MedicineUiState> = _state.asStateFlow()

    private var ocrJob: Job? = null
    private var billScanJob: Job? = null
    private var pharmacyJob: Job? = null
    private var geocodeJob: Job? = null

    private fun syncManager(): HealthSyncManager? =
        (getApplication<Application>() as? HealthIndia360App)?.syncManager

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val (bills, reminders) = withContext(Dispatchers.IO) {
                repo.getBills() to repo.getReminders()
            }
            _state.update { current ->
                current.copy(
                    bills = bills,
                    totalBillsInr = bills.sumOf { it.amountInr },
                    reminders = reminders,
                    activeReminderCount = reminders.count { it.enabled },
                    takenTodayCount = reminders.count { it.takenToday }
                )
            }
        }
    }

    fun loadSampleStrip(index: Int) {
        ocrJob?.cancel()
        val samples = MedicineStripParser.sampleStrips
        val chosen = samples[index.coerceIn(0, samples.lastIndex)]
        _state.update {
            it.copy(
                ocrResult = chosen,
                ocrPreviewBitmap = null,
                isScanningOcr = false,
                ocrErrorMessage = null,
                ocrStatusMessage = "Loaded sample strip: ${chosen.medicineName}"
            )
        }
    }

    fun parseStripText(rawText: String) {
        val parsed = MedicineStripParser.parse(rawText, sourceLabel = "Text Parse")
        _state.update {
            it.copy(
                ocrResult = parsed,
                isScanningOcr = false,
                ocrErrorMessage = null,
                ocrStatusMessage = "Parsed ${parsed.medicineName} (${parsed.strength})"
            )
        }
    }

    fun handleCapturedBitmap(bitmap: Bitmap?) {
        if (bitmap == null) {
            _state.update {
                it.copy(
                    isScanningOcr = false,
                    ocrStatusMessage = "No camera image captured."
                )
            }
            return
        }
        runStripVisionScan(bitmap)
    }

    fun handlePickedImage(uri: Uri?) {
        if (uri == null) {
            _state.update {
                it.copy(ocrStatusMessage = "No photo selected.")
            }
            return
        }
        val app = getApplication<Application>()
        ocrJob?.cancel()
        ocrJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isScanningOcr = true,
                    ocrErrorMessage = null,
                    ocrStatusMessage = "Loading strip image…"
                )
            }
            val decoded = withContext(Dispatchers.IO) { decodeBitmapForVision(app, uri) }
            if (decoded == null) {
                _state.update {
                    it.copy(
                        isScanningOcr = false,
                        ocrErrorMessage = "Could not open the selected image.",
                        ocrStatusMessage = "Unable to decode photo — try another image or paste text below."
                    )
                }
                return@launch
            }
            scanStripBitmapInternal(decoded)
        }
    }

    private fun runStripVisionScan(bitmap: Bitmap) {
        ocrJob?.cancel()
        ocrJob = viewModelScope.launch {
            scanStripBitmapInternal(bitmap)
        }
    }

    private suspend fun scanStripBitmapInternal(bitmap: Bitmap) {
        val app = getApplication<Application>()
        val preview = scalePreview(bitmap)
        _state.update {
            it.copy(
                ocrPreviewBitmap = preview,
                isScanningOcr = true,
                ocrErrorMessage = null,
                ocrStatusMessage = "Reading medicine strip with Gemini Vision…"
            )
        }
        ensureAppCheckConfigured(app)
        try {
            val scanned = visionScanner.scanMedicineStrip(bitmap)
            _state.update {
                it.copy(
                    ocrResult = scanned,
                    isScanningOcr = false,
                    ocrErrorMessage = null,
                    ocrStatusMessage = "Scanned ${scanned.medicineName} (${scanned.strength})"
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isScanningOcr = false,
                    ocrErrorMessage = friendlyVisionError(e),
                    ocrStatusMessage = "Automatic scan failed — inspect or paste strip text below."
                )
            }
        }
    }

    fun scanBillReceipt(bitmap: Bitmap?) {
        if (bitmap == null) {
            _state.update {
                it.copy(
                    isScanningBill = false,
                    billScanError = "No receipt photo captured."
                )
            }
            return
        }
        billScanJob?.cancel()
        billScanJob = viewModelScope.launch {
            scanBillBitmapInternal(bitmap)
        }
    }

    fun scanBillReceiptUri(uri: Uri?) {
        if (uri == null) return
        val app = getApplication<Application>()
        billScanJob?.cancel()
        billScanJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isScanningBill = true,
                    billScanError = null
                )
            }
            val decoded = withContext(Dispatchers.IO) { decodeBitmapForVision(app, uri) }
            if (decoded == null) {
                _state.update {
                    it.copy(
                        isScanningBill = false,
                        billScanError = "Could not open the selected receipt photo."
                    )
                }
                return@launch
            }
            scanBillBitmapInternal(decoded)
        }
    }

    private suspend fun scanBillBitmapInternal(bitmap: Bitmap) {
        val app = getApplication<Application>()
        val preview = scalePreview(bitmap)
        _state.update {
            it.copy(
                billScanPreview = preview,
                isScanningBill = true,
                billScanError = null
            )
        }
        ensureAppCheckConfigured(app)
        try {
            val draft = visionScanner.scanMedicalReceipt(bitmap)
            _state.update {
                it.copy(
                    isScanningBill = false,
                    billScanDraft = draft,
                    billScanError = null
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isScanningBill = false,
                    billScanError = friendlyVisionError(e)
                )
            }
        }
    }

    fun clearBillScanDraft() {
        billScanJob?.cancel()
        _state.update {
            it.copy(
                isScanningBill = false,
                billScanDraft = null,
                billScanError = null,
                billScanPreview = null
            )
        }
    }

    private suspend fun decodeBitmapForVision(app: Application, uri: Uri): Bitmap? =
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sampleSize = 1
            val maxEdge = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxEdge / sampleSize > 1600) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }.getOrNull()

    private fun scalePreview(src: Bitmap): Bitmap {
        val maxDim = 480
        if (src.width <= maxDim && src.height <= maxDim) return src
        val ratio = minOf(maxDim.toFloat() / src.width, maxDim.toFloat() / src.height)
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return runCatching { Bitmap.createScaledBitmap(src, w, h, true) }.getOrDefault(src)
    }

    private fun friendlyVisionError(error: Exception): String {
        val msg = error.message.orEmpty()
        return when {
            msg.contains("app check", ignoreCase = true) ->
                "App Check attestation unavailable. Verify internet connection or edit manually."
            msg.contains("network", ignoreCase = true) || msg.contains("timeout", ignoreCase = true) ->
                "Network unavailable or timed out. Check connection or enter details manually."
            else -> "Unable to extract details from image right now. You can edit the fields manually."
        }
    }

    fun addBill(
        title: String,
        pharmacyName: String,
        amountInr: Double,
        category: String
    ) {
        if (title.isBlank() || amountInr <= 0.0) return
        viewModelScope.launch {
            val id = "bill_${UUID.randomUUID().toString().take(8)}"
            withContext(Dispatchers.IO) {
                repo.addBill(
                    MedicineBill(
                        id = id,
                        title = title.trim(),
                        pharmacyName = pharmacyName.ifBlank { "Local Pharmacy" }.trim(),
                        amountInr = amountInr,
                        date = TimeUtil.todayStr(),
                        category = category
                    )
                )
            }
            refresh()
            syncManager()?.notifyLocalMutation(namespace = "bill", mutatedIds = listOf(id))
        }
    }

    fun updateBill(
        id: String,
        title: String,
        pharmacyName: String,
        amountInr: Double,
        category: String
    ) {
        if (title.isBlank() || amountInr <= 0.0) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val existingDate = repo.getBills().firstOrNull { it.id == id }?.date ?: TimeUtil.todayStr()
                repo.updateBill(
                    MedicineBill(
                        id = id,
                        title = title.trim(),
                        pharmacyName = pharmacyName.ifBlank { "Local Pharmacy" }.trim(),
                        amountInr = amountInr,
                        date = existingDate,
                        category = category
                    )
                )
            }
            refresh()
            syncManager()?.notifyLocalMutation(namespace = "bill", mutatedIds = listOf(id))
        }
    }

    fun removeBill(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.removeBill(id) }
            refresh()
            syncManager()?.notifyLocalMutation(namespace = "bill", deletedIds = listOf(id))
        }
    }

    fun addReminder(
        medicineName: String,
        dosage: String,
        time: String,
        scheduleNote: String
    ) {
        if (medicineName.isBlank()) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val reminder = MedicineReminder(
                id = "rem_${UUID.randomUUID().toString().take(8)}",
                medicineName = medicineName.trim(),
                dosage = dosage.ifBlank { "1 tablet" }.trim(),
                time = time.ifBlank { "08:30" },
                scheduleNote = scheduleNote.ifBlank { "After food" }.trim(),
                enabled = true,
                takenToday = false
            )
            withContext(Dispatchers.IO) {
                repo.addReminder(reminder)
            }
            com.healthindia360.app.reminder.MedicineReminders.scheduleDaily(app, reminder)
            refresh()
            com.healthindia360.app.widget.triggerWellnessWidgetUpdate(app)
            syncManager()?.notifyLocalMutation(namespace = "reminder", mutatedIds = listOf(reminder.id))
        }
    }

    fun addRemindersForTimes(
        medicineName: String,
        dosage: String,
        times: List<String>,
        scheduleNote: String
    ) {
        if (medicineName.isBlank()) return
        val normalizedTimes = times
            .map { it.trim() }
            .filter { com.healthindia360.app.reminder.MedicineReminders.parseMinuteOfDay(it) != null }
            .distinct()
            .ifEmpty { listOf("08:00") }
        val app = getApplication<Application>()
        viewModelScope.launch {
            val created = normalizedTimes.map { slotTime ->
                MedicineReminder(
                    id = "rem_${UUID.randomUUID().toString().take(8)}",
                    medicineName = medicineName.trim(),
                    dosage = dosage.ifBlank { "1 tablet" }.trim(),
                    time = slotTime,
                    scheduleNote = scheduleNote.ifBlank { "After food" }.trim(),
                    enabled = true,
                    takenToday = false
                )
            }
            withContext(Dispatchers.IO) {
                created.forEach { repo.addReminder(it) }
            }
            created.forEach {
                com.healthindia360.app.reminder.MedicineReminders.scheduleDaily(app, it)
            }
            refresh()
            com.healthindia360.app.widget.triggerWellnessWidgetUpdate(app)
            syncManager()?.notifyLocalMutation(
                namespace = "reminder",
                mutatedIds = created.map { it.id }
            )
        }
    }

    fun updateReminder(
        id: String,
        medicineName: String,
        dosage: String,
        time: String,
        scheduleNote: String
    ) {
        if (medicineName.isBlank()) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                repo.updateReminder(id, medicineName, dosage, time, scheduleNote)
                repo.getReminders().firstOrNull { it.id == id }
            }
            if (updated != null) {
                com.healthindia360.app.reminder.MedicineReminders.scheduleDaily(app, updated)
            }
            refresh()
            com.healthindia360.app.widget.triggerWellnessWidgetUpdate(app)
            syncManager()?.notifyLocalMutation(namespace = "reminder", mutatedIds = listOf(id))
        }
    }

    fun toggleReminder(id: String) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                repo.toggleReminderEnabled(id)
                repo.getReminders().firstOrNull { it.id == id }
            }
            if (updated != null) {
                if (updated.enabled) {
                    com.healthindia360.app.reminder.MedicineReminders.scheduleDaily(app, updated)
                } else {
                    com.healthindia360.app.reminder.MedicineReminders.cancel(app, updated.id)
                }
            }
            refresh()
            com.healthindia360.app.widget.triggerWellnessWidgetUpdate(app)
            syncManager()?.notifyLocalMutation(namespace = "reminder", mutatedIds = listOf(id))
        }
    }

    fun markReminderTaken(id: String, taken: Boolean) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.markReminderTaken(id, taken) }
            if (taken) {
                com.healthindia360.app.reminder.MedicineReminders.cancelNotification(app, id)
            }
            refresh()
            com.healthindia360.app.widget.triggerWellnessWidgetUpdate(app)
            syncManager()?.notifyLocalMutation(namespace = "reminder", mutatedIds = listOf(id))
        }
    }

    fun toggleReminderTaken(id: String) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val nowTaken = withContext(Dispatchers.IO) {
                repo.toggleReminderTaken(id)
                repo.getReminders().firstOrNull { it.id == id }?.takenToday == true
            }
            if (nowTaken) {
                com.healthindia360.app.reminder.MedicineReminders.cancelNotification(app, id)
            }
            refresh()
            com.healthindia360.app.widget.triggerWellnessWidgetUpdate(app)
            syncManager()?.notifyLocalMutation(namespace = "reminder", mutatedIds = listOf(id))
        }
    }

    fun snoozeReminder(id: String, minutes: Int = 15) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { repo.snoozeReminder(id, minutes) }
            com.healthindia360.app.reminder.MedicineReminders.cancelNotification(app, id)
            if (updated != null) {
                com.healthindia360.app.reminder.MedicineReminders.scheduleSnooze(app, updated, minutes)
            }
            refresh()
            com.healthindia360.app.widget.triggerWellnessWidgetUpdate(app)
            syncManager()?.notifyLocalMutation(namespace = "reminder", mutatedIds = listOf(id))
        }
    }

    fun removeReminder(id: String) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.removeReminder(id) }
            com.healthindia360.app.reminder.MedicineReminders.cancel(app, id)
            refresh()
            com.healthindia360.app.widget.triggerWellnessWidgetUpdate(app)
            syncManager()?.notifyLocalMutation(namespace = "reminder", deletedIds = listOf(id))
        }
    }

    fun updatePharmacyQuery(query: String) {
        _state.update { it.copy(pharmacyQuery = query) }
    }

    fun updateAddressLookupQuery(query: String) {
        _state.update { it.copy(addressLookupQuery = query) }
    }

    fun toggleOnly24Hours() {
        _state.update { it.copy(only24Hours = !it.only24Hours) }
    }

    fun selectPlaceCategory(category: String) {
        val normalized = category.trim().lowercase(Locale.US)
            .takeIf { it in SuperCoreBrokerClient.ALLOWED_PLACE_CATEGORIES } ?: "pharmacy"
        if (_state.value.selectedPlaceCategory == normalized && _state.value.isLivePharmacyList) {
            return
        }
        _state.update { it.copy(selectedPlaceCategory = normalized) }
        val existingFix = _state.value.currentLocationFix
        if (existingFix != null) {
            refreshNearbyAroundCoordinates(
                latitude = existingFix.latitude,
                longitude = existingFix.longitude,
                areaLabel = areaLabelFromState(existingFix)
            )
        } else {
            refreshNearbyPlaces(useLastLocation = false)
        }
    }

    fun refreshNearbyLocation(@Suppress("UNUSED_PARAMETER") permissionGranted: Boolean? = null) {
        refreshNearbyPlaces(useLastLocation = false)
    }

    fun refreshNearbyPlaces(useLastLocation: Boolean = false) {
        val app = getApplication<Application>()
        val category = _state.value.selectedPlaceCategory
        pharmacyJob?.cancel()
        pharmacyJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isLoadingPharmacies = true,
                    nearbyPlacesState = BrokerUiState.Loading,
                    locationStatus = if (useLastLocation) {
                        "Checking last known SuperCore location…"
                    } else {
                        "Requesting live location via SuperCore…"
                    }
                )
            }

            when (val statusResult = brokerClient.getLocationStatus(app)) {
                is BrokerResult.Failure -> {
                    _state.update {
                        it.copy(
                            isLoadingPharmacies = false,
                            isLivePharmacyList = false,
                            pharmacies = emptyList(),
                            nearbyPlacesState = statusResult.toUiState(),
                            locationStatus = statusResult.message
                        )
                    }
                    return@launch
                }
                is BrokerResult.Success -> {
                    val status = statusResult.value
                    if (status.permissionState == LocationPermissionState.DENIED) {
                        val err = BrokerUiState.Error(
                            code = SuperCoreBrokerErrorCode.PERMISSION_MISSING,
                            message = "Location permission is denied in SuperCore. Grant location access in SuperCore to search nearby care.",
                            action = SuperCoreErrorAction.OPEN_SUPERCORE_PERMISSIONS
                        )
                        _state.update {
                            it.copy(
                                isLoadingPharmacies = false,
                                isLivePharmacyList = false,
                                pharmacies = emptyList(),
                                nearbyPlacesState = err,
                                locationStatus = err.message
                            )
                        }
                        return@launch
                    }
                }
            }

            val fixResult = if (useLastLocation) {
                brokerClient.getLastLocation(app)
            } else {
                brokerClient.getFreshLocation(app)
            }

            val fix = when (fixResult) {
                is BrokerResult.Success -> fixResult.value
                is BrokerResult.Failure -> {
                    _state.update {
                        it.copy(
                            isLoadingPharmacies = false,
                            isLivePharmacyList = false,
                            pharmacies = emptyList(),
                            nearbyPlacesState = fixResult.toUiState(),
                            locationStatus = fixResult.message
                        )
                    }
                    return@launch
                }
            }

            val coords = String.format(Locale.US, "%.4f, %.4f", fix.latitude, fix.longitude)
            _state.update {
                it.copy(
                    currentLocationFix = fix,
                    geocodeState = BrokerUiState.Loading,
                    locationStatus = "Resolving address & searching nearby $category around $coords…"
                )
            }

            val geoResult = brokerClient.reverseGeocode(app, fix.latitude, fix.longitude)
            val areaLabel = when (geoResult) {
                is BrokerResult.Success -> geoResult.value.primary?.shortLabel()?.ifBlank { coords } ?: coords
                is BrokerResult.Failure -> coords
            }
            _state.update {
                it.copy(
                    geocodeState = geoResult.toUiState(),
                    locationStatus = "Searching SuperCore $category places near $areaLabel…"
                )
            }

            loadNearbyForFix(
                app = app,
                category = category,
                latitude = fix.latitude,
                longitude = fix.longitude,
                areaLabel = areaLabel
            )
        }
    }

    fun lookupAddressQuery(rawQuery: String = _state.value.addressLookupQuery) {
        val query = rawQuery.trim()
        if (query.isEmpty()) return
        val app = getApplication<Application>()
        val category = _state.value.selectedPlaceCategory
        geocodeJob?.cancel()
        geocodeJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    addressLookupQuery = query,
                    geocodeState = BrokerUiState.Loading,
                    isLoadingPharmacies = true,
                    nearbyPlacesState = BrokerUiState.Loading,
                    locationStatus = "Geocoding \"$query\" via SuperCore…"
                )
            }
            when (val geoRes = brokerClient.forwardGeocode(app, query)) {
                is BrokerResult.Failure -> {
                    _state.update {
                        it.copy(
                            geocodeState = geoRes.toUiState(),
                            isLoadingPharmacies = false,
                            nearbyPlacesState = geoRes.toUiState(),
                            locationStatus = geoRes.message
                        )
                    }
                }
                is BrokerResult.Success -> {
                    val primary = geoRes.value.primary
                    val lat = primary?.latitude
                    val lon = primary?.longitude
                    if (lat == null || lon == null) {
                        _state.update {
                            it.copy(
                                geocodeState = BrokerUiState.Success(geoRes.value),
                                isLoadingPharmacies = false,
                                isLivePharmacyList = false,
                                pharmacies = emptyList(),
                                nearbyPlacesState = BrokerUiState.Error(
                                    code = SuperCoreBrokerErrorCode.PROVIDER_UNAVAILABLE,
                                    message = "No coordinates found for \"$query\". Try another area or PIN code.",
                                    action = SuperCoreErrorAction.RETRY
                                ),
                                locationStatus = "No matching address coordinates found for \"$query\"."
                            )
                        }
                        return@launch
                    }
                    val areaLabel = primary.shortLabel().ifBlank { query }
                    val syntheticFix = BrokerLocationFix(
                        latitude = lat,
                        longitude = lon,
                        source = "geocode"
                    )
                    _state.update {
                        it.copy(
                            geocodeState = BrokerUiState.Success(geoRes.value),
                            currentLocationFix = syntheticFix,
                            locationStatus = "Searching SuperCore $category places near $areaLabel…"
                        )
                    }
                    loadNearbyForFix(
                        app = app,
                        category = category,
                        latitude = lat,
                        longitude = lon,
                        areaLabel = areaLabel
                    )
                }
            }
        }
    }

    private fun refreshNearbyAroundCoordinates(
        latitude: Double,
        longitude: Double,
        areaLabel: String
    ) {
        val app = getApplication<Application>()
        val category = _state.value.selectedPlaceCategory
        pharmacyJob?.cancel()
        pharmacyJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isLoadingPharmacies = true,
                    nearbyPlacesState = BrokerUiState.Loading,
                    locationStatus = "Searching SuperCore $category places near $areaLabel…"
                )
            }
            loadNearbyForFix(
                app = app,
                category = category,
                latitude = latitude,
                longitude = longitude,
                areaLabel = areaLabel
            )
        }
    }

    private suspend fun loadNearbyForFix(
        app: Application,
        category: String,
        latitude: Double,
        longitude: Double,
        areaLabel: String
    ) {
        when (
            val nearbyResult = brokerClient.getNearbyPlaces(
                context = app,
                category = category,
                latitude = latitude,
                longitude = longitude,
                radiusMeters = 5_000,
                maxResults = 25
            )
        ) {
            is BrokerResult.Success -> {
                val mapped = nearbyResult.value.places.mapIndexed { idx, place ->
                    NearbyPharmacyService.fromBrokerPlace(place, idx)
                }
                val categoryNoun = if (category == "all") "healthcare places" else "${category} places"
                _state.update {
                    it.copy(
                        isLoadingPharmacies = false,
                        isLivePharmacyList = true,
                        pharmacies = mapped,
                        nearbyPlacesState = BrokerUiState.Success(nearbyResult.value),
                        locationStatus = if (mapped.isNotEmpty()) {
                            "SuperCore · ${mapped.size} $categoryNoun near $areaLabel"
                        } else {
                            "No $categoryNoun mapped within 5 km of $areaLabel."
                        }
                    )
                }
            }
            is BrokerResult.Failure -> {
                _state.update {
                    it.copy(
                        isLoadingPharmacies = false,
                        isLivePharmacyList = false,
                        pharmacies = emptyList(),
                        nearbyPlacesState = nearbyResult.toUiState(),
                        locationStatus = nearbyResult.message
                    )
                }
            }
        }
    }

    private fun areaLabelFromState(fix: BrokerLocationFix): String {
        val geo = (_state.value.geocodeState as? BrokerUiState.Success)?.data?.primary
        return geo?.shortLabel()?.takeIf { it.isNotBlank() }
            ?: String.format(Locale.US, "%.4f, %.4f", fix.latitude, fix.longitude)
    }

    fun exportLocalDataJson(): String = exportLocalBackupJson()

    fun exportLocalBackupJson(): String {
        val currentBills = repo.getBills()
        val currentReminders = repo.getReminders()
        val billsArr = org.json.JSONArray()
        currentBills.forEach { b ->
            billsArr.put(
                org.json.JSONObject().apply {
                    put("id", b.id)
                    put("title", b.title)
                    put("pharmacyName", b.pharmacyName)
                    put("amountInr", b.amountInr)
                    put("date", b.date)
                    put("category", b.category)
                }
            )
        }
        val remArr = org.json.JSONArray()
        currentReminders.forEach { r ->
            remArr.put(
                org.json.JSONObject().apply {
                    put("id", r.id)
                    put("medicineName", r.medicineName)
                    put("dosage", r.dosage)
                    put("time", r.time)
                    put("scheduleNote", r.scheduleNote)
                    put("enabled", r.enabled)
                    put("takenToday", r.takenToday)
                    put("takenDate", r.takenDate)
                    put("snoozedUntilMillis", r.snoozedUntilMillis)
                }
            )
        }
        return org.json.JSONObject().apply {
            put("app", "Health India 360")
            put("schemaVersion", 1)
            put("exportedAtMillis", System.currentTimeMillis())
            put("exportedDate", TimeUtil.todayStr())
            put("bills", billsArr)
            put("reminders", remArr)
        }.toString(2)
    }

    /**
     * Imports bills and reminders from an exported JSON payload without destroying unrelated local items.
     * Returns Pair(importedBillsCount, importedRemindersCount).
     */
    fun importLocalDataJson(rawJson: String): Result<Pair<Int, Int>> = runCatching {
        val trimmed = rawJson.trim()
        require(trimmed.isNotEmpty()) { "Selected file is empty." }
        val root = org.json.JSONObject(trimmed)
        val hasBills = root.has("bills") && root.optJSONArray("bills") != null
        val hasReminders = root.has("reminders") && root.optJSONArray("reminders") != null
        require(hasBills || hasReminders) {
            "Selected file does not contain HealthIndia360 bills or reminders."
        }

        val parsedBills = mutableListOf<MedicineBill>()
        val billsArr = root.optJSONArray("bills")
        if (billsArr != null) {
            for (i in 0 until billsArr.length()) {
                val o = billsArr.optJSONObject(i) ?: continue
                val title = o.optString("title").trim()
                if (title.isBlank()) continue
                val id = o.optString("id").trim().ifBlank { UUID.randomUUID().toString() }
                parsedBills += MedicineBill(
                    id = id,
                    title = title,
                    pharmacyName = o.optString("pharmacyName").trim(),
                    amountInr = o.optDouble("amountInr", 0.0).let { if (it.isNaN() || it < 0.0) 0.0 else it },
                    date = o.optString("date", TimeUtil.todayStr()).trim().ifBlank { TimeUtil.todayStr() },
                    category = o.optString("category", "Medicine").trim().ifBlank { "Medicine" }
                )
            }
        }

        val parsedReminders = mutableListOf<MedicineReminder>()
        val remArr = root.optJSONArray("reminders")
        if (remArr != null) {
            for (i in 0 until remArr.length()) {
                val o = remArr.optJSONObject(i) ?: continue
                val medName = o.optString("medicineName").trim()
                if (medName.isBlank()) continue
                val id = o.optString("id").trim().ifBlank { UUID.randomUUID().toString() }
                val rawTime = o.optString("time", "08:00").trim()
                val validTime = if (com.healthindia360.app.reminder.MedicineReminders.parseMinuteOfDay(rawTime) != null) {
                    rawTime
                } else {
                    "08:00"
                }
                parsedReminders += MedicineReminder(
                    id = id,
                    medicineName = medName,
                    dosage = o.optString("dosage", "1 tablet").trim().ifBlank { "1 tablet" },
                    time = validTime,
                    scheduleNote = o.optString("scheduleNote", "Daily").trim().ifBlank { "Daily" },
                    enabled = o.optBoolean("enabled", true),
                    takenToday = o.optBoolean("takenToday", false),
                    snoozedUntilMillis = o.optLong("snoozedUntilMillis", 0L).coerceAtLeast(0L),
                    takenDate = o.optString("takenDate", "").trim()
                )
            }
        }

        val existingBills = repo.getBills().associateBy { it.id }.toMutableMap()
        parsedBills.forEach { existingBills[it.id] = it }
        repo.saveBills(existingBills.values.toList())

        val existingReminders = repo.getReminders().associateBy { it.id }.toMutableMap()
        parsedReminders.forEach { existingReminders[it.id] = it }
        val mergedReminders = existingReminders.values.toList()
        repo.saveReminders(mergedReminders)

        val app = getApplication<Application>()
        parsedReminders.filter { it.enabled }.forEach { reminder ->
            com.healthindia360.app.reminder.MedicineReminders.scheduleDaily(app, reminder)
        }
        refresh()
        if (parsedBills.isNotEmpty()) {
            syncManager()?.notifyLocalMutation(
                namespace = "bill",
                mutatedIds = parsedBills.map { it.id }
            )
        }
        if (parsedReminders.isNotEmpty()) {
            com.healthindia360.app.widget.triggerWellnessWidgetUpdate(app)
            syncManager()?.notifyLocalMutation(
                namespace = "reminder",
                mutatedIds = parsedReminders.map { it.id }
            )
        }
        parsedBills.size to parsedReminders.size
    }

    fun resetMedicineDemoData() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val (billIds, reminderIds) = withContext(Dispatchers.IO) {
                val existingBillIds = repo.getBills().map { it.id }
                val existingReminderIds = repo.getReminders().map { it.id }
                repo.clearAllLocalRecords()
                existingBillIds to existingReminderIds
            }
            com.healthindia360.app.reminder.MedicineReminders.cancelAll(app, reminderIds)
            refresh()
            com.healthindia360.app.widget.triggerWellnessWidgetUpdate(app)
            if (billIds.isNotEmpty()) {
                syncManager()?.notifyLocalMutation(namespace = "bill", deletedIds = billIds)
            }
            if (reminderIds.isNotEmpty()) {
                syncManager()?.notifyLocalMutation(namespace = "reminder", deletedIds = reminderIds)
            }
        }
    }
}
