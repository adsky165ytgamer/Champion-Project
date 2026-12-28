package com.healthindia360.app.supercore

import android.app.Activity
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.DeadObjectException
import android.os.RemoteException
import android.service.chooser.ChooserAction
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.healthindia360.app.R
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.expressivePress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale

enum class AccessCapability(val canonicalKey: String) {
    SUPERCORE_ACCESS(SuperCoreContract.CAPABILITY_SUPERCORE_ACCESS),
    SHARESHEET_EXPORT(SuperCoreContract.CAPABILITY_SHARE_SHEET),
    ADAPTIVE_SHARE_SUGGESTIONS(SuperCoreContract.CAPABILITY_SHARE_SHEET),
    ACCOUNT_SIGN_IN(SuperCoreContract.CAPABILITY_AUTH_SIGN_IN),
    PERMISSION_SYNC(SuperCoreContract.CAPABILITY_PERMISSION_SYNC),
    NOTIFICATION_RELAY(SuperCoreContract.CAPABILITY_NOTIFICATIONS_RELAY);

    fun toCanonicalKey(): String = canonicalKey
}

enum class AccessStatus {
    ALLOWED,
    PAUSED_GLOBAL,
    PAUSED_SERVICE,
    PAUSED_APP,
    UNTRUSTED_CALLER,
    TRANSPORT_ERROR,
    UNAVAILABLE;

    val isAllowed: Boolean get() = this == ALLOWED
    val isPolicyBlocked: Boolean
        get() = this == PAUSED_GLOBAL || this == PAUSED_SERVICE || this == PAUSED_APP || this == UNTRUSTED_CALLER
    val isTransportError: Boolean get() = this == TRANSPORT_ERROR
    val isHardStop: Boolean get() = isPolicyBlocked || isTransportError
    val allowsFallback: Boolean get() = this == UNAVAILABLE
}

data class AccessDecision(
    val capability: AccessCapability,
    val status: AccessStatus,
    val deniedLayer: String? = null,
    val message: String? = null,
    val adaptiveShareAllowed: Boolean = false,
    val globalEnabled: Boolean? = null,
    val appEnabled: Boolean? = null,
    val rawErrorCode: String? = null
)

enum class ShareActionMode {
    EXPORT_SAF,
    EXPORT_FOLDER,
    IMPORT_SINGLE,
    IMPORT_MULTI,
    STAGE_CACHE,
    PREVIEW_META,
    VERIFY_CHECKSUM,
    COPY_TEXT,
    COPY_URI,
    BUNDLE_ZIP,
    EXTRACT_PREVIEW,
    STRIP_EXIF,
    DIRECT_APP_LIST,
    SYSTEM_MORE
}

enum class SharePolicyMode(val wireValue: String) {
    INTERSECT(SuperCoreContract.POLICY_MODE_INTERSECT),
    STRICT_DECLARED(SuperCoreContract.POLICY_MODE_STRICT_DECLARED),
    ADAPTIVE_SUGGEST(SuperCoreContract.POLICY_MODE_ADAPTIVE_SUGGEST)
}

sealed interface ShareResult {
    data class Success(val outputUris: List<Uri>, val message: String? = null) : ShareResult
    data class Cancelled(val message: String? = null) : ShareResult
    data class Denied(val layer: String, val reason: String) : ShareResult
    data class Error(val message: String) : ShareResult
}

data class PreparedExportFile(
    val file: File,
    val contentUri: Uri,
    val sha256Hex: String
)

sealed interface ShareLaunchOutcome {
    data class LaunchActivity(val intent: Intent, val usedFallback: Boolean) : ShareLaunchOutcome
    data class Blocked(
        val status: AccessStatus,
        val message: String,
        val deniedLayer: String? = null
    ) : ShareLaunchOutcome
}

sealed interface SwitchAccountPlan {
    data class LaunchSuperCore(val intent: Intent) : SwitchAccountPlan
    data class FallbackCredentialManager(val webClientId: String, val reason: String) : SwitchAccountPlan
    data class Blocked(
        val status: AccessStatus,
        val message: String,
        val deniedLayer: String? = null
    ) : SwitchAccountPlan
}

/**
 * Direct HealthIndia360 <-> SuperCore ShareSheet, Data Export/Import, and Access-Status bridge.
 *
 * - Queries `com.supercore.app.access.status` fresh on every entry point (0 ms TTL).
 * - Blocks `PAUSED_GLOBAL`, `PAUSED_SERVICE`, `PAUSED_APP`, and `UNTRUSTED_CALLER` with zero fallback.
 * - Falls back to SAF / OS chooser / CredentialManager ONLY on `UNAVAILABLE`.
 * - Single `FileProvider` authority (`${packageName}.fileprovider`), `content://` URIs only,
 *   no `FLAG_ACTIVITY_NEW_TASK` on result launches, and JWT/Bearer token redaction.
 */
object SuperCoreDataBridge {

    private const val TAG = "SuperCoreDataBridge"
    private const val EXPORTS_DIR = "exports"
    private const val ACTION_CHOOSER_SAVE_COPY = "com.healthindia360.app.ACTION_CHOOSER_SAVE_COPY"
    private val TOKEN_KEY_VALUE_REGEX =
        Regex("(?i)\\b(id_token|access_token|refresh_token|authorization)\\s*[:=]\\s*[^\\s,;]+")

    fun fileProviderAuthority(context: Context): String = "${context.packageName}.fileprovider"

    fun isAccessProviderPresent(context: Context): Boolean {
        val pm = context.packageManager ?: return false
        val info = pm.resolveContentProvider(SuperCoreContract.ACCESS_STATUS_AUTHORITY, 0) ?: return false
        return info.packageName == SuperCoreContract.SUPERCORE_PACKAGE
    }

