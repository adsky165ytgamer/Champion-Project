package com.healthindia360.app.supercore

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.DeadObjectException
import android.provider.Settings
import android.util.Log
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

enum class SuperCoreBrokerErrorCode(val wireCode: String) {
    SUPERCORE_UNAVAILABLE(SuperCoreContract.ERROR_SUPERCORE_UNAVAILABLE),
    UNAUTHORIZED_CALLER(SuperCoreContract.ERROR_UNAUTHORIZED_CALLER),
    CALLER_PACKAGE_MISMATCH(SuperCoreContract.ERROR_CALLER_PACKAGE_MISMATCH),
    SERVICE_DISABLED(SuperCoreContract.ERROR_SERVICE_DISABLED),
    APP_ACCESS_DISABLED(SuperCoreContract.ERROR_APP_ACCESS_DISABLED),
    PERMISSION_MISSING(SuperCoreContract.ERROR_PERMISSION_MISSING),
    PROVIDER_UNAVAILABLE(SuperCoreContract.ERROR_PROVIDER_UNAVAILABLE),
    PROVIDER_ERROR(SuperCoreContract.ERROR_PROVIDER_ERROR)
}

enum class SuperCoreErrorAction {
    NONE,
    RETRY,
    RETRY_OR_USE_LAST,
    OPEN_SUPERCORE_SETTINGS,
    OPEN_SUPERCORE_PERMISSIONS
}

sealed interface BrokerUiState<out T> {
    data object Loading : BrokerUiState<Nothing>
    data class Success<T>(val data: T) : BrokerUiState<T>
    data class Error(
        val code: SuperCoreBrokerErrorCode,
        val message: String,
        val action: SuperCoreErrorAction
    ) : BrokerUiState<Nothing>
}

sealed interface BrokerResult<out T> {
    data class Success<T>(
        val value: T,
        val ipcVersion: Int? = null
    ) : BrokerResult<T>

    data class Failure(
        val code: SuperCoreBrokerErrorCode,
        val message: String,
        val action: SuperCoreErrorAction,
        val deniedReason: String? = null
    ) : BrokerResult<Nothing>
}

fun <T> BrokerResult<T>.toUiState(): BrokerUiState<T> = when (this) {
    is BrokerResult.Success -> BrokerUiState.Success(value)
    is BrokerResult.Failure -> BrokerUiState.Error(
        code = code,
        message = message,
        action = action
    )
}

enum class LocationPermissionState {
    PRECISE,
    APPROXIMATE,
    DENIED,
    UNKNOWN
}

data class BrokerLocationStatus(
    val accessAllowed: Boolean,
    val permissionState: LocationPermissionState,
    val providerEnabled: Boolean
)

data class BrokerLocationFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float? = null,
    val timestampMs: Long = 0L,
    val source: String = "",
    val provider: String? = null
)

data class BrokerGeocodeResult(
    val addressLine: String,
    val locality: String? = null,
    val adminArea: String? = null,
    val postalCode: String? = null,
    val countryName: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null
) {
    fun shortLabel(): String = listOfNotNull(
        locality?.takeIf { it.isNotBlank() },
        adminArea?.takeIf { it.isNotBlank() },
        countryName?.takeIf { it.isNotBlank() }
    ).distinct().take(2).joinToString(", ").ifBlank { addressLine }
}

data class BrokerGeocodeResponse(
    val primary: BrokerGeocodeResult?,
    val results: List<BrokerGeocodeResult>
)

data class BrokerNearbyPlace(
    val osmId: String? = null,
    val name: String,
    val category: String,
    val latitude: Double,
    val longitude: Double,
    val distanceMeters: Double,
    val address: String? = null,
    val phone: String? = null,
    val openingHours: String? = null,
    val source: String? = null
) {
    val distanceKm: Double get() = distanceMeters / 1000.0
    val is24Hours: Boolean get() = openingHours?.contains("24/7", ignoreCase = true) == true
}

data class BrokerNearbyPlacesResponse(
    val places: List<BrokerNearbyPlace>,
    val resolvedLatitude: Double? = null,
    val resolvedLongitude: Double? = null,
    val categoryFilter: String = "pharmacy"
)

enum class PhysicalActivityType {
    WALKING,
    STILL,
    UNKNOWN
}

data class BrokerActivityStatus(
    val accessAllowed: Boolean,
    val permissionGranted: Boolean,
    val sensorAvailable: Boolean,
    val active: Boolean
)

data class BrokerActivitySnapshot(
    val activityType: PhysicalActivityType,
    val stepCount: Long,
    val stepCountAvailable: Boolean,
    val timestampMs: Long
)

