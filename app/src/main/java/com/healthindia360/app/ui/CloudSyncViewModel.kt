package com.healthindia360.app.ui

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseUser
import com.healthindia360.app.HealthIndia360App
import com.healthindia360.app.supercore.AuthSyncState
import com.healthindia360.app.supercore.BrokerDiagnostic
import com.healthindia360.app.sync.HealthSyncManager
import com.healthindia360.app.sync.SyncMenuUiState
import com.projectdown.stack.adaptive.DownAuthAdaptiveConfig
import com.projectdown.stack.adaptive.DownAuthFeedbackEvent
import com.projectdown.stack.adaptive.DownUiAuthFeedback
import com.projectdown.stack.adaptive.NextStepAdvisor
import com.projectdown.stack.core.credentials.DownAuthErrorSource
import com.projectdown.stack.core.credentials.DownAuthException
import com.projectdown.stack.core.credentials.DownAuthId
import com.projectdown.stack.core.credentials.DownAuthOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Coordinates Project Down v3 Google Sign-In, account isolation, opt-in crash guard +
 * [DownUiAuthFeedback], double-tap prevention, and [HealthSyncManager].
 */
class CloudSyncViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as HealthIndia360App
    val syncManager: HealthSyncManager = app.syncManager
    val authFeedback: DownUiAuthFeedback = app.authFeedback

    val state: StateFlow<SyncMenuUiState> = syncManager.state
    val feedbackEvent: StateFlow<DownAuthFeedbackEvent?> = authFeedback.currentFeedback

    private val _brokerAuthState = MutableStateFlow<AuthSyncState>(AuthSyncState.Idle)
    val brokerAuthState: StateFlow<AuthSyncState> = _brokerAuthState.asStateFlow()

    private val _brokerDiagnostic = MutableStateFlow<BrokerDiagnostic?>(null)
    val brokerDiagnostic: StateFlow<BrokerDiagnostic?> = _brokerDiagnostic.asStateFlow()

    private val adaptiveAuthConfig = DownAuthAdaptiveConfig(
        preventAuthCrash = true,
        allowLegacyFallback = false
    )

    @Volatile
    private var authInFlight = false

    init {
        restoreFirebaseSession()
    }

    /**
     * Firebase Auth persists its user session across process restarts. Rebind
     * the account-scoped sync manager before the user opens the sync screen so
     * Firestore/Storage operations always use the authenticated Firebase UID.
     */
    private fun restoreFirebaseSession() {
        val firebaseUser = app.firebaseAuthGateway.currentUser
        if (firebaseUser == null) {
            if (syncManager.accountStore.getActiveAccount() != null) {
                syncManager.signOutLocal()
            }
            return
        }
        syncManager.bindSignedInAccount(
            userId = firebaseUser.uid,
            displayName = firebaseUser.displayName,
            email = firebaseUser.email,
            photoUrl = firebaseUser.photoUrl?.toString()
        )
        viewModelScope.launch {
            syncManager.syncNow(reason = "session_restore")
        }
    }

    fun refresh() {
        val firebaseUser = app.firebaseAuthGateway.currentUser
        val boundAccount = syncManager.accountStore.getActiveAccount()
        if (firebaseUser == null) {
            if (boundAccount != null) {
                syncManager.signOutLocal()
            }
            return
        }
        if (boundAccount?.userId != firebaseUser.uid) {
            syncManager.bindSignedInAccount(
                userId = firebaseUser.uid,
                displayName = firebaseUser.displayName,
                email = firebaseUser.email,
                photoUrl = firebaseUser.photoUrl?.toString()
            )
        } else {
            syncManager.refreshUiState(preserveExistingError = true)
        }
        viewModelScope.launch {
            syncManager.flushPendingIfOnline(reason = "resume_flush")
        }
    }

    private fun ensureGoogleClientIdConfigured(): Boolean {
        val clientId = DownAuthId.getOrNull()?.currentDeclaration()?.googleServerClientId
        if (clientId.isNullOrBlank() || clientId.contains("YOUR_GOOGLE_WEB_CLIENT_ID")) {
            reportAuthFailure(
                source = DownAuthErrorSource.GOOGLE_SIGN_IN,
                code = "MISSING_GOOGLE_SERVER_CLIENT_ID",
                message = "Set google_web_client_id in strings.xml to your OAuth 2.0 Web Client ID before signing in.",
                recoverable = false
            )
            return false
        }
        return true
    }

    private fun reportAuthFailure(
        source: DownAuthErrorSource,
        code: String,
        message: String,
        recoverable: Boolean = true,
        cause: Throwable? = null
    ) {
        Log.e(TAG, "Auth failure [$source/$code]: $message", cause)
        val error = DownAuthException(
            source = source,
            code = code,
            message = message,
            isRecoverable = recoverable,
            cause = cause
        )
        authFeedback.report(error, NextStepAdvisor().adviseAuthFailure(error))
        syncManager.refreshUiState(errorMessage = message)
    }

    fun signInWithGoogle(activityContext: Context) {
        launchGoogleAuth(activityContext = activityContext, syncReason = "sign_in")
    }

    fun switchAccount(activityContext: Context) {
        launchGoogleAuth(activityContext = activityContext, syncReason = "account_switch")
    }

    fun onBrokerAuthStateChanged(authState: AuthSyncState) {
        _brokerAuthState.value = authState
        when (authState) {
            AuthSyncState.Idle,
            AuthSyncState.Brokering,
            AuthSyncState.ExchangingWithApp,
            AuthSyncState.Cancelled -> {
                authFeedback.clear()
                syncManager.refreshUiState(errorMessage = null)
            }
            is AuthSyncState.Synced -> {
                authFeedback.clear()
            }
            is AuthSyncState.Failed -> Unit
        }
    }

    fun onFirebaseUserAuthenticated(firebaseUser: FirebaseUser) {
        authFeedback.clear()
        syncManager.bindSignedInAccount(
            userId = firebaseUser.uid,
            displayName = firebaseUser.displayName,
            email = firebaseUser.email,
            photoUrl = firebaseUser.photoUrl?.toString()
        )
        viewModelScope.launch {
            runCatching {
                com.healthindia360.app.supercore.SuperCoreNotifyClient.declareAppChannels(app)
                com.healthindia360.app.supercore.SuperCoreNotifyClient.syncPermissionSnapshot(app)
            }
            syncManager.syncNow(reason = "supercore_sign_in")
        }
    }

    fun onBrokerDiagnosticChanged(diagnostic: BrokerDiagnostic?) {
        _brokerDiagnostic.value = diagnostic
    }

    fun dismissBrokerDiagnostic() {
        _brokerDiagnostic.value = null
    }

    fun onBrokerAuthError(code: String, detail: String) {
        reportAuthFailure(
            source = DownAuthErrorSource.GOOGLE_SIGN_IN,
            code = code,
            message = "[$code] $detail"
        )
    }

    private fun launchGoogleAuth(
        activityContext: Context,
        syncReason: String
    ) {
        if (authInFlight) return
        authFeedback.clear()
        syncManager.refreshUiState(errorMessage = null)
        if (!ensureGoogleClientIdConfigured()) return
        authInFlight = true

        viewModelScope.launch {
            try {
                val pipeline = DownAuthId.require()
                val outcome = authFeedback.runGuardedAuth(
                    adaptiveConfig = adaptiveAuthConfig,
                    sourceHint = DownAuthErrorSource.GOOGLE_SIGN_IN
                ) {
                    pipeline.signInWithGoogle(
                        activityContext = activityContext,
                        autoSelectEnabled = false
                    )
                }

                when (outcome) {
                    is DownAuthOutcome.Success -> {
                        val session = outcome.session
                        val firebaseResult = app.firebaseAuthGateway.signInWithGoogleIdToken(session.idToken)
                        firebaseResult
                            .onSuccess { firebaseUser ->
                                syncManager.bindSignedInAccount(
                                    userId = firebaseUser.uid,
                                    displayName = firebaseUser.displayName ?: session.displayName,
                                    email = firebaseUser.email ?: session.email,
                                    photoUrl = firebaseUser.photoUrl?.toString()
                                )
                                runCatching {
                                    com.healthindia360.app.supercore.SuperCoreNotifyClient.declareAppChannels(app)
                                    com.healthindia360.app.supercore.SuperCoreNotifyClient.syncPermissionSnapshot(app)
                                }
                                syncManager.syncNow(reason = syncReason)
                            }
                            .onFailure { error ->
                                Log.e(TAG, "Firebase Google credential exchange failed.", error)
                                authFeedback.reportResultFailure(firebaseResult)
                                syncManager.refreshUiState(
                                    errorMessage = error.message ?: "Firebase sign-in failed."
                                )
                            }
                    }
                    DownAuthOutcome.Cancelled -> {
                        Log.d(TAG, "Google Sign-In ($syncReason) cancelled by user.")
                    }
                    DownAuthOutcome.NoCredentials -> {
                        reportAuthFailure(
                            source = DownAuthErrorSource.GOOGLE_SIGN_IN,
                            code = "NO_GOOGLE_CREDENTIALS",
                            message = "No Google account available for sign-in on this device. Add a Google account or verify your OAuth SHA-1 and Web Client ID."
                        )
                    }
                    is DownAuthOutcome.Error -> {
                        if (authFeedback.currentFeedback.value == null) {
                            authFeedback.report(
                                outcome.error,
                                NextStepAdvisor().adviseAuthFailure(outcome.error)
                            )
                        }
                        syncManager.refreshUiState(errorMessage = outcome.error.message)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                Log.e(TAG, "Unexpected error during $syncReason", error)
                val failureResult = Result.failure<Unit>(error)
                authFeedback.reportResultFailure(failureResult)
                syncManager.refreshUiState(
                    errorMessage = error.message ?: "Google Sign-In failed before completing."
                )
            } finally {
                authInFlight = false
            }
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            syncManager.syncNow(reason = "manual")
        }
    }

    fun clearCloudCopy() {
        viewModelScope.launch {
            syncManager.clearCloudCopy()
        }
    }

    fun signOut() {
        if (authInFlight) return
        authInFlight = true
        authFeedback.clear()

        viewModelScope.launch {
            try {
                val credSignOut = DownAuthId.getOrNull()?.signOut(includeRestoreKey = true)
                if (credSignOut != null && credSignOut.isFailure) {
                    Log.w(TAG, "CredentialManager clearCredentialState failed", credSignOut.exceptionOrNull())
                }
                app.firebaseAuthGateway.signOut()
                syncManager.signOutLocal()
            } finally {
                authInFlight = false
            }
        }
    }

    fun setAutoSyncEnabled(enabled: Boolean) = syncManager.setAutoSyncEnabled(enabled)
    fun setWifiOnlyEnabled(enabled: Boolean) = syncManager.setWifiOnlyEnabled(enabled)
    fun setFcmNudgeEnabled(enabled: Boolean) = syncManager.setFcmNudgeEnabled(enabled)
    fun resetSyncStateKeepLocalData() = syncManager.resetSyncStateKeepLocalData()
    fun dismissAuthFeedback() = authFeedback.clear()

    private companion object {
        const val TAG = "CloudSyncViewModel"
    }
}
