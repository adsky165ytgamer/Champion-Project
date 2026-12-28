package com.healthindia360.app.supercore

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.healthindia360.app.ai.ensureAppCheckConfigured
import com.healthindia360.app.ai.ensureFirebaseAppInitialized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

sealed interface AuthSyncState {
    data object Idle : AuthSyncState
    data object Brokering : AuthSyncState
    data object ExchangingWithApp : AuthSyncState
    data class Synced(
        val uid: String,
        val email: String? = null,
        val displayName: String? = null
    ) : AuthSyncState
    data object Cancelled : AuthSyncState
    data class Failed(
        val code: String,
        val detail: String
    ) : AuthSyncState
}

data class BrokerDiagnostic(
    val code: String,
    val detail: String,
    val usedFallback: Boolean
)

/**
 * Stateless pass-through client bridge for SuperCore sign-in (`com.supercore.app.ACTION_SIGN_IN`).
 *
 * Security & lifecycle invariants:
 * - Register once during `ComponentActivity` initialization (before `onStart`).
 * - Never persist or log `extra_id_token`; extract into a local variable and scrub all extras
 *   (`extra_id_token`, `extra_email`, `extra_display_name`, `extra_error_detail`, plus
 *   `replaceExtras(Bundle())`) inside `finally`.
 * - Require both `Activity.RESULT_OK` and a non-blank `extra_id_token` before Firebase exchange.
 * - Never fall back to `CredentialManager` when the user cancelled (`CANCELLED`).
 */
