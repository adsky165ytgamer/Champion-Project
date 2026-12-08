package com.healthindia360.app.ui

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.healthindia360.app.data.TimeUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class DoseSlot(val label: String, val defaultTime: String, val sortOrder: Int) {
    MORNING("Morning", "8:00 AM", 0),
    AFTERNOON("Afternoon", "2:00 PM", 1),
    NIGHT("Night", "9:00 PM", 2);

    companion object {
        fun fromName(raw: String): DoseSlot =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MORNING
    }
}

data class ScannedMedicineDraft(
    val name: String = "",
    val dosage: String = "",
    val expiryDate: String = "",
    val rawText: String = ""
)

data class ScannedMedicineRecord(
    val id: String,
    val name: String,
    val dosage: String,
    val expiryDate: String,
    val scannedAt: String
)

data class MedicineReminder(
    val id: String,
    val medicineName: String,
    val dosage: String,
    val slot: DoseSlot,
    val timeLabel: String = slot.defaultTime,
    val takenDateKey: String = ""
) {
    fun isTakenToday(today: String = TimeUtil.todayStr()): Boolean = takenDateKey == today
}

data class PharmacyBill(
    val id: String,
    val storeName: String,
    val amountInr: Int,
    val dateKey: String,
    val notes: String = ""
)

data class MedicineUiState(
    val scannedMedicines: List<ScannedMedicineRecord> = emptyList(),
    val scanDraft: ScannedMedicineDraft = ScannedMedicineDraft(),
    val reminders: List<MedicineReminder> = emptyList(),
    val bills: List<PharmacyBill> = emptyList(),
    val todayKey: String = TimeUtil.todayStr()
) {
    val remainingDosesToday: Int
        get() = reminders.count { !it.isTakenToday(todayKey) }

    val nextDueReminder: MedicineReminder?
        get() = reminders
            .filter { !it.isTakenToday(todayKey) }
            .minByOrNull { it.slot.sortOrder }

    val monthlySpendInr: Int
        get() {
            val monthPrefix = todayKey.take(7)
            return bills.filter { it.dateKey.startsWith(monthPrefix) }.sumOf { it.amountInr }
        }
}

object MedicineOcrParser {
    private val DOSAGE_REGEX = Regex("""\b(\d+(?:\.\d+)?\s*(?:mg|mcg|ml|g|iu|%))\b""", RegexOption.IGNORE_CASE)
    private val EXPIRY_REGEX = Regex("""(?i)(?:exp(?:iry)?\.?\s*[:\-]?\s*)?(\b(?:0[1-9]|1[0-2])\s*[/\-]\s*(?:20\d{2}|\d{2})\b|\b(?:JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)\s*[/\-]?\s*(?:20\d{2}|\d{2})\b)""")
    private val NOISE_PREFIX = Regex("""^(?:batch|b\.?no|mfg|mfd|exp|mrp|rs\.?|inr|rx|schedule|keep|store|dose)\b""", RegexOption.IGNORE_CASE)

    fun parse(rawText: String): ScannedMedicineDraft {
        val cleanedLines = rawText
            .lines()
            .map { it.trim() }
            .filter { it.length >= 2 }

        val dosage = DOSAGE_REGEX.find(rawText)?.groupValues?.getOrNull(1)
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()

        val expiry = EXPIRY_REGEX.find(rawText)?.groupValues?.getOrNull(1)
            ?.replace(Regex("\\s+"), "")
            ?.trim()
            .orEmpty()

        val nameCandidate = cleanedLines.firstOrNull { line ->
            val letters = line.count { it.isLetter() }
            letters >= 3 && !NOISE_PREFIX.containsMatchIn(line)
        }.orEmpty().take(48)

        return ScannedMedicineDraft(
            name = nameCandidate,
            dosage = dosage,
            expiryDate = expiry,
            rawText = rawText.trim().take(400)
        )
    }
}

class MedicineViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs: SharedPreferences =
        app.getSharedPreferences("healthindia360_medicine_prefs", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(MedicineUiState())
    val state: StateFlow<MedicineUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                loadFromPrefs()
            }
            _state.update {
                loaded.copy(scanDraft = it.scanDraft)
            }
        }
    }

    fun updateDraft(name: String, dosage: String, expiryDate: String) {
        _state.update {
            it.copy(
                scanDraft = it.scanDraft.copy(
                    name = name.take(60),
                    dosage = dosage.take(30),
                    expiryDate = expiryDate.take(24)
                )
            )
        }
    }

    fun onOcrTextDetected(rawText: String) {
        if (rawText.isBlank()) return
        val parsed = MedicineOcrParser.parse(rawText)
        _state.update { current ->
            val prev = current.scanDraft
            current.copy(
                scanDraft = ScannedMedicineDraft(
                    name = parsed.name.ifBlank { prev.name },
                    dosage = parsed.dosage.ifBlank { prev.dosage },
                    expiryDate = parsed.expiryDate.ifBlank { prev.expiryDate },
                    rawText = parsed.rawText
                )
            )
        }
    }

    fun loadSampleStrip() {
        val sampleRaw = "DOLO-650 IP\nParacetamol Tablets 650 mg\nB.No DL4821  MFG 12/2025\nEXP 11/2027  MRP Rs.34"
        _state.update {
            it.copy(
                scanDraft = ScannedMedicineDraft(
                    name = "Dolo 650 (Paracetamol)",
                    dosage = "650 mg",
                    expiryDate = "11/2027",
                    rawText = sampleRaw
                )
            )
        }
    }

    fun saveScannedMedicine(
        name: String,
        dosage: String,
        expiryDate: String,
        addDailyReminder: Boolean = false,
        slot: DoseSlot = DoseSlot.MORNING
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        val cleanDosage = dosage.trim().ifBlank { "1 tab" }
        val cleanExpiry = expiryDate.trim().ifBlank { "Not listed" }

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val current = loadFromPrefs()
                val record = ScannedMedicineRecord(
                    id = UUID.randomUUID().toString(),
                    name = cleanName,
                    dosage = cleanDosage,
                    expiryDate = cleanExpiry,
                    scannedAt = "${TimeUtil.todayStr()} ${TimeUtil.nowTime()}"
                )
                val updatedScans = (listOf(record) + current.scannedMedicines).take(20)
                saveScans(updatedScans)

                if (addDailyReminder) {
                    val reminder = MedicineReminder(
                        id = UUID.randomUUID().toString(),
                        medicineName = cleanName,
                        dosage = cleanDosage,
                        slot = slot,
                        timeLabel = slot.defaultTime
                    )
                    saveReminders((current.reminders + reminder).sortedBy { it.slot.sortOrder })
                }
            }
            _state.update { it.copy(scanDraft = ScannedMedicineDraft()) }
            refresh()
        }
    }

    fun removeScannedMedicine(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val current = loadFromPrefs()
                saveScans(current.scannedMedicines.filterNot { it.id == id })
            }
            refresh()
        }
    }

    fun addReminder(medicineName: String, dosage: String, slot: DoseSlot) {
        val cleanName = medicineName.trim()
        if (cleanName.isBlank()) return
        val cleanDosage = dosage.trim().ifBlank { "1 dose" }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val current = loadFromPrefs()
                val reminder = MedicineReminder(
                    id = UUID.randomUUID().toString(),
                    medicineName = cleanName,
                    dosage = cleanDosage,
                    slot = slot,
                    timeLabel = slot.defaultTime
                )
                saveReminders((current.reminders + reminder).sortedBy { it.slot.sortOrder })
            }
            refresh()
        }
    }

    fun toggleReminderTaken(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val today = TimeUtil.todayStr()
                val current = loadFromPrefs()
                val updated = current.reminders.map { rem ->
                    if (rem.id == id) {
                        rem.copy(takenDateKey = if (rem.isTakenToday(today)) "" else today)
                    } else {
                        rem
                    }
                }
                saveReminders(updated)
            }
            refresh()
        }
    }

    fun markNextDoseTaken() {
        val next = _state.value.nextDueReminder ?: return
        toggleReminderTaken(next.id)
    }

    fun removeReminder(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val current = loadFromPrefs()
                saveReminders(current.reminders.filterNot { it.id == id })
            }
            refresh()
        }
    }

    fun addBill(storeName: String, amountInr: Int, notes: String = "") {
        val cleanStore = storeName.trim()
        if (cleanStore.isBlank() || amountInr <= 0) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val current = loadFromPrefs()
                val bill = PharmacyBill(
                    id = UUID.randomUUID().toString(),
                    storeName = cleanStore,
                    amountInr = amountInr,
                    dateKey = TimeUtil.todayStr(),
                    notes = notes.trim().take(80)
                )
                saveBills(listOf(bill) + current.bills)
            }
            refresh()
        }
    }

    fun removeBill(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val current = loadFromPrefs()
                saveBills(current.bills.filterNot { it.id == id })
            }
            refresh()
        }
    }

    fun loadDemoData() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val today = TimeUtil.todayStr()
                val scans = listOf(
                    ScannedMedicineRecord(
                        id = "demo_scan_1",
                        name = "Dolo 650 (Paracetamol)",
                        dosage = "650 mg",
                        expiryDate = "11/2027",
                        scannedAt = "$today 09:15"
                    ),
                    ScannedMedicineRecord(
                        id = "demo_scan_2",
                        name = "Shelcal 500 Calcium + D3",
                        dosage = "500 mg",
                        expiryDate = "08/2028",
                        scannedAt = "$today 09:18"
                    )
                )
                val reminders = listOf(
                    MedicineReminder(
                        id = "demo_rem_1",
                        medicineName = "Vitamin D3 + Calcium",
                        dosage = "500 mg",
                        slot = DoseSlot.MORNING,
                        timeLabel = "8:00 AM",
                        takenDateKey = today
                    ),
                    MedicineReminder(
                        id = "demo_rem_2",
                        medicineName = "Metformin SR",
                        dosage = "500 mg",
                        slot = DoseSlot.AFTERNOON,
                        timeLabel = "2:00 PM",
                        takenDateKey = ""
                    ),
                    MedicineReminder(
                        id = "demo_rem_3",
                        medicineName = "Ashwagandha Recovery",
                        dosage = "300 mg",
                        slot = DoseSlot.NIGHT,
                        timeLabel = "9:00 PM",
                        takenDateKey = ""
                    )
                )
                val bills = listOf(
                    PharmacyBill(
                        id = "demo_bill_1",
                        storeName = "Apollo Pharmacy",
                        amountInr = 740,
                        dateKey = today,
                        notes = "Monthly supplements & strips"
                    ),
                    PharmacyBill(
                        id = "demo_bill_2",
                        storeName = "Jan Aushadhi Kendra",
                        amountInr = 320,
                        dateKey = today,
                        notes = "Generic tablets refill"
                    )
                )
                saveScans(scans)
                saveReminders(reminders)
                saveBills(bills)
            }
            refresh()
        }
    }

    private fun loadFromPrefs(): MedicineUiState {
        val today = TimeUtil.todayStr()
        val scans = parseScans(prefs.getString(KEY_SCANS, null))
        val reminders = parseReminders(prefs.getString(KEY_REMINDERS, null))
        val bills = parseBills(prefs.getString(KEY_BILLS, null))
        return MedicineUiState(
            scannedMedicines = scans,
            reminders = reminders.sortedBy { it.slot.sortOrder },
            bills = bills,
            todayKey = today
        )
    }

    private fun saveScans(scans: List<ScannedMedicineRecord>) {
        val arr = JSONArray()
        scans.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("dosage", s.dosage)
                put("expiryDate", s.expiryDate)
                put("scannedAt", s.scannedAt)
            })
        }
        prefs.edit().putString(KEY_SCANS, arr.toString()).apply()
    }

    private fun saveReminders(reminders: List<MedicineReminder>) {
        val arr = JSONArray()
        reminders.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("medicineName", r.medicineName)
                put("dosage", r.dosage)
                put("slot", r.slot.name)
                put("timeLabel", r.timeLabel)
                put("takenDateKey", r.takenDateKey)
            })
        }
        prefs.edit().putString(KEY_REMINDERS, arr.toString()).apply()
    }

    private fun saveBills(bills: List<PharmacyBill>) {
        val arr = JSONArray()
        bills.forEach { b ->
            arr.put(JSONObject().apply {
                put("id", b.id)
                put("storeName", b.storeName)
                put("amountInr", b.amountInr)
                put("dateKey", b.dateKey)
                put("notes", b.notes)
            })
        }
        prefs.edit().putString(KEY_BILLS, arr.toString()).apply()
    }

    private fun parseScans(raw: String?): List<ScannedMedicineRecord> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            ScannedMedicineRecord(
                id = o.optString("id"),
                name = o.optString("name"),
                dosage = o.optString("dosage"),
                expiryDate = o.optString("expiryDate"),
                scannedAt = o.optString("scannedAt")
            )
        }
    }.getOrDefault(emptyList())

    private fun parseReminders(raw: String?): List<MedicineReminder> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val slot = DoseSlot.fromName(o.optString("slot"))
            MedicineReminder(
                id = o.optString("id"),
                medicineName = o.optString("medicineName"),
                dosage = o.optString("dosage"),
                slot = slot,
                timeLabel = o.optString("timeLabel", slot.defaultTime),
                takenDateKey = o.optString("takenDateKey")
            )
        }
    }.getOrDefault(emptyList())

    private fun parseBills(raw: String?): List<PharmacyBill> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            PharmacyBill(
                id = o.optString("id"),
                storeName = o.optString("storeName"),
                amountInr = o.optInt("amountInr", 0),
                dateKey = o.optString("dateKey"),
                notes = o.optString("notes")
            )
        }
    }.getOrDefault(emptyList())

    companion object {
        private const val KEY_SCANS = "scanned_medicines_json"
        private const val KEY_REMINDERS = "medicine_reminders_json"
        private const val KEY_BILLS = "pharmacy_bills_json"
    }
}
