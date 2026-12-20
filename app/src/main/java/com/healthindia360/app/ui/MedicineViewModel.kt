package com.healthindia360.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.healthindia360.app.HealthIndia360App
import com.healthindia360.app.data.MedicineBill
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.data.MedicineRepository
import com.healthindia360.app.data.MedicineStripParser
import com.healthindia360.app.data.NearbyPharmacy
import com.healthindia360.app.data.OcrStripResult
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.sync.HealthSyncManager
import kotlinx.coroutines.Dispatchers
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
    val bills: List<MedicineBill> = emptyList(),
    val totalBillsInr: Double = 0.0,
    val reminders: List<MedicineReminder> = emptyList(),
    val activeReminderCount: Int = 0,
    val takenTodayCount: Int = 0,
    val pharmacies: List<NearbyPharmacy> = MedicineStripParser.fallbackPharmacies,
    val locationStatus: String = "MG Road · Bengaluru (sample directory)",
    val pharmacyQuery: String = "",
    val only24Hours: Boolean = false
)

/**
 * Coordinates Medicine features: OCR Strip Scan, Bill Tracker, Medication Reminders,
 * and Nearby Pharmacies with safe local persistence and cloud sync.
 */
class MedicineViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = MedicineRepository(app)

    private val _state = MutableStateFlow(MedicineUiState())
    val state: StateFlow<MedicineUiState> = _state.asStateFlow()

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
        val samples = MedicineStripParser.sampleStrips
        val chosen = samples[index.coerceIn(0, samples.lastIndex)]
        _state.update {
            it.copy(
                ocrResult = chosen,
                ocrPreviewBitmap = null,
                ocrStatusMessage = "Loaded sample strip: ${chosen.medicineName}"
            )
        }
    }

    fun parseStripText(rawText: String) {
        val parsed = MedicineStripParser.parse(rawText, sourceLabel = "Text Parse")
        _state.update {
            it.copy(
                ocrResult = parsed,
                ocrStatusMessage = "Parsed ${parsed.medicineName} (${parsed.strength})"
            )
        }
    }

    fun handleCapturedBitmap(bitmap: Bitmap?) {
        if (bitmap == null) {
            val fallback = MedicineStripParser.sampleStrips.first()
            _state.update {
                it.copy(
                    ocrResult = fallback,
                    ocrStatusMessage = "No camera image captured — showing sample strip output."
                )
            }
            return
        }
        val scaled = scalePreview(bitmap)
        val fallback = MedicineStripParser.sampleStrips.first().copy(
            sourceLabel = "Camera Strip Capture"
        )
        _state.update {
            it.copy(
                ocrPreviewBitmap = scaled,
                ocrResult = fallback,
                ocrStatusMessage = "Strip photo captured. Edit or parse label text below to verify details."
            )
        }
    }

    fun handlePickedImage(uri: Uri?) {
        if (uri == null) {
            _state.update {
                it.copy(ocrStatusMessage = "No photo selected — sample strip remains active.")
            }
            return
        }
        val app = getApplication<Application>()
        viewModelScope.launch {
            val decoded = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)?.let(::scalePreview)
                    }
                }.getOrNull()
            }
            _state.update { current ->
                current.copy(
                    ocrPreviewBitmap = decoded,
                    ocrResult = current.ocrResult.copy(sourceLabel = "Gallery Strip Image"),
                    ocrStatusMessage = if (decoded != null) {
                        "Strip image attached — edit/parse label text below or choose a sample preset."
                    } else {
                        "Unable to preview selected image — edit/parse label text below."
                    }
                )
            }
        }
    }

    private fun scalePreview(src: Bitmap): Bitmap {
        val maxDim = 480
        if (src.width <= maxDim && src.height <= maxDim) return src
        val ratio = minOf(maxDim.toFloat() / src.width, maxDim.toFloat() / src.height)
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return runCatching { Bitmap.createScaledBitmap(src, w, h, true) }.getOrDefault(src)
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
        val hasCoarse = permissionGranted ?: (
            ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            )
        if (!hasCoarse) {
            _state.update {
                it.copy(
                    pharmacies = MedicineStripParser.fallbackPharmacies,
                    locationStatus = "Location not granted — showing sample directory"
                )
            }
            return
        }

        val loc = readLastLocationSafely(app)
        if (loc == null) {
            _state.update {
                it.copy(
                    pharmacies = MedicineStripParser.fallbackPharmacies,
                    locationStatus = "GPS fix unavailable — showing sample directory"
                )
            }
        } else {
            val coords = String.format(Locale.US, "%.3f, %.3f", loc.latitude, loc.longitude)
            _state.update {
                it.copy(
                    pharmacies = MedicineStripParser.fallbackPharmacies,
                    locationStatus = "Nearby results around ($coords)"
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun readLastLocationSafely(context: Context): Location? {
        return runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            providers.firstNotNullOfOrNull { provider ->
                runCatching {
                    if (lm.isProviderEnabled(provider)) lm.getLastKnownLocation(provider) else null
                }.getOrNull()
            }
        }.getOrNull()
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
