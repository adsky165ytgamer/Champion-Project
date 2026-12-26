package com.healthindia360.app.supercore

import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.pm.Signature
import android.net.Uri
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
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SuperCoreClientIntegrationTest {

    private fun buildLifecycleCreatedActivity(): ComponentActivity {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).create()
        return controller.get()
    }

    @Test
    fun `missing SHA256 fingerprint config fails closed and parseSha256Digests normalizes CSV`() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        // Empty override fails closed
        assertFalse(SuperCoreTrustGuard.hasConfiguredFingerprints(rawOverride = ""))
        assertEquals(
            SuperCoreTrustResult.MissingFingerprintConfig,
            SuperCoreTrustGuard.evaluateTrust(app, rawDigestsOverride = "")
        )
        assertFalse(SuperCoreTrustGuard.isTrustedSuperCoreInstalled(app, rawDigestsOverride = ""))

        // Default configured SuperCore fingerprint contains ONLY the active debug digest (64 lowercase hex chars)
        assertTrue(SuperCoreTrustGuard.hasConfiguredFingerprints())
        assertEquals(
            listOf("eb605ab5c9c41f9e9bd413b025d1f59f1eef41599e4e07c4a96c350868ad1be4"),
            SuperCoreTrustGuard.configuredDigests()
        )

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
        val untrusted = SuperCoreTrustGuard.evaluateTrust(app, rawDigestsOverride = testOnlyDigest)
        assertTrue(untrusted is SuperCoreTrustResult.UntrustedSignature)
        val untrustedReason = (untrusted as SuperCoreTrustResult.UntrustedSignature).reason
        assertTrue("Unexpected reason: $untrustedReason", untrustedReason.contains("does not match pinned"))
        assertTrue("Unexpected reason: $untrustedReason", untrustedReason.contains("AA:AA:"))

        // 2b. Installed com.supercore.app with matching certificate passes trust guard on SDK 34
        val matchingSigBytes = byteArrayOf(0x11, 0x22, 0x33, 0x44)
        val matchingDigest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(matchingSigBytes)
            .joinToString(":") { "%02X".format(java.util.Locale.US, it) }
        shadowPm.installPackage(
            PackageInfo().apply {
                packageName = SuperCoreContract.SUPERCORE_PACKAGE
                @Suppress("DEPRECATION")
                signatures = arrayOf(Signature(matchingSigBytes))
            }
        )
        assertEquals(
            SuperCoreTrustResult.Trusted,
            SuperCoreTrustGuard.evaluateTrust(app, rawDigestsOverride = matchingDigest)
        )
        // Re-install wrong signature package before SuperCoreRelay check below
        shadowPm.installPackage(wrongSigPackage)

        // 3. SuperCoreNotifyClient blocks post, channel declaration, and snapshot sync when SuperCore is untrusted
        assertFalse(
            SuperCoreNotifyClient.post(
                context = app,
                title = "Dose Reminder",
                body = "Take Metformin 500mg"
            )
        )
        assertFalse(SuperCoreNotifyClient.declareAppChannels(app))
        assertFalse(SuperCoreNotifyClient.syncPermissionSnapshot(app))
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
        assertNotNull(bridge.brokerDiagnostic.value)
        assertEquals(SuperCoreContract.ERROR_UNTRUSTED_BROKER, bridge.brokerDiagnostic.value?.code)
        assertTrue(bridge.brokerDiagnostic.value?.usedFallback == true)
    }

    @Test
    fun `trusted ACTION_SIGN_IN intent carries caller_package, HealthIndia360 app name, web_client_id, and no NEW_TASK flag`() {
        val activity = buildLifecycleCreatedActivity()
        val bridge = ClientAuthBridge(
            activity = activity,
            trustEvaluator = { SuperCoreTrustResult.Trusted }
        )
        val brokerWebClientId = activity.getString(com.healthindia360.app.R.string.supercore_web_client_id)
        assertEquals(
            "125767896320-ea0bllpar10fbk5akuk2fk0jf2d59k51.apps.googleusercontent.com",
            brokerWebClientId
        )
        bridge.launchSignIn(webClientId = brokerWebClientId)

        val launched = bridge.lastLaunchedBrokerIntent
        assertNotNull(launched)
        assertEquals(SuperCoreContract.ACTION_SIGN_IN, launched!!.action)
        assertEquals(SuperCoreContract.SUPERCORE_PACKAGE, launched.`package`)
        assertEquals(activity.packageName, launched.getStringExtra(SuperCoreContract.EXTRA_CALLER_PACKAGE))
        assertEquals("HealthIndia360", launched.getStringExtra(SuperCoreContract.EXTRA_CALLER_APP_NAME))
        assertEquals(brokerWebClientId, launched.getStringExtra(SuperCoreContract.EXTRA_WEB_CLIENT_ID))
        assertEquals(0, launched.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
        assertNull(bridge.brokerDiagnostic.value)
    }

    @Test
    fun `RESULT_OK with blank token emits EMPTY_ID_TOKEN and never falls back when allowFallback is false`() {
        ShadowLog.clear()
        val activity = buildLifecycleCreatedActivity()
        val fallbackCalls = AtomicInteger(0)
        val states = mutableListOf<AuthSyncState>()
        val authErrors = mutableListOf<Pair<String, String>>()

        val bridgeNoFallback = ClientAuthBridge(
            activity = activity,
            onSyncState = { states += it },
            onAuthError = { code, detail -> authErrors += code to detail },
            trustEvaluator = { SuperCoreTrustResult.Trusted },
            credentialRequester = { _, _ ->
                fallbackCalls.incrementAndGet()
                throw AssertionError("Fallback disabled")
            }
        )
        bridgeNoFallback.launchSignIn(webClientId = "test-web-client-id", allowFallback = false)
        val blankOkIntent = Intent().apply {
            putExtra(SuperCoreContract.EXTRA_ID_TOKEN, "   ")
            putExtra(SuperCoreContract.EXTRA_EMAIL, "private-user@example.com")
            putExtra(SuperCoreContract.EXTRA_ERROR_DETAIL, "Empty token from broker")
        }
        bridgeNoFallback.handleBrokerResult(Activity.RESULT_OK, blankOkIntent)
        ShadowLooper.idleMainLooper()

        val failure = states.lastOrNull() as? AuthSyncState.Failed
        assertNotNull(failure)
        assertEquals(SuperCoreContract.ERROR_EMPTY_ID_TOKEN, failure!!.code)
        assertEquals("Empty token from broker", failure.detail)
        assertEquals(listOf(SuperCoreContract.ERROR_EMPTY_ID_TOKEN to "Empty token from broker"), authErrors)
        assertFalse(blankOkIntent.hasExtra(SuperCoreContract.EXTRA_ID_TOKEN))
        assertFalse(blankOkIntent.hasExtra(SuperCoreContract.EXTRA_EMAIL))
        assertFalse(blankOkIntent.hasExtra(SuperCoreContract.EXTRA_ERROR_DETAIL))
        assertEquals(0, fallbackCalls.get())

        val bridgeLogs = ShadowLog.getLogsForTag("ClientAuthBridge")
        assertTrue(bridgeLogs.any { it.msg.contains("resultCode=${Activity.RESULT_OK}") && it.msg.contains("Empty token from broker") })
        assertFalse(bridgeLogs.any { it.msg.contains("private-user@example.com") })
    }

    @Test
    fun `non-OK broker error surfaces extra_error and extra_error_detail in state and logs without fallback`() {
        ShadowLog.clear()
        val activity = buildLifecycleCreatedActivity()
        val fallbackCalls = AtomicInteger(0)
        val states = mutableListOf<AuthSyncState>()
        val authErrors = mutableListOf<Pair<String, String>>()

        val bridge = ClientAuthBridge(
            activity = activity,
            onSyncState = { states += it },
            onAuthError = { code, detail -> authErrors += code to detail },
            trustEvaluator = { SuperCoreTrustResult.Trusted },
            credentialRequester = { _, _ ->
                fallbackCalls.incrementAndGet()
                throw AssertionError("Native CredentialManager fallback must never fire when allowFallback=false")
            }
        )

        // Default launchSignIn(webClientId) must default to allowFallback = false
        bridge.launchSignIn(webClientId = "test-web-client-id")
        val errorIntent = Intent().apply {
            putExtra(SuperCoreContract.EXTRA_ERROR, SuperCoreContract.ERROR_UNAUTHORIZED_CALLER)
            putExtra(SuperCoreContract.EXTRA_ERROR_DETAIL, "Caller cert rejected by SuperCore")
            putExtra(SuperCoreContract.EXTRA_ID_TOKEN, "should-never-appear-in-logs")
            putExtra(SuperCoreContract.EXTRA_EMAIL, "hidden-email@example.com")
        }
        bridge.handleBrokerResult(Activity.RESULT_CANCELED, errorIntent)
        ShadowLooper.idleMainLooper()

        assertEquals(0, fallbackCalls.get())
        val failed = states.lastOrNull() as? AuthSyncState.Failed
        assertNotNull(failed)
        assertEquals(SuperCoreContract.ERROR_UNAUTHORIZED_CALLER, failed!!.code)
        assertEquals("Caller cert rejected by SuperCore", failed.detail)
        assertEquals(
            listOf(SuperCoreContract.ERROR_UNAUTHORIZED_CALLER to "Caller cert rejected by SuperCore"),
            authErrors
        )
        assertEquals(SuperCoreContract.ERROR_UNAUTHORIZED_CALLER, bridge.brokerDiagnostic.value?.code)
        assertEquals("Caller cert rejected by SuperCore", bridge.brokerDiagnostic.value?.detail)
        assertFalse(bridge.brokerDiagnostic.value?.usedFallback == true)
        assertFalse(errorIntent.hasExtra(SuperCoreContract.EXTRA_ID_TOKEN))
        assertFalse(errorIntent.hasExtra(SuperCoreContract.EXTRA_EMAIL))
        assertFalse(errorIntent.hasExtra(SuperCoreContract.EXTRA_ERROR))
        assertFalse(errorIntent.hasExtra(SuperCoreContract.EXTRA_ERROR_DETAIL))

        val bridgeLogs = ShadowLog.getLogsForTag("ClientAuthBridge")
        assertTrue(
            bridgeLogs.any {
                it.msg.contains("resultCode=${Activity.RESULT_CANCELED}") &&
                    it.msg.contains(SuperCoreContract.ERROR_UNAUTHORIZED_CALLER) &&
                    it.msg.contains("Caller cert rejected by SuperCore")
            }
        )
        assertFalse(bridgeLogs.any { it.msg.contains("should-never-appear-in-logs") })
        assertFalse(bridgeLogs.any { it.msg.contains("hidden-email@example.com") })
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

        // Verify a non-cancel broker error DOES trigger fallback when allowFallback = true and surfaces diagnostic
        bridge.handleBrokerResult(
            Activity.RESULT_CANCELED,
            Intent()
                .putExtra(SuperCoreContract.EXTRA_ERROR, SuperCoreContract.ERROR_PROVIDER_ERROR)
                .putExtra(SuperCoreContract.EXTRA_ERROR_DETAIL, "Upstream outage")
        )
        ShadowLooper.idleMainLooper()
        assertEquals(1, fallbackCalls.get())
        assertEquals(SuperCoreContract.ERROR_PROVIDER_ERROR, bridge.brokerDiagnostic.value?.code)
        assertEquals("Upstream outage", bridge.brokerDiagnostic.value?.detail)
        assertTrue(bridge.brokerDiagnostic.value?.usedFallback == true)
    }

    @Test
    fun `finally block scrubs sensitive extras and surfaces FirebaseAuth exchange failure without fallback or token leaks`() {
        ShadowLog.clear()
        val activity = buildLifecycleCreatedActivity()
        val states = mutableListOf<AuthSyncState>()
        val fallbackCalls = AtomicInteger(0)
        val bridge = ClientAuthBridge(
            activity = activity,
            onSyncState = { states += it },
            trustEvaluator = { SuperCoreTrustResult.Trusted },
            credentialRequester = { _, _ ->
                fallbackCalls.incrementAndGet()
                throw AssertionError("Fallback must never run on FirebaseAuth exchange failure")
            },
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

        assertEquals(0, fallbackCalls.get())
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

        val bridgeLogs = ShadowLog.getLogsForTag("ClientAuthBridge")
        assertFalse(bridgeLogs.any { it.msg.contains("secret-ephemeral-id-token") })
        assertFalse(bridgeLogs.any { it.msg.contains("patient@example.com") })
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `SuperCoreHookReceiver enforces sender, trust, payload_version, target_package for ACTION_FCM_EVENT and ACTION_RELAY_FCM_DATA`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val receiver = SuperCoreHookReceiver()
        var currentSender: String? = SuperCoreContract.SUPERCORE_PACKAGE
        var currentTrusted = true
        receiver.sentFromPackageResolver = { currentSender }
        receiver.trustChecker = { currentTrusted }

        val collected = mutableListOf<SuperCoreSyncEvent>()
        val collectJob = launch {
            SuperCoreSyncBus.events.take(2).collect { collected += it }
        }
        kotlinx.coroutines.yield()

        fun validIntent(action: String = SuperCoreContract.ACTION_FCM_EVENT) = Intent(action).apply {
            putExtra(SuperCoreFcmContract.EXTRA_PAYLOAD_VERSION, SuperCoreContract.PAYLOAD_VERSION)
            putExtra(SuperCoreFcmContract.EXTRA_TARGET_PACKAGE, app.packageName)
            putExtra(SuperCoreFcmContract.EXTRA_EVENT_TYPE, "health_sync_nudge")
            putExtra(SuperCoreFcmContract.EXTRA_ROUTE_KEY, "meds")
            putExtra(SuperCoreFcmContract.EXTRA_ENTITY_ID, "rem_42")
            putExtra(SuperCoreFcmContract.EXTRA_CHANNEL_SLUG, "Med Reminders!")
            putExtra(SuperCoreFcmContract.EXTRA_PRIORITY_HINT, "high")
            putExtra(SuperCoreFcmContract.EXTRA_MESSAGE_ID, "msg_42")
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

        // 5. Accept valid ACTION_FCM_EVENT and ACTION_RELAY_FCM_DATA and emit onto SuperCoreSyncBus
        receiver.onReceive(app, validIntent(SuperCoreContract.ACTION_FCM_EVENT))
        receiver.onReceive(app, validIntent(SuperCoreContract.ACTION_RELAY_FCM_DATA))
        collectJob.join()

        assertEquals(2, collected.size)
        val event = collected.first()
        assertEquals(SuperCoreContract.ACTION_FCM_EVENT, event.action)
        assertEquals("1", event.payloadVersion)
        assertEquals(app.packageName, event.targetPackage)
        assertEquals("health_sync_nudge", event.eventType)
        assertEquals("meds", event.routeKey)
        assertEquals("rem_42", event.entityId)
        assertEquals("med_reminders", event.channelSlug)
        assertEquals("high", event.priorityHint)
        assertEquals("msg_42", event.messageId)
        assertEquals(SuperCoreContract.ACTION_RELAY_FCM_DATA, collected[1].action)
    }

    @Test
    fun `dynamic channel slug sanitization, 24-channel cap, channel broadcasts, and OS channel settings intent follow v1 contract`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)
        val shadowPm = Shadows.shadowOf(app.packageManager)
        val prevTrustChecker = SuperCoreNotifyClient.trustChecker

        try {
            // Slug sanitization & qualified channel ID
            assertEquals("med_reminders", SuperCoreNotifyClient.sanitizeChannelSlug("  Med Reminders! "))
            assertEquals("general", SuperCoreNotifyClient.sanitizeChannelSlug("!!!"))
            val longSlug = "a".repeat(64)
            assertEquals(48, SuperCoreNotifyClient.sanitizeChannelSlug(longSlug).length)
            assertEquals(
                "${app.packageName}:med_reminders",
                SuperCoreNotifyClient.qualifiedChannelId(app.packageName, "Med Reminders")
            )

            // 24-channel cap & duplicate slug deduplication
            val manySpecs = (1..30).map { idx ->
                SuperCoreNotifyClient.ChannelSpec(
                    slug = "chan_$idx",
                    name = "Channel $idx",
                    description = "Desc $idx",
                    importanceHint = if (idx == 1) "HIGH" else "unknown_hint"
                )
            } + listOf(
                SuperCoreNotifyClient.ChannelSpec(
                    slug = "CHAN_1",
                    name = "Duplicate",
                    description = "Should dedup"
                )
            )
            val parsedArray = org.json.JSONArray(SuperCoreNotifyClient.buildChannelsJson(manySpecs))
            assertEquals(SuperCoreNotifyClient.MAX_CHANNELS_PER_APP, parsedArray.length())
            assertEquals("high", parsedArray.getJSONObject(0).getString("importance_hint"))
            assertEquals("default", parsedArray.getJSONObject(1).getString("importance_hint"))

            // When hub is unavailable, settings intent falls back to app settings
            SuperCoreNotifyClient.trustChecker = { false }
            val fallbackSettings = SuperCoreNotifyClient.buildChannelSettingsIntent(app, "med_reminders")
            assertEquals(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS, fallbackSettings.action)

            // Enable trusted hub
            SuperCoreNotifyClient.trustChecker = { true }
            shadowPm.addResolveInfoForIntent(
                Intent(SuperCoreNotifyClient.ACTION_RELAY_NOTIFICATION)
                    .setPackage(SuperCoreTrustGuard.SUPERCORE_PACKAGE),
                ResolveInfo().apply {
                    activityInfo = ActivityInfo().apply {
                        packageName = SuperCoreTrustGuard.SUPERCORE_PACKAGE
                        name = "com.supercore.app.NotificationRelayReceiver"
                    }
                }
            )

            assertTrue(SuperCoreNotifyClient.declareAppChannels(app))
            assertTrue(
                SuperCoreNotifyClient.createNotificationChannel(
                    app,
                    SuperCoreNotifyClient.ChannelSpec(
                        slug = "Lab Alerts!!",
                        name = "Lab Alerts",
                        description = "Urgent lab updates",
                        importanceHint = "high"
                    )
                )
            )

            val hubSettings = SuperCoreNotifyClient.buildChannelSettingsIntent(app, "med_reminders")
            assertEquals(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, hubSettings.action)
            assertEquals(
                SuperCoreTrustGuard.SUPERCORE_PACKAGE,
                hubSettings.getStringExtra(android.provider.Settings.EXTRA_APP_PACKAGE)
            )
            assertEquals(
                "${app.packageName}:med_reminders",
                hubSettings.getStringExtra(android.provider.Settings.EXTRA_CHANNEL_ID)
            )

            val broadcasts = shadowApp.broadcastIntents
            assertEquals(2, broadcasts.size)

            val declareIntent = broadcasts[0]
            assertEquals(SuperCoreContract.ACTION_DECLARE_APP_CHANNELS, declareIntent.action)
            assertEquals(SuperCoreTrustGuard.SUPERCORE_PACKAGE, declareIntent.`package`)
            assertEquals(app.packageName, declareIntent.getStringExtra(SuperCoreContract.EXTRA_CALLER_PACKAGE))
            assertEquals(app.packageName, declareIntent.getStringExtra(SuperCoreFcmContract.EXTRA_TARGET_PACKAGE))
            val channelsJson = org.json.JSONArray(declareIntent.getStringExtra(SuperCoreFcmContract.EXTRA_CHANNELS_JSON))
            assertEquals(4, channelsJson.length())
            assertEquals("med_reminders", channelsJson.getJSONObject(0).getString("slug"))

            val createIntent = broadcasts[1]
            assertEquals(SuperCoreContract.ACTION_CREATE_NOTIFICATION_CHANNEL, createIntent.action)
            assertEquals(SuperCoreTrustGuard.SUPERCORE_PACKAGE, createIntent.`package`)
            assertEquals(app.packageName, createIntent.getStringExtra(SuperCoreContract.EXTRA_CALLER_PACKAGE))
            assertEquals(app.packageName, createIntent.getStringExtra(SuperCoreFcmContract.EXTRA_TARGET_PACKAGE))
            assertEquals("lab_alerts", createIntent.getStringExtra(SuperCoreFcmContract.EXTRA_CHANNEL_SLUG))
            assertEquals("Lab Alerts", createIntent.getStringExtra(SuperCoreFcmContract.EXTRA_CHANNEL_NAME))
            assertEquals("high", createIntent.getStringExtra(SuperCoreFcmContract.EXTRA_IMPORTANCE_HINT))
        } finally {
            SuperCoreNotifyClient.trustChecker = prevTrustChecker
        }
    }

    @Test
    fun `syncPermissionSnapshot sends declared, granted, denied, actively_used arrays and JSON to SuperCore`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)
        val shadowPm = Shadows.shadowOf(app.packageManager)
        val prevTrustChecker = SuperCoreNotifyClient.trustChecker

        try {
            shadowApp.grantPermissions(
                android.Manifest.permission.POST_NOTIFICATIONS,
                android.Manifest.permission.ACCESS_FINE_LOCATION
            )
            com.healthindia360.app.data.MedicineRepository(app).saveReminders(
                listOf(
                    com.healthindia360.app.data.MedicineReminder(
                        id = "snap_rem_1",
                        medicineName = "Metformin",
                        dosage = "500mg",
                        time = "08:00",
                        scheduleNote = "After breakfast",
                        enabled = true
                    )
                )
            )
            SuperCoreNotifyClient.trustChecker = { true }
            shadowPm.addResolveInfoForIntent(
                Intent(SuperCoreNotifyClient.ACTION_RELAY_NOTIFICATION)
                    .setPackage(SuperCoreTrustGuard.SUPERCORE_PACKAGE),
                ResolveInfo().apply {
                    activityInfo = ActivityInfo().apply {
                        packageName = SuperCoreTrustGuard.SUPERCORE_PACKAGE
                        name = "com.supercore.app.NotificationRelayReceiver"
                    }
                }
            )

            assertTrue(SuperCoreNotifyClient.syncPermissionSnapshot(app))
            val intent = shadowApp.broadcastIntents.single()
            assertEquals(SuperCoreContract.ACTION_SYNC_PERMISSION_SNAPSHOT, intent.action)
            assertEquals(SuperCoreTrustGuard.SUPERCORE_PACKAGE, intent.`package`)
            assertEquals(app.packageName, intent.getStringExtra(SuperCoreContract.EXTRA_CALLER_PACKAGE))
            assertEquals(app.packageName, intent.getStringExtra(SuperCoreFcmContract.EXTRA_TARGET_PACKAGE))

            val declared = intent.getStringArrayListExtra(SuperCoreFcmContract.EXTRA_DECLARED_PERMISSIONS)
            val granted = intent.getStringArrayListExtra(SuperCoreFcmContract.EXTRA_GRANTED_PERMISSIONS)
            val denied = intent.getStringArrayListExtra(SuperCoreFcmContract.EXTRA_DENIED_PERMISSIONS)
            val activeKeys = intent.getStringArrayListExtra(SuperCoreFcmContract.EXTRA_ACTIVELY_USED_KEYS)
            assertNotNull(declared)
            assertNotNull(granted)
            assertNotNull(denied)
            assertNotNull(activeKeys)
            assertTrue(declared!!.contains(android.Manifest.permission.POST_NOTIFICATIONS))
            assertTrue(granted!!.contains(android.Manifest.permission.ACCESS_FINE_LOCATION))
            assertTrue(activeKeys!!.contains(SuperCoreNotifyClient.SLUG_MED_REMINDERS))
            assertTrue(activeKeys.contains("location"))
            assertTrue(intent.getLongExtra(SuperCoreFcmContract.EXTRA_REPORTED_AT_MS, 0L) > 0L)

            val json = org.json.JSONObject(
                intent.getStringExtra(SuperCoreFcmContract.EXTRA_PERMISSION_SNAPSHOT_JSON)!!
            )
            assertEquals(app.packageName, json.getString("caller_package"))
            assertTrue(json.has("declared_permissions"))
            assertTrue(json.has("granted_permissions"))
            assertTrue(json.has("denied_or_pending_permissions"))
            assertTrue(json.has("actively_used_keys"))
        } finally {
            SuperCoreNotifyClient.trustChecker = prevTrustChecker
        }
    }

    @Test
    fun `SyncNudgeMessagingService handles sync nudges, relays data-only v1 FCM notifications, and drops mismatched targets`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)
        val shadowPm = Shadows.shadowOf(app.packageManager)
        val prevTrustChecker = SuperCoreNotifyClient.trustChecker

        try {
            SuperCoreNotifyClient.trustChecker = { true }
            shadowPm.addResolveInfoForIntent(
                Intent(SuperCoreNotifyClient.ACTION_RELAY_NOTIFICATION)
                    .setPackage(SuperCoreTrustGuard.SUPERCORE_PACKAGE),
                ResolveInfo().apply {
                    activityInfo = ActivityInfo().apply {
                        packageName = SuperCoreTrustGuard.SUPERCORE_PACKAGE
                        name = "com.supercore.app.NotificationRelayReceiver"
                    }
                }
            )

            val nudges = AtomicInteger(0)
            // Mismatched target_package is dropped
            assertFalse(
                com.healthindia360.app.sync.SyncNudgeMessagingService.handleDataPayload(
                    context = app,
                    data = mapOf(
                        "target_package" to "com.other.app",
                        "type" to "health_sync_nudge"
                    ),
                    onSyncNudge = { nudges.incrementAndGet() }
                )
            )
            assertEquals(0, nudges.get())

            // Valid sync nudge + notification data payload triggers sync and relays cleanly
            assertTrue(
                com.healthindia360.app.sync.SyncNudgeMessagingService.handleDataPayload(
                    context = app,
                    data = mapOf(
                        "target_package" to app.packageName,
                        "type" to "health_sync_nudge",
                        "payload_version" to "1",
                        "channel_slug" to "lab_reports",
                        "title" to "Lab report ready",
                        "body" to "CBC summary is ready",
                        "shape" to "EXPANDED_TEXT",
                        "collapse_key" to "lab_12",
                        "message_id" to "fcm_msg_12",
                        "route_uri" to "${app.packageName}://open/bills",
                        "priority_hint" to "high"
                    ),
                    onSyncNudge = { nudges.incrementAndGet() }
                )
            )
            assertEquals(1, nudges.get())
            val relayIntent = shadowApp.broadcastIntents.single()
            assertEquals(SuperCoreContract.ACTION_RELAY_NOTIFICATION, relayIntent.action)
            assertEquals("lab_reports", relayIntent.getStringExtra(SuperCoreFcmContract.EXTRA_CHANNEL_SLUG))
            assertEquals(
                "${app.packageName}:lab_reports",
                relayIntent.getStringExtra(SuperCoreFcmContract.EXTRA_CHANNEL_ID)
            )
            assertEquals("fcm_msg_12", relayIntent.getStringExtra(SuperCoreFcmContract.EXTRA_MESSAGE_ID))
        } finally {
            SuperCoreNotifyClient.trustChecker = prevTrustChecker
        }
    }

    @Test
    fun `manifest declares MainActivity singleTop VIEW deep-link filter and SuperCoreHookReceiver`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val pm = app.packageManager

        val deepLinkIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("${app.packageName}://open/reminders/42")
        ).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val resolvedActivities = pm.queryIntentActivities(deepLinkIntent, 0)
        val mainActivityInfo = resolvedActivities.firstOrNull {
            it.activityInfo.name == com.healthindia360.app.MainActivity::class.java.name
        }?.activityInfo
        assertNotNull("MainActivity must handle ${app.packageName}://open/*", mainActivityInfo)
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, mainActivityInfo!!.launchMode)

        val hookResolved = pm.queryBroadcastReceivers(
            Intent(SuperCoreContract.ACTION_CLIENT_HOOK).setPackage(app.packageName),
            0
        )
        assertTrue(
            "SuperCoreHookReceiver must handle ACTION_CLIENT_HOOK",
            hookResolved.any { it.activityInfo.name == SuperCoreHookReceiver::class.java.name }
        )

        val fcmResolved = pm.queryBroadcastReceivers(
            Intent(SuperCoreContract.ACTION_FCM_EVENT).setPackage(app.packageName),
            0
        )
        assertTrue(
            "SuperCoreHookReceiver must handle ACTION_FCM_EVENT",
            fcmResolved.any { it.activityInfo.name == SuperCoreHookReceiver::class.java.name }
        )
    }

    @Test
    fun `SuperCoreNotifyClient relays shapes, actions, redacts tokens, filters unsafe URIs, and cancels`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)
        val shadowPm = Shadows.shadowOf(app.packageManager)
        val prevTrustChecker = SuperCoreNotifyClient.trustChecker

        try {
            val probeIntent = Intent(SuperCoreNotifyClient.ACTION_RELAY_NOTIFICATION)
                .setPackage(SuperCoreTrustGuard.SUPERCORE_PACKAGE)

            // 1. Untrusted -> isHubAvailable = false, post & cancel blocked
            SuperCoreNotifyClient.trustChecker = { false }
            assertFalse(SuperCoreNotifyClient.isHubAvailable(app))
            assertFalse(
                SuperCoreNotifyClient.post(
                    context = app,
                    title = "Blocked",
                    body = "Untrusted"
                )
            )
            assertFalse(SuperCoreNotifyClient.cancelByTag(app, "med_dose_1"))
            assertFalse(SuperCoreNotifyClient.cancelAllForApp(app))
            assertTrue(shadowApp.broadcastIntents.isEmpty())

            // 2. Trusted + hub receiver registered -> isHubAvailable = true
            SuperCoreNotifyClient.trustChecker = { true }
            shadowPm.addResolveInfoForIntent(
                probeIntent,
                ResolveInfo().apply {
                    activityInfo = ActivityInfo().apply {
                        packageName = SuperCoreTrustGuard.SUPERCORE_PACKAGE
                        name = "com.supercore.app.NotificationRelayReceiver"
                    }
                }
            )
            assertTrue(SuperCoreNotifyClient.isHubAvailable(app))

            // Post rich notification with JWT/Bearer redaction and safe/unsafe action filtering
            val sent = SuperCoreNotifyClient.post(
                context = app,
                title = "Metformin 500mg · Bearer secretToken123",
                body = "Take 1 tablet. Token eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjMifQ.signaturePart",
                channelSlug = SuperCoreNotifyClient.SLUG_MED_REMINDERS,
                shape = SuperCoreNotifyClient.Shape.EXPANDED_TEXT,
                subtext = "After breakfast",
                routeUri = "${app.packageName}://open/reminders/42",
                tag = "med_dose_42",
                collapseKey = "med_dose_42",
                messageId = "msg_med_42",
                groupKey = "med_reminders",
                priority = "high",
                lines = listOf("Line 1", "Line 2"),
                actions = listOf(
                    SuperCoreNotifyClient.ActionButton(
                        "Mark Taken",
                        "${app.packageName}://open/reminders/42/taken"
                    ),
                    SuperCoreNotifyClient.ActionButton(
                        "Unsafe",
                        "javascript:alert(1)"
                    )
                ),
                progressCurrent = 50,
                progressMax = 100
            )
            assertTrue(sent)

            // Unsafe top-level routeUri must be dropped cleanly
            assertTrue(
                SuperCoreNotifyClient.post(
                    context = app,
                    title = "Safe title",
                    body = "Safe body",
                    routeUri = "file:///etc/passwd"
                )
            )

            assertTrue(SuperCoreNotifyClient.cancelByTag(app, "med_dose_42"))
            assertTrue(SuperCoreNotifyClient.cancelAllForApp(app))

            val broadcasts = shadowApp.broadcastIntents
            assertEquals(4, broadcasts.size)

            val relay = broadcasts[0]
            assertEquals(SuperCoreNotifyClient.ACTION_RELAY_NOTIFICATION, relay.action)
            assertEquals(SuperCoreTrustGuard.SUPERCORE_PACKAGE, relay.`package`)
            assertEquals(app.packageName, relay.getStringExtra(SuperCoreContract.EXTRA_CALLER_PACKAGE))
            assertEquals(app.packageName, relay.getStringExtra(SuperCoreFcmContract.EXTRA_TARGET_PACKAGE))
            assertEquals(SuperCoreNotifyClient.SLUG_MED_REMINDERS, relay.getStringExtra(SuperCoreFcmContract.EXTRA_CHANNEL_SLUG))
            assertEquals("${app.packageName}:med_reminders", relay.getStringExtra(SuperCoreFcmContract.EXTRA_CHANNEL_ID))
            assertEquals("msg_med_42", relay.getStringExtra(SuperCoreFcmContract.EXTRA_MESSAGE_ID))
            val postedTitle = relay.getStringExtra(SuperCoreFcmContract.EXTRA_TITLE) ?: ""
            val postedBody = relay.getStringExtra(SuperCoreFcmContract.EXTRA_BODY) ?: ""
            assertFalse(postedTitle.contains("secretToken123"))
            assertTrue(postedTitle.contains("Bearer [REDACTED]"))
            assertFalse(postedBody.contains("eyJhbGciOiJIUzI1NiJ9"))
            assertTrue(postedBody.contains("[REDACTED]"))
            assertEquals(SuperCoreNotifyClient.Shape.EXPANDED_TEXT.name, relay.getStringExtra(SuperCoreFcmContract.EXTRA_SHAPE))
            assertEquals("${app.packageName}://open/reminders/42", relay.getStringExtra(SuperCoreFcmContract.EXTRA_ROUTE_URI))
            assertEquals("${app.packageName}://open/reminders/42", relay.getStringExtra(SuperCoreFcmContract.EXTRA_DEEP_LINK))
            assertEquals("med_dose_42", relay.getStringExtra(SuperCoreFcmContract.EXTRA_TAG))
            assertEquals("med_dose_42", relay.getStringExtra(SuperCoreFcmContract.EXTRA_COLLAPSE_KEY))
            assertEquals(50, relay.getIntExtra(SuperCoreFcmContract.EXTRA_PROGRESS_CURRENT, -1))
            val actionsJson = relay.getStringExtra(SuperCoreFcmContract.EXTRA_ACTIONS_JSON) ?: ""
            assertTrue(actionsJson.contains("Mark Taken"))
            assertFalse(actionsJson.contains("javascript:"))

            val secondRelay = broadcasts[1]
            assertNull(secondRelay.getStringExtra(SuperCoreFcmContract.EXTRA_ROUTE_URI))

            val cancelTag = broadcasts[2]
            assertEquals(SuperCoreNotifyClient.ACTION_CANCEL_NOTIFICATION, cancelTag.action)
            assertEquals("med_dose_42", cancelTag.getStringExtra(SuperCoreFcmContract.EXTRA_TAG))

            val cancelAll = broadcasts[3]
            assertEquals(SuperCoreNotifyClient.ACTION_CANCEL_NOTIFICATION, cancelAll.action)
            assertTrue(cancelAll.getBooleanExtra(SuperCoreFcmContract.EXTRA_CANCEL_ALL, false))
        } finally {
            SuperCoreNotifyClient.trustChecker = prevTrustChecker
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `SuperCoreHookReceiver handles client hook and enriches ACTION_FCM_EVENT deep-link fields`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val receiver = SuperCoreHookReceiver()
        var currentSender: String? = SuperCoreTrustGuard.SUPERCORE_PACKAGE
        receiver.sentFromPackageResolver = { currentSender }
        receiver.trustChecker = { true }

        // Passive discovery hook should complete cleanly without emitting sync events
        receiver.onReceive(app, Intent(SuperCoreContract.ACTION_CLIENT_HOOK))

        val collected = mutableListOf<SuperCoreSyncEvent>()
        val collectJob = launch {
            SuperCoreSyncBus.events.take(1).collect { collected += it }
        }
        kotlinx.coroutines.yield()

        val fcmIntent = Intent(SuperCoreContract.ACTION_FCM_EVENT).apply {
            putExtra(SuperCoreFcmContract.EXTRA_PAYLOAD_VERSION, SuperCoreContract.PAYLOAD_VERSION)
            putExtra(SuperCoreFcmContract.EXTRA_TARGET_PACKAGE, app.packageName)
            putExtra(SuperCoreFcmContract.EXTRA_EVENT_TYPE, "notification")
            putExtra(SuperCoreFcmContract.EXTRA_TITLE, "Evening Dose")
            putExtra(SuperCoreFcmContract.EXTRA_BODY, "Take Vitamin D3")
            putExtra(SuperCoreFcmContract.EXTRA_SHAPE, "EXPANDED_TEXT")
            putExtra(SuperCoreFcmContract.EXTRA_COLLAPSE_KEY, "med_dose_99")
            putExtra(SuperCoreFcmContract.EXTRA_ROUTE_URI, "${app.packageName}://open/reminders/99")
        }

        // Reject spoofed sender
        currentSender = "com.evil.sender"
        receiver.onReceive(app, fcmIntent)
        assertTrue(collected.isEmpty())

        // Accept verified sender
        currentSender = SuperCoreTrustGuard.SUPERCORE_PACKAGE
        receiver.onReceive(app, fcmIntent)
        collectJob.join()

        assertEquals(1, collected.size)
        val event = collected.first()
        assertEquals("notification", event.eventType)
        assertEquals("reminders", event.routeKey)
        assertEquals("99", event.entityId)
        assertEquals("Evening Dose", event.title)
        assertEquals("Take Vitamin D3", event.body)
        assertEquals("EXPANDED_TEXT", event.shape)
        assertEquals("med_dose_99", event.collapseKey)
        assertEquals("${app.packageName}://open/reminders/99", event.routeUri)
    }

    @Test
    fun `SuperCoreDeepLinkRouter resolves routes and reminder actions while rejecting foreign schemes`() {
        val pkg = "com.healthindia360.app"

        val openRem = SuperCoreDeepLinkRouter.parse("$pkg://open/reminders/42", pkg)
        assertNotNull(openRem)
        assertEquals(DeepLinkTarget.Medications, openRem!!.target)
        assertEquals("42", openRem.entityId)

        val markTaken = SuperCoreDeepLinkRouter.parse("$pkg://open/reminders/42/taken", pkg)
        assertEquals(DeepLinkTarget.MarkReminderTaken("42"), markTaken?.target)

        val snooze = SuperCoreDeepLinkRouter.parse("$pkg://open/reminders/42/snooze", pkg)
        assertEquals(DeepLinkTarget.SnoozeReminder("42", 15), snooze?.target)

        assertEquals(DeepLinkTarget.Records, SuperCoreDeepLinkRouter.parse("$pkg://open/bills", pkg)?.target)
        assertEquals(DeepLinkTarget.AiInsights, SuperCoreDeepLinkRouter.parse("$pkg://open/insights", pkg)?.target)
        assertEquals(DeepLinkTarget.Fitness(3), SuperCoreDeepLinkRouter.parse("$pkg://open/sleep", pkg)?.target)
        assertEquals(DeepLinkTarget.AccountSystem, SuperCoreDeepLinkRouter.parse("$pkg://open/account", pkg)?.target)

        assertNull(SuperCoreDeepLinkRouter.parse("https://evil.example/open/reminders/42", pkg))
        assertNull(SuperCoreDeepLinkRouter.parse("$pkg://other/reminders/42", pkg))
    }

    @Test
    fun `MedicineReminders and SleepReminders relay through SuperCore when available and fall back locally when absent`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)
        val shadowPm = Shadows.shadowOf(app.packageManager)
        val notificationManager = app.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(notificationManager)
        val prevTrustChecker = SuperCoreNotifyClient.trustChecker

        val sampleReminder = com.healthindia360.app.data.MedicineReminder(
            id = "rem_hub_1",
            medicineName = "Metformin 500mg",
            dosage = "1 tablet",
            time = "08:30",
            scheduleNote = "After breakfast",
            enabled = true
        )

        try {
            // Grant POST_NOTIFICATIONS on Robolectric SDK 34
            shadowApp.grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

            // Scheduling does not pre-create stray local OS channels
            com.healthindia360.app.reminder.MedicineReminders.scheduleDaily(app, sampleReminder)
            com.healthindia360.app.reminder.SleepReminders.schedule(app)
            assertNull(notificationManager.getNotificationChannel("medicine_reminders"))
            assertNull(notificationManager.getNotificationChannel("sleep_reminders"))

            // 1. When SuperCore hub is available, relay notification without posting duplicate local notification
            SuperCoreNotifyClient.trustChecker = { true }
            shadowPm.addResolveInfoForIntent(
                Intent(SuperCoreNotifyClient.ACTION_RELAY_NOTIFICATION)
                    .setPackage(SuperCoreTrustGuard.SUPERCORE_PACKAGE),
                ResolveInfo().apply {
                    activityInfo = ActivityInfo().apply {
                        packageName = SuperCoreTrustGuard.SUPERCORE_PACKAGE
                        name = "com.supercore.app.NotificationRelayReceiver"
                    }
                }
            )
            // Legacy OS channels are retired once SuperCore is active
            notificationManager.createNotificationChannel(
                android.app.NotificationChannel(
                    "medicine_reminders",
                    "Legacy Meds",
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
            SuperCoreNotifyClient.retireLegacyLocalChannels(app)
            assertNull(notificationManager.getNotificationChannel("medicine_reminders"))

            com.healthindia360.app.reminder.MedicineReminders.postDoseNotification(app, sampleReminder)
            assertEquals(1, shadowApp.broadcastIntents.size)
            val postedIntent = shadowApp.broadcastIntents.first()
            assertEquals(SuperCoreNotifyClient.ACTION_RELAY_NOTIFICATION, postedIntent.action)
            assertEquals(
                SuperCoreNotifyClient.SLUG_MED_REMINDERS,
                postedIntent.getStringExtra(SuperCoreFcmContract.EXTRA_CHANNEL_SLUG)
            )
            assertEquals(0, shadowNm.allNotifications.size)

            // Cancel routes cancel broadcast to SuperCore
            com.healthindia360.app.reminder.MedicineReminders.cancel(app, sampleReminder.id)
            assertEquals(2, shadowApp.broadcastIntents.size)
            assertEquals(SuperCoreNotifyClient.ACTION_CANCEL_NOTIFICATION, shadowApp.broadcastIntents[1].action)
            assertEquals(
                com.healthindia360.app.reminder.MedicineReminders.reminderNotificationTag(sampleReminder.id),
                shadowApp.broadcastIntents[1].getStringExtra(SuperCoreFcmContract.EXTRA_TAG)
            )

            // 2. When SuperCore hub is unavailable, fall back cleanly via isolated fallback channel
            SuperCoreNotifyClient.trustChecker = { false }
            com.healthindia360.app.reminder.MedicineReminders.postDoseNotification(app, sampleReminder)
            assertEquals(2, shadowApp.broadcastIntents.size) // no new relay broadcast
            assertEquals(1, shadowNm.allNotifications.size)

            com.healthindia360.app.reminder.SleepReminders.post(
                context = app,
                title = "Time to wind down",
                text = "Get ready for sleep",
                id = 7101
            )
            assertEquals(2, shadowNm.allNotifications.size)
        } finally {
            SuperCoreNotifyClient.trustChecker = prevTrustChecker
        }
    }
}
