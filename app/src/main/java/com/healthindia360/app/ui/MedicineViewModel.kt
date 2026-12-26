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
    val pharmacies: List<NearbyPharmacy> = MedicineStripParser.fallbackPharmacies,
    val locationStatus: String = "Tap Use location for live nearby pharmacies",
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

    private val _state = MutableStateFlow(MedicineUiState())
    val state: StateFlow<MedicineUiState> = _state.asStateFlow()

    private var ocrJob: Job? = null
    private var billScanJob: Job? = null
    private var pharmacyJob: Job? = null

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
            syncManager()?.notifyLocalMutation(namespace = "reminder", mutatedIds = listOf(id))
        }
    }

    fun removeReminder(id: String) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.removeReminder(id) }
            com.healthindia360.app.reminder.MedicineReminders.cancel(app, id)
            refresh()
            syncManager()?.notifyLocalMutation(namespace = "reminder", deletedIds = listOf(id))
        }
    }

    fun updatePharmacyQuery(query: String) {
        _state.update { it.copy(pharmacyQuery = query) }
    }

    fun toggleOnly24Hours() {
        _state.update { it.copy(only24Hours = !it.only24Hours) }
    }

    fun refreshNearbyLocation(permissionGranted: Boolean? = null) {
        val app = getApplication<Application>()
        val hasPermission = permissionGranted ?: NearbyPharmacyService.hasLocationPermission(app)
        if (!hasPermission) {
            pharmacyJob?.cancel()
            _state.update {
                it.copy(
                    isLoadingPharmacies = false,
                    isLivePharmacyList = false,
                    pharmacies = MedicineStripParser.fallbackPharmacies,
                    locationStatus = "Location permission not granted — showing offline fallback directory"
                )
            }
            return
        }

        pharmacyJob?.cancel()
        pharmacyJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isLoadingPharmacies = true,
                    locationStatus = "Finding your location…"
                )
            }
            val loc = withContext(Dispatchers.IO) {
                NearbyPharmacyService.resolveCurrentLocation(app)
            }
            if (loc == null) {
                _state.update {
                    it.copy(
                        isLoadingPharmacies = false,
                        isLivePharmacyList = false,
                        pharmacies = MedicineStripParser.fallbackPharmacies,
                        locationStatus = "Location fix unavailable — enable GPS/Location or tap Open Maps"
                    )
                }
                return@launch
            }

            val coords = String.format(Locale.US, "%.3f, %.3f", loc.latitude, loc.longitude)
            val locality = NearbyPharmacyService.reverseGeocodeLocality(app, loc.latitude, loc.longitude)
            val areaLabel = locality ?: coords
            _state.update {
                it.copy(locationStatus = "Searching OpenStreetMap pharmacies near $areaLabel…")
            }

            try {
                val liveList = NearbyPharmacyService.fetchOverpassPharmacies(loc.latitude, loc.longitude)
                _state.update {
                    it.copy(
                        isLoadingPharmacies = false,
                        isLivePharmacyList = true,
                        pharmacies = liveList,
                        locationStatus = if (liveList.isNotEmpty()) {
                            "Live · ${liveList.size} pharmacies near $areaLabel"
                        } else {
                            "No pharmacies mapped within 5 km of $areaLabel — tap Open Maps"
                        }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update {
                    it.copy(
                        isLoadingPharmacies = false,
                        isLivePharmacyList = false,
                        pharmacies = MedicineStripParser.fallbackPharmacies,
                        locationStatus = "Network offline near $areaLabel — showing fallback directory"
                    )
                }
            }
        }
    }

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
            if (billIds.isNotEmpty()) {
                syncManager()?.notifyLocalMutation(namespace = "bill", deletedIds = billIds)
            }
            if (reminderIds.isNotEmpty()) {
                syncManager()?.notifyLocalMutation(namespace = "reminder", deletedIds = reminderIds)
            }
        }
    }
}