/**
 * Off-main-thread IPC client for SuperCore's unified companion ContentProvider
 * (`content://com.supercore.app.access.status`).
 *
 * - Never executes `contentResolver.call` on the main thread ([ioDispatcher] = [Dispatchers.IO]).
 * - Pre-checks provider availability via `resolveContentProvider` + SuperCore package/trust verification.
 * - Always passes `extra_caller_package = context.packageName`.
 * - Never fabricates coordinates, addresses, nearby places, or step counts on error/unavailability.
 * - Tolerates missing and unknown additive Bundle/JSON fields.
 */
class SuperCoreBrokerClient(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val freshLocationTimeoutMs: Long = DEFAULT_FRESH_TIMEOUT_MS,
    private val trustEvaluator: (Context) -> SuperCoreTrustResult = {
        SuperCoreTrustGuard.evaluateTrust(it)
    }
) {
    fun isProviderAvailable(context: Context): Boolean {
        val pm = context.packageManager ?: return false
        val info = pm.resolveContentProvider(SuperCoreContract.ACCESS_STATUS_AUTHORITY, 0) ?: return false
        return info.packageName == SuperCoreContract.SUPERCORE_PACKAGE
    }

    suspend fun getLocationStatus(context: Context): BrokerResult<BrokerLocationStatus> =
        callLocationProvider(
            context = context,
            mode = SuperCoreContract.LOCATION_MODE_STATUS,
            allowUseLastFallback = false
        ) { bundle ->
            val allowed = bundle.getBooleanSafe(SuperCoreContract.RESULT_ACCESS_ALLOWED) ?: true
            val permRaw = bundle.getString(SuperCoreContract.RESULT_LOCATION_PERMISSION_STATE)
                ?.trim()?.uppercase(Locale.US)
            val permState = when (permRaw) {
                "PRECISE" -> LocationPermissionState.PRECISE
                "APPROXIMATE" -> LocationPermissionState.APPROXIMATE
                "DENIED" -> LocationPermissionState.DENIED
                else -> LocationPermissionState.UNKNOWN
            }
            val providerEnabled =
                bundle.getBooleanSafe(SuperCoreContract.RESULT_LOCATION_PROVIDER_ENABLED) ?: false
            BrokerResult.Success(
                value = BrokerLocationStatus(
                    accessAllowed = allowed,
                    permissionState = permState,
                    providerEnabled = providerEnabled
                ),
                ipcVersion = bundle.getIntSafe(SuperCoreContract.RESULT_IPC_VERSION)
            )
        }

    suspend fun getLastLocation(context: Context): BrokerResult<BrokerLocationFix> =
        callLocationProvider(
            context = context,
            mode = SuperCoreContract.LOCATION_MODE_LAST,
            allowUseLastFallback = false
        ) { bundle ->
            parseLocationFixBundle(bundle, allowUseLastFallback = false)
        }

    suspend fun getFreshLocation(
        context: Context,
        maxAgeMs: Long = DEFAULT_FRESH_MAX_AGE_MS
    ): BrokerResult<BrokerLocationFix> {
        val extras = Bundle().apply {
            putLong(SuperCoreContract.EXTRA_MAX_AGE_MS, maxAgeMs.coerceAtLeast(0L))
        }
        return callLocationProvider(
            context = context,
            mode = SuperCoreContract.LOCATION_MODE_FRESH,
            requestExtras = extras,
            timeoutMs = freshLocationTimeoutMs,
            allowUseLastFallback = true
        ) { bundle ->
            parseLocationFixBundle(bundle, allowUseLastFallback = true)
        }
    }

    suspend fun reverseGeocode(
        context: Context,
        latitude: Double,
        longitude: Double,
        maxResults: Int = 3
    ): BrokerResult<BrokerGeocodeResponse> {
        val extras = Bundle().apply {
            putDouble(SuperCoreContract.EXTRA_LATITUDE, latitude)
            putDouble(SuperCoreContract.EXTRA_LONGITUDE, longitude)
            putInt(SuperCoreContract.EXTRA_MAX_RESULTS, maxResults.coerceIn(1, 10))
        }
        return callLocationProvider(
            context = context,
            mode = SuperCoreContract.LOCATION_MODE_GEOCODE,
            requestExtras = extras,
            allowUseLastFallback = false
        ) { bundle ->
            parseGeocodeBundle(bundle)
        }
    }

    suspend fun forwardGeocode(
        context: Context,
        query: String,
        maxResults: Int = 5
    ): BrokerResult<BrokerGeocodeResponse> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return BrokerResult.Failure(
                code = SuperCoreBrokerErrorCode.PROVIDER_ERROR,
                message = "Enter a locality, address, or postal code to look up.",
                action = SuperCoreErrorAction.NONE
            )
        }
        val extras = Bundle().apply {
            putString(SuperCoreContract.EXTRA_QUERY, trimmed)
            putInt(SuperCoreContract.EXTRA_MAX_RESULTS, maxResults.coerceIn(1, 10))
        }
        return callLocationProvider(
            context = context,
            mode = SuperCoreContract.LOCATION_MODE_GEOCODE,
            requestExtras = extras,
            allowUseLastFallback = false
        ) { bundle ->
            parseGeocodeBundle(bundle)
        }
    }

    suspend fun getNearbyPlaces(
        context: Context,
        category: String = "pharmacy",
        query: String? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        radiusMeters: Int = 5_000,
        maxResults: Int = 25
    ): BrokerResult<BrokerNearbyPlacesResponse> {
        val cleanCategory = category.trim().lowercase(Locale.US)
            .takeIf { it in ALLOWED_PLACE_CATEGORIES } ?: "pharmacy"
        val extras = Bundle().apply {
            if (latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()) {
                putDouble(SuperCoreContract.EXTRA_LATITUDE, latitude)
                putDouble(SuperCoreContract.EXTRA_LONGITUDE, longitude)
            }
            putInt(SuperCoreContract.EXTRA_RADIUS_METERS, radiusMeters.coerceIn(100, 25_000))
            putString(SuperCoreContract.EXTRA_PLACE_CATEGORY, cleanCategory)
            query?.trim()?.takeIf { it.isNotEmpty() }?.let {
                putString(SuperCoreContract.EXTRA_QUERY, it)
            }
            putInt(SuperCoreContract.EXTRA_MAX_RESULTS, maxResults.coerceIn(1, 50))
        }
        return callLocationProvider(
            context = context,
            mode = SuperCoreContract.LOCATION_MODE_NEARBY,
            requestExtras = extras,
            allowUseLastFallback = true
        ) { bundle ->
            parseNearbyPlacesBundle(bundle, requestedCategory = cleanCategory)
        }
    }

    suspend fun getActivityStatus(context: Context): BrokerResult<BrokerActivityStatus> =
        callActivityProvider(
            context = context,
            mode = SuperCoreContract.ACTIVITY_MODE_STATUS
        ) { bundle ->
            val allowed = bundle.getBooleanSafe(SuperCoreContract.RESULT_ACCESS_ALLOWED) ?: true
            val permGranted =
                bundle.getBooleanSafe(SuperCoreContract.RESULT_ACTIVITY_PERMISSION_GRANTED) ?: false
            val sensorAvailable =
                bundle.getBooleanSafe(SuperCoreContract.RESULT_ACTIVITY_SENSOR_AVAILABLE) ?: false
            val active =
                bundle.getBooleanSafe(SuperCoreContract.RESULT_ACTIVITY_ACTIVE) ?: false
            BrokerResult.Success(
                value = BrokerActivityStatus(
                    accessAllowed = allowed,
                    permissionGranted = permGranted,
                    sensorAvailable = sensorAvailable,
                    active = active
                ),
                ipcVersion = bundle.getIntSafe(SuperCoreContract.RESULT_IPC_VERSION)
            )
        }

    suspend fun getActivitySnapshot(context: Context): BrokerResult<BrokerActivitySnapshot> =
        callActivityProvider(
            context = context,
            mode = SuperCoreContract.ACTIVITY_MODE_SNAPSHOT
        ) { bundle ->
            val rawType = bundle.getString(SuperCoreContract.RESULT_ACTIVITY_TYPE)
                ?.trim()?.uppercase(Locale.US)
            val activityType = when (rawType) {
                "WALKING" -> PhysicalActivityType.WALKING
                "STILL" -> PhysicalActivityType.STILL
                else -> PhysicalActivityType.UNKNOWN
            }
            val stepCountAvailable =
                bundle.getBooleanSafe(SuperCoreContract.RESULT_STEP_COUNT_AVAILABLE) ?: false
            val stepCount = (bundle.getLongSafe(SuperCoreContract.RESULT_STEP_COUNT) ?: 0L)
                .coerceAtLeast(0L)
            val timestampMs =
                (bundle.getLongSafe(SuperCoreContract.RESULT_ACTIVITY_TIMESTAMP_MS) ?: 0L)
                    .coerceAtLeast(0L)
            BrokerResult.Success(
                value = BrokerActivitySnapshot(
                    activityType = activityType,
                    stepCount = stepCount,
                    stepCountAvailable = stepCountAvailable,
                    timestampMs = timestampMs
                ),
                ipcVersion = bundle.getIntSafe(SuperCoreContract.RESULT_IPC_VERSION)
            )
        }

    private suspend fun <T> callLocationProvider(
        context: Context,
        mode: String,
        requestExtras: Bundle = Bundle(),
        timeoutMs: Long? = null,
        allowUseLastFallback: Boolean,
        parser: (Bundle) -> BrokerResult<T>
    ): BrokerResult<T> {
        requestExtras.putString(SuperCoreContract.EXTRA_LOCATION_MODE, mode)
        return invokeProviderCall(
            context = context,
            method = SuperCoreContract.METHOD_LOCATION_ACCESS,
            arg = mode,
            requestExtras = requestExtras,
            timeoutMs = timeoutMs,
            allowUseLastFallback = allowUseLastFallback,
            parser = parser
        )
    }

    private suspend fun <T> callActivityProvider(
        context: Context,
        mode: String,
        requestExtras: Bundle = Bundle(),
        parser: (Bundle) -> BrokerResult<T>
    ): BrokerResult<T> {
        requestExtras.putString(SuperCoreContract.EXTRA_ACTIVITY_MODE, mode)
        return invokeProviderCall(
            context = context,
            method = SuperCoreContract.METHOD_ACTIVITY_ACCESS,
            arg = mode,
            requestExtras = requestExtras,
            timeoutMs = null,
            allowUseLastFallback = false,
            parser = parser
        )
    }

    private suspend fun <T> invokeProviderCall(
        context: Context,
        method: String,
        arg: String,
        requestExtras: Bundle,
        timeoutMs: Long?,
        allowUseLastFallback: Boolean,
        parser: (Bundle) -> BrokerResult<T>
    ): BrokerResult<T> = withContext(ioDispatcher) {
        val pm = context.packageManager
            ?: return@withContext failure(
                SuperCoreBrokerErrorCode.SUPERCORE_UNAVAILABLE,
                allowUseLastFallback = allowUseLastFallback
            )

        val providerInfo = pm.resolveContentProvider(SuperCoreContract.ACCESS_STATUS_AUTHORITY, 0)
            ?: return@withContext failure(
                SuperCoreBrokerErrorCode.SUPERCORE_UNAVAILABLE,
                allowUseLastFallback = allowUseLastFallback
            )

        if (providerInfo.packageName != SuperCoreContract.SUPERCORE_PACKAGE) {
            Log.w(
                TAG,
                "Rejecting SuperCore authority=${SuperCoreContract.ACCESS_STATUS_AUTHORITY} owned by ${providerInfo.packageName}"
            )
            return@withContext failure(
                SuperCoreBrokerErrorCode.UNAUTHORIZED_CALLER,
                detail = "Unexpected provider owner: ${providerInfo.packageName}",
                allowUseLastFallback = allowUseLastFallback
            )
        }

        when (val trust = trustEvaluator(context)) {
            SuperCoreTrustResult.Trusted -> Unit
            SuperCoreTrustResult.BrokerNotInstalled -> {
                return@withContext failure(
                    SuperCoreBrokerErrorCode.SUPERCORE_UNAVAILABLE,
                    allowUseLastFallback = allowUseLastFallback
                )
            }
            SuperCoreTrustResult.MissingFingerprintConfig -> {
                return@withContext failure(
                    SuperCoreBrokerErrorCode.UNAUTHORIZED_CALLER,
                    detail = "SuperCore signing fingerprint is not configured.",
                    allowUseLastFallback = allowUseLastFallback
                )
            }
            is SuperCoreTrustResult.UntrustedSignature -> {
                Log.w(TAG, "Untrusted SuperCore signature: ${trust.reason}")
                return@withContext failure(
                    SuperCoreBrokerErrorCode.UNAUTHORIZED_CALLER,
                    detail = "SuperCore certificate verification failed.",
                    allowUseLastFallback = allowUseLastFallback
                )
            }
        }

        val uri = Uri.parse(SuperCoreContract.ACCESS_STATUS_CONTENT_URI)
        val extras = Bundle(requestExtras).apply {
            putString(SuperCoreContract.EXTRA_CALLER_PACKAGE, context.packageName)
        }

        try {
            val bundle: Bundle? = if (timeoutMs != null) {
                val pendingCall = CoroutineScope(SupervisorJob() + ioDispatcher).async {
                    context.contentResolver.call(uri, method, arg, extras)
                }
                var timedOut = false
                val timed = try {
                    withTimeoutOrNull(timeoutMs) {
                        pendingCall.await()
                    }.also { result ->
                        if (result == null && !pendingCall.isCompleted) {
                            timedOut = true
                        }
                    }
                } finally {
                    if (!pendingCall.isCompleted) {
                        pendingCall.cancel()
                    }
                }
                if (timedOut) {
                    return@withContext failure(
                        SuperCoreBrokerErrorCode.PROVIDER_UNAVAILABLE,
                        detail = "Location request timed out. Retry or use last known location.",
                        allowUseLastFallback = allowUseLastFallback
                    )
                }
                timed
            } else {
                context.contentResolver.call(uri, method, arg, extras)
            }

            if (bundle == null) {
                return@withContext failure(
                    SuperCoreBrokerErrorCode.SUPERCORE_UNAVAILABLE,
                    allowUseLastFallback = allowUseLastFallback
                )
            }

            val policyFailure = inspectPolicyOrErrorBundle(
                context = context,
                bundle = bundle,
                allowUseLastFallback = allowUseLastFallback
            )
            if (policyFailure != null) {
                return@withContext policyFailure
            }

            parser(bundle)
        } catch (ce: CancellationException) {
            throw ce
        } catch (se: SecurityException) {
            Log.w(TAG, "SecurityException calling SuperCore $method($arg)", se)
            failure(
                SuperCoreBrokerErrorCode.UNAUTHORIZED_CALLER,
                detail = se.localizedMessage,
                allowUseLastFallback = allowUseLastFallback
            )
        } catch (iae: IllegalArgumentException) {
            Log.w(TAG, "IllegalArgumentException calling SuperCore $method($arg)", iae)
            failure(
                SuperCoreBrokerErrorCode.PROVIDER_ERROR,
                detail = iae.localizedMessage,
                allowUseLastFallback = allowUseLastFallback
            )
        } catch (doe: DeadObjectException) {
            Log.w(TAG, "DeadObjectException calling SuperCore $method($arg)", doe)
            failure(
                SuperCoreBrokerErrorCode.PROVIDER_UNAVAILABLE,
                detail = doe.localizedMessage,
                allowUseLastFallback = allowUseLastFallback
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Unexpected IPC error calling SuperCore $method($arg)", t)
            failure(
                SuperCoreBrokerErrorCode.PROVIDER_ERROR,
                detail = t.localizedMessage,
                allowUseLastFallback = allowUseLastFallback
            )
        }
    }

    private fun inspectPolicyOrErrorBundle(
        context: Context,
        bundle: Bundle,
        allowUseLastFallback: Boolean
    ): BrokerResult.Failure? {
        val rawError = (bundle.getString(SuperCoreContract.EXTRA_ERROR)
            ?: bundle.getString(SuperCoreContract.EXTRA_ERROR_CODE))
            ?.trim()
            ?.uppercase(Locale.US)
            ?.takeIf { it.isNotEmpty() }

        val deniedReason = (bundle.getString(SuperCoreContract.RESULT_DENIED_REASON)
            ?: bundle.getString(SuperCoreContract.EXTRA_ERROR_DETAIL)
            ?: bundle.getString(SuperCoreContract.EXTRA_ERROR_MESSAGE))
            ?.let(SuperCoreDataBridge::redactSensitiveText)
            ?.takeIf { it.isNotBlank() }

        val accessAllowed = bundle.getBooleanSafe(SuperCoreContract.RESULT_ACCESS_ALLOWED)
        val globalEnabled = bundle.getBooleanSafe(SuperCoreContract.RESULT_GLOBAL_ENABLED)
        val appEnabled = bundle.getBooleanSafe(SuperCoreContract.RESULT_APP_ENABLED)

        if (rawError != null) {
            val mapped = mapWireErrorCode(rawError)
            if (mapped == SuperCoreBrokerErrorCode.UNAUTHORIZED_CALLER ||
                mapped == SuperCoreBrokerErrorCode.CALLER_PACKAGE_MISMATCH
            ) {
                Log.w(TAG, SuperCoreTrustGuard.callerPinMismatchDiagnostic(context, rawError))
            }
            return failure(
                code = mapped,
                detail = deniedReason,
                allowUseLastFallback = allowUseLastFallback
            )
        }

        if (globalEnabled == false) {
            return failure(
                code = SuperCoreBrokerErrorCode.SERVICE_DISABLED,
                detail = deniedReason,
                allowUseLastFallback = allowUseLastFallback
            )
        }
        if (appEnabled == false) {
            return failure(
                code = SuperCoreBrokerErrorCode.APP_ACCESS_DISABLED,
                detail = deniedReason,
                allowUseLastFallback = allowUseLastFallback
            )
        }
        if (accessAllowed == false) {
            return failure(
                code = SuperCoreBrokerErrorCode.SERVICE_DISABLED,
                detail = deniedReason,
                allowUseLastFallback = allowUseLastFallback
            )
        }
        return null
    }

    private fun parseLocationFixBundle(
        bundle: Bundle,
        allowUseLastFallback: Boolean
    ): BrokerResult<BrokerLocationFix> {
        val lat = bundle.getDoubleSafe(SuperCoreContract.RESULT_LATITUDE)
        val lon = bundle.getDoubleSafe(SuperCoreContract.RESULT_LONGITUDE)
        if (lat == null || lon == null || !lat.isFinite() || !lon.isFinite()) {
            return failure(
                code = SuperCoreBrokerErrorCode.PROVIDER_UNAVAILABLE,
                detail = "No location coordinates returned by SuperCore.",
                allowUseLastFallback = allowUseLastFallback
            )
        }
        return BrokerResult.Success(
            value = BrokerLocationFix(
                latitude = lat,
                longitude = lon,
                accuracyMeters = bundle.getFloatSafe(SuperCoreContract.RESULT_ACCURACY_METERS),
                timestampMs = (bundle.getLongSafe(SuperCoreContract.RESULT_LOCATION_TIMESTAMP_MS) ?: 0L)
                    .coerceAtLeast(0L),
                source = bundle.getString(SuperCoreContract.RESULT_LOCATION_SOURCE).orEmpty().trim(),
                provider = bundle.getString(SuperCoreContract.RESULT_LOCATION_PROVIDER)
                    ?.trim()?.takeIf { it.isNotEmpty() }
            ),
            ipcVersion = bundle.getIntSafe(SuperCoreContract.RESULT_IPC_VERSION)
        )
    }

    internal fun parseGeocodeBundle(bundle: Bundle): BrokerResult<BrokerGeocodeResponse> {
        val ipcVersion = bundle.getIntSafe(SuperCoreContract.RESULT_IPC_VERSION)
        val topAddressLine = bundle.getString(SuperCoreContract.RESULT_ADDRESS_LINE)?.trim().orEmpty()
        val topLocality = bundle.getString(SuperCoreContract.RESULT_LOCALITY)?.trim()?.takeIf { it.isNotEmpty() }
        val topAdmin = bundle.getString(SuperCoreContract.RESULT_ADMIN_AREA)?.trim()?.takeIf { it.isNotEmpty() }
        val topPostal = bundle.getString(SuperCoreContract.RESULT_POSTAL_CODE)?.trim()?.takeIf { it.isNotEmpty() }
        val topCountry = bundle.getString(SuperCoreContract.RESULT_COUNTRY_NAME)?.trim()?.takeIf { it.isNotEmpty() }
        val topLat = bundle.getDoubleSafe(SuperCoreContract.RESULT_LATITUDE)?.takeIf { it.isFinite() }
        val topLon = bundle.getDoubleSafe(SuperCoreContract.RESULT_LONGITUDE)?.takeIf { it.isFinite() }

        val topItem = if (
            topAddressLine.isNotEmpty() || topLocality != null || topAdmin != null ||
            topPostal != null || topCountry != null || (topLat != null && topLon != null)
        ) {
            BrokerGeocodeResult(
                addressLine = topAddressLine.ifBlank {
                    listOfNotNull(topLocality, topAdmin, topPostal, topCountry).joinToString(", ")
                },
                locality = topLocality,
                adminArea = topAdmin,
                postalCode = topPostal,
                countryName = topCountry,
                latitude = topLat,
                longitude = topLon
            )
        } else {
            null
        }

        val jsonRaw = bundle.getString(SuperCoreContract.RESULT_GEOCODE_RESULTS_JSON)?.trim()
        val parsedList = if (!jsonRaw.isNullOrEmpty()) {
            try {
                parseGeocodeResultsJson(jsonRaw)
            } catch (e: Throwable) {
                Log.w(TAG, "Malformed result_geocode_results_json", e)
                return failure(
                    code = SuperCoreBrokerErrorCode.PROVIDER_ERROR,
                    detail = "Unable to read SuperCore geocode results.",
                    allowUseLastFallback = false
                )
            }
        } else {
            emptyList()
        }

        val finalList = when {
            parsedList.isNotEmpty() -> parsedList
            topItem != null -> listOf(topItem)
            else -> emptyList()
        }
        val primary = topItem ?: finalList.firstOrNull()
        return BrokerResult.Success(
            value = BrokerGeocodeResponse(primary = primary, results = finalList),
            ipcVersion = ipcVersion
        )
    }

    internal fun parseGeocodeResultsJson(rawJson: String): List<BrokerGeocodeResult> {
        val array = JSONArray(rawJson)
        val out = mutableListOf<BrokerGeocodeResult>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val locality = obj.optNonBlankString("locality")
            val adminArea = obj.optNonBlankString("admin_area")
            val postalCode = obj.optNonBlankString("postal_code")
            val countryName = obj.optNonBlankString("country_name")
            val addressLine = obj.optNonBlankString("address_line")
                ?: listOfNotNull(locality, adminArea, postalCode, countryName).joinToString(", ")
            val lat = if (obj.has("latitude")) obj.optDouble("latitude", Double.NaN).takeIf { it.isFinite() } else null
            val lon = if (obj.has("longitude")) obj.optDouble("longitude", Double.NaN).takeIf { it.isFinite() } else null
            if (addressLine.isBlank() && lat == null && lon == null) continue
            out += BrokerGeocodeResult(
                addressLine = addressLine,
                locality = locality,
                adminArea = adminArea,
                postalCode = postalCode,
                countryName = countryName,
                latitude = lat,
                longitude = lon
            )
        }
        return out
    }

    internal fun parseNearbyPlacesBundle(
        bundle: Bundle,
        requestedCategory: String
    ): BrokerResult<BrokerNearbyPlacesResponse> {
        val ipcVersion = bundle.getIntSafe(SuperCoreContract.RESULT_IPC_VERSION)
        val jsonRaw = bundle.getString(SuperCoreContract.RESULT_NEARBY_PLACES_JSON)?.trim()
        val places = if (!jsonRaw.isNullOrEmpty()) {
            try {
                parseNearbyPlacesJson(jsonRaw, defaultCategory = requestedCategory)
            } catch (e: Throwable) {
                Log.w(TAG, "Malformed result_nearby_places_json", e)
                return failure(
                    code = SuperCoreBrokerErrorCode.PROVIDER_ERROR,
                    detail = "Unable to parse nearby places from SuperCore.",
                    allowUseLastFallback = true
                )
            }
        } else {
            emptyList()
        }

        val resolvedLat = bundle.getDoubleSafe(SuperCoreContract.RESULT_LATITUDE)?.takeIf { it.isFinite() }
        val resolvedLon = bundle.getDoubleSafe(SuperCoreContract.RESULT_LONGITUDE)?.takeIf { it.isFinite() }

        return BrokerResult.Success(
            value = BrokerNearbyPlacesResponse(
                places = places.sortedBy { it.distanceMeters },
                resolvedLatitude = resolvedLat,
                resolvedLongitude = resolvedLon,
                categoryFilter = requestedCategory
            ),
            ipcVersion = ipcVersion
        )
    }

    internal fun parseNearbyPlacesJson(
        rawJson: String,
        defaultCategory: String = "pharmacy"
    ): List<BrokerNearbyPlace> {
        val array = JSONArray(rawJson)
        val out = mutableListOf<BrokerNearbyPlace>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val lat = obj.optDouble("latitude", Double.NaN)
            val lon = obj.optDouble("longitude", Double.NaN)
            if (!lat.isFinite() || !lon.isFinite()) continue

            val name = obj.optNonBlankString("name") ?: "Healthcare Place"
            val category = obj.optNonBlankString("category") ?: defaultCategory
            val distanceMeters = obj.optDouble("distance_meters", 0.0)
                .let { if (it.isFinite() && it >= 0.0) it else 0.0 }
            val osmId = when (val rawId = obj.opt("osm_id")) {
                null, JSONObject.NULL -> null
                else -> rawId.toString().trim().takeIf { it.isNotEmpty() }
            }

            out += BrokerNearbyPlace(
                osmId = osmId,
                name = name,
                category = category,
                latitude = lat,
                longitude = lon,
                distanceMeters = distanceMeters,
                address = obj.optNonBlankString("address"),
                phone = obj.optNonBlankString("phone"),
                openingHours = obj.optNonBlankString("opening_hours"),
                source = obj.optNonBlankString("source")
            )
        }
        return out
    }

    private fun mapWireErrorCode(raw: String): SuperCoreBrokerErrorCode = when (raw) {
        SuperCoreContract.ERROR_SUPERCORE_UNAVAILABLE -> SuperCoreBrokerErrorCode.SUPERCORE_UNAVAILABLE
        SuperCoreContract.ERROR_UNAUTHORIZED_CALLER -> SuperCoreBrokerErrorCode.UNAUTHORIZED_CALLER
        SuperCoreContract.ERROR_CALLER_PACKAGE_MISMATCH -> SuperCoreBrokerErrorCode.CALLER_PACKAGE_MISMATCH
        SuperCoreContract.ERROR_SERVICE_DISABLED -> SuperCoreBrokerErrorCode.SERVICE_DISABLED
        SuperCoreContract.ERROR_APP_ACCESS_DISABLED -> SuperCoreBrokerErrorCode.APP_ACCESS_DISABLED
        SuperCoreContract.ERROR_PERMISSION_MISSING -> SuperCoreBrokerErrorCode.PERMISSION_MISSING
        SuperCoreContract.ERROR_PROVIDER_UNAVAILABLE -> SuperCoreBrokerErrorCode.PROVIDER_UNAVAILABLE
        else -> SuperCoreBrokerErrorCode.PROVIDER_ERROR
    }

    private fun failure(
        code: SuperCoreBrokerErrorCode,
        detail: String? = null,
        allowUseLastFallback: Boolean = false
    ): BrokerResult.Failure {
        val action = when (code) {
            SuperCoreBrokerErrorCode.SUPERCORE_UNAVAILABLE -> SuperCoreErrorAction.NONE
            SuperCoreBrokerErrorCode.UNAUTHORIZED_CALLER -> SuperCoreErrorAction.OPEN_SUPERCORE_SETTINGS
            SuperCoreBrokerErrorCode.CALLER_PACKAGE_MISMATCH -> SuperCoreErrorAction.NONE
            SuperCoreBrokerErrorCode.SERVICE_DISABLED -> SuperCoreErrorAction.OPEN_SUPERCORE_SETTINGS
            SuperCoreBrokerErrorCode.APP_ACCESS_DISABLED -> SuperCoreErrorAction.OPEN_SUPERCORE_SETTINGS
            SuperCoreBrokerErrorCode.PERMISSION_MISSING -> SuperCoreErrorAction.OPEN_SUPERCORE_PERMISSIONS
            SuperCoreBrokerErrorCode.PROVIDER_UNAVAILABLE ->
                if (allowUseLastFallback) SuperCoreErrorAction.RETRY_OR_USE_LAST else SuperCoreErrorAction.RETRY
            SuperCoreBrokerErrorCode.PROVIDER_ERROR -> SuperCoreErrorAction.RETRY
        }
        val cleanDetail = detail?.let(SuperCoreDataBridge::redactSensitiveText)?.takeIf { it.isNotBlank() }
        val message = cleanDetail ?: defaultErrorMessage(code)
        return BrokerResult.Failure(
            code = code,
            message = message,
            action = action,
            deniedReason = cleanDetail
        )
    }

    private fun defaultErrorMessage(code: SuperCoreBrokerErrorCode): String = when (code) {
        SuperCoreBrokerErrorCode.SUPERCORE_UNAVAILABLE ->
            "SuperCore companion service is not installed or unavailable on this device."
        SuperCoreBrokerErrorCode.UNAUTHORIZED_CALLER ->
            "SuperCore could not verify this app's caller signature."
        SuperCoreBrokerErrorCode.CALLER_PACKAGE_MISMATCH ->
            "Caller package identity mismatch reported by SuperCore."
        SuperCoreBrokerErrorCode.SERVICE_DISABLED ->
            "This SuperCore capability is currently paused in SuperCore controls."
        SuperCoreBrokerErrorCode.APP_ACCESS_DISABLED ->
            "Access for HealthIndia360 is turned off in SuperCore controls."
        SuperCoreBrokerErrorCode.PERMISSION_MISSING ->
            "SuperCore does not yet have the required device permission granted."
        SuperCoreBrokerErrorCode.PROVIDER_UNAVAILABLE ->
            "Device location or activity sensor is currently unavailable."
        SuperCoreBrokerErrorCode.PROVIDER_ERROR ->
            "SuperCore could not complete the request right now."
    }

    companion object {
        private const val TAG = "SuperCoreBrokerClient"
        const val DEFAULT_FRESH_TIMEOUT_MS = 12_000L
        const val DEFAULT_FRESH_MAX_AGE_MS = 15_000L

        val ALLOWED_PLACE_CATEGORIES = setOf(
            "pharmacy",
            "hospital",
            "clinic",
            "doctor",
            "healthcare",
            "cafe",
            "atm",
            "fuel",
            "all"
        )

        val default: SuperCoreBrokerClient by lazy { SuperCoreBrokerClient() }

        fun openSuperCoreManageIntent(context: Context): Boolean {
            val pm = context.packageManager ?: return false
            val launchIntent = pm.getLaunchIntentForPackage(SuperCoreContract.SUPERCORE_PACKAGE)?.apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launchIntent != null && runCatching { context.startActivity(launchIntent); true }.getOrDefault(false)) {
                return true
            }
            val appSettingsIntent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", SuperCoreContract.SUPERCORE_PACKAGE, null)
            ).apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching { context.startActivity(appSettingsIntent); true }.getOrDefault(false)
        }
    }
}

