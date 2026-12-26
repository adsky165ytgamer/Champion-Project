package com.healthindia360.app.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Resolves live device coordinates via Android's [LocationManager], reverse-geocodes the locality
 * via [Geocoder], and queries real nearby pharmacies from OpenStreetMap Overpass API sorted by distance.
 */
object NearbyPharmacyService {

    private val OVERPASS_ENDPOINTS = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter"
    )
    private const val LOCATION_MAX_AGE_MS = 5 * 60_000L
    private const val CURRENT_FIX_TIMEOUT_MS = 6_000L

    fun hasLocationPermission(context: Context): Boolean {
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return coarse || fine
    }

    @SuppressLint("MissingPermission")
    suspend fun resolveCurrentLocation(context: Context): Location? {
        if (!hasLocationPermission(context)) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val now = System.currentTimeMillis()

        val lastBest = bestLastKnownLocation(lm)
        if (lastBest != null && (now - lastBest.time) <= LOCATION_MAX_AGE_MS) {
            return lastBest
        }

        val provider = when {
            lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> null
        }

        if (provider != null) {
            val fresh = withTimeoutOrNull(CURRENT_FIX_TIMEOUT_MS) {
                suspendCancellableCoroutine<Location?> { cont ->
                    val signal = CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    runCatching {
                        LocationManagerCompat.getCurrentLocation(
                            lm,
                            provider,
                            signal,
                            ContextCompat.getMainExecutor(context)
                        ) { location ->
                            if (cont.isActive) cont.resume(location)
                        }
                    }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
            if (fresh != null) return fresh
        }

        return lastBest
    }

    @SuppressLint("MissingPermission")
    private fun bestLastKnownLocation(lm: LocationManager): Location? {
        val candidates = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        ).mapNotNull { provider ->
            runCatching {
                if (lm.isProviderEnabled(provider)) lm.getLastKnownLocation(provider) else null
            }.getOrNull()
        }
        return candidates.maxByOrNull { it.time }
    }

    suspend fun reverseGeocodeLocality(context: Context, lat: Double, lon: Double): String? =
        withContext(Dispatchers.IO) {
            if (!Geocoder.isPresent()) return@withContext null
            val geocoder = Geocoder(context, Locale.getDefault())
            val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                withTimeoutOrNull(4_000L) {
                    suspendCancellableCoroutine { cont ->
                        runCatching {
                            geocoder.getFromLocation(lat, lon, 1) { list ->
                                if (cont.isActive) cont.resume(list.firstOrNull())
                            }
                        }.onFailure {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                runCatching { geocoder.getFromLocation(lat, lon, 1)?.firstOrNull() }.getOrNull()
            } ?: return@withContext null

            listOfNotNull(
                address.subLocality?.takeIf { it.isNotBlank() },
                address.locality?.takeIf { it.isNotBlank() },
                address.adminArea?.takeIf { it.isNotBlank() }
            ).distinct().take(2).joinToString(", ").ifBlank { null }
        }

    suspend fun fetchOverpassPharmacies(
        lat: Double,
        lon: Double,
        radiusMeters: Int = 5000,
        httpPost: ((url: String, formBody: String) -> String)? = null
    ): List<NearbyPharmacy> = withContext(Dispatchers.IO) {
        val ql = """
            [out:json][timeout:12];
            (
              node["amenity"="pharmacy"](around:$radiusMeters,$lat,$lon);
              way["amenity"="pharmacy"](around:$radiusMeters,$lat,$lon);
            );
            out center tags 25;
        """.trimIndent()
        val formBody = "data=" + URLEncoder.encode(ql, StandardCharsets.UTF_8.name())

        var lastError: Exception? = null
        val poster = httpPost ?: ::executeHttpPost
        for (endpoint in OVERPASS_ENDPOINTS) {
            try {
                val raw = poster(endpoint, formBody)
                return@withContext parseOverpassJson(raw, lat, lon)
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("Unable to reach Overpass pharmacy directory")
    }

    private fun executeHttpPost(endpointUrl: String, formBody: String): String {
        val conn = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            setRequestProperty("User-Agent", "HealthIndia360/3.0 (Android)")
        }
        return try {
            conn.outputStream.use { out ->
                out.write(formBody.toByteArray(StandardCharsets.UTF_8))
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("Overpass HTTP $code")
            }
            body
        } finally {
            conn.disconnect()
        }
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
