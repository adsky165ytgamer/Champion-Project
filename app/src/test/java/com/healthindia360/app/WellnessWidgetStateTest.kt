package com.healthindia360.app

import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.data.StepEntry
import com.healthindia360.app.data.WalkType
import com.healthindia360.app.widget.mapToWellnessWidgetSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class WellnessWidgetStateTest {

    @Test
    fun `empty state shows zero steps and no active reminders`() {
        val snapshot = mapToWellnessWidgetSnapshot(
            stepEntries = emptyList(),
            stepsGoal = 8000,
            reminders = emptyList(),
            todayDate = "2026-12-28",
            currentMinuteOfDay = 9 * 60
        )

        assertEquals(0, snapshot.todaySteps)
        assertEquals(8000, snapshot.stepsGoal)
        assertEquals(0, snapshot.stepsProgressPercent)
        assertEquals("0 / 8,000 steps", snapshot.stepsSummaryText)
        assertEquals(0, snapshot.activeReminderCount)
        assertEquals(0, snapshot.dueReminderCount)
        assertNull(snapshot.nextReminderTimeLabel)
        assertEquals("No active reminders", snapshot.reminderSummaryText)
    }

    @Test
    fun `aggregates only today steps and selects next upcoming reminder without leaking sensitive text`() {
        val entries = listOf(
            StepEntry(id = "s1", steps = 2500, date = "2026-12-28", walkType = WalkType.BRISK, time = "07:30"),
            StepEntry(id = "s2", steps = 1500, date = "2026-12-28", walkType = WalkType.CASUAL, time = "10:15"),
            StepEntry(id = "s_old", steps = 9000, date = "2026-12-27", walkType = WalkType.CASUAL, time = "18:00")
        )
        val reminders = listOf(
            MedicineReminder(
                id = "r1",
                medicineName = "SecretPrescriptionName",
                dosage = "500mg SecretDose",
                time = "08:00",
                scheduleNote = "OCR Rx Strip Sensitive Note",
                enabled = true,
                takenToday = true
            ),
            MedicineReminder(
                id = "r2",
                medicineName = "HiddenTabletTwo",
                dosage = "1 tablet",
                time = "13:30",
                scheduleNote = "Bill INR 450",
                enabled = true,
                takenToday = false
            ),
            MedicineReminder(
                id = "r3",
                medicineName = "NightCapsule",
                dosage = "2 capsules",
                time = "21:30",
                scheduleNote = "Before bed",
                enabled = true,
                takenToday = false
            ),
            MedicineReminder(
                id = "r4",
                medicineName = "PausedDrug",
                dosage = "10mg",
                time = "10:00",
                scheduleNote = "Paused",
                enabled = false,
                takenToday = false
            )
        )

        val snapshot = mapToWellnessWidgetSnapshot(
            stepEntries = entries,
            stepsGoal = 8000,
            reminders = reminders,
            todayDate = "2026-12-28",
            currentMinuteOfDay = 11 * 60
        )

        assertEquals(4000, snapshot.todaySteps)
        assertEquals(50, snapshot.stepsProgressPercent)
        assertEquals("4,000 / 8,000 steps", snapshot.stepsSummaryText)
        assertEquals(3, snapshot.activeReminderCount)
        assertEquals(2, snapshot.dueReminderCount)
        assertEquals("1:30 PM", snapshot.nextReminderTimeLabel)
        assertEquals("2 due · Next 1:30 PM", snapshot.reminderSummaryText)

        // Strict non-sensitive check: medication names, dosages, bills, and OCR text must never leak
        val combinedWidgetText = listOfNotNull(
            snapshot.stepsSummaryText,
            snapshot.reminderSummaryText,
            snapshot.nextReminderTimeLabel
        ).joinToString(" | ")
        assertFalse(combinedWidgetText.contains("SecretPrescriptionName"))
        assertFalse(combinedWidgetText.contains("HiddenTabletTwo"))
        assertFalse(combinedWidgetText.contains("NightCapsule"))
        assertFalse(combinedWidgetText.contains("PausedDrug"))
        assertFalse(combinedWidgetText.contains("500mg"))
        assertFalse(combinedWidgetText.contains("OCR"))
        assertFalse(combinedWidgetText.contains("Bill"))
    }

    @Test
    fun `when all active doses are taken shows completion summary and caps step progress at 100`() {
        val entries = listOf(
            StepEntry(id = "s1", steps = 11200, date = "2026-12-28", walkType = WalkType.BRISK, time = "08:00")
        )
        val reminders = listOf(
            MedicineReminder(
                id = "r1",
                medicineName = "Vitamin D3",
                dosage = "1 capsule",
                time = "08:30",
                scheduleNote = "Morning",
                enabled = true,
                takenToday = true
            ),
            MedicineReminder(
                id = "r2",
                medicineName = "Omega 3",
                dosage = "1 capsule",
                time = "20:00",
                scheduleNote = "Dinner",
                enabled = true,
                takenToday = true
            )
        )

        val snapshot = mapToWellnessWidgetSnapshot(
            stepEntries = entries,
            stepsGoal = 8000,
            reminders = reminders,
            todayDate = "2026-12-28",
            currentMinuteOfDay = 21 * 60
        )

        assertEquals(100, snapshot.stepsProgressPercent)
        assertEquals(0, snapshot.dueReminderCount)
        assertEquals("All 2 done today", snapshot.reminderSummaryText)
        assertFalse(snapshot.reminderSummaryText.contains("Vitamin"))
        assertFalse(snapshot.reminderSummaryText.contains("Omega"))
    }
}