private fun Bundle.getBooleanSafe(key: String): Boolean? {
    if (!containsKey(key)) return null
    @Suppress("DEPRECATION")
    return when (val raw = get(key)) {
        is Boolean -> raw
        is String -> raw.trim().lowercase(Locale.US).let {
            when (it) {
                "true" -> true
                "false" -> false
                else -> null
            }
        }
        else -> null
    }
}

private fun Bundle.getIntSafe(key: String): Int? {
    if (!containsKey(key)) return null
    @Suppress("DEPRECATION")
    return when (val raw = get(key)) {
        is Number -> raw.toInt()
        is String -> raw.trim().toIntOrNull()
        else -> null
    }
}

private fun Bundle.getLongSafe(key: String): Long? {
    if (!containsKey(key)) return null
    @Suppress("DEPRECATION")
    return when (val raw = get(key)) {
        is Number -> raw.toLong()
        is String -> raw.trim().toLongOrNull()
        else -> null
    }
}

private fun Bundle.getDoubleSafe(key: String): Double? {
    if (!containsKey(key)) return null
    @Suppress("DEPRECATION")
    return when (val raw = get(key)) {
        is Number -> raw.toDouble()
        is String -> raw.trim().toDoubleOrNull()
        else -> null
    }
}

private fun Bundle.getFloatSafe(key: String): Float? {
    if (!containsKey(key)) return null
    @Suppress("DEPRECATION")
    return when (val raw = get(key)) {
        is Number -> raw.toFloat()
        is String -> raw.trim().toFloatOrNull()
        else -> null
    }
}

private fun JSONObject.optNonBlankString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return optString(key).trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
}