    fun checkAccess(
        context: Context,
        capability: AccessCapability,
        trustEvaluator: (Context) -> SuperCoreTrustResult = { SuperCoreTrustGuard.evaluateTrust(it) }
    ): AccessDecision {
        when (val trust = trustEvaluator(context)) {
            SuperCoreTrustResult.Trusted -> Unit
            SuperCoreTrustResult.BrokerNotInstalled -> return AccessDecision(
                capability = capability,
                status = AccessStatus.UNAVAILABLE,
                message = "SuperCore service is unavailable on this device."
            )
            SuperCoreTrustResult.MissingFingerprintConfig,
            is SuperCoreTrustResult.UntrustedSignature -> {
                Log.w(
                    TAG,
                    "access_check uri=${SuperCoreContract.ACCESS_STATUS_CONTENT_URI} " +
                        "method=${SuperCoreContract.METHOD_GET_ACCESS_STATUS} " +
                        "capability=${capability.toCanonicalKey()} trust=${trust::class.java.simpleName}"
                )
                return AccessDecision(
                    capability = capability,
                    status = AccessStatus.UNTRUSTED_CALLER,
                    deniedLayer = "CALLER_TRUST",
                    message = quietBlockedMessage(AccessStatus.UNTRUSTED_CALLER)
                )
            }
        }

        val pm = context.packageManager ?: return AccessDecision(
            capability = capability,
            status = AccessStatus.UNAVAILABLE,
            message = "Package manager unavailable."
        )
        val providerInfo = pm.resolveContentProvider(SuperCoreContract.ACCESS_STATUS_AUTHORITY, 0)
            ?: return AccessDecision(
                capability = capability,
                status = AccessStatus.UNAVAILABLE,
                message = "SuperCore access service is unavailable."
            )
        if (providerInfo.packageName != SuperCoreContract.SUPERCORE_PACKAGE) {
            Log.w(
                TAG,
                "access_check uri=${SuperCoreContract.ACCESS_STATUS_CONTENT_URI} " +
                    "method=${SuperCoreContract.METHOD_GET_ACCESS_STATUS} " +
                    "capability=${capability.toCanonicalKey()} owner=${providerInfo.packageName}"
            )
            return AccessDecision(
                capability = capability,
                status = AccessStatus.UNTRUSTED_CALLER,
                deniedLayer = "PROVIDER_OWNER",
                message = quietBlockedMessage(AccessStatus.UNTRUSTED_CALLER)
            )
        }

        val callUri = Uri.parse(SuperCoreContract.ACCESS_STATUS_CONTENT_URI)
        val canonicalKey = capability.toCanonicalKey()
        val requestExtras = Bundle().apply {
            putString(SuperCoreContract.EXTRA_CALLER_PACKAGE, context.packageName)
        }

        return try {
            val responseBundle = context.contentResolver.call(
                callUri,
                SuperCoreContract.METHOD_GET_ACCESS_STATUS,
                canonicalKey,
                requestExtras
            )
            if (responseBundle == null) {
                Log.w(
                    TAG,
                    "access_check uri=${SuperCoreContract.ACCESS_STATUS_CONTENT_URI} " +
                        "method=${SuperCoreContract.METHOD_GET_ACCESS_STATUS} arg=$canonicalKey " +
                        "bundle=null exception=none extra_error=none result_access_allowed=none"
                )
                return AccessDecision(
                    capability = capability,
                    status = AccessStatus.TRANSPORT_ERROR,
                    deniedLayer = "NULL_BUNDLE",
                    message = "SuperCore access check returned an empty response."
                )
            }
            parseAccessStatusBundle(context, capability, canonicalKey, responseBundle)
        } catch (error: SecurityException) {
            Log.w(
                TAG,
                "access_check uri=${SuperCoreContract.ACCESS_STATUS_CONTENT_URI} " +
                    "method=${SuperCoreContract.METHOD_GET_ACCESS_STATUS} arg=$canonicalKey " +
                    "bundle=none exception=${error::class.java.simpleName} extra_error=none result_access_allowed=none",
                error
            )
            AccessDecision(
                capability = capability,
                status = AccessStatus.TRANSPORT_ERROR,
                deniedLayer = "SECURITY_EXCEPTION",
                message = "SuperCore provider transport rejected caller permission."
            )
        } catch (error: DeadObjectException) {
            Log.w(
                TAG,
                "access_check uri=${SuperCoreContract.ACCESS_STATUS_CONTENT_URI} " +
                    "method=${SuperCoreContract.METHOD_GET_ACCESS_STATUS} arg=$canonicalKey " +
                    "bundle=none exception=${error::class.java.simpleName} extra_error=none result_access_allowed=none",
                error
            )
            AccessDecision(
                capability = capability,
                status = AccessStatus.TRANSPORT_ERROR,
                deniedLayer = "DEAD_OBJECT_EXCEPTION",
                message = "SuperCore access service connection died; retry shortly."
            )
        } catch (error: RemoteException) {
            Log.w(
                TAG,
                "access_check uri=${SuperCoreContract.ACCESS_STATUS_CONTENT_URI} " +
                    "method=${SuperCoreContract.METHOD_GET_ACCESS_STATUS} arg=$canonicalKey " +
                    "bundle=none exception=${error::class.java.simpleName} extra_error=none result_access_allowed=none",
                error
            )
            AccessDecision(
                capability = capability,
                status = AccessStatus.TRANSPORT_ERROR,
                deniedLayer = "REMOTE_EXCEPTION",
                message = "SuperCore access IPC failed; retry shortly."
            )
        } catch (error: Throwable) {
            Log.w(
                TAG,
                "access_check uri=${SuperCoreContract.ACCESS_STATUS_CONTENT_URI} " +
                    "method=${SuperCoreContract.METHOD_GET_ACCESS_STATUS} arg=$canonicalKey " +
                    "bundle=none exception=${error::class.java.simpleName} extra_error=none result_access_allowed=none",
                error
            )
            AccessDecision(
                capability = capability,
                status = AccessStatus.TRANSPORT_ERROR,
                deniedLayer = "PROVIDER_TRANSPORT_ERROR",
                message = "Unable to reach SuperCore access provider."
            )
        }
    }

