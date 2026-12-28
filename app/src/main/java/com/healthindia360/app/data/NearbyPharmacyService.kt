package com.healthindia360.app.data

import com.healthindia360.app.supercore.BrokerNearbyPlace
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import org.json.JSONObject

/**
 * Pure mapping & spatial helpers for nearby healthcare places.
 *
 * All live location, geocoding, and nearby place queries are brokered exclusively
 * through SuperCore (`SuperCoreBrokerClient`), with zero client-side location permissions.
 */
object NearbyPharmacyService {

    fun fromBrokerPlace(place: BrokerNearbyPlace, index: Int = 0): NearbyPharmacy {
        val id = place.osmId?.takeIf { it.isNotBlank() }
            ?: "sc_${place.category}_${index}_${place.latitude}_${place.longitude}"
        val address = place.address?.takeIf { it.isNotBlank() }
            ?: String.format(Locale.US, "Near %.4f, %.4f", place.latitude, place.longitude)
        val hours = place.openingHours?.trim().orEmpty()
        val is24Hours = hours.contains("24/7", ignoreCase = true)
        val serviceTokens = buildList {
            add(place.category.replaceFirstChar { it.uppercase(Locale.US) })
            if (is24Hours) add("24x7 Open") else if (hours.isNotBlank()) add(hours)
            place.source?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        return NearbyPharmacy(
            id = id,
            name = place.name,
            address = address,
            distanceKm = (place.distanceMeters / 1000.0).coerceAtLeast(0.0),
            isOpenNow = true,
            is24Hours = is24Hours,
            phone = place.phone.orEmpty(),
            services = serviceTokens.joinToString(" · "),
            latitude = place.latitude,
            longitude = place.longitude
        )
    }

    internal fun parseOverpassJson(json: String, userLat: Double, userLon: Double): List<NearbyPharmacy> {
        val root = JSONObject(json)
        val elements = root.optJSONArray("elements") ?: return emptyList()
        val results = mutableListOf<NearbyPharmacy>()
        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            val tags = el.optJSONObject("tags") ?: continue
            val center = el.optJSONObject("center")
            val elLat = when {
                el.has("lat") -> el.optDouble("lat", Double.NaN)
                center != null -> center.optDouble("lat", Double.NaN)
                else -> Double.NaN
            }
            val elLon = when {
                el.has("lon") -> el.optDouble("lon", Double.NaN)
                center != null -> center.optDouble("lon", Double.NaN)
                else -> Double.NaN
            }
            if (elLat.isNaN() || elLon.isNaN()) continue

            val name = tags.optString("name").trim()
                .ifBlank { tags.optString("brand").trim() }
                .ifBlank { "Medical Pharmacy" }

            val streetParts = listOfNotNull(
                tags.optString("addr:housenumber").trim().takeIf { it.isNotBlank() },
                tags.optString("addr:street").trim().takeIf { it.isNotBlank() }
            ).joinToString(" ").takeIf { it.isNotBlank() }

            val address = tags.optString("addr:full").trim().ifBlank {
                listOfNotNull(
                    streetParts,
                    tags.optString("addr:suburb").trim().takeIf { it.isNotBlank() },
                    tags.optString("addr:neighbourhood").trim().takeIf { it.isNotBlank() },
                    tags.optString("addr:city").trim().takeIf { it.isNotBlank() }
                ).distinct().joinToString(", ")
            }.ifBlank {
                String.format(Locale.US, "Near %.4f, %.4f", elLat, elLon)
            }

            val openingHours = tags.optString("opening_hours").trim()
            val is24Hours = openingHours.contains("24/7", ignoreCase = true)
            val phone = tags.optString("contact:phone").trim()
                .ifBlank { tags.optString("phone").trim() }
                .ifBlank { tags.optString("contact:mobile").trim() }

            val serviceTokens = mutableListOf<String>()
            if (is24Hours) serviceTokens += "24x7 Open" else if (openingHours.isNotBlank()) serviceTokens += openingHours
            if (tags.optString("dispensing").equals("yes", ignoreCase = true)) serviceTokens += "Prescription"
            if (tags.optString("wheelchair").equals("yes", ignoreCase = true)) serviceTokens += "Wheelchair"
            if (serviceTokens.isEmpty()) serviceTokens += "Pharmacy"

            val distKm = haversineKm(userLat, userLon, elLat, elLon)
            val id = "osm_${el.optString("type", "node")}_${el.optLong("id", i.toLong())}"

            results += NearbyPharmacy(
                id = id,
                name = name,
                address = address,
                distanceKm = distKm,
                isOpenNow = true,
                is24Hours = is24Hours,
                phone = phone,
                services = serviceTokens.joinToString(" · "),
                latitude = elLat,
                longitude = elLon
            )
        }
        return results.sortedBy { it.distanceKm }
    }

    internal fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }
}
