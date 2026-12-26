package com.healthindia360.app

import android.app.Application
import android.content.ComponentName
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import com.healthindia360.app.ai.MedicineVisionScanner
import com.healthindia360.app.data.MedicineBill
import com.healthindia360.app.data.MedicineRepository
import com.healthindia360.app.data.NearbyPharmacyService
import com.projectdown.stack.ui.DownHaptics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VisionPharmacyAndInsetsTest {

    @Test
    fun overpassJsonParsesNodesAndWaysAndSortsByHaversineDistance() {
        val sampleJson = """
            {
              "elements": [
                {
                  "type": "node",
                  "id": 202,
                  "lat": 12.9916,
                  "lon": 77.6146,
                  "tags": {
                    "amenity": "pharmacy",
                    "name": "Far Chemist",
                    "addr:street": "Ulsoor Road",
                    "addr:city": "Bengaluru",
                    "opening_hours": "Mo-Sa 09:00-21:00",
                    "dispensing": "yes"
                  }
                },
                {
                  "type": "way",
                  "id": 101,
                  "center": { "lat": 12.9720, "lon": 77.5950 },
                  "tags": {
                    "amenity": "pharmacy",
                    "name": "Apollo Pharmacy",
                    "addr:housenumber": "12",
                    "addr:street": "MG Road",
                    "contact:phone": "+91 1860 500 0101",
                    "opening_hours": "24/7",
                    "wheelchair": "yes"
                  }
                }
              ]
            }
        """.trimIndent()

        val list = NearbyPharmacyService.parseOverpassJson(
            json = sampleJson,
            userLat = 12.9716,
            userLon = 77.5946
        )

        assertEquals(2, list.size)
        assertEquals("Apollo Pharmacy", list[0].name)
        assertTrue(list[0].is24Hours)
        assertEquals("+91 1860 500 0101", list[0].phone)
        assertEquals(12.9720, list[0].latitude, 0.0001)
        assertEquals(77.5950, list[0].longitude, 0.0001)
        assertTrue(list[0].distanceKm < list[1].distanceKm)
        assertEquals("Far Chemist", list[1].name)
        assertEquals("", list[1].phone)
        assertTrue(list[1].services.contains("Prescription"))
    }

    @Test
    fun medicineVisionParsersHandleMarkdownFencesAndNormalizeCategories() {
        val fencedStrip = """
            ```json
            {
              "medicineName": "Augmentin 625 Duo",
              "strength": "625 mg",
              "composition": "Amoxycillin 500mg + Clavulanic Acid 125mg",
              "expiryDate": "12/2027",
              "mrpInr": 223.5,
              "manufacturer": "GSK",
              "usageNote": "Take after meals as prescribed.",
              "rawText": "AUGMENTIN 625 DUO GSK"
            }
            ```
        """.trimIndent()

        val strip = MedicineVisionScanner.parseStripJson(fencedStrip)
        assertEquals("Augmentin 625 Duo", strip.medicineName)
        assertEquals("625 mg", strip.strength)
        assertEquals("12/2027", strip.expiryDate)
        assertEquals(223.5, strip.mrpInr, 0.01)
        assertEquals("Gemini Vision", strip.sourceLabel)

        val billDraft = MedicineVisionScanner.parseReceiptJson(
            """{"title":"CBC Blood Panel","pharmacyName":"Thyrocare","amountInr":499.0,"category":"lab"}"""
        )
        assertEquals("CBC Blood Panel", billDraft.title)
        assertEquals("Thyrocare", billDraft.pharmacyName)
        assertEquals(499.0, billDraft.amountInr, 0.01)
        assertEquals("Lab", billDraft.category)

        val fallbackCat = MedicineVisionScanner.parseReceiptJson(
            """{"title":"Misc Bill","pharmacyName":"","amountInr":120.0,"category":"unknown"}"""
        )
        assertEquals("Medicine", fallbackCat.category)
        assertEquals("Pharmacy / Clinic", fallbackCat.pharmacyName)
    }

    @Test
    fun medicineRepositoryUpdateBillReplacesExistingEntry() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val repo = MedicineRepository(context)
        repo.clearAllLocalRecords()

        val original = MedicineBill(
            id = "b_edit_1",
            title = "Initial Bill",
            pharmacyName = "MedPlus",
            amountInr = 150.0,
            date = "2026-12-25",
            category = "Medicine"
        )
        repo.addBill(original)
        repo.updateBill(
            original.copy(
                title = "Updated Lab Bill",
                pharmacyName = "Dr Lal PathLabs",
                amountInr = 650.0,
                category = "Lab"
            )
        )

        val bills = repo.getBills()
        assertEquals(1, bills.size)
        assertEquals("Updated Lab Bill", bills[0].title)
        assertEquals("Dr Lal PathLabs", bills[0].pharmacyName)
        assertEquals(650.0, bills[0].amountInr, 0.01)
        assertEquals("Lab", bills[0].category)
    }

    @Test
    fun mainActivityDeclaresAdjustResizeSoftInputMode() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val info = context.packageManager.getActivityInfo(
            ComponentName(context.packageName, MainActivity::class.java.name),
            0
        )
        val adjust = info.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE, adjust)
    }

    @Test
    fun downHapticsPerformsStrongConstantsAndRespectsDisabledFlag() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val recorded = mutableListOf<Int>()
        val view = object : View(context) {
            override fun performHapticFeedback(feedbackConstant: Int): Boolean {
                recorded += feedbackConstant
                return true
            }
        }

        DownHaptics.selectionTick(view, enabled = false)
        DownHaptics.confirm(view, enabled = false)
        DownHaptics.reject(view, enabled = false)
        DownHaptics.toggle(view, enabled = false, checked = true)
        assertTrue(recorded.isEmpty())

        DownHaptics.selectionTick(view, enabled = true)
        DownHaptics.confirm(view, enabled = true)
        DownHaptics.reject(view, enabled = true)
        DownHaptics.toggle(view, enabled = true, checked = true)
        DownHaptics.toggle(view, enabled = true, checked = false)

        assertEquals(5, recorded.size)
        assertEquals(HapticFeedbackConstants.KEYBOARD_TAP, recorded[0])
        assertEquals(HapticFeedbackConstants.CONFIRM, recorded[1])
        assertEquals(HapticFeedbackConstants.REJECT, recorded[2])
        assertEquals(HapticFeedbackConstants.TOGGLE_ON, recorded[3])
        assertEquals(HapticFeedbackConstants.TOGGLE_OFF, recorded[4])
    }
}
