package com.healthindia360.app.supercore

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.DeadObjectException
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.healthindia360.app.ui.MedicineViewModel
import com.healthindia360.app.ui.StepsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SuperCoreBrokerClientTest {

    private class FakeSuperCoreProvider(
        private val callHandler: (method: String, arg: String?, extras: Bundle?) -> Bundle?
    ) : ContentProvider() {
        override fun onCreate(): Boolean = true

        override fun call(method: String, arg: String?, extras: Bundle?): Bundle? =
            callHandler(method, arg, extras)

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor? = null

        override fun getType(uri: Uri): String = "vnd.android.cursor.item/supercore.broker"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    private fun registerProvider(
        app: Application,
        ownerPackage: String = SuperCoreContract.SUPERCORE_PACKAGE,
        callHandler: (method: String, arg: String?, extras: Bundle?) -> Bundle?
    ) {
        val providerInfo = ProviderInfo().apply {
            authority = SuperCoreContract.ACCESS_STATUS_AUTHORITY
            packageName = ownerPackage
            name = FakeSuperCoreProvider::class.java.name
            exported = true
        }
        val provider = FakeSuperCoreProvider(callHandler)
        provider.attachInfo(app, providerInfo)
        ShadowContentResolver.registerProviderInternal(SuperCoreContract.ACCESS_STATUS_AUTHORITY, provider)
        val shadowPm = Shadows.shadowOf(app.packageManager)
        shadowPm.installPackage(
            PackageInfo().apply {
                packageName = ownerPackage
                providers = arrayOf(providerInfo)
            }
        )
    }

    private fun trustedClient(freshTimeoutMs: Long = 5_000L) = SuperCoreBrokerClient(
        ioDispatcher = Dispatchers.IO,
        freshLocationTimeoutMs = freshTimeoutMs,
        trustEvaluator = { SuperCoreTrustResult.Trusted }
    )

    @Test
    fun `missing provider or null bundle resolves cleanly to SUPERCORE_UNAVAILABLE`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val client = trustedClient()

        // Unresolved provider -> SUPERCORE_UNAVAILABLE
        val missingRes = client.getLocationStatus(app)
        assertTrue(missingRes is BrokerResult.Failure)
        val missingErr = missingRes as BrokerResult.Failure
        assertEquals(SuperCoreBrokerErrorCode.SUPERCORE_UNAVAILABLE, missingErr.code)
        assertEquals(SuperCoreErrorAction.NONE, missingErr.action)

        // Registered provider returning null bundle -> SUPERCORE_UNAVAILABLE
        registerProvider(app) { _, _, _ -> null }
        val nullRes = client.getActivityStatus(app)
        assertTrue(nullRes is BrokerResult.Failure)
        assertEquals(SuperCoreBrokerErrorCode.SUPERCORE_UNAVAILABLE, (nullRes as BrokerResult.Failure).code)
    }

    @Test
    fun `provider owned by non-supercore package or untrusted signature is rejected`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        registerProvider(app, ownerPackage = "com.evil.spoof") { _, _, _ ->
            Bundle().apply { putBoolean(SuperCoreContract.RESULT_ACCESS_ALLOWED, true) }
        }

        val spoofResult = trustedClient().getLocationStatus(app)
        assertTrue(spoofResult is BrokerResult.Failure)
        assertEquals(SuperCoreBrokerErrorCode.UNAUTHORIZED_CALLER, (spoofResult as BrokerResult.Failure).code)

        // Correct package owner, untrusted signing digest
        registerProvider(app, ownerPackage = SuperCoreContract.SUPERCORE_PACKAGE) { _, _, _ ->
            Bundle().apply { putBoolean(SuperCoreContract.RESULT_ACCESS_ALLOWED, true) }
        }
        val untrustedClient = SuperCoreBrokerClient(
            ioDispatcher = Dispatchers.IO,
            trustEvaluator = { SuperCoreTrustResult.UntrustedSignature("mismatch") }
        )
        val untrustedRes = untrustedClient.getActivityStatus(app)
        assertTrue(untrustedRes is BrokerResult.Failure)
        assertEquals(SuperCoreBrokerErrorCode.UNAUTHORIZED_CALLER, (untrustedRes as BrokerResult.Failure).code)
    }

    @Test
    fun `calls execute off main thread and include extra_caller_package`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        var observedMethod: String? = null
        var observedArg: String? = null
        var observedCaller: String? = null
        var observedMode: String? = null
        var calledOnMainThread: Boolean? = null

        registerProvider(app) { method, arg, extras ->
            observedMethod = method
            observedArg = arg
            observedCaller = extras?.getString(SuperCoreContract.EXTRA_CALLER_PACKAGE)
            observedMode = extras?.getString(SuperCoreContract.EXTRA_LOCATION_MODE)
            calledOnMainThread = (Looper.myLooper() == Looper.getMainLooper())
            Bundle().apply {
                putInt(SuperCoreContract.RESULT_IPC_VERSION, 1)
                putBoolean(SuperCoreContract.RESULT_ACCESS_ALLOWED, true)
                putString(SuperCoreContract.RESULT_LOCATION_PERMISSION_STATE, "PRECISE")
                putBoolean(SuperCoreContract.RESULT_LOCATION_PROVIDER_ENABLED, true)
                putString("unknown_future_field", "ignored_safely")
            }
        }

        val res = trustedClient().getLocationStatus(app)
        assertEquals(SuperCoreContract.METHOD_LOCATION_ACCESS, observedMethod)
        assertEquals(SuperCoreContract.LOCATION_MODE_STATUS, observedArg)
        assertEquals(SuperCoreContract.LOCATION_MODE_STATUS, observedMode)
        assertEquals(app.packageName, observedCaller)
        assertEquals(false, calledOnMainThread)

        val ok = res as BrokerResult.Success
        assertEquals(1, ok.ipcVersion)
        assertTrue(ok.value.accessAllowed)
        assertEquals(LocationPermissionState.PRECISE, ok.value.permissionState)
        assertTrue(ok.value.providerEnabled)
    }

    @Test
    fun `full error and degradation matrix maps wire errors, policy flags, and exceptions`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val client = trustedClient(freshTimeoutMs = 150L)

        suspend fun checkWireError(
            wireError: String,
            expectedCode: SuperCoreBrokerErrorCode,
            expectedAction: SuperCoreErrorAction,
            useFresh: Boolean = false
        ) {
            registerProvider(app) { _, _, _ ->
                Bundle().apply {
                    putString(SuperCoreContract.EXTRA_ERROR, wireError)
                    putString(SuperCoreContract.RESULT_DENIED_REASON, "Reason: $wireError")
                }
            }
            val result = if (useFresh) client.getFreshLocation(app) else client.getLastLocation(app)
            val fail = result as BrokerResult.Failure
            assertEquals(expectedCode, fail.code)
            assertEquals(expectedAction, fail.action)
            assertEquals("Reason: $wireError", fail.message)
        }

        checkWireError(
            SuperCoreContract.ERROR_SUPERCORE_UNAVAILABLE,
            SuperCoreBrokerErrorCode.SUPERCORE_UNAVAILABLE,
            SuperCoreErrorAction.NONE
        )
        checkWireError(
            SuperCoreContract.ERROR_UNAUTHORIZED_CALLER,
            SuperCoreBrokerErrorCode.UNAUTHORIZED_CALLER,
            SuperCoreErrorAction.OPEN_SUPERCORE_SETTINGS
        )
        checkWireError(
            SuperCoreContract.ERROR_CALLER_PACKAGE_MISMATCH,
            SuperCoreBrokerErrorCode.CALLER_PACKAGE_MISMATCH,
            SuperCoreErrorAction.NONE
        )
        checkWireError(
            SuperCoreContract.ERROR_SERVICE_DISABLED,
            SuperCoreBrokerErrorCode.SERVICE_DISABLED,
            SuperCoreErrorAction.OPEN_SUPERCORE_SETTINGS
        )
        checkWireError(
            SuperCoreContract.ERROR_APP_ACCESS_DISABLED,
            SuperCoreBrokerErrorCode.APP_ACCESS_DISABLED,
            SuperCoreErrorAction.OPEN_SUPERCORE_SETTINGS
        )
        checkWireError(
            SuperCoreContract.ERROR_PERMISSION_MISSING,
            SuperCoreBrokerErrorCode.PERMISSION_MISSING,
            SuperCoreErrorAction.OPEN_SUPERCORE_PERMISSIONS
        )
        checkWireError(
            SuperCoreContract.ERROR_PROVIDER_UNAVAILABLE,
            SuperCoreBrokerErrorCode.PROVIDER_UNAVAILABLE,
            SuperCoreErrorAction.RETRY_OR_USE_LAST,
            useFresh = true
        )
        checkWireError(
            SuperCoreContract.ERROR_PROVIDER_ERROR,
            SuperCoreBrokerErrorCode.PROVIDER_ERROR,
            SuperCoreErrorAction.RETRY
        )

        // Boolean policy denials without explicit extra_error string
        registerProvider(app) { _, _, _ ->
            Bundle().apply { putBoolean(SuperCoreContract.RESULT_GLOBAL_ENABLED, false) }
        }
        assertEquals(
            SuperCoreBrokerErrorCode.SERVICE_DISABLED,
            (client.getLocationStatus(app) as BrokerResult.Failure).code
        )

        registerProvider(app) { _, _, _ ->
            Bundle().apply { putBoolean(SuperCoreContract.RESULT_APP_ENABLED, false) }
        }
        assertEquals(
            SuperCoreBrokerErrorCode.APP_ACCESS_DISABLED,
            (client.getLocationStatus(app) as BrokerResult.Failure).code
        )

        // Exceptions from ContentResolver.call
        registerProvider(app) { _, _, _ -> throw SecurityException("denied") }
        assertEquals(
            SuperCoreBrokerErrorCode.UNAUTHORIZED_CALLER,
            (client.getActivityStatus(app) as BrokerResult.Failure).code
        )

        registerProvider(app) { _, _, _ -> throw IllegalArgumentException("bad mode") }
        assertEquals(
            SuperCoreBrokerErrorCode.PROVIDER_ERROR,
            (client.getActivityStatus(app) as BrokerResult.Failure).code
        )

        registerProvider(app) { _, _, _ -> throw DeadObjectException("process died") }
        assertEquals(
            SuperCoreBrokerErrorCode.PROVIDER_UNAVAILABLE,
            (client.getActivityStatus(app) as BrokerResult.Failure).code
        )

        // Timeout on fresh location -> PROVIDER_UNAVAILABLE with RETRY_OR_USE_LAST
        registerProvider(app) { _, _, _ ->
            Thread.sleep(400L)
            Bundle()
        }
        val timeoutRes = client.getFreshLocation(app) as BrokerResult.Failure
        assertEquals(SuperCoreBrokerErrorCode.PROVIDER_UNAVAILABLE, timeoutRes.code)
        assertEquals(SuperCoreErrorAction.RETRY_OR_USE_LAST, timeoutRes.action)
    }

    @Test
    fun `parses geocode, nearby places JSON, and activity snapshot with additive fields`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val geocodeJson = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("address_line", "Connaught Place, New Delhi 110001, India")
                    put("locality", "New Delhi")
                    put("admin_area", "Delhi")
                    put("postal_code", "110001")
                    put("country_name", "India")
                    put("latitude", 28.6315)
                    put("longitude", 77.2167)
                    put("extra_additive_key", "future")
                }
            )
        }.toString()

        val placesJson = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("osm_id", 2002L)
                    put("name", "Apollo Pharmacy")
                    put("category", "pharmacy")
                    put("latitude", 28.6320)
                    put("longitude", 77.2170)
                    put("distance_meters", 450.0)
                    put("opening_hours", "24/7")
                    put("source", "overpass")
                }
            )
            put(
                JSONObject().apply {
                    put("osm_id", 1001L)
                    put("name", "Jan Aushadhi Kendra")
                    put("category", "pharmacy")
                    put("latitude", 28.6317)
                    put("longitude", 77.2168)
                    put("distance_meters", 180.0)
                    put("address", "Block B, CP")
                    put("phone", "+911123456789")
                }
            )
            // Missing required coordinates -> skipped cleanly
            put(JSONObject().apply { put("name", "Invalid Entry") })
        }.toString()

        registerProvider(app) { method, arg, extras ->
            when {
                method == SuperCoreContract.METHOD_LOCATION_ACCESS &&
                    arg == SuperCoreContract.LOCATION_MODE_GEOCODE -> {
                    Bundle().apply {
                        putString(SuperCoreContract.RESULT_GEOCODE_RESULTS_JSON, geocodeJson)
                    }
                }
                method == SuperCoreContract.METHOD_LOCATION_ACCESS &&
                    arg == SuperCoreContract.LOCATION_MODE_NEARBY -> {
                    assertEquals("pharmacy", extras?.getString(SuperCoreContract.EXTRA_PLACE_CATEGORY))
                    Bundle().apply {
                        putDouble(SuperCoreContract.RESULT_LATITUDE, 28.6315)
                        putDouble(SuperCoreContract.RESULT_LONGITUDE, 77.2167)
                        putString(SuperCoreContract.RESULT_NEARBY_PLACES_JSON, placesJson)
                    }
                }
                method == SuperCoreContract.METHOD_ACTIVITY_ACCESS &&
                    arg == SuperCoreContract.ACTIVITY_MODE_STATUS -> {
                    Bundle().apply {
                        putBoolean(SuperCoreContract.RESULT_ACCESS_ALLOWED, true)
                        putBoolean(SuperCoreContract.RESULT_ACTIVITY_PERMISSION_GRANTED, true)
                        putBoolean(SuperCoreContract.RESULT_ACTIVITY_SENSOR_AVAILABLE, true)
                        putBoolean(SuperCoreContract.RESULT_ACTIVITY_ACTIVE, true)
                    }
                }
                method == SuperCoreContract.METHOD_ACTIVITY_ACCESS &&
                    arg == SuperCoreContract.ACTIVITY_MODE_SNAPSHOT -> {
                    Bundle().apply {
                        putString(SuperCoreContract.RESULT_ACTIVITY_TYPE, "WALKING")
                        putBoolean(SuperCoreContract.RESULT_STEP_COUNT_AVAILABLE, false)
                        putLong(SuperCoreContract.RESULT_STEP_COUNT, 0L)
                        putLong(SuperCoreContract.RESULT_ACTIVITY_TIMESTAMP_MS, 1_700_000_000_000L)
                    }
                }
                else -> null
            }
        }

        val client = trustedClient()
        val geo = (client.forwardGeocode(app, "Connaught Place") as BrokerResult.Success).value
        assertEquals("New Delhi, Delhi", geo.primary?.shortLabel())
        assertEquals(28.6315, geo.primary?.latitude ?: 0.0, 0.0001)

        val nearby = (client.getNearbyPlaces(app, category = "pharmacy", latitude = 28.6315, longitude = 77.2167) as BrokerResult.Success).value
        assertEquals(2, nearby.places.size)
        // Sorted nearest-first
        assertEquals("Jan Aushadhi Kendra", nearby.places[0].name)
        assertEquals(180.0, nearby.places[0].distanceMeters, 0.1)
        assertEquals("Apollo Pharmacy", nearby.places[1].name)
        assertTrue(nearby.places[1].is24Hours)

        val actStatus = (client.getActivityStatus(app) as BrokerResult.Success).value
        assertTrue(actStatus.accessAllowed)
        assertTrue(actStatus.sensorAvailable)
        assertTrue(actStatus.active)

        val actSnap = (client.getActivitySnapshot(app) as BrokerResult.Success).value
        assertEquals(PhysicalActivityType.WALKING, actSnap.activityType)
        assertFalse(actSnap.stepCountAvailable)
        assertEquals(0L, actSnap.stepCount)
    }

    @Test
    fun `MedicineViewModel and StepsViewModel surface real SuperCore states with zero mock fallback`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()

        // 1. Unavailable SuperCore -> Error state and EMPTY pharmacies (no fake data)
        val medVm = MedicineViewModel(app).apply { brokerClient = trustedClient() }
        medVm.refreshNearbyPlaces()
        withTimeout(3_000L) {
            while (medVm.state.value.nearbyPlacesState is BrokerUiState.Loading) {
                ShadowLooper.idleMainLooper()
                kotlinx.coroutines.delay(25L)
            }
        }
        assertTrue(medVm.state.value.nearbyPlacesState is BrokerUiState.Error)
        assertTrue(medVm.state.value.pharmacies.isEmpty())
        assertFalse(medVm.state.value.isLivePharmacyList)

        // 2. Registered SuperCore -> Real location, geocode, nearby places & activity
        val placesJson = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("osm_id", "node/55")
                    put("name", "AIIMS Care Pharmacy")
                    put("category", "pharmacy")
                    put("latitude", 28.5672)
                    put("longitude", 77.2100)
                    put("distance_meters", 320.0)
                    put("opening_hours", "24/7")
                }
            )
        }.toString()

        registerProvider(app) { method, arg, _ ->
            when {
                method == SuperCoreContract.METHOD_LOCATION_ACCESS &&
                    arg == SuperCoreContract.LOCATION_MODE_STATUS -> Bundle().apply {
                    putBoolean(SuperCoreContract.RESULT_ACCESS_ALLOWED, true)
                    putString(SuperCoreContract.RESULT_LOCATION_PERMISSION_STATE, "PRECISE")
                    putBoolean(SuperCoreContract.RESULT_LOCATION_PROVIDER_ENABLED, true)
                }
                method == SuperCoreContract.METHOD_LOCATION_ACCESS &&
                    arg == SuperCoreContract.LOCATION_MODE_FRESH -> Bundle().apply {
                    putDouble(SuperCoreContract.RESULT_LATITUDE, 28.5672)
                    putDouble(SuperCoreContract.RESULT_LONGITUDE, 77.2100)
                    putString(SuperCoreContract.RESULT_LOCATION_SOURCE, "fused")
                }
                method == SuperCoreContract.METHOD_LOCATION_ACCESS &&
                    arg == SuperCoreContract.LOCATION_MODE_GEOCODE -> Bundle().apply {
                    putString(SuperCoreContract.RESULT_ADDRESS_LINE, "Ansari Nagar, New Delhi")
                    putString(SuperCoreContract.RESULT_LOCALITY, "New Delhi")
                    putString(SuperCoreContract.RESULT_ADMIN_AREA, "Delhi")
                    putDouble(SuperCoreContract.RESULT_LATITUDE, 28.5672)
                    putDouble(SuperCoreContract.RESULT_LONGITUDE, 77.2100)
                }
                method == SuperCoreContract.METHOD_LOCATION_ACCESS &&
                    arg == SuperCoreContract.LOCATION_MODE_NEARBY -> Bundle().apply {
                    putString(SuperCoreContract.RESULT_NEARBY_PLACES_JSON, placesJson)
                }
                method == SuperCoreContract.METHOD_ACTIVITY_ACCESS &&
                    arg == SuperCoreContract.ACTIVITY_MODE_STATUS -> Bundle().apply {
                    putBoolean(SuperCoreContract.RESULT_ACCESS_ALLOWED, true)
                    putBoolean(SuperCoreContract.RESULT_ACTIVITY_PERMISSION_GRANTED, true)
                    putBoolean(SuperCoreContract.RESULT_ACTIVITY_SENSOR_AVAILABLE, true)
                    putBoolean(SuperCoreContract.RESULT_ACTIVITY_ACTIVE, true)
                }
                method == SuperCoreContract.METHOD_ACTIVITY_ACCESS &&
                    arg == SuperCoreContract.ACTIVITY_MODE_SNAPSHOT -> Bundle().apply {
                    putString(SuperCoreContract.RESULT_ACTIVITY_TYPE, "STILL")
                    putBoolean(SuperCoreContract.RESULT_STEP_COUNT_AVAILABLE, true)
                    putLong(SuperCoreContract.RESULT_STEP_COUNT, 1240L)
                    putLong(SuperCoreContract.RESULT_ACTIVITY_TIMESTAMP_MS, 1_700_000_000_000L)
                }
                else -> null
            }
        }

        medVm.refreshNearbyPlaces()
        withTimeout(3_000L) {
            while (medVm.state.value.isLoadingPharmacies) {
                ShadowLooper.idleMainLooper()
                kotlinx.coroutines.delay(25L)
            }
        }
        val nearbyOk = medVm.state.value.nearbyPlacesState
        assertTrue(nearbyOk is BrokerUiState.Success)
        assertTrue(medVm.state.value.isLivePharmacyList)
        assertEquals(1, medVm.state.value.pharmacies.size)
        assertEquals("AIIMS Care Pharmacy", medVm.state.value.pharmacies.first().name)
        assertNotNull(medVm.state.value.currentLocationFix)
        assertNull(medVm.state.value.currentLocationFix?.provider)

        val stepsVm = StepsViewModel(app).apply { brokerClient = trustedClient() }
        stepsVm.refreshDeviceActivity()
        withTimeout(3_000L) {
            while (stepsVm.state.value.isRefreshingDeviceActivity) {
                ShadowLooper.idleMainLooper()
                kotlinx.coroutines.delay(25L)
            }
        }
        val actState = stepsVm.state.value.deviceActivityState
        assertTrue(actState is BrokerUiState.Success)
        val overview = (actState as BrokerUiState.Success).data
        assertEquals(PhysicalActivityType.STILL, overview.snapshot?.activityType)
        assertEquals(1240L, overview.snapshot?.stepCount)
        assertTrue(overview.snapshot?.stepCountAvailable == true)
    }
}