    private fun parseAccessStatusBundle(
        context: Context,
        capability: AccessCapability,
        canonicalKey: String,
        bundle: Bundle
    ): AccessDecision {
        val accessAllowed = bundle.getBoolean(SuperCoreContract.RESULT_ACCESS_ALLOWED, false)
        val globalEnabled = if (bundle.containsKey(SuperCoreContract.RESULT_GLOBAL_ENABLED)) {
            bundle.getBoolean(SuperCoreContract.RESULT_GLOBAL_ENABLED)
        } else {
            null
        }
        val appEnabled = if (bundle.containsKey(SuperCoreContract.RESULT_APP_ENABLED)) {
            bundle.getBoolean(SuperCoreContract.RESULT_APP_ENABLED)
        } else {
            null
        }
        val adaptiveAllowed = bundle.getBoolean(SuperCoreContract.RESULT_SHARE_ADAPTIVE_ALLOWED, false)
        val deniedReason = bundle.getString(SuperCoreContract.RESULT_DENIED_REASON)
            ?.let(::redactSensitiveText)
            ?.takeIf { it.isNotBlank() }
        val extraError = bundle.getString(SuperCoreContract.EXTRA_ERROR)
            ?.trim()
            ?.uppercase(Locale.US)
            ?.takeIf { it.isNotEmpty() }

        Log.i(
            TAG,
            "access_check uri=${SuperCoreContract.ACCESS_STATUS_CONTENT_URI} " +
                "method=${SuperCoreContract.METHOD_GET_ACCESS_STATUS} arg=$canonicalKey " +
                "bundle=present exception=none extra_error=${extraError ?: "none"} " +
                "result_access_allowed=$accessAllowed adaptive=$adaptiveAllowed"
        )

        val mappedFromError: AccessStatus? = when (extraError) {
            SuperCoreContract.ERROR_UNAUTHORIZED_CALLER,
            SuperCoreContract.ERROR_CALLER_PACKAGE_MISMATCH -> AccessStatus.UNTRUSTED_CALLER
            SuperCoreContract.ERROR_SERVICE_DISABLED -> AccessStatus.PAUSED_SERVICE
            SuperCoreContract.ERROR_APP_ACCESS_DISABLED -> AccessStatus.PAUSED_APP
            "PAUSED_GLOBAL" -> AccessStatus.PAUSED_GLOBAL
            "PAUSED_SERVICE" -> AccessStatus.PAUSED_SERVICE
            "PAUSED_APP" -> AccessStatus.PAUSED_APP
            "UNTRUSTED_CALLER" -> AccessStatus.UNTRUSTED_CALLER
            "UNAVAILABLE" -> AccessStatus.UNAVAILABLE
            else -> null
        }

        if (extraError == SuperCoreContract.ERROR_UNAUTHORIZED_CALLER ||
            extraError == SuperCoreContract.ERROR_CALLER_PACKAGE_MISMATCH
        ) {
            val pinDiag = SuperCoreTrustGuard.callerPinMismatchDiagnostic(context, extraError)
            Log.w(TAG, pinDiag)
            return AccessDecision(
                capability = capability,
                status = AccessStatus.UNTRUSTED_CALLER,
                deniedLayer = extraError,
                message = deniedReason ?: pinDiag,
                adaptiveShareAllowed = false,
                globalEnabled = globalEnabled,
                appEnabled = appEnabled,
                rawErrorCode = extraError
            )
        }

        if (mappedFromError != null && (!accessAllowed || mappedFromError != AccessStatus.UNAVAILABLE)) {
            return AccessDecision(
                capability = capability,
                status = mappedFromError,
                deniedLayer = extraError,
                message = deniedReason ?: if (mappedFromError.isPolicyBlocked) {
                    quietBlockedMessage(mappedFromError)
                } else {
                    null
                },
                adaptiveShareAllowed = false,
                globalEnabled = globalEnabled,
                appEnabled = appEnabled,
                rawErrorCode = extraError
            )
        }

        if (!accessAllowed) {
            val inferredStatus = when {
                globalEnabled == false -> AccessStatus.PAUSED_GLOBAL
                appEnabled == false -> AccessStatus.PAUSED_APP
                else -> AccessStatus.PAUSED_SERVICE
            }
            val inferredLayer = extraError ?: when (inferredStatus) {
                AccessStatus.PAUSED_GLOBAL -> "GLOBAL_DISABLED"
                AccessStatus.PAUSED_APP -> "APP_DISABLED"
                else -> "SERVICE_DISABLED"
            }
            return AccessDecision(
                capability = capability,
                status = inferredStatus,
                deniedLayer = inferredLayer,
                message = deniedReason ?: quietBlockedMessage(inferredStatus),
                adaptiveShareAllowed = false,
                globalEnabled = globalEnabled,
                appEnabled = appEnabled,
                rawErrorCode = extraError
            )
        }

        if (capability == AccessCapability.ADAPTIVE_SHARE_SUGGESTIONS && !adaptiveAllowed) {
            return AccessDecision(
                capability = capability,
                status = AccessStatus.PAUSED_SERVICE,
                deniedLayer = "ADAPTIVE_SHARE_DISABLED",
                message = deniedReason ?: "Adaptive share suggestions are currently disabled.",
                adaptiveShareAllowed = false,
                globalEnabled = globalEnabled,
                appEnabled = appEnabled,
                rawErrorCode = extraError
            )
        }

        return AccessDecision(
            capability = capability,
            status = AccessStatus.ALLOWED,
            deniedLayer = null,
            message = null,
            adaptiveShareAllowed = adaptiveAllowed,
            globalEnabled = globalEnabled,
            appEnabled = appEnabled,
            rawErrorCode = extraError
        )
    }

