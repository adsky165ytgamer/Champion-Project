package com.healthindia360.app.supercore

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.NoCredentialException
import androidx.test.core.app.ApplicationProvider
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SuperCoreClientIntegrationTest {

    private fun buildLifecycleCreatedActivity(): ComponentActivity {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).create()
        return controller.get()
    }

    @Test
    fun `missing SHA256 fingerprint config fails closed and parseSha256Digests normalizes CSV`() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        // Default build has no hardcoded fingerprint: must fail closed
        assertFalse(SuperCoreTrustGuard.hasConfiguredFingerprints(rawOverride = ""))
        assertEquals(
            SuperCoreTrustResult.MissingFingerprintConfig,
            SuperCoreTrustGuard.evaluateTrust(app, rawDigestsOverride = "")
        )
        assertFalse(SuperCoreTrustGuard.isTrustedSuperCoreInstalled(app, rawDigestsOverride = ""))

        // CSV parser strips colons, lowercases, deduplicates, and ignores malformed entries
        val sampleDigestA = "AB:CD:".repeat(16).removeSuffix(":")
        val expectedA = "abcd".repeat(16)
        val sampleDigestB = "0123456789ABCDEF".repeat(4)
        val parsed = SuperCoreTrustGuard.parseSha256Digests(
            " $sampleDigestA , invalid_hex , $expectedA ; $sampleDigestB "
        )
        assertEquals(listOf(expectedA, sampleDigestB.lowercase()), parsed)

        // With allowFallback = false, MissingFingerprintConfig emits UNTRUSTED_BROKER failure
        val activity = buildLifecycleCreatedActivity()
        val states = mutableListOf<AuthSyncState>()
        val bridge = ClientAuthBridge(
            activity = activity,
            onSyncState = { states += it },
            trustEvaluator = { SuperCoreTrustResult.MissingFingerprintConfig }
        )
        bridge.launchSignIn(webClientId = "test-web-client-id", allowFallback = false)
        val failed = states.lastOrNull() as? AuthSyncState.Failed
        assertNotNull(failed)
        assertEquals(SuperCoreContract.ERROR_UNTRUSTED_BROKER, failed!!.code)
        assertTrue(failed.detail.contains("superCoreTrustedSha256"))
    }

    @Test
    fun `untrusted or missing SuperCore blocks relay and triggers CredentialManager fallback`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowPm = Shadows.shadowOf(app.packageManager)
        val testOnlyDigest = "aa".repeat(32)

        // 1. Missing com.supercore.app fails trust guard
        assertEquals(
            SuperCoreTrustResult.BrokerNotInstalled,
            SuperCoreTrustGuard.evaluateTrust(app, rawDigestsOverride = testOnlyDigest)
        )

        // 2. Installed com.supercore.app with wrong signature fails trust guard
        val wrongSigPackage = PackageInfo().apply {
            packageName = SuperCoreContract.SUPERCORE_PACKAGE
            @Suppress("DEPRECATION")
            signatures = arrayOf(Signature(byteArrayOf(0x01, 0x02, 0x03, 0x04)))
        }
        shadowPm.installPackage(wrongSigPackage)
        assertTrue(
            SuperCoreTrustGuard.evaluateTrust(app, rawDigestsOverride = testOnlyDigest)
                is SuperCoreTrustResult.UntrustedSignature
        )

        // 3. SuperCoreRelay blocks dispatch when SuperCore is untrusted/missing
        val relayed = SuperCoreRelay.dispatchNotification(
            context = app,
            title = "Dose Reminder",
            body = "Take Metformin 500mg"
        )
        assertFalse(relayed)
        assertTrue(Shadows.shadowOf(app).broadcastIntents.isEmpty())

        // 4. ClientAuthBridge triggers CredentialManager fallback (GetGoogleIdOption -> GetSignInWithGoogleOption on NoCredentialException)
        val activity = buildLifecycleCreatedActivity()
        val observedOptions = mutableListOf<Any>()
        val states = mutableListOf<AuthSyncState>()
        val bridge = ClientAuthBridge(
            activity = activity,
            onSyncState = { states += it },
            trustEvaluator = { SuperCoreTrustResult.BrokerNotInstalled },
            credentialRequester = { _, request ->
                observedOptions += request.credentialOptions.first()
                if (observedOptions.size == 1) {
                    throw NoCredentialException("No saved credential on step 1")
                }
                GetCredentialResponse(
                    CustomCredential(
                        type = GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL,
                        data = Bundle()
                    )
                )
            }
        )

        bridge.launchSignIn(webClientId = "test-web-client-id", allowFallback = true)
        ShadowLooper.idleMainLooper()

        assertEquals(2, observedOptions.size)
        assertTrue(observedOptions[0] is GetGoogleIdOption)
        assertTrue(observedOptions[1] is GetSignInWithGoogleOption)
        assertTrue(states.any { it is AuthSyncState.Brokering })
    }

    @Test
    fun `RESULT_OK with blank token is treated as handoff failure and triggers fallback when allowed`() {
        val activity = buildLifecycleCreatedActivity()
        val fallbackCalls = AtomicInteger(0)
        val states = mutableListOf<AuthSyncState>()

        val bridgeNoFallback = ClientAuthBridge(
            activity = activity,
            onSyncState = { states += it },
            trustEvaluator = { SuperCoreTrustResult.Trusted },
            credentialRequester = { _, _ ->
                fallbackCalls.incrementAndGet()
                throw AssertionError("Fallback disabled")
            }
        )
        bridgeNoFallback.launchSignIn(webClientId = "test-web-client-id", allowFallback = false)
        val blankOkIntent = Intent().apply {
            putExtra(SuperCoreContract.EXTRA_ID_TOKEN, "   ")
            putExtra(SuperCoreContract.EXTRA_ERROR_DETAIL, "Empty token from broker")
        }
        bridgeNoFallback.handleBrokerResult(Activity.RESULT_OK, blankOkIntent)
        ShadowLooper.idleMainLooper()

        val failure = states.lastOrNull() as? AuthSyncState.Failed
        assertNotNull(failure)
        assertEquals(SuperCoreContract.ERROR_NO_CREDENTIAL, failure!!.code)
        assertEquals("Empty token from broker", failure.detail)
        assertFalse(blankOkIntent.hasExtra(SuperCoreContract.EXTRA_ID_TOKEN))
        assertFalse(blankOkIntent.hasExtra(SuperCoreContract.EXTRA_ERROR_DETAIL))
        assertEquals(0, fallbackCalls.get())
    }

    @Test
    fun `CANCELLED result from broker never triggers CredentialManager fallback`() {
        val activity = buildLifecycleCreatedActivity()
        val fallbackCalls = AtomicInteger(0)
        val states = mutableListOf<AuthSyncState>()

        val bridge = ClientAuthBridge(
            activity = activity,
            onSyncState = { states += it },
            trustEvaluator = { SuperCoreTrustResult.Trusted },
            credentialRequester = { _, _ ->
                fallbackCalls.incrementAndGet()
                throw AssertionError("Fallback must NEVER run when user cancelled")
            }
        )

        bridge.launchSignIn(webClientId = "test-web-client-id", allowFallback = true)

        // Case 1: explicit extra_error = CANCELLED
        bridge.handleBrokerResult(
            Activity.RESULT_CANCELED,
            Intent().putExtra(SuperCoreContract.EXTRA_ERROR, SuperCoreContract.ERROR_CANCELLED)
        )
        ShadowLooper.idleMainLooper()

        // Case 2: legacy extra_error_code = CANCELLED
        bridge.handleBrokerResult(
            Activity.RESULT_CANCELED,
            Intent().putExtra(SuperCoreContract.EXTRA_ERROR_CODE, SuperCoreContract.ERROR_CANCELLED)
        )
        ShadowLooper.idleMainLooper()

        // Case 3: standard RESULT_CANCELED without extras
        bridge.handleBrokerResult(Activity.RESULT_CANCELED, null)
        ShadowLooper.idleMainLooper()

        assertEquals(0, fallbackCalls.get())
        assertEquals(3, states.count { it is AuthSyncState.Cancelled })

        // Verify a non-cancel broker error DOES trigger fallback when allowFallback = true
        bridge.handleBrokerResult(
            Activity.RESULT_CANCELED,
            Intent()
                .putExtra(SuperCoreContract.EXTRA_ERROR, SuperCoreContract.ERROR_PROVIDER_ERROR)
                .putExtra(SuperCoreContract.EXTRA_ERROR_DETAIL, "Upstream outage")
        )
        ShadowLooper.idleMainLooper()
        assertEquals(1, fallbackCalls.get())
    }

    @Test
    fun `finally block scrubs sensitive extras and surfaces FirebaseAuth exchange failure`() {
        val activity = buildLifecycleCreatedActivity()
        val states = mutableListOf<AuthSyncState>()
        val bridge = ClientAuthBridge(
            activity = activity,
            onSyncState = { states += it },
            trustEvaluator = { SuperCoreTrustResult.Trusted },
            tokenExchangerOverride = { _ ->
                Result.failure(IllegalStateException("Simulated Firebase rejection"))
            }
        )

        val returnedIntent = Intent().apply {
            putExtra(SuperCoreContract.EXTRA_ID_TOKEN, "secret-ephemeral-id-token")
            putExtra(SuperCoreContract.EXTRA_EMAIL, "patient@example.com")
            putExtra(SuperCoreContract.EXTRA_DISPLAY_NAME, "Aarav Sharma")
            putExtra(SuperCoreContract.EXTRA_ERROR_DETAIL, "Non-secret detail")
            putExtra("extra_sentinel_check", "must_be_cleared_by_replaceExtras")
        }

        bridge.handleBrokerResult(Activity.RESULT_OK, returnedIntent)
        ShadowLooper.idleMainLooper()

        assertFalse(returnedIntent.hasExtra(SuperCoreContract.EXTRA_ID_TOKEN))
        assertFalse(returnedIntent.hasExtra(SuperCoreContract.EXTRA_EMAIL))
        assertFalse(returnedIntent.hasExtra(SuperCoreContract.EXTRA_DISPLAY_NAME))
        assertFalse(returnedIntent.hasExtra(SuperCoreContract.EXTRA_ERROR_DETAIL))
        assertFalse(returnedIntent.hasExtra("extra_sentinel_check"))
        assertNull(returnedIntent.getStringExtra(SuperCoreContract.EXTRA_ID_TOKEN))
        assertTrue(returnedIntent.extras == null || returnedIntent.extras!!.isEmpty)

        assertTrue(states.any { it is AuthSyncState.ExchangingWithApp })
        val failed = states.lastOrNull() as? AuthSyncState.Failed
        assertNotNull(failed)
        assertEquals(SuperCoreContract.ERROR_PROVIDER_ERROR, failed!!.code)
        assertTrue(failed.detail.contains("IllegalStateException"))
        assertTrue(failed.detail.contains("Simulated Firebase rejection"))
        assertFalse(failed.detail.contains("secret-ephemeral-id-token"))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `SuperCoreEventReceiver enforces sender, trust, payload_version, target_package and emits valid events`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val receiver = SuperCoreEventReceiver()
        var currentSender: String? = SuperCoreContract.SUPERCORE_PACKAGE
        var currentTrusted = true
        receiver.sentFromPackageResolver = { currentSender }
        receiver.trustChecker = { currentTrusted }

        val collected = mutableListOf<SuperCoreSyncEvent>()
        val collectJob = launch {
            SuperCoreSyncBus.events.take(1).collect { collected += it }
        }
        kotlinx.coroutines.yield()

        fun validIntent() = Intent(SuperCoreContract.ACTION_FCM_EVENT).apply {
            putExtra(SuperCoreFcmContract.EXTRA_PAYLOAD_VERSION, SuperCoreContract.PAYLOAD_VERSION)
            putExtra(SuperCoreFcmContract.EXTRA_TARGET_PACKAGE, app.packageName)
            putExtra(SuperCoreFcmContract.EXTRA_EVENT_TYPE, "health_sync_nudge")
            putExtra(SuperCoreFcmContract.EXTRA_ROUTE_KEY, "meds")
            putExtra(SuperCoreFcmContract.EXTRA_ENTITY_ID, "rem_42")
        }

        // 1. Reject mismatched sentFromPackage (on API 34+)
        currentSender = "com.spoofed.sender"
        receiver.onReceive(app, validIntent())
        assertTrue(collected.isEmpty())

        // 2. Reject untrusted SuperCore
        currentSender = SuperCoreContract.SUPERCORE_PACKAGE
        currentTrusted = false
        receiver.onReceive(app, validIntent())
        assertTrue(collected.isEmpty())

        // 3. Reject wrong payload_version
        currentTrusted = true
        receiver.onReceive(
            app,
            validIntent().putExtra(SuperCoreFcmContract.EXTRA_PAYLOAD_VERSION, "99")
        )
        assertTrue(collected.isEmpty())

        // 4. Reject wrong target_package
        receiver.onReceive(
            app,
            validIntent().putExtra(SuperCoreFcmContract.EXTRA_TARGET_PACKAGE, "com.other.app")
        )
        assertTrue(collected.isEmpty())

        // 5. Accept valid event and emit onto SuperCoreSyncBus
        receiver.onReceive(app, validIntent())
        collectJob.join()

        assertEquals(1, collected.size)
        val event = collected.first()
        assertEquals(SuperCoreContract.ACTION_FCM_EVENT, event.action)
        assertEquals("1", event.payloadVersion)
        assertEquals(app.packageName, event.targetPackage)
        assertEquals("health_sync_nudge", event.eventType)
        assertEquals("meds", event.routeKey)
        assertEquals("rem_42", event.entityId)
    }

    @Test
    fun `SuperCoreRelay drops largeIconBytes exceeding 64KB and preserves valid icon bytes`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)

        // Oversized icon: 64KB + 1 byte -> must be dropped
        val oversized = ByteArray(SuperCoreContract.MAX_LARGE_ICON_BYTES + 1) { 0x2A }
        val sentOversized = SuperCoreRelay.dispatchNotification(
            context = app,
            title = "Reminder",
            body = "Hydrate",
            largeIconBytes = oversized,
            trustChecker = { true }
        )
        assertTrue(sentOversized)

        // Exact 64KB icon -> must be preserved
        val validSize = ByteArray(SuperCoreContract.MAX_LARGE_ICON_BYTES) { 0x1F }
        val sentValid = SuperCoreRelay.dispatchNotification(
            context = app,
            title = "Reminder",
            body = "Take dose",
            largeIconBytes = validSize,
            trustChecker = { true }
        )
        assertTrue(sentValid)

        val broadcasts = shadowApp.broadcastIntents
        assertEquals(2, broadcasts.size)

        val firstIntent = broadcasts[0]
        assertEquals(SuperCoreContract.ACTION_DISPATCH_NOTIFICATION, firstIntent.action)
        assertEquals(SuperCoreContract.SUPERCORE_PACKAGE, firstIntent.`package`)
        assertFalse(firstIntent.hasExtra(SuperCoreFcmContract.EXTRA_LARGE_ICON_BYTES))

        val secondIntent = broadcasts[1]
        val attachedBytes = secondIntent.getByteArrayExtra(SuperCoreFcmContract.EXTRA_LARGE_ICON_BYTES)
        assertNotNull(attachedBytes)
        assertEquals(SuperCoreContract.MAX_LARGE_ICON_BYTES, attachedBytes!!.size)
    }
}
