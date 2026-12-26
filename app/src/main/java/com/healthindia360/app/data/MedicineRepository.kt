package com.healthindia360.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local SharedPreferences + JSON repository for Medicine features
 * (Bills, Medication Reminders, and last OCR Strip Scan).
 *
 * Starts clean with zero fake/seeded data; only real user records and
 * non-destructively merged cloud sync records are stored here.
 */
class MedicineRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getBills(): List<MedicineBill> {
        val raw = prefs.getString(KEY_BILLS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { idx ->
                val o = arr.getJSONObject(idx)
                MedicineBill(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    pharmacyName = o.optString("pharmacyName"),
                    amountInr = o.optDouble("amountInr", 0.0),
                    date = o.optString("date", TimeUtil.todayStr()),
                    category = o.optString("category", "Medicine")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun addBill(bill: MedicineBill) {
        val list = getBills().toMutableList()
        list.add(0, bill)
        saveBills(list)
    }

    fun updateBill(bill: MedicineBill) {
        val updated = getBills().map { existing ->
            if (existing.id == bill.id) bill else existing
        }
        saveBills(updated)
    }

    fun removeBill(id: String) {
        saveBills(getBills().filterNot { it.id == id })
    }

    fun saveBills(bills: List<MedicineBill>) {
        val arr = JSONArray()
        for (b in bills) {
            arr.put(
                JSONObject().apply {
                    put("id", b.id)
                    put("title", b.title)
                    put("pharmacyName", b.pharmacyName)
                    put("amountInr", b.amountInr)
                    put("date", b.date)
                    put("category", b.category)
                }
            )
        }
        prefs.edit().putString(KEY_BILLS, arr.toString()).apply()
    }

    fun getReminders(): List<MedicineReminder> {
        val raw = prefs.getString(KEY_REMINDERS, null) ?: return emptyList()
        val today = TimeUtil.todayStr()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { idx ->
                val o = arr.getJSONObject(idx)
                val rawTaken = o.optBoolean("takenToday", false)
                val rawTakenDate = o.optString("takenDate", "")
                val effectiveTaken = rawTaken && (rawTakenDate.isBlank() || rawTakenDate == today)
                MedicineReminder(
                    id = o.optString("id"),
                    medicineName = o.optString("medicineName"),
                    dosage = o.optString("dosage", "1 tablet"),
                    time = o.optString("time", "08:00"),
                    scheduleNote = o.optString("scheduleNote", "Daily"),
                    enabled = o.optBoolean("enabled", true),
                    takenToday = effectiveTaken,
                    snoozedUntilMillis = o.optLong("snoozedUntilMillis", 0L),
                    takenDate = if (effectiveTaken) rawTakenDate else ""
                )
            }
        }.getOrDefault(emptyList())
    }

    fun addReminder(reminder: MedicineReminder) {
        val list = getReminders().toMutableList()
        list.add(0, reminder)
        saveReminders(list)
    }

    fun updateReminder(
        id: String,
        medicineName: String,
        dosage: String,
        time: String,
        scheduleNote: String
    ) {
        val updated = getReminders().map { r ->
            if (r.id == id) {
                r.copy(
                    medicineName = medicineName.trim(),
                    dosage = dosage.ifBlank { r.dosage }.trim(),
                    time = time.ifBlank { r.time },
                    scheduleNote = scheduleNote.ifBlank { r.scheduleNote }.trim()
                )
            } else r
        }
        saveReminders(updated)
    }

    fun toggleReminderEnabled(id: String) {
        val updated = getReminders().map { r ->
            if (r.id == id) r.copy(enabled = !r.enabled) else r
        }
        saveReminders(updated)
    }

    fun markReminderTaken(id: String, taken: Boolean) {
        val today = TimeUtil.todayStr()
        val updated = getReminders().map { r ->
            if (r.id == id) {
                r.copy(
                    takenToday = taken,
                    snoozedUntilMillis = if (taken) 0L else r.snoozedUntilMillis,
                    takenDate = if (taken) today else ""
                )
            } else r
        }
        saveReminders(updated)
    }

    fun toggleReminderTaken(id: String) {
        val today = TimeUtil.todayStr()
        val updated = getReminders().map { r ->
            if (r.id == id) {
                val nextTaken = !r.takenToday
                r.copy(
                    takenToday = nextTaken,
                    snoozedUntilMillis = if (nextTaken) 0L else r.snoozedUntilMillis,
                    takenDate = if (nextTaken) today else ""
                )
            } else r
        }
        saveReminders(updated)
    }

    fun snoozeReminder(
        id: String,
        minutes: Int = 15,
        nowMillis: Long = System.currentTimeMillis()
    ): MedicineReminder? {
        var target: MedicineReminder? = null
        val updated = getReminders().map { r ->
            if (r.id == id) {
                r.copy(
                    takenToday = false,
                    snoozedUntilMillis = nowMillis + (minutes * 60_000L),
                    takenDate = ""
                ).also { target = it }
            } else r
        }
        saveReminders(updated)
        return target
    }

    fun removeReminder(id: String) {
        saveReminders(getReminders().filterNot { it.id == id })
    }

    fun saveReminders(reminders: List<MedicineReminder>) {
        val arr = JSONArray()
        for (r in reminders) {
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("medicineName", r.medicineName)
                    put("dosage", r.dosage)
                    put("time", r.time)
                    put("scheduleNote", r.scheduleNote)
                    put("enabled", r.enabled)
                    put("takenToday", r.takenToday)
                    put("snoozedUntilMillis", r.snoozedUntilMillis)
                    put("takenDate", r.takenDate)
                }
            )
        }
        prefs.edit().putString(KEY_REMINDERS, arr.toString()).apply()
    }

    fun clearAllLocalRecords() {
        prefs.edit()
            .remove(KEY_BILLS)
            .remove(KEY_REMINDERS)
            .apply()
    }

    /** Kept as a no-op alias so existing UI buttons do not break compilation. */
    fun resetDemoData() = clearAllLocalRecords()

    companion object {
        private const val PREFS_NAME = "healthindia360_medicine_prefs"
        private const val KEY_BILLS = "medicine_bills_json"
        private const val KEY_REMINDERS = "medicine_reminders_json"
    }
}