    fun quietBlockedMessage(status: AccessStatus): String = when (status) {
        AccessStatus.ALLOWED -> ""
        AccessStatus.PAUSED_GLOBAL -> "Data sharing and account actions are currently paused."
        AccessStatus.PAUSED_SERVICE -> "This action is currently paused by access controls."
        AccessStatus.PAUSED_APP -> "Access for this app is currently paused."
        AccessStatus.UNTRUSTED_CALLER -> "Caller trust verification failed."
        AccessStatus.TRANSPORT_ERROR -> "Unable to verify access with SuperCore right now."
        AccessStatus.UNAVAILABLE -> "Using device storage instead."
    }

    fun writeExportPayloadToContentUri(
        context: Context,
        payloadJson: String,
        fileName: String = "healthindia360-data.json"
    ): PreparedExportFile {
        val safeName = sanitizeFileName(fileName)
        val exportsDir = File(context.cacheDir, EXPORTS_DIR).apply { mkdirs() }
        val outFile = File(exportsDir, safeName)
        val bytes = payloadJson.toByteArray(Charsets.UTF_8)
        outFile.writeBytes(bytes)

        val uri = FileProvider.getUriForFile(context, fileProviderAuthority(context), outFile)
        requireContentUri(uri, expectedAuthority = fileProviderAuthority(context))
        val sha256Hex = MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(Locale.US, it) }

