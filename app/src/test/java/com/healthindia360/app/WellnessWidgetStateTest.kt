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

    @Test
    fun `extended widget snapshot aggregates hydration steps exercise sleep and readiness safely`() {
        val waterEntries = listOf(
            com.healthindia360.app.data.WaterEntry("w1", "08:00", 500, "2026-12-28", com.healthindia360.app.data.WaterEntry.EntryType.ONE_OFF, true, null),
            com.healthindia360.app.data.WaterEntry("w2", "11:00", 500, "2026-12-28", com.healthindia360.app.data.WaterEntry.EntryType.HOURLY, false, "sch1"),
            com.healthindia360.app.data.WaterEntry("w_old", "20:00", 1000, "2026-12-27", com.healthindia360.app.data.WaterEntry.EntryType.ONE_OFF, true, null)
        )
        val stepEntries = listOf(
            StepEntry(id = "s1", steps = 4000, date = "2026-12-28", walkType = WalkType.BRISK, time = "09:00")
        )
        val exerciseEntries = listOf(
            com.healthindia360.app.data.ExerciseEntry(id = "e1", minutes = 20, date = "2026-12-28", time = "07:00"),
            com.healthindia360.app.data.ExerciseEntry(id = "e2", minutes = 10, date = "2026-12-28", time = "18:00")
        )
        val sleepEntries = listOf(
            com.healthindia360.app.data.SleepEntry(id = "sl1", dateKey = "2026-12-28", bedtime = "23:00", wakeTime = "06:30", durationMinutes = 450)
        )
        val reminders = listOf(
            MedicineReminder(
                id = "r1",
                medicineName = "ConfidentialMedicine",
                dosage = "650mg",
                time = "14:00",
                scheduleNote = "OCR Rx Note INR 999",
                enabled = true,
                takenToday = false
            )
        )

        val extended = com.healthindia360.app.widget.mapToExtendedWellnessWidgetSnapshot(
            waterEntries = waterEntries,
            waterGoalMl = 2000,
            stepEntries = stepEntries,
            stepsGoal = 8000,
            exerciseEntries = exerciseEntries,
            exerciseGoalMinutes = 30,
            sleepEntries = sleepEntries,
            sleepGoalHours = 8.0,
            reminders = reminders,
            todayDate = "2026-12-28",
            currentMinuteOfDay = 10 * 60
        )

        assertEquals(500, extended.waterMl)
        assertEquals(25, extended.waterPercent)
        assertEquals("500 ml", extended.waterShortText)
        assertEquals(4000, extended.base.todaySteps)
        assertEquals(30, extended.exerciseMinutes)
        assertEquals(100, extended.exercisePercent)
        assertEquals(2, extended.exerciseSessions)
        assertEquals(450, extended.sleepMinutes)
        assertEquals("7.5h", extended.sleepHoursLabel)
        assertEquals(1, extended.base.dueReminderCount)
        assertEquals("2:00 PM", extended.base.nextReminderTimeLabel)
        org.junit.Assert.assertTrue(extended.readinessScore in 1..100)

        val allText = listOfNotNull(
            extended.base.stepsSummaryText,
            extended.base.reminderSummaryText,
            extended.waterSummaryText,
            extended.exerciseSummaryText,
            extended.sleepSummaryText,
            extended.readinessStatus
        ).joinToString(" | ")
        assertFalse(allText.contains("ConfidentialMedicine"))
        assertFalse(allText.contains("650mg"))
        assertFalse(allText.contains("OCR"))
        assertFalse(allText.contains("999"))
    }

    @Test
    fun `resize tiers adapt continuously across compact strip medium and expanded bounds`() {
        assertEquals(
            com.healthindia360.app.widget.WidgetSizeTier.TINY,
            com.healthindia360.app.widget.resolveWidgetSizeTier(
                androidx.compose.ui.unit.DpSize(androidx.compose.ui.unit.Dp(90f), androidx.compose.ui.unit.Dp(90f))
            )
        )
        assertEquals(
            com.healthindia360.app.widget.WidgetSizeTier.STRIP,
            com.healthindia360.app.widget.resolveWidgetSizeTier(
                androidx.compose.ui.unit.DpSize(androidx.compose.ui.unit.Dp(260f), androidx.compose.ui.unit.Dp(96f))
            )
        )
        assertEquals(
            com.healthindia360.app.widget.WidgetSizeTier.COMPACT,
            com.healthindia360.app.widget.resolveWidgetSizeTier(
                androidx.compose.ui.unit.DpSize(androidx.compose.ui.unit.Dp(170f), androidx.compose.ui.unit.Dp(170f))
            )
        )
        assertEquals(
            com.healthindia360.app.widget.WidgetSizeTier.MEDIUM,
            com.healthindia360.app.widget.resolveWidgetSizeTier(
                androidx.compose.ui.unit.DpSize(androidx.compose.ui.unit.Dp(290f), androidx.compose.ui.unit.Dp(180f))
            )
        )
        assertEquals(
            com.healthindia360.app.widget.WidgetSizeTier.EXPANDED,
            com.healthindia360.app.widget.resolveWidgetSizeTier(
                androidx.compose.ui.unit.DpSize(androidx.compose.ui.unit.Dp(340f), androidx.compose.ui.unit.Dp(290f))
            )
        )
    }
}
