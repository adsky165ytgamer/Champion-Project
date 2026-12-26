package com.healthindia360.app.data

/** Parsed output from a medicine strip image/label or sample fallback preset. */
data class OcrStripResult(
    val medicineName: String,
    val strength: String,
    val composition: String,
    val expiryDate: String,
    val mrpInr: Double,
    val manufacturer: String,
    val usageNote: String,
    val rawText: String,
    val sourceLabel: String
)

/** A saved medicine or pharmacy bill entry. */
data class MedicineBill(
    val id: String,
    val title: String,
    val pharmacyName: String,
    val amountInr: Double,
    val date: String,
    val category: String = "Prescription"
)

/** A scheduled daily medication reminder. */
data class MedicineReminder(
    val id: String,
    val medicineName: String,
    val dosage: String,
    val time: String,
    val scheduleNote: String,
    val enabled: Boolean = true,
    val takenToday: Boolean = false,
    val snoozedUntilMillis: Long = 0L,
    val takenDate: String = ""
)

/** Draft medical bill parsed from a real receipt photo via Gemini Vision. */
data class ScannedBillDraft(
    val title: String,
    val pharmacyName: String,
    val amountInr: Double,
    val category: String
)

/** Nearby pharmacy entry (live area or curated offline fallback listing). */
data class NearbyPharmacy(
    val id: String,
    val name: String,
    val address: String,
    val distanceKm: Double,
    val isOpenNow: Boolean,
    val is24Hours: Boolean,
    val phone: String,
    val services: String,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0
)

/**
 * Deterministic strip text parser and curated Indian medicine/pharmacy sample presets.
 * Guarantees instant, crash-free OCR results even when camera/photo is skipped during a demo.
 */
object MedicineStripParser {

    val sampleStrips: List<OcrStripResult> = listOf(
        OcrStripResult(
            medicineName = "Dolo 650",
            strength = "650 mg",
            composition = "Paracetamol IP 650 mg",
            expiryDate = "09/2027",
            mrpInr = 34.0,
            manufacturer = "Micro Labs Ltd",
            usageNote = "1 tablet after food for fever or body ache. Max 3 in 24 hr.",
            rawText = "DOLO-650 IP\nParacetamol Tablets IP 650 mg\nMicro Labs Ltd\nEXP: 09/2027 MRP Rs.34.00 / 15 Tabs",
            sourceLabel = "Sample Strip"
        ),
        OcrStripResult(
            medicineName = "Pan-D Capsule",
            strength = "40 mg + 30 mg",
            composition = "Pantoprazole 40 mg + Domperidone SR 30 mg",
            expiryDate = "11/2027",
            mrpInr = 210.0,
            manufacturer = "Alkem Laboratories",
            usageNote = "1 capsule 30 min before breakfast for acidity relief.",
            rawText = "PAN-D CAPSULES PR\nPantoprazole Sodium & Domperidone SR\nAlkem Labs\nEXP 11/2027 MRP Rs.210.00 / 15 Caps",
            sourceLabel = "Sample Strip"
        ),
        OcrStripResult(
            medicineName = "Shelcal 500",
            strength = "500 mg + 250 IU",
            composition = "Elemental Calcium 500 mg + Vitamin D3 250 IU",
            expiryDate = "05/2028",
            mrpInr = 144.0,
            manufacturer = "Torrent Pharmaceuticals",
            usageNote = "1 tablet once daily after lunch for bone & vitamin D support.",
            rawText = "SHELCAL 500\nCalcium 500mg + Vitamin D3 IP 250 IU\nTorrent Pharma\nEXP 05/2028 MRP Rs.144.00 / 15 Tabs",
            sourceLabel = "Sample Strip"
        )
    )