class ClientAuthBridge(
    private val activity: ComponentActivity,
    private val onSyncState: (AuthSyncState) -> Unit = {},
    private val onFirebaseUserReady: (FirebaseUser) -> Unit = {},
    private val onAuthError: (code: String, detail: String) -> Unit = { _, _ -> },
    private val onBrokerDiagnostic: (BrokerDiagnostic?) -> Unit = {},
    private val firebaseAuth: FirebaseAuth? = null,
    private val trustEvaluator: (Context) -> SuperCoreTrustResult = {
        SuperCoreTrustGuard.evaluateTrust(it)
    },
    private val credentialRequester: suspend (Context, GetCredentialRequest) -> GetCredentialResponse = { ctx, request ->
        CredentialManager.create(ctx).getCredential(ctx, request)
    },
    private val tokenExchangerOverride: (suspend (String) -> Result<FirebaseUser>)? = null,
    private val fallbackWebClientIdProvider: () -> String? = {
        runCatching { activity.getString(com.healthindia360.app.R.string.google_web_client_id) }.getOrNull()
    }
) {
    private val _syncState = MutableStateFlow<AuthSyncState>(AuthSyncState.Idle)
    val syncState: StateFlow<AuthSyncState> = _syncState.asStateFlow()

    private val _brokerDiagnostic = MutableStateFlow<BrokerDiagnostic?>(null)
    val brokerDiagnostic: StateFlow<BrokerDiagnostic?> = _brokerDiagnostic.asStateFlow()

    private var pendingWebClientId: String? = null
    private var pendingAllowFallback: Boolean = false
    internal var lastLaunchedBrokerIntent: Intent? = null
        private set

    internal val signInLauncher: ActivityResultLauncher<Intent> =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            handleBrokerResult(result.resultCode, result.data)
        }

    fun launchSignIn(webClientId: String, allowFallback: Boolean = false) {
        if (webClientId.isBlank()) {
            reportFailure(
                code = SuperCoreContract.ERROR_MISSING_CLIENT_ID,
                detail = "Google OAuth Web Client ID is missing."
            )
            return
        }

        pendingWebClientId = webClientId
        pendingAllowFallback = allowFallback
        emitDiagnostic(null)

        when (val trust = trustEvaluator(activity)) {
            SuperCoreTrustResult.Trusted -> Unit
            SuperCoreTrustResult.MissingFingerprintConfig -> {
                val detail = "SuperCore SHA-256 fingerprint is not configured. " +
                    "Set superCoreTrustedSha256 (Gradle property) or SUPERCORE_TRUSTED_SHA256 (env var)."
                Log.w(TAG, "${SuperCoreContract.ERROR_UNTRUSTED_BROKER}: $detail")
                // Policy/trust mismatch never falls back.
                emitDiagnostic(BrokerDiagnostic(SuperCoreContract.ERROR_UNTRUSTED_BROKER, detail, usedFallback = false))
                reportFailure(code = SuperCoreContract.ERROR_UNTRUSTED_BROKER, detail = detail)
                return
            }
            SuperCoreTrustResult.BrokerNotInstalled -> {
                val detail = "SuperCore broker (${SuperCoreContract.SUPERCORE_PACKAGE}) is not installed on this device."
                Log.w(TAG, "${SuperCoreContract.ERROR_UNTRUSTED_BROKER}: $detail")
                handleUnavailableBroker(
                    webClientId = webClientId,
                    allowFallback = allowFallback,
                    code = SuperCoreContract.ERROR_UNTRUSTED_BROKER,
                    detail = detail
                )
                return
            }
            is SuperCoreTrustResult.UntrustedSignature -> {
                Log.w(TAG, "${SuperCoreContract.ERROR_UNTRUSTED_BROKER}: ${trust.reason}")
                emitDiagnostic(BrokerDiagnostic(SuperCoreContract.ERROR_UNTRUSTED_BROKER, trust.reason, usedFallback = false))
                reportFailure(code = SuperCoreContract.ERROR_UNTRUSTED_BROKER, detail = trust.reason)
                return
            }
        }

        if (SuperCoreDataBridge.isAccessProviderPresent(activity)) {
            val access = SuperCoreDataBridge.checkAccess(
                context = activity,
                capability = AccessCapability.ACCOUNT_SIGN_IN,
                trustEvaluator = trustEvaluator
            )
            if (access.status.isHardStop) {
                val diagCode = access.deniedLayer ?: access.status.name
                val msg = access.message ?: SuperCoreDataBridge.quietBlockedMessage(access.status)
                emitDiagnostic(BrokerDiagnostic(diagCode, msg, usedFallback = false))
                reportFailure(code = diagCode, detail = msg)
                return
            }
        }

        val callerAppName = resolveCallerAppName()
        val brokerIntent = Intent(SuperCoreContract.ACTION_SIGN_IN).apply {
            setPackage(SuperCoreContract.SUPERCORE_PACKAGE)
            putExtra(SuperCoreContract.EXTRA_CALLER_PACKAGE, activity.packageName)
            putExtra(SuperCoreContract.EXTRA_CALLER_APP_NAME, callerAppName)
            putExtra(SuperCoreContract.EXTRA_WEB_CLIENT_ID, webClientId)
            SuperCoreDataBridge.clearNewTaskFlag(this)
        }
        launchBrokerIntent(brokerIntent, webClientId = webClientId, allowFallback = allowFallback)
    }

    fun launchSwitchAccount(webClientId: String) {
        if (webClientId.isBlank()) {
            reportFailure(
                code = SuperCoreContract.ERROR_MISSING_CLIENT_ID,
                detail = "Google OAuth Web Client ID is missing."
            )
            return
        }
        pendingWebClientId = webClientId
        emitDiagnostic(null)

        when (
            val plan = SuperCoreDataBridge.prepareSwitchAccount(
                context = activity,
                webClientId = webClientId,
                trustEvaluator = trustEvaluator
            )
        ) {
            is SwitchAccountPlan.LaunchSuperCore -> {
                pendingAllowFallback = false
                launchBrokerIntent(plan.intent, webClientId = webClientId, allowFallback = false)
            }
            is SwitchAccountPlan.FallbackCredentialManager -> {
                pendingAllowFallback = true
                emitDiagnostic(
                    BrokerDiagnostic(
                        code = AccessStatus.UNAVAILABLE.name,
                        detail = plan.reason,
                        usedFallback = true
                    )
                )
                launchCredentialManagerFallback(plan.webClientId)
            }
            is SwitchAccountPlan.Blocked -> {
                pendingAllowFallback = false
                val diagCode = plan.deniedLayer ?: plan.status.name
                emitDiagnostic(
                    BrokerDiagnostic(
                        code = diagCode,
                        detail = plan.message,
                        usedFallback = false
                    )
                )
                reportFailure(code = diagCode, detail = plan.message)
            }
        }
    }

    private fun launchBrokerIntent(
        brokerIntent: Intent,
        webClientId: String,
        allowFallback: Boolean
    ) {
        SuperCoreDataBridge.clearNewTaskFlag(brokerIntent)
        lastLaunchedBrokerIntent = brokerIntent

        Log.i(TAG, "Launching SuperCore sign-in broker (${SuperCoreContract.ACTION_SIGN_IN}) for ${activity.packageName}.")
        emitState(AuthSyncState.Brokering)
        try {
            signInLauncher.launch(brokerIntent)
        } catch (error: ActivityNotFoundException) {
            val detail = "${error::class.java.simpleName}: No exported Activity in " +
                "${SuperCoreContract.SUPERCORE_PACKAGE} handled ${SuperCoreContract.ACTION_SIGN_IN}."
            Log.w(TAG, "SuperCore sign-in activity unavailable: $detail")
            handleUnavailableBroker(
                webClientId = webClientId,
                allowFallback = allowFallback,
                code = SuperCoreContract.ERROR_PROVIDER_ERROR,
                detail = detail
            )
        } catch (error: SecurityException) {
            val detail = "${error::class.java.simpleName}: ${error.message ?: "SuperCore sign-in unauthorized."}"
            Log.w(TAG, "SuperCore sign-in blocked by security policy: $detail")
            handleUnavailableBroker(
                webClientId = webClientId,
                allowFallback = allowFallback,
                code = SuperCoreContract.ERROR_UNAUTHORIZED_CALLER,
                detail = detail
            )
        }
    }

    private fun resolveCallerAppName(): String =
        runCatching {
            activity.getString(com.healthindia360.app.R.string.app_name)
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "HealthIndia360"

    private fun handleUnavailableBroker(
        webClientId: String,
        allowFallback: Boolean,
        code: String,
        detail: String
    ) {
        emitDiagnostic(
            BrokerDiagnostic(
                code = code,
                detail = detail,
                usedFallback = allowFallback
            )
        )
        if (allowFallback) {
            launchCredentialManagerFallback(webClientId)
        } else {
            reportFailure(code = code, detail = detail)
        }
    }

    internal fun handleBrokerResult(resultCode: Int, data: Intent?) {
        var pendingFallbackClientId: String? = null
        var ephemeralIdToken: String? = null
        var pendingError: Pair<String, String>? = null
        var cancelled = false

        try {
            val errorCode = data?.getStringExtra(SuperCoreContract.EXTRA_ERROR)
                ?.takeIf { it.isNotBlank() }
                ?: data?.getStringExtra(SuperCoreContract.EXTRA_ERROR_CODE)
                    ?.takeIf { it.isNotBlank() }
            val errorDetail = data?.getStringExtra(SuperCoreContract.EXTRA_ERROR_DETAIL)
                ?.takeIf { it.isNotBlank() }
                ?: data?.getStringExtra(SuperCoreContract.EXTRA_ERROR_MESSAGE)
                    ?.takeIf { it.isNotBlank() }

            if (resultCode == Activity.RESULT_OK) {
                val extractedToken = data?.getStringExtra(SuperCoreContract.EXTRA_ID_TOKEN)
                if (!extractedToken.isNullOrBlank()) {
                    ephemeralIdToken = extractedToken
                    Log.i(TAG, "Broker returned ID token (resultCode=$resultCode); starting FirebaseAuth credential exchange.")
                } else if (errorCode == SuperCoreContract.ERROR_CANCELLED) {
                    cancelled = true
                    Log.i(
                        TAG,
                        "Broker sign-in cancelled (resultCode=$resultCode, extra_error=${errorCode ?: "none"}, extra_error_detail=${errorDetail ?: "none"})."
                    )
                } else {
                    val code = errorCode ?: SuperCoreContract.ERROR_EMPTY_ID_TOKEN
                    val detail = errorDetail
                        ?: "SuperCore returned RESULT_OK without a valid ID token."
                    Log.w(
                        TAG,
                        "Broker handoff rejected (resultCode=$resultCode, extra_error=${errorCode ?: "none"}, extra_error_detail=${errorDetail ?: "none"}, code=$code): $detail"
                    )
                    val webClientId = pendingWebClientId ?: fallbackWebClientIdProvider()
                    if (pendingAllowFallback && !webClientId.isNullOrBlank()) {
                        pendingFallbackClientId = webClientId
                    }
                    pendingError = code to detail
                }
            } else {
                // NEVER fall back when the user cancelled the sign-in prompt.
                if (errorCode == SuperCoreContract.ERROR_CANCELLED ||
                    (resultCode == Activity.RESULT_CANCELED && errorCode.isNullOrBlank())
                ) {
                    cancelled = true
                    Log.i(
                        TAG,
                        "Broker sign-in cancelled (resultCode=$resultCode, extra_error=${errorCode ?: "none"}, extra_error_detail=${errorDetail ?: "none"})."
                    )
                } else {
                    val code = errorCode ?: SuperCoreContract.ERROR_PROVIDER_ERROR
                    val pinMismatchDetail = if (
                        code == SuperCoreContract.ERROR_UNAUTHORIZED_CALLER ||
                        code == SuperCoreContract.ERROR_CALLER_PACKAGE_MISMATCH
                    ) {
                        SuperCoreTrustGuard.callerPinMismatchDiagnostic(activity, code).also {
                            Log.w(TAG, it)
                        }
                    } else {
                        null
                    }
                    val detail = errorDetail
                        ?: pinMismatchDetail
                        ?: "SuperCore sign-in failed (resultCode=$resultCode, code=$code)."
                    Log.w(
                        TAG,
                        "Broker sign-in failed (resultCode=$resultCode, extra_error=${errorCode ?: "none"}, extra_error_detail=${errorDetail ?: "none"}, code=$code): $detail"
                    )
                    val webClientId = pendingWebClientId ?: fallbackWebClientIdProvider()
                    if (pendingAllowFallback && !webClientId.isNullOrBlank()) {
                        pendingFallbackClientId = webClientId
                    }
                    pendingError = code to detail
                }
            }
        } finally {
            scrubIntent(data)
        }

        when {
            ephemeralIdToken != null -> {
                emitDiagnostic(null)
                val token = ephemeralIdToken
                ephemeralIdToken = null
                exchangeIdTokenWithFirebase(token)
            }
            cancelled -> {
                emitDiagnostic(null)
                emitState(AuthSyncState.Cancelled)
            }
            pendingFallbackClientId != null -> {
                pendingError?.let { (code, detail) ->
                    emitDiagnostic(
                        BrokerDiagnostic(
                            code = code,
                            detail = detail,
                            usedFallback = true
                        )
                    )
                }
                launchCredentialManagerFallback(pendingFallbackClientId)
            }
            pendingError != null -> {
                emitDiagnostic(
                    BrokerDiagnostic(
                        code = pendingError.first,
                        detail = pendingError.second,
                        usedFallback = false
                    )
                )
                reportFailure(pendingError.first, pendingError.second)
            }
        }
    }

    private fun scrubIntent(data: Intent?) {
        if (data == null) return
        data.removeExtra(SuperCoreContract.EXTRA_ID_TOKEN)
        data.removeExtra(SuperCoreContract.EXTRA_EMAIL)
        data.removeExtra(SuperCoreContract.EXTRA_DISPLAY_NAME)
        data.removeExtra(SuperCoreContract.EXTRA_ERROR)
        data.removeExtra(SuperCoreContract.EXTRA_ERROR_DETAIL)
        data.removeExtra(SuperCoreContract.EXTRA_ERROR_CODE)
        data.removeExtra(SuperCoreContract.EXTRA_ERROR_MESSAGE)
        data.replaceExtras(Bundle())
    }

    private fun launchCredentialManagerFallback(webClientId: String) {
        emitState(AuthSyncState.Brokering)
        activity.lifecycleScope.launch {
            try {
                val googleIdOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(webClientId)
                    .setAutoSelectEnabled(false)
                    .build()

                val firstRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()

                val response = try {
                    credentialRequester(activity, firstRequest)
                } catch (_: NoCredentialException) {
                    Log.i(TAG, "GetGoogleIdOption had no credential; falling back to GetSignInWithGoogleOption.")
                    val explicitOption = GetSignInWithGoogleOption.Builder(webClientId).build()
                    val secondRequest = GetCredentialRequest.Builder()
                        .addCredentialOption(explicitOption)
                        .build()
                    credentialRequester(activity, secondRequest)
                }

                val credential = response.credential
                if (credential is CustomCredential &&
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
                    var localToken: String? = googleCredential.idToken
                    try {
                        val validToken = localToken?.takeIf { it.isNotBlank() }
                        if (validToken == null) {
                            reportFailure(
                                code = SuperCoreContract.ERROR_NO_CREDENTIAL,
                                detail = "Google sign-in returned an empty ID token."
                            )
                        } else {
                            exchangeIdTokenWithFirebase(validToken)
                        }
                    } finally {
                        localToken = null
                    }
                } else {
                    reportFailure(
                        code = SuperCoreContract.ERROR_PROVIDER_ERROR,
                        detail = "Unsupported credential type returned during Google sign-in."
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: GetCredentialCancellationException) {
                emitState(AuthSyncState.Cancelled)
            } catch (noCred: NoCredentialException) {
                reportFailure(
                    code = SuperCoreContract.ERROR_NO_CREDENTIAL,
                    detail = noCred.message ?: "No Google account available on this device."
                )
            } catch (error: Throwable) {
                val detail = "${error::class.java.simpleName}: ${error.message ?: "Google sign-in failed."}"
                Log.e(TAG, "CredentialManager fallback failed: $detail")
                reportFailure(
                    code = SuperCoreContract.ERROR_PROVIDER_ERROR,
                    detail = detail
                )
            }
        }
    }

    private fun exchangeIdTokenWithFirebase(idToken: String) {
        var tokenForExchange: String? = idToken
        emitState(AuthSyncState.ExchangingWithApp)
        activity.lifecycleScope.launch {
            try {
                val activeToken = tokenForExchange ?: run {
                    reportFailure(
                        code = SuperCoreContract.ERROR_NO_CREDENTIAL,
                        detail = "Missing ID token before Firebase exchange."
                    )
                    return@launch
                }
                val result = if (tokenExchangerOverride != null) {
                    tokenExchangerOverride.invoke(activeToken)
                } else {
                    val app = ensureFirebaseAppInitialized(activity)
                    ensureAppCheckConfigured(activity)
                    val auth = firebaseAuth ?: (app?.let { FirebaseAuth.getInstance(it) }
                        ?: FirebaseAuth.getInstance())
                    val credential = GoogleAuthProvider.getCredential(activeToken, null)
                    val authResult = auth.signInWithCredential(credential).await()
                    val user = authResult.user
                        ?: error("Firebase authentication completed without a user.")
                    runCatching { user.getIdToken(false).await() }
                    Result.success(user)
                }

                result
                    .onSuccess { user ->
                        emitState(
                            AuthSyncState.Synced(
                                uid = user.uid,
                                email = user.email,
                                displayName = user.displayName
                            )
                        )
                        onFirebaseUserReady(user)
                    }
                    .onFailure { error ->
                        val detail = "${error::class.java.simpleName}: ${error.message ?: "Firebase sign-in failed."}"
                        Log.e(TAG, "FirebaseAuth signInWithCredential failed: $detail")
                        reportFailure(
                            code = SuperCoreContract.ERROR_PROVIDER_ERROR,
                            detail = detail
                        )
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                val detail = "${error::class.java.simpleName}: ${error.message ?: "Firebase sign-in failed."}"
                Log.e(TAG, "Unexpected FirebaseAuth exchange failure: $detail")
                reportFailure(
                    code = SuperCoreContract.ERROR_PROVIDER_ERROR,
                    detail = detail
                )
            } finally {
                tokenForExchange = null
            }
        }
    }

    fun dismissDiagnostic() {
        emitDiagnostic(null)
    }

    private fun emitDiagnostic(diagnostic: BrokerDiagnostic?) {
        _brokerDiagnostic.value = diagnostic
        onBrokerDiagnostic(diagnostic)
    }

    private fun emitState(state: AuthSyncState) {
        _syncState.value = state
        onSyncState(state)
    }

    private fun reportFailure(code: String, detail: String) {
        emitState(AuthSyncState.Failed(code = code, detail = detail))
        onAuthError(code, detail)
    }

    private companion object {
        const val TAG = "ClientAuthBridge"
    }
}
