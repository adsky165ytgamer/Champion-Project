package com.healthindia360.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local SharedPreferences + JSON repository for Medicine features
 * (Bills, Medication Reminders, and last OCR Strip Scan).
 *
 * Pre-seeds sensible Indian demo records once on first install so every Medicine
 * screen opens immediately ready for a live demo, while persisting user edits cleanly.
 */
class MedicineRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        ensureSeededOnce()
    }

    @Synchronized
    private fun ensureSeededOnce() {
        if (prefs.getBoolean(KEY_SEEDED, false)) return
        val today = TimeUtil.todayStr()
        val initialBills = listOf(
            MedicineBill(
                id = "bill_seed_1",
                title = "Dolo 650 mg + ORS Pack",
                pharmacyName = "Apollo Pharmacy 24x7",
                amountInr = 145.0,
                date = today,
                category = "Fever & Hydration"
            ),
            MedicineBill(
                id = "bill_seed_2",
                title = "Vitamin D3 60K Weekly",
                pharmacyName = "MedPlus Care Store",
                amountInr = 210.0,
                date = today,
                category = "Supplement"
            )
        )
        val initialReminders = listOf(
            MedicineReminder(
                id = "rem_seed_1",
                medicineName = "Dolo 650 mg",
                dosage = "1 tablet",
                time = "08:30",
                scheduleNote = "After breakfast",
                enabled = true,
                takenToday = false
            ),
            MedicineReminder(
                id = "rem_seed_2",
                medicineName = "Shelcal 500 mg",
                dosage = "1 tablet",
                time = "13:30",
                scheduleNote = "After lunch",
                enabled = true,
                takenToday = true
            ),
            MedicineReminder(
                id = "rem_seed_3",
                medicineName = "Pan-D Capsule",
                dosage = "1 capsule",
                time = "20:00",
                scheduleNote = "Before dinner",
                enabled = false,
                takenToday = false
            )
        )
        saveBills(initialBills)
        saveReminders(initialReminders)
        prefs.edit().putBoolean(KEY_SEEDED, true).apply()
    }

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

    fun removeBill(id: String) {
        saveBills(getBills().filterNot { it.id == id })
    }

    private fun saveBills(bills: List<MedicineBill>) {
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
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { idx ->
                val o = arr.getJSONObject(idx)
                MedicineReminder(
                    id = o.optString("id"),
                    medicineName = o.optString("medicineName"),
                    dosage = o.optString("dosage", "1 tablet"),
                    time = o.optString("time", "08:00"),
                    scheduleNote = o.optString("scheduleNote", "Daily"),
                    enabled = o.optBoolean("enabled", true),
                    takenToday = o.optBoolean("takenToday", false)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun addReminder(reminder: MedicineReminder) {
        val list = getReminders().toMutableList()
        list.add(0, reminder)
        saveReminders(list)
    }

    fun toggleReminderEnabled(id: String) {
        val updated = getReminders().map { r ->
            if (r.id == id) r.copy(enabled = !r.enabled) else r
        }
        saveReminders(updated)
    }

    fun toggleReminderTaken(id: String) {
        val updated = getReminders().map { r ->
            if (r.id == id) r.copy(takenToday = !r.takenToday) else r
        }
        saveReminders(updated)
    }

    fun removeReminder(id: String) {
        saveReminders(getReminders().filterNot { it.id == id })
    }

    private fun saveReminders(reminders: List<MedicineReminder>) {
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
                }
            )
        }
        prefs.edit().putString(KEY_REMINDERS, arr.toString()).apply()
    }

    fun resetDemoData() {
        prefs.edit().putBoolean(KEY_SEEDED, false).apply()
        ensureSeededOnce()
    }

    companion object {
        private const val PREFS_NAME = "healthindia360_medicine_prefs"
        private const val KEY_SEEDED = "medicine_seeded_v1"
        private const val KEY_BILLS = "medicine_bills_json"
        private const val KEY_REMINDERS = "medicine_reminders_json"
    }
}