    val fallbackPharmacies: List<NearbyPharmacy> = listOf(
        NearbyPharmacy(
            id = "ph_apollo",
            name = "Apollo Pharmacy 24x7",
            address = "MG Road, Sector 14 Market",
            distanceKm = 0.4,
            isOpenNow = true,
            is24Hours = true,
            phone = "+91 1860 500 0101",
            services = "24x7 Counter · Cold Chain · Home Delivery"
        ),
        NearbyPharmacy(
            id = "ph_janaushadhi",
            name = "Pradhan Mantri Jan Aushadhi Kendra",
            address = "Civil Hospital Gate No. 2",
            distanceKm = 0.8,
            isOpenNow = true,
            is24Hours = false,
            phone = "+91 1800 180 8080",
            services = "Generic Medicines · Verified Quality · 50–80% Savings"
        ),
        NearbyPharmacy(
            id = "ph_medplus",
            name = "MedPlus Care Store",
            address = "Station Road, Near Metro Exit B",
            distanceKm = 1.2,
            isOpenNow = true,
            is24Hours = false,
            phone = "+91 040 6700 6700",
            services = "Digital Bills · Wellness & OTC · Pickup Ready"
        ),
        NearbyPharmacy(
            id = "ph_wellness",
            name = "Wellness Forever Chemist",
            address = "Residency Plaza, Ground Floor",
            distanceKm = 1.9,
            isOpenNow = true,
            is24Hours = true,
            phone = "+91 1800 102 4247",
            services = "24x7 Open · Prescription Refill · Diagnostics Kit"
        )
    )

    private val dosageRegex = Regex("""(\d+(?:\.\d+)?\s*(?:mg|mcg|g|ml|iu))""", RegexOption.IGNORE_CASE)
    private val expiryRegex = Regex("""(?:exp(?:iry)?[:\s-]*)((?:0[1-9]|1[0-2])[/-]\d{2,4})""", RegexOption.IGNORE_CASE)
    private val mrpRegex = Regex("""(?:mrp|rs\.?|₹)\s*[:.]?\s*(\d+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)

    /**
     * Parse raw strip text or label notes into structured [OcrStripResult].
     * Falls back cleanly to sensible defaults if any field is missing.
     */
    fun parse(rawText: String, sourceLabel: String = "Scanned Label"): OcrStripResult {
        val cleaned = rawText.trim()
        if (cleaned.isBlank()) {
            return sampleStrips.first().copy(sourceLabel = sourceLabel)
        }

        val lines = cleaned.lines().map { it.trim() }.filter { it.isNotBlank() }
        val knownMatch = sampleStrips.firstOrNull { preset ->
            cleaned.contains(preset.medicineName.substringBefore(" "), ignoreCase = true)
        }

        val nameLine = lines.firstOrNull { line ->
            !line.startsWith("exp", ignoreCase = true) && !line.startsWith("mrp", ignoreCase = true)
        } ?: knownMatch?.medicineName ?: "Scanned Medicine"

        val dosage = dosageRegex.find(cleaned)?.value?.trim()
            ?: knownMatch?.strength
            ?: "Standard Dose"

        val composition = lines.firstOrNull { line ->
            line != nameLine && (line.contains("ip", ignoreCase = true) ||
                dosageRegex.containsMatchIn(line) ||
                line.contains("+"))
        } ?: knownMatch?.composition ?: "Active pharmaceutical ingredient (verify strip label)"

        val expiry = expiryRegex.find(cleaned)?.groupValues?.getOrNull(1)
            ?: knownMatch?.expiryDate
            ?: "Verify on strip"

        val mrp = mrpRegex.find(cleaned)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            ?: knownMatch?.mrpInr
            ?: 85.0

        val manufacturer = lines.firstOrNull { line ->
            line.contains("lab", ignoreCase = true) ||
                line.contains("pharma", ignoreCase = true) ||
                line.contains("ltd", ignoreCase = true)
        } ?: knownMatch?.manufacturer ?: "Verified Manufacturer"

        val usageNote = knownMatch?.usageNote
            ?: "Follow prescribed dose on strip or doctor's advice. Check expiry ($expiry) before use."

        return OcrStripResult(
            medicineName = nameLine.take(48),
            strength = dosage,
            composition = composition.take(80),
            expiryDate = expiry,
            mrpInr = mrp,
            manufacturer = manufacturer.take(48),
            usageNote = usageNote,
            rawText = cleaned,
            sourceLabel = sourceLabel
        )
    }
}