        return PreparedExportFile(file = outFile, contentUri = uri, sha256Hex = sha256Hex)
    }

    fun buildExportDataRequest(
        context: Context,
        contentUri: Uri,
        fileName: String = "healthindia360-data.json",
        mimeType: String = "application/json",
        title: String = "Export data",
        sha256Hex: String? = null,
        requestedAdaptiveSuggestions: Boolean = false,
        adaptiveGloballyEnabled: Boolean = false,
        requestedPolicyMode: SharePolicyMode = SharePolicyMode.INTERSECT
    ): Intent {
        requireContentUri(contentUri)
        val safeTitle = redactSensitiveText(title).ifBlank { "Export data" }
        val safeFileName = sanitizeFileName(fileName)
        val useAdaptive = requestedAdaptiveSuggestions && adaptiveGloballyEnabled
        val effectivePolicyMode = when {
            requestedPolicyMode == SharePolicyMode.ADAPTIVE_SUGGEST && useAdaptive -> SharePolicyMode.ADAPTIVE_SUGGEST
            requestedPolicyMode == SharePolicyMode.STRICT_DECLARED -> SharePolicyMode.STRICT_DECLARED
            else -> SharePolicyMode.INTERSECT
        }
        val actions = arrayListOf(
            ShareActionMode.EXPORT_SAF.name,
            ShareActionMode.EXPORT_FOLDER.name,
            ShareActionMode.VERIFY_CHECKSUM.name,
            ShareActionMode.BUNDLE_ZIP.name,
            ShareActionMode.DIRECT_APP_LIST.name,
            ShareActionMode.SYSTEM_MORE.name
        )
        val capabilities = arrayListOf(
            AccessCapability.SUPERCORE_ACCESS.name,
            AccessCapability.SHARESHEET_EXPORT.name
        ).apply {
            if (useAdaptive) add(AccessCapability.ADAPTIVE_SHARE_SUGGESTIONS.name)
        }

        return Intent(SuperCoreContract.ACTION_OPEN_SHARE_SHEET).apply {
            setPackage(SuperCoreContract.SUPERCORE_PACKAGE)
            type = mimeType
            putExtra(SuperCoreFcmContract.EXTRA_PAYLOAD_VERSION, SuperCoreContract.PAYLOAD_VERSION)
            putExtra(SuperCoreContract.EXTRA_CALLER_PACKAGE, context.packageName)
            putExtra(SuperCoreContract.EXTRA_CALLER_APP_NAME, resolveCallerAppName(context))
            putExtra(SuperCoreContract.EXTRA_OPERATION, "export")
            putStringArrayListExtra(SuperCoreContract.EXTRA_ACTIONS, actions)
            putStringArrayListExtra(SuperCoreContract.EXTRA_CAPABILITIES, capabilities)
            putExtra(SuperCoreContract.EXTRA_POLICY_MODE, effectivePolicyMode.wireValue)
            putExtra(SuperCoreFcmContract.EXTRA_TITLE, safeTitle)
            putExtra(SuperCoreContract.EXTRA_MIME_TYPE, mimeType)
            putExtra(SuperCoreContract.EXTRA_SUGGESTED_FILE_NAME, safeFileName)
            sha256Hex?.takeIf { it.isNotBlank() }?.let { putExtra(SuperCoreContract.EXTRA_SHA256, it) }
            putExtra(SuperCoreContract.EXTRA_URI, contentUri.toString())
            putExtra(Intent.EXTRA_STREAM, contentUri)
            clipData = ClipData.newUri(context.contentResolver, safeTitle, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clearNewTaskFlag(this)
        }
    }

    fun buildImportDataRequest(
        context: Context,
        allowMultiple: Boolean = true,
        mimeType: String = "application/json",
        title: String = "Import data",
        requestedPolicyMode: SharePolicyMode = SharePolicyMode.INTERSECT
    ): Intent {
        val safeTitle = redactSensitiveText(title).ifBlank { "Import data" }
        val effectivePolicy = if (requestedPolicyMode == SharePolicyMode.STRICT_DECLARED) {
            SharePolicyMode.STRICT_DECLARED
        } else {
            SharePolicyMode.INTERSECT
        }
        val actions = arrayListOf(
            ShareActionMode.IMPORT_SINGLE.name,
            ShareActionMode.EXTRACT_PREVIEW.name,
            ShareActionMode.VERIFY_CHECKSUM.name
        ).apply {
            if (allowMultiple) add(1, ShareActionMode.IMPORT_MULTI.name)
        }
        val capabilities = arrayListOf(
            AccessCapability.SUPERCORE_ACCESS.name,
            AccessCapability.SHARESHEET_EXPORT.name
        )

        return Intent(SuperCoreContract.ACTION_OPEN_SHARE_SHEET).apply {
            setPackage(SuperCoreContract.SUPERCORE_PACKAGE)
            type = mimeType
            putExtra(SuperCoreFcmContract.EXTRA_PAYLOAD_VERSION, SuperCoreContract.PAYLOAD_VERSION)
            putExtra(SuperCoreContract.EXTRA_CALLER_PACKAGE, context.packageName)
            putExtra(SuperCoreContract.EXTRA_CALLER_APP_NAME, resolveCallerAppName(context))
            putExtra(SuperCoreContract.EXTRA_OPERATION, "import")
            putStringArrayListExtra(SuperCoreContract.EXTRA_ACTIONS, actions)
            putStringArrayListExtra(SuperCoreContract.EXTRA_CAPABILITIES, capabilities)
            putExtra(SuperCoreContract.EXTRA_POLICY_MODE, effectivePolicy.wireValue)
            putExtra(SuperCoreFcmContract.EXTRA_TITLE, safeTitle)
            putExtra(SuperCoreContract.EXTRA_MIME_TYPE, mimeType)
            putExtra(SuperCoreContract.EXTRA_ALLOW_MULTI, allowMultiple)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, allowMultiple)
            clearNewTaskFlag(this)
        }
    }

    fun buildSafCreateDocumentIntent(
        fileName: String = "healthindia360-data.json",
        mimeType: String = "application/json"
    ): Intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = mimeType
        putExtra(Intent.EXTRA_TITLE, sanitizeFileName(fileName))
        clearNewTaskFlag(this)
    }

    fun buildSafOpenDocumentIntent(
        allowMultiple: Boolean = true,
        mimeType: String = "application/json"
    ): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = mimeType
        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, allowMultiple)
        putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain"))
        clearNewTaskFlag(this)
    }

    fun buildShareChooserIntent(
        context: Context,
        contentUri: Uri,
        title: String = "Export data",
        mimeType: String = "application/json"
    ): Intent {
        requireContentUri(contentUri)
        val safeTitle = redactSensitiveText(title).ifBlank { "Export data" }
        val clip = ClipData.newUri(context.contentResolver, safeTitle, contentUri)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_TITLE, safeTitle)
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, safeTitle).apply {
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    0,
                    Intent(ACTION_CHOOSER_SAVE_COPY).setPackage(context.packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val chooserAction = ChooserAction.Builder(
                    Icon.createWithResource(context, android.R.drawable.ic_menu_save),
                    "Save file",
                    pendingIntent
                ).build()
                putExtra(Intent.EXTRA_CHOOSER_CUSTOM_ACTIONS, arrayOf(chooserAction))
            }
            clearNewTaskFlag(this)
        }
    }

    fun parseResult(resultCode: Int, data: Intent?): ShareResult {
        val statusRaw = data?.getStringExtra(SuperCoreContract.EXTRA_SHARE_STATUS)
            ?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotEmpty() }
        val deniedLayer = data?.getStringExtra(SuperCoreContract.EXTRA_DENIED_LAYER)
            ?.let(::redactSensitiveText)?.takeIf { it.isNotBlank() }
        val rawMessage = data?.getStringExtra(SuperCoreContract.EXTRA_RESULT_MESSAGE)
            ?: data?.getStringExtra(SuperCoreContract.EXTRA_ERROR_DETAIL)
            ?: data?.getStringExtra(SuperCoreContract.EXTRA_ERROR_MESSAGE)
        val safeMessage = rawMessage?.let(::redactSensitiveText)?.takeIf { it.isNotBlank() }
        val errorCode = data?.getStringExtra(SuperCoreContract.EXTRA_ERROR)
            ?: data?.getStringExtra(SuperCoreContract.EXTRA_ERROR_CODE)
        val uris = extractContentUris(data)

        return when {
            statusRaw == "CANCELLED" || statusRaw == "CANCELED" || errorCode == SuperCoreContract.ERROR_CANCELLED ||
                (resultCode == Activity.RESULT_CANCELED && statusRaw == null && errorCode == null && uris.isEmpty()) ->
                ShareResult.Cancelled(message = safeMessage)
            statusRaw == "DENIED" ->
                ShareResult.Denied(layer = deniedLayer ?: "POLICY", reason = safeMessage ?: "Action is currently unavailable.")
            statusRaw == "ERROR" ->
                ShareResult.Error(message = safeMessage ?: "Unable to complete action.")
            statusRaw == "SUCCESS" || resultCode == Activity.RESULT_OK ->
                ShareResult.Success(outputUris = uris, message = safeMessage)
            else ->
                ShareResult.Error(message = safeMessage ?: "Unable to complete action.")
        }
    }

    fun prepareExportLaunch(
        context: Context,
        preparedExport: PreparedExportFile,
        fileName: String = "healthindia360-data.json",
        useSystemChooserFallback: Boolean = false,
        requestAdaptiveSuggestions: Boolean = true,
        requestedPolicyMode: SharePolicyMode = SharePolicyMode.INTERSECT,
        trustEvaluator: (Context) -> SuperCoreTrustResult = { SuperCoreTrustGuard.evaluateTrust(it) }
    ): ShareLaunchOutcome {
        val decision = checkAccess(context, AccessCapability.SHARESHEET_EXPORT, trustEvaluator)
        if (decision.status.isHardStop) {
            return ShareLaunchOutcome.Blocked(
                status = decision.status,
                message = decision.message ?: quietBlockedMessage(decision.status),
                deniedLayer = decision.deniedLayer
            )
        }
        val adaptiveEnabled = decision.status.isAllowed && decision.adaptiveShareAllowed

        if (decision.status.isAllowed) {
            val superCoreIntent = buildExportDataRequest(
                context = context,
                contentUri = preparedExport.contentUri,
                fileName = fileName,
                sha256Hex = preparedExport.sha256Hex,
                requestedAdaptiveSuggestions = requestAdaptiveSuggestions,
                adaptiveGloballyEnabled = adaptiveEnabled,
                requestedPolicyMode = requestedPolicyMode
            )
            if (canResolveActivity(context, superCoreIntent)) {
                return ShareLaunchOutcome.LaunchActivity(superCoreIntent, usedFallback = false)
            }
        }

        val fallbackIntent = if (useSystemChooserFallback) {
            buildShareChooserIntent(context = context, contentUri = preparedExport.contentUri, title = "Export data")
        } else {
            buildSafCreateDocumentIntent(fileName = fileName)
        }
        return ShareLaunchOutcome.LaunchActivity(fallbackIntent, usedFallback = true)
    }

    fun prepareImportLaunch(
        context: Context,
        allowMultiple: Boolean = true,
        trustEvaluator: (Context) -> SuperCoreTrustResult = { SuperCoreTrustGuard.evaluateTrust(it) }
    ): ShareLaunchOutcome {
        val decision = checkAccess(context, AccessCapability.SHARESHEET_EXPORT, trustEvaluator)
        if (decision.status.isHardStop) {
            return ShareLaunchOutcome.Blocked(
                status = decision.status,
                message = decision.message ?: quietBlockedMessage(decision.status),
                deniedLayer = decision.deniedLayer
            )
        }
        if (decision.status.isAllowed) {
            val superCoreIntent = buildImportDataRequest(context = context, allowMultiple = allowMultiple)
            if (canResolveActivity(context, superCoreIntent)) {
                return ShareLaunchOutcome.LaunchActivity(superCoreIntent, usedFallback = false)
            }
        }
        return ShareLaunchOutcome.LaunchActivity(buildSafOpenDocumentIntent(allowMultiple = allowMultiple), usedFallback = true)
    }

    inline fun launchOrFallback(
        outcome: ShareLaunchOutcome,
        onLaunch: (intent: Intent, usedFallback: Boolean) -> Unit,
        onBlocked: (status: AccessStatus, message: String) -> Unit
    ) {
        when (outcome) {
            is ShareLaunchOutcome.LaunchActivity -> {
                clearNewTaskFlag(outcome.intent)
                try {
                    onLaunch(outcome.intent, outcome.usedFallback)
                } catch (_: ActivityNotFoundException) {
                    onBlocked(AccessStatus.UNAVAILABLE, "No compatible file handler found on this device.")
                } catch (_: SecurityException) {
                    onBlocked(AccessStatus.UNTRUSTED_CALLER, quietBlockedMessage(AccessStatus.UNTRUSTED_CALLER))
                }
            }
            is ShareLaunchOutcome.Blocked -> onBlocked(outcome.status, outcome.message)
        }
    }

    fun prepareSwitchAccount(
        context: Context,
        webClientId: String,
        trustEvaluator: (Context) -> SuperCoreTrustResult = { SuperCoreTrustGuard.evaluateTrust(it) }
    ): SwitchAccountPlan {
        if (webClientId.isBlank()) {
            return SwitchAccountPlan.Blocked(AccessStatus.PAUSED_SERVICE, "Account sign-in configuration is unavailable.")
        }
        val decision = checkAccess(context, AccessCapability.ACCOUNT_SIGN_IN, trustEvaluator)
        return when {
            decision.status.isHardStop -> SwitchAccountPlan.Blocked(
                status = decision.status,
                message = decision.message ?: quietBlockedMessage(decision.status),
                deniedLayer = decision.deniedLayer
            )
            decision.status.isAllowed -> {
                val intent = Intent(SuperCoreContract.ACTION_SIGN_IN).apply {
                    setPackage(SuperCoreContract.SUPERCORE_PACKAGE)
                    putExtra(SuperCoreContract.EXTRA_CALLER_PACKAGE, context.packageName)
                    putExtra(SuperCoreContract.EXTRA_CALLER_APP_NAME, resolveCallerAppName(context))
                    putExtra(SuperCoreContract.EXTRA_WEB_CLIENT_ID, webClientId)
                    clearNewTaskFlag(this)
                }
                SwitchAccountPlan.LaunchSuperCore(intent)
            }
            else -> SwitchAccountPlan.FallbackCredentialManager(
                webClientId = webClientId,
                reason = decision.message ?: quietBlockedMessage(AccessStatus.UNAVAILABLE)
            )
        }
    }

    fun extractContentUris(data: Intent?): List<Uri> {
        if (data == null) return emptyList()
        val collected = LinkedHashSet<Uri>()

        @Suppress("DEPRECATION")
        val rawExtra = runCatching { data.extras?.get(SuperCoreContract.EXTRA_OUTPUT_URIS) }.getOrNull()
        when (rawExtra) {
            is List<*> -> rawExtra.forEach { item ->
                when (item) {
                    is Uri -> if (isAllowedContentUri(item)) collected += item
                    is String -> runCatching { Uri.parse(item) }.getOrNull()?.takeIf(::isAllowedContentUri)?.let { collected += it }
                }
            }
            is Array<*> -> rawExtra.forEach { item ->
                when (item) {
                    is Uri -> if (isAllowedContentUri(item)) collected += item
                    is String -> runCatching { Uri.parse(item) }.getOrNull()?.takeIf(::isAllowedContentUri)?.let { collected += it }
                }
            }
            is Uri -> if (isAllowedContentUri(rawExtra)) collected += rawExtra
            is String -> runCatching { Uri.parse(rawExtra) }.getOrNull()?.takeIf(::isAllowedContentUri)?.let { collected += it }
        }

        data.data?.takeIf(::isAllowedContentUri)?.let { collected += it }
        data.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.takeIf(::isAllowedContentUri)?.let { collected += it }
            }
        }
        return collected.toList()
    }

    fun isAllowedContentUri(uri: Uri?): Boolean =
        uri != null && ContentResolver.SCHEME_CONTENT.equals(uri.scheme, ignoreCase = true)

    fun redactSensitiveText(raw: String): String {
        val step1 = SuperCoreNotifyClient.redactSensitiveTokens(raw)
        return TOKEN_KEY_VALUE_REGEX.replace(step1) { "${it.groupValues[1]}=[REDACTED]" }.trim()
    }

    fun clearNewTaskFlag(intent: Intent) {
        intent.flags = intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
    }

    private fun requireContentUri(uri: Uri, expectedAuthority: String? = null) {
        require(isAllowedContentUri(uri)) { "Only content:// URIs are allowed for file handoff." }
        if (expectedAuthority != null) {
            require(uri.authority == expectedAuthority) { "Unexpected FileProvider authority: ${uri.authority}" }
        }
    }

    private fun canResolveActivity(context: Context, intent: Intent): Boolean {
        val pm = context.packageManager ?: return false
        return pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null ||
            pm.queryIntentActivities(intent, 0).isNotEmpty()
    }

    private fun resolveCallerAppName(context: Context): String =
        runCatching { context.getString(R.string.app_name) }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: "HealthIndia360"

    private fun sanitizeFileName(raw: String): String {
        val leaf = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        return leaf.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('_').ifBlank { "healthindia360-data.json" }
    }
}

