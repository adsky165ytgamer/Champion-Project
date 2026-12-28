package com.healthindia360.app.supercore

import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.content.pm.ResolveInfo
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.DeadObjectException
import android.os.RemoteException
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialResponse
import androidx.test.core.app.ApplicationProvider
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.healthindia360.app.data.MedicineBill
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.data.MedicineRepository
import com.healthindia360.app.ui.MedicineViewModel
import com.healthindia360.app.ui.theme.ExpressiveHealthTheme
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowLog
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HealthIndiaDataBridgeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun resetFileProviderCache() {
        runCatching {
            val field = FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            (field.get(null) as? MutableMap<*, *>)?.clear()
        }
    }

    private class FakeAccessStatusProvider(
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

        override fun getType(uri: Uri): String = "vnd.android.cursor.item/supercore.access"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    private fun registerAccessProvider(
        app: Application,
        callHandler: (method: String, arg: String?, extras: Bundle?) -> Bundle?
    ) {
        val providerInfo = ProviderInfo().apply {
            authority = SuperCoreContract.ACCESS_STATUS_AUTHORITY
            packageName = SuperCoreContract.SUPERCORE_PACKAGE
            name = FakeAccessStatusProvider::class.java.name
            exported = true
        }
        val instance = FakeAccessStatusProvider(callHandler)
        instance.attachInfo(app, providerInfo)
        ShadowContentResolver.registerProviderInternal(SuperCoreContract.ACCESS_STATUS_AUTHORITY, instance)
        val shadowPm = Shadows.shadowOf(app.packageManager)
        val pkgInfo = PackageInfo().apply {
            packageName = SuperCoreContract.SUPERCORE_PACKAGE
            providers = arrayOf(providerInfo)
        }
        shadowPm.installPackage(pkgInfo)
    }

    private fun accessBundle(
        accessAllowed: Boolean,
        globalEnabled: Boolean = true,
        appEnabled: Boolean = true,
        adaptiveAllowed: Boolean = true,
        extraError: String? = null,
        deniedReason: String? = null
    ): Bundle = Bundle().apply {
        putBoolean(SuperCoreContract.RESULT_ACCESS_ALLOWED, accessAllowed)
        putBoolean(SuperCoreContract.RESULT_GLOBAL_ENABLED, globalEnabled)
        putBoolean(SuperCoreContract.RESULT_APP_ENABLED, appEnabled)
        putBoolean(SuperCoreContract.RESULT_SHARE_ADAPTIVE_ALLOWED, adaptiveAllowed)
        extraError?.let { putString(SuperCoreContract.EXTRA_ERROR, it) }
        deniedReason?.let { putString(SuperCoreContract.RESULT_DENIED_REASON, it) }
    }

    private fun registerShareSheetActivity(app: Application) {
        val shadowPm = Shadows.shadowOf(app.packageManager)
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = SuperCoreContract.SUPERCORE_PACKAGE
                name = "com.supercore.app.ShareSheetActivity"
            }
        }
        shadowPm.addResolveInfoForIntent(
            Intent(SuperCoreContract.ACTION_OPEN_SHARE_SHEET).setPackage(SuperCoreContract.SUPERCORE_PACKAGE),
            resolveInfo
        )
        shadowPm.addResolveInfoForIntent(
            Intent(SuperCoreContract.ACTION_OPEN_SHARE_SHEET)
                .setPackage(SuperCoreContract.SUPERCORE_PACKAGE)
                .setType("application/json"),
            resolveInfo
        )
    }

    @Test
    fun `DataActionSheet exposes Export data and Import data without drag handle and closes on X`() {
        var exported = false
        var imported = false
        var dismissed = false

        composeRule.setContent {
            ExpressiveHealthTheme {
                DataActionSheet(
                    onExportClick = { exported = true },
                    onImportClick = { imported = true },
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeRule.onNodeWithTag("data_action_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("data_sheet_title").assertIsDisplayed()
        composeRule.onNodeWithText("Export data").assertIsDisplayed()
        composeRule.onNodeWithText("Import data").assertIsDisplayed()

        composeRule.onNodeWithTag("data_export_button").performClick()
        composeRule.onNodeWithTag("data_import_button").performClick()
        composeRule.onNodeWithTag("data_sheet_close_button").performClick()
        composeRule.waitForIdle()

        assertTrue(exported)
        assertTrue(imported)
        assertTrue(dismissed)
    }

    @Test
    fun `policy blocks block export, import, and switch account with zero fallback and 0ms TTL`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val seenCalls = mutableListOf<Triple<String, String?, String?>>()
        val bundleRef = AtomicReference(accessBundle(accessAllowed = true))
        registerAccessProvider(app) { method, arg, extras ->
            seenCalls += Triple(method, arg, extras?.getString(SuperCoreContract.EXTRA_CALLER_PACKAGE))
            bundleRef.get()
        }
        registerShareSheetActivity(app)

        val prepared = SuperCoreDataBridge.writeExportPayloadToContentUri(
            context = app,
            payloadJson = """{"bills":[],"reminders":[]}""",
            fileName = "healthindia360-data.json"
        )

        val initialDecision = SuperCoreDataBridge.checkAccess(
            context = app,
            capability = AccessCapability.SHARESHEET_EXPORT,
            trustEvaluator = { SuperCoreTrustResult.Trusted }
        )
        assertEquals(AccessStatus.ALLOWED, initialDecision.status)
        assertEquals(
            Triple(SuperCoreContract.METHOD_GET_ACCESS_STATUS, "share_sheet", app.packageName),
            seenCalls.last()
        )

        val blockedCases = listOf(
            accessBundle(
                accessAllowed = false,
                globalEnabled = false,
                appEnabled = true,
                extraError = null,
                deniedReason = "Paused globally with Bearer secret_token_xyz"
            ) to AccessStatus.PAUSED_GLOBAL,
            accessBundle(
                accessAllowed = false,
                globalEnabled = true,
                appEnabled = false,
                extraError = SuperCoreContract.ERROR_SERVICE_DISABLED,
                deniedReason = "Service disabled with Bearer secret_token_xyz"
            ) to AccessStatus.PAUSED_SERVICE,
            accessBundle(
                accessAllowed = false,
                globalEnabled = true,
                appEnabled = false,
                extraError = SuperCoreContract.ERROR_APP_ACCESS_DISABLED,
                deniedReason = "App access disabled with Bearer secret_token_xyz"
            ) to AccessStatus.PAUSED_APP,
            accessBundle(
                accessAllowed = false,
                globalEnabled = true,
                appEnabled = true,
                extraError = SuperCoreContract.ERROR_UNAUTHORIZED_CALLER,
                deniedReason = "Caller pin rejected with Bearer secret_token_xyz"
            ) to AccessStatus.UNTRUSTED_CALLER,
            accessBundle(
                accessAllowed = false,
                globalEnabled = true,
                appEnabled = true,
                extraError = SuperCoreContract.ERROR_CALLER_PACKAGE_MISMATCH,
                deniedReason = "Package mismatch with Bearer secret_token_xyz"
            ) to AccessStatus.UNTRUSTED_CALLER
        )

        val activity = Robolectric.buildActivity(ComponentActivity::class.java).create().get()
        val credentialFallbacks = AtomicInteger(0)
        val states = mutableListOf<AuthSyncState>()
        val bridge = ClientAuthBridge(
            activity = activity,
            onSyncState = { states += it },
            trustEvaluator = { SuperCoreTrustResult.Trusted },
            credentialRequester = { _, _ ->
                credentialFallbacks.incrementAndGet()
                GetCredentialResponse(
                    CustomCredential(
                        type = GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL,
                        data = Bundle()
                    )
                )
            }
        )

        for ((wireBundle, expectedStatus) in blockedCases) {
            bundleRef.set(wireBundle)

            val exportOutcome = SuperCoreDataBridge.prepareExportLaunch(
                context = app,
                preparedExport = prepared,
                trustEvaluator = { SuperCoreTrustResult.Trusted }
            )
            assertTrue("Expected Blocked for $expectedStatus", exportOutcome is ShareLaunchOutcome.Blocked)
            val exportBlocked = exportOutcome as ShareLaunchOutcome.Blocked
            assertEquals(expectedStatus, exportBlocked.status)
            assertFalse(exportBlocked.message.contains("secret_token_xyz"))

            val importOutcome = SuperCoreDataBridge.prepareImportLaunch(
                context = app,
                trustEvaluator = { SuperCoreTrustResult.Trusted }
            )
            assertTrue("Expected Blocked import for $expectedStatus", importOutcome is ShareLaunchOutcome.Blocked)
            assertEquals(expectedStatus, (importOutcome as ShareLaunchOutcome.Blocked).status)

            val switchPlan = SuperCoreDataBridge.prepareSwitchAccount(
                context = app,
                webClientId = "test-web-client-id",
                trustEvaluator = { SuperCoreTrustResult.Trusted }
            )
            assertTrue("Expected Blocked switch account for $expectedStatus", switchPlan is SwitchAccountPlan.Blocked)
            assertEquals(expectedStatus, (switchPlan as SwitchAccountPlan.Blocked).status)

            bridge.launchSwitchAccount("test-web-client-id")
            ShadowLooper.idleMainLooper()
            assertEquals(0, credentialFallbacks.get())
            assertTrue(states.last() is AuthSyncState.Failed)
        }
    }

    @Test
    fun `UNAVAILABLE triggers SAF, chooser with read grant, and CredentialManager fallback without NEW_TASK`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prepared = SuperCoreDataBridge.writeExportPayloadToContentUri(
            context = app,
            payloadJson = """{"bills":[],"reminders":[]}""",
            fileName = "healthindia360-data.json"
        )

        assertEquals("content", prepared.contentUri.scheme)
        assertEquals("${app.packageName}.fileprovider", prepared.contentUri.authority)
        assertEquals(64, prepared.sha256Hex.length)

        val safExportOutcome = SuperCoreDataBridge.prepareExportLaunch(
            context = app,
            preparedExport = prepared,
            useSystemChooserFallback = false,
            trustEvaluator = { SuperCoreTrustResult.BrokerNotInstalled }
        ) as ShareLaunchOutcome.LaunchActivity
        assertTrue(safExportOutcome.usedFallback)
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, safExportOutcome.intent.action)
        assertEquals(0, safExportOutcome.intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)

        val chooserOutcome = SuperCoreDataBridge.prepareExportLaunch(
            context = app,
            preparedExport = prepared,
            useSystemChooserFallback = true,
            trustEvaluator = { SuperCoreTrustResult.BrokerNotInstalled }
        ) as ShareLaunchOutcome.LaunchActivity
        assertTrue(chooserOutcome.usedFallback)
        assertEquals(Intent.ACTION_CHOOSER, chooserOutcome.intent.action)
        assertNotNull(chooserOutcome.intent.clipData)
        assertEquals(prepared.contentUri, chooserOutcome.intent.clipData!!.getItemAt(0).uri)
        assertTrue((chooserOutcome.intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        assertEquals(0, chooserOutcome.intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)

        val importOutcome = SuperCoreDataBridge.prepareImportLaunch(
            context = app,
            allowMultiple = true,
            trustEvaluator = { SuperCoreTrustResult.BrokerNotInstalled }
        ) as ShareLaunchOutcome.LaunchActivity
        assertTrue(importOutcome.usedFallback)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, importOutcome.intent.action)
        assertTrue(importOutcome.intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
        assertEquals(0, importOutcome.intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)

        val activity = Robolectric.buildActivity(ComponentActivity::class.java).create().get()
        val credentialCalls = AtomicInteger(0)
        val bridge = ClientAuthBridge(
            activity = activity,
            trustEvaluator = { SuperCoreTrustResult.BrokerNotInstalled },
            credentialRequester = { _, _ ->
                credentialCalls.incrementAndGet()
                GetCredentialResponse(
                    CustomCredential(
                        type = GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL,
                        data = Bundle()
                    )
                )
            }
        )
        bridge.launchSwitchAccount("test-web-client-id")
        ShadowLooper.idleMainLooper()
        assertEquals(1, credentialCalls.get())
    }

    @Test
    fun `ShareSheet ALLOWED contracts, multi-item ClipData, policy modes, and token redaction hold`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val bundleRef = AtomicReference(accessBundle(accessAllowed = true, adaptiveAllowed = true))
        registerAccessProvider(app) { _, _, _ -> bundleRef.get() }
        registerShareSheetActivity(app)

        assertEquals(14, ShareActionMode.entries.size)

        val prepared = SuperCoreDataBridge.writeExportPayloadToContentUri(
            context = app,
            payloadJson = """{"bills":[],"reminders":[]}""",
            fileName = "healthindia360-data.json"
        )

        val exportOutcome = SuperCoreDataBridge.prepareExportLaunch(
            context = app,
            preparedExport = prepared,
            requestedPolicyMode = SharePolicyMode.ADAPTIVE_SUGGEST,
            requestAdaptiveSuggestions = true,
            trustEvaluator = { SuperCoreTrustResult.Trusted }
        ) as ShareLaunchOutcome.LaunchActivity
        assertFalse(exportOutcome.usedFallback)

        val exportIntent = exportOutcome.intent
        assertEquals(SuperCoreContract.ACTION_OPEN_SHARE_SHEET, exportIntent.action)
        assertEquals(SuperCoreContract.SUPERCORE_PACKAGE, exportIntent.`package`)
        assertEquals(SuperCoreContract.POLICY_MODE_ADAPTIVE_SUGGEST, exportIntent.getStringExtra(SuperCoreContract.EXTRA_POLICY_MODE))
        assertEquals(prepared.sha256Hex, exportIntent.getStringExtra(SuperCoreContract.EXTRA_SHA256))
        assertEquals(0, exportIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
        assertTrue((exportIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        assertEquals(prepared.contentUri, exportIntent.clipData?.getItemAt(0)?.uri)

        val exportActions = exportIntent.getStringArrayListExtra(SuperCoreContract.EXTRA_ACTIONS).orEmpty()
        assertTrue(exportActions.containsAll(listOf(
            ShareActionMode.EXPORT_SAF.name,
            ShareActionMode.EXPORT_FOLDER.name,
            ShareActionMode.VERIFY_CHECKSUM.name,
            ShareActionMode.BUNDLE_ZIP.name,
            ShareActionMode.DIRECT_APP_LIST.name,
            ShareActionMode.SYSTEM_MORE.name
        )))
        val caps = exportIntent.getStringArrayListExtra(SuperCoreContract.EXTRA_CAPABILITIES).orEmpty()
        assertTrue(caps.contains(AccessCapability.SHARESHEET_EXPORT.name))
        assertTrue(caps.contains(AccessCapability.ADAPTIVE_SHARE_SUGGESTIONS.name))

        // Default INTERSECT when adaptive is requested without global enablement
        val intersectIntent = SuperCoreDataBridge.buildExportDataRequest(
            context = app,
            contentUri = prepared.contentUri,
            requestedAdaptiveSuggestions = true,
            adaptiveGloballyEnabled = false,
            requestedPolicyMode = SharePolicyMode.ADAPTIVE_SUGGEST
        )
        assertEquals(SuperCoreContract.POLICY_MODE_INTERSECT, intersectIntent.getStringExtra(SuperCoreContract.EXTRA_POLICY_MODE))

        val importOutcome = SuperCoreDataBridge.prepareImportLaunch(
            context = app,
            allowMultiple = true,
            trustEvaluator = { SuperCoreTrustResult.Trusted }
        ) as ShareLaunchOutcome.LaunchActivity
        val importActions = importOutcome.intent.getStringArrayListExtra(SuperCoreContract.EXTRA_ACTIONS).orEmpty()
        assertTrue(importActions.containsAll(listOf(
            ShareActionMode.IMPORT_SINGLE.name,
            ShareActionMode.IMPORT_MULTI.name,
            ShareActionMode.EXTRACT_PREVIEW.name,
            ShareActionMode.VERIFY_CHECKSUM.name
        )))
        assertEquals(0, importOutcome.intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)

        // Multi-item ClipData keeps content:// URIs and drops file:// / javascript:
        val secondUri = Uri.parse("content://${app.packageName}.fileprovider/share_exports/second.json")
        val clip = ClipData.newRawUri("first", prepared.contentUri).apply {
            addItem(ClipData.Item(secondUri))
            addItem(ClipData.Item(Uri.parse("file:///etc/shadow")))
        }
        val multiClipResult = Intent().apply {
            putExtra(SuperCoreContract.EXTRA_SHARE_STATUS, "SUCCESS")
            putStringArrayListExtra(
                SuperCoreContract.EXTRA_OUTPUT_URIS,
                arrayListOf("file:///etc/passwd", "javascript:alert(1)")
            )
            clipData = clip
        }
        val parsedSuccess = SuperCoreDataBridge.parseResult(Activity.RESULT_OK, multiClipResult) as ShareResult.Success
        assertEquals(listOf(prepared.contentUri, secondUri), parsedSuccess.outputUris)

        val deniedIntent = Intent().apply {
            putExtra(SuperCoreContract.EXTRA_SHARE_STATUS, "DENIED")
            putExtra(SuperCoreContract.EXTRA_DENIED_LAYER, "PAUSED_APP")
            putExtra(SuperCoreContract.EXTRA_RESULT_MESSAGE, "Blocked for caller")
        }
        val parsedDenied = SuperCoreDataBridge.parseResult(Activity.RESULT_CANCELED, deniedIntent) as ShareResult.Denied
        assertEquals("PAUSED_APP", parsedDenied.layer)
        assertEquals("Blocked for caller", parsedDenied.reason)

        val errorIntent = Intent().apply {
            putExtra(SuperCoreContract.EXTRA_SHARE_STATUS, "ERROR")
            putExtra(
                SuperCoreContract.EXTRA_RESULT_MESSAGE,
                "Failed Bearer secret_abc token eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.sig123"
            )
        }
        val parsedError = SuperCoreDataBridge.parseResult(Activity.RESULT_CANCELED, errorIntent) as ShareResult.Error
        assertFalse(parsedError.message.contains("secret_abc"))
        assertFalse(parsedError.message.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertTrue(parsedError.message.contains("[REDACTED]"))
    }

    @Test
    fun `MedicineViewModel exportLocalDataJson and importLocalDataJson round-trip bills and reminders`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = MedicineRepository(app)
        repo.clearAllLocalRecords()
        repo.addBill(
            MedicineBill(
                id = "bill_rt_1",
                title = "Apollo Pharmacy",
                pharmacyName = "Apollo",
                amountInr = 425.50,
                date = "2026-12-26",
                category = "Medicine"
            )
        )
        repo.addReminder(
            MedicineReminder(
                id = "rem_rt_1",
                medicineName = "Atorvastatin 10mg",
                dosage = "1 tablet",
                time = "21:30",
                scheduleNote = "Night",
                enabled = true
            )
        )

        val vm = MedicineViewModel(app)
        val exportedJson = vm.exportLocalDataJson()

        repo.clearAllLocalRecords()
        assertEquals(0, repo.getBills().size)
        assertEquals(0, repo.getReminders().size)

        val result = vm.importLocalDataJson(exportedJson)
        assertTrue(result.isSuccess)
        assertEquals(1 to 1, result.getOrNull())
        assertEquals(1, repo.getBills().size)
        assertEquals("Apollo Pharmacy", repo.getBills().first().title)
        assertEquals(1, repo.getReminders().size)
        assertEquals("Atorvastatin 10mg", repo.getReminders().first().medicineName)

        assertTrue(vm.importLocalDataJson("{}").isFailure)
        assertTrue(vm.importLocalDataJson("   ").isFailure)
    }

    @Test
    fun `getAccessStatus maps all canonical keys and respects result_share_adaptive_allowed`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val recordedCalls = mutableListOf<Triple<String, String?, String?>>()
        val adaptiveRef = AtomicReference(false)
        registerAccessProvider(app) { method, arg, extras ->
            recordedCalls += Triple(method, arg, extras?.getString(SuperCoreContract.EXTRA_CALLER_PACKAGE))
            accessBundle(accessAllowed = true, adaptiveAllowed = adaptiveRef.get())
        }
        registerShareSheetActivity(app)

        val expectedPairs = listOf(
            AccessCapability.ACCOUNT_SIGN_IN to "auth_sign_in",
            AccessCapability.SHARESHEET_EXPORT to "share_sheet",
            AccessCapability.ADAPTIVE_SHARE_SUGGESTIONS to "share_sheet",
            AccessCapability.PERMISSION_SYNC to "permission_sync",
            AccessCapability.NOTIFICATION_RELAY to "notifications_relay"
        )
        for ((capability, canonicalKey) in expectedPairs) {
            SuperCoreDataBridge.checkAccess(
                context = app,
                capability = capability,
                trustEvaluator = { SuperCoreTrustResult.Trusted }
            )
            val call = recordedCalls.last()
            assertEquals("getAccessStatus", call.first)
            assertEquals(canonicalKey, call.second)
            assertEquals(app.packageName, call.third)
        }

        val adaptiveDenied = SuperCoreDataBridge.checkAccess(
            context = app,
            capability = AccessCapability.ADAPTIVE_SHARE_SUGGESTIONS,
            trustEvaluator = { SuperCoreTrustResult.Trusted }
        )
        assertEquals(AccessStatus.PAUSED_SERVICE, adaptiveDenied.status)
        assertEquals("ADAPTIVE_SHARE_DISABLED", adaptiveDenied.deniedLayer)

        val prepared = SuperCoreDataBridge.writeExportPayloadToContentUri(
            context = app,
            payloadJson = """{"bills":[],"reminders":[]}""",
            fileName = "healthindia360-data.json"
        )
        val noAdaptiveLaunch = SuperCoreDataBridge.prepareExportLaunch(
            context = app,
            preparedExport = prepared,
            requestAdaptiveSuggestions = true,
            requestedPolicyMode = SharePolicyMode.ADAPTIVE_SUGGEST,
            trustEvaluator = { SuperCoreTrustResult.Trusted }
        ) as ShareLaunchOutcome.LaunchActivity
        assertEquals(
            SuperCoreContract.POLICY_MODE_INTERSECT,
            noAdaptiveLaunch.intent.getStringExtra(SuperCoreContract.EXTRA_POLICY_MODE)
        )
        assertFalse(
            noAdaptiveLaunch.intent.getStringArrayListExtra(SuperCoreContract.EXTRA_CAPABILITIES)
                .orEmpty()
                .contains(AccessCapability.ADAPTIVE_SHARE_SUGGESTIONS.name)
        )

        adaptiveRef.set(true)
        val adaptiveLaunch = SuperCoreDataBridge.prepareExportLaunch(
            context = app,
            preparedExport = prepared,
            requestAdaptiveSuggestions = true,
            requestedPolicyMode = SharePolicyMode.ADAPTIVE_SUGGEST,
            trustEvaluator = { SuperCoreTrustResult.Trusted }
        ) as ShareLaunchOutcome.LaunchActivity
        assertEquals(
            SuperCoreContract.POLICY_MODE_ADAPTIVE_SUGGEST,
            adaptiveLaunch.intent.getStringExtra(SuperCoreContract.EXTRA_POLICY_MODE)
        )
    }

    @Test
    fun `transport errors null bundle, SecurityException, DeadObjectException, RemoteException separate from PAUSED_SERVICE and fail closed`() {
        ShadowLog.clear()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val behaviorRef = AtomicReference<() -> Bundle?> { null }
        registerAccessProvider(app) { _, _, _ -> behaviorRef.get().invoke() }
        registerShareSheetActivity(app)

        val prepared = SuperCoreDataBridge.writeExportPayloadToContentUri(
            context = app,
            payloadJson = """{"bills":[],"reminders":[]}""",
            fileName = "healthindia360-data.json"
        )
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).create().get()
        val authStates = mutableListOf<AuthSyncState>()
        val bridge = ClientAuthBridge(
            activity = activity,
            onSyncState = { authStates += it },
            trustEvaluator = { SuperCoreTrustResult.Trusted },
            credentialRequester = { _, _ -> throw AssertionError("Transport error must fail closed without fallback") }
        )

        val cases: List<Pair<String, () -> Bundle?>> = listOf(
            "NULL_BUNDLE" to { null },
            "SECURITY_EXCEPTION" to { throw SecurityException("Permission denied") },
            "DEAD_OBJECT_EXCEPTION" to { throw DeadObjectException("Binder died") },
            "REMOTE_EXCEPTION" to { throw RemoteException("IPC failure") }
        )

        for ((expectedLayer, providerAction) in cases) {
            behaviorRef.set(providerAction)
            val decision = SuperCoreDataBridge.checkAccess(
                context = app,
                capability = AccessCapability.ACCOUNT_SIGN_IN,
                trustEvaluator = { SuperCoreTrustResult.Trusted }
            )
            assertEquals(AccessStatus.TRANSPORT_ERROR, decision.status)
            assertFalse(decision.status == AccessStatus.PAUSED_SERVICE)
            assertFalse(decision.status.allowsFallback)
            assertEquals(expectedLayer, decision.deniedLayer)

            val exportOutcome = SuperCoreDataBridge.prepareExportLaunch(
                context = app,
                preparedExport = prepared,
                trustEvaluator = { SuperCoreTrustResult.Trusted }
            )
            assertTrue(exportOutcome is ShareLaunchOutcome.Blocked)
            assertEquals(AccessStatus.TRANSPORT_ERROR, (exportOutcome as ShareLaunchOutcome.Blocked).status)

            bridge.launchSwitchAccount("test-web-client-id")
            ShadowLooper.idleMainLooper()
            val failed = authStates.last() as AuthSyncState.Failed
            assertEquals(expectedLayer, failed.code)
        }

        val logs = ShadowLog.getLogsForTag("SuperCoreDataBridge")
        assertTrue(logs.any { it.msg.contains("bundle=null") && it.msg.contains("method=getAccessStatus") })
        assertTrue(logs.any { it.msg.contains("exception=SecurityException") })
        assertTrue(logs.any { it.msg.contains("exception=DeadObjectException") })
        assertTrue(logs.any { it.msg.contains("exception=RemoteException") })
    }

    @Test
    fun `permission_sync and notifications_relay preflight SuperCore policy and block local fallback on denial`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = Shadows.shadowOf(app)
        val shadowPm = Shadows.shadowOf(app.packageManager)
        val prevTrustChecker = SuperCoreNotifyClient.trustChecker
        val requestedKeys = mutableListOf<String?>()
        val bundleByKey = mutableMapOf<String, Bundle>()
        registerAccessProvider(app) { _, arg, _ ->
            requestedKeys += arg
            bundleByKey[arg ?: ""] ?: accessBundle(accessAllowed = true)
        }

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
            shadowApp.grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

            bundleByKey[SuperCoreContract.CAPABILITY_PERMISSION_SYNC] = accessBundle(
                accessAllowed = false,
                extraError = SuperCoreContract.ERROR_SERVICE_DISABLED
            )
            assertFalse(SuperCoreNotifyClient.syncPermissionSnapshot(app))
            assertTrue(requestedKeys.contains(SuperCoreContract.CAPABILITY_PERMISSION_SYNC))
            assertTrue(shadowApp.broadcastIntents.isEmpty())

            bundleByKey[SuperCoreContract.CAPABILITY_NOTIFICATIONS_RELAY] = accessBundle(
                accessAllowed = false,
                extraError = SuperCoreContract.ERROR_APP_ACCESS_DISABLED
            )
            val relayOutcome = SuperCoreNotifyClient.postWithOutcome(
                context = app,
                title = "Metformin",
                body = "Take 500mg"
            )
            assertTrue(relayOutcome is SuperCoreNotifyClient.NotificationRelayResult.PolicyBlocked)
            assertEquals(
                AccessStatus.PAUSED_APP,
                (relayOutcome as SuperCoreNotifyClient.NotificationRelayResult.PolicyBlocked).decision.status
            )

            // MedicineReminders must not silently post local fallback when SuperCore policy blocks relay
            com.healthindia360.app.reminder.MedicineReminders.postDoseNotification(
                app,
                MedicineReminder(
                    id = "rem_blocked_1",
                    medicineName = "Metformin",
                    dosage = "500mg",
                    time = "08:00",
                    scheduleNote = "Morning",
                    enabled = true
                )
            )
            val nm = app.getSystemService(NotificationManager::class.java)
            assertEquals(0, Shadows.shadowOf(nm).allNotifications.size)
        } finally {
            SuperCoreNotifyClient.trustChecker = prevTrustChecker
        }
    }
}