/**
 * Quiet M3 Expressive Data menu exposing Export data and Import data.
 * No drag bar; dismisses via the X button, Back, or outside tap.
 */
@Composable
fun DataActionSheet(
    isBusy: Boolean = false,
    statusMessage: String? = null,
    isErrorStatus: Boolean = false,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = colors.surfaceContainerLow,
            contentColor = colors.onSurface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .testTag("data_action_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Md),
                verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Data",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        modifier = Modifier.testTag("data_sheet_title")
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("data_sheet_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close data menu",
                            tint = colors.onSurfaceVariant
                        )
                    }
                }

                DataOptionRow(
                    title = "Export data",
                    subtitle = "Save or share bills and reminders",
                    icon = Icons.Outlined.Share,
                    container = colors.primaryContainer,
                    onContainer = colors.onPrimaryContainer,
                    enabled = !isBusy,
                    onClick = onExportClick,
                    modifier = Modifier.testTag("data_export_button")
                )

                DataOptionRow(
                    title = "Import data",
                    subtitle = "Restore bills and reminders from JSON",
                    icon = Icons.Outlined.Add,
                    container = colors.secondaryContainer,
                    onContainer = colors.onSecondaryContainer,
                    enabled = !isBusy,
                    onClick = onImportClick,
                    modifier = Modifier.testTag("data_import_button")
                )

                if (!statusMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isErrorStatus) colors.errorContainer else colors.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("data_sheet_status")
                    ) {
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isErrorStatus) colors.onErrorContainer else colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(HealthSpacing.Xs))
            }
        }
    }
}

@Composable
private fun DataOptionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    container: Color,
    onContainer: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceContainer)
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(16.dp))
            .expressivePress(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(container),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = title, tint = onContainer, modifier = Modifier.size(22.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Stable
class SuperCoreDataHostState internal constructor(
    private val onOpenSheet: () -> Unit,
    private val onCloseSheet: () -> Unit,
    private val onUpdateStatus: (message: String?, isError: Boolean) -> Unit,
    private val statusProvider: () -> Pair<String?, Boolean>,
    private val isOpenProvider: () -> Boolean,
    private val isBusyProvider: () -> Boolean
) {
    val isSheetOpen: Boolean get() = isOpenProvider()
    val isBusy: Boolean get() = isBusyProvider()
    val statusMessage: String? get() = statusProvider().first
    val isErrorStatus: Boolean get() = statusProvider().second

    fun openSheet() = onOpenSheet()
    fun closeSheet() = onCloseSheet()
    fun setStatus(message: String?, isError: Boolean = false) = onUpdateStatus(message, isError)
}

/**
 * Root-scoped Data Import/Export coordinator so launchers stay alive across sheet transitions
 * and [DataActionSheet] never nests inside another `ModalBottomSheet` dialog.
 */
@Composable
fun rememberSuperCoreDataHost(
    onExportDataJson: () -> String,
    onImportDataJson: (String) -> Result<Pair<Int, Int>>
): SuperCoreDataHostState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showDataSheet by rememberSaveable { mutableStateOf(false) }
    var isDataBusy by rememberSaveable { mutableStateOf(false) }
    var dataStatus by rememberSaveable { mutableStateOf<String?>(null) }
    var dataStatusIsError by rememberSaveable { mutableStateOf(false) }

    val exportSuperCoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        when (val parsed = SuperCoreDataBridge.parseResult(result.resultCode, result.data)) {
            is ShareResult.Success -> {
                dataStatus = parsed.message ?: "Data exported."
                dataStatusIsError = false
                showDataSheet = false
            }
            is ShareResult.Cancelled -> {
                dataStatus = parsed.message ?: "Export canceled."
                dataStatusIsError = false
            }
            is ShareResult.Denied -> {
                dataStatus = SuperCoreDataBridge.redactSensitiveText(parsed.reason)
                dataStatusIsError = true
            }
            is ShareResult.Error -> {
                dataStatus = SuperCoreDataBridge.redactSensitiveText(parsed.message)
                dataStatusIsError = true
            }
        }
    }

    val exportSafFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode != Activity.RESULT_OK || !SuperCoreDataBridge.isAllowedContentUri(uri)) {
            dataStatus = "Export canceled."
            dataStatusIsError = false
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            isDataBusy = true
            val writeResult = withContext(Dispatchers.IO) {
                runCatching {
                    val json = onExportDataJson()
                    context.contentResolver.openOutputStream(uri!!)?.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open destination file.")
                }
            }
            isDataBusy = false
            if (writeResult.isSuccess) {
                dataStatus = "Data exported to device storage."
                dataStatusIsError = false
                showDataSheet = false
            } else {
                val msg = writeResult.exceptionOrNull()?.localizedMessage ?: "Export failed."
                dataStatus = SuperCoreDataBridge.redactSensitiveText(msg)
                dataStatusIsError = true
            }
        }
    }

    val importDataLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (data?.hasExtra(SuperCoreContract.EXTRA_SHARE_STATUS) == true) {
            when (val parsed = SuperCoreDataBridge.parseResult(result.resultCode, data)) {
                is ShareResult.Denied -> {
                    dataStatus = SuperCoreDataBridge.redactSensitiveText(parsed.reason)
                    dataStatusIsError = true
                    return@rememberLauncherForActivityResult
                }
                is ShareResult.Error -> {
                    dataStatus = SuperCoreDataBridge.redactSensitiveText(parsed.message)
                    dataStatusIsError = true
                    return@rememberLauncherForActivityResult
                }
                is ShareResult.Cancelled -> {
                    dataStatus = parsed.message ?: "Import canceled."
                    dataStatusIsError = false
                    return@rememberLauncherForActivityResult
                }
                is ShareResult.Success -> Unit
            }
        } else if (result.resultCode != Activity.RESULT_OK) {
            dataStatus = "Import canceled."
            dataStatusIsError = false
            return@rememberLauncherForActivityResult
        }

        val uris = SuperCoreDataBridge.extractContentUris(data)
        if (uris.isEmpty()) {
            dataStatus = "No readable file selected."
            dataStatusIsError = true
            return@rememberLauncherForActivityResult
        }

        scope.launch {
            isDataBusy = true
            val summary = withContext(Dispatchers.IO) {
                var importedBills = 0
                var importedReminders = 0
                var firstError: String? = null
                for (uri in uris) {
                    val fileResult = runCatching {
                        val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                            it.readText()
                        } ?: error("Unable to read selected file.")
                        onImportDataJson(raw).getOrThrow()
                    }
                    fileResult
                        .onSuccess { (bills, reminders) ->
                            importedBills += bills
                            importedReminders += reminders
                        }
                        .onFailure { err ->
                            if (firstError == null) {
                                firstError = err.localizedMessage ?: "Unable to import selected file."
                            }
                        }
                }
                Triple(importedBills, importedReminders, firstError)
            }
            isDataBusy = false
            val (billsCount, remindersCount, errorMsg) = summary
            if (errorMsg != null && billsCount == 0 && remindersCount == 0) {
                dataStatus = SuperCoreDataBridge.redactSensitiveText(errorMsg)
                dataStatusIsError = true
            } else {
                dataStatus = "Imported $billsCount bills and $remindersCount reminders."
                dataStatusIsError = false
                showDataSheet = false
            }
        }
    }

    val hostState = remember {
        SuperCoreDataHostState(
            onOpenSheet = { showDataSheet = true },
            onCloseSheet = { showDataSheet = false },
            onUpdateStatus = { msg, err ->
                dataStatus = msg
                dataStatusIsError = err
            },
            statusProvider = { dataStatus to dataStatusIsError },
            isOpenProvider = { showDataSheet },
            isBusyProvider = { isDataBusy }
        )
    }

    if (showDataSheet) {
        DataActionSheet(
            isBusy = isDataBusy,
            statusMessage = dataStatus,
            isErrorStatus = dataStatusIsError,
            onExportClick = {
                scope.launch {
                    isDataBusy = true
                    dataStatus = null
                    val outcome = withContext(Dispatchers.IO) {
                        val json = onExportDataJson()
                        val prepared = SuperCoreDataBridge.writeExportPayloadToContentUri(
                            context = context,
                            payloadJson = json,
                            fileName = "healthindia360-data.json"
                        )
                        SuperCoreDataBridge.prepareExportLaunch(
                            context = context,
                            preparedExport = prepared,
                            fileName = "healthindia360-data.json"
                        )
                    }
                    isDataBusy = false
                    SuperCoreDataBridge.launchOrFallback(
                        outcome = outcome,
                        onLaunch = { intent, usedFallback ->
                            if (usedFallback) exportSafFallbackLauncher.launch(intent) else exportSuperCoreLauncher.launch(intent)
                        },
                        onBlocked = { _, msg ->
                            dataStatus = msg
                            dataStatusIsError = true
                        }
                    )
                }
            },
            onImportClick = {
                scope.launch {
                    isDataBusy = true
                    dataStatus = null
                    val outcome = withContext(Dispatchers.IO) {
                        SuperCoreDataBridge.prepareImportLaunch(context = context, allowMultiple = true)
                    }
                    isDataBusy = false
                    SuperCoreDataBridge.launchOrFallback(
                        outcome = outcome,
                        onLaunch = { intent, _ -> importDataLauncher.launch(intent) },
                        onBlocked = { _, msg ->
                            dataStatus = msg
                            dataStatusIsError = true
                        }
                    )
                }
            },
            onDismiss = { showDataSheet = false }
        )
    }

    return hostState
}
