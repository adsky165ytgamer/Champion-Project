package com.healthindia360.app.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.healthindia360.app.HealthIndia360App
import com.healthindia360.app.sync.HealthSyncManager
import com.healthindia360.app.sync.SyncMenuUiState
import com.projectdown.stack.adaptive.DownAuthAdaptiveConfig
import com.projectdown.stack.adaptive.DownAuthFeedbackEvent
import com.projectdown.stack.adaptive.NextStepAdvisor
import com.projectdown.stack.adaptive.DownUiAuthFeedback
import com.projectdown.stack.core.credentials.DownAuthErrorSource
import com.projectdown.stack.core.credentials.DownAuthException
import com.projectdown.stack.core.credentials.DownAuthId
import com.projectdown.stack.core.credentials.DownAuthOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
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
     * Project Down remains the Google credential authority; this path only
     * restores the already-established Firebase session.
     */
    private fun restoreFirebaseSession() {
        val firebaseUser = app.firebaseAuthGateway.currentUser ?: return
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
        syncManager.refreshUiState()
    }


    private fun ensureGoogleClientIdConfigured(): Boolean {
        val clientId = DownAuthId.getOrNull()?.currentDeclaration()?.googleServerClientId
        if (clientId.isNullOrBlank() || clientId.contains("YOUR_GOOGLE_WEB_CLIENT_ID")) {
            val error = com.projectdown.stack.core.credentials.DownAuthException(
                source = DownAuthErrorSource.GOOGLE_SIGN_IN,
                code = "MISSING_GOOGLE_SERVER_CLIENT_ID",
                message = "Set google_web_client_id in strings.xml to your OAuth 2.0 Web Client ID before signing in.",
                isRecoverable = false
            )
            authFeedback.report(error, com.projectdown.stack.adaptive.NextStepAdvisor().adviseAuthFailure(error))
            syncManager.refreshUiState(errorMessage = error.message)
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
        if (authInFlight) return
        authFeedback.clear()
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
                        autoSelectEnabled = true
                    )
                }

                when (outcome) {
                    is DownAuthOutcome.Success -> {
                        val session = outcome.session
                        app.firebaseAuthGateway.signInWithGoogleIdToken(session.idToken)
                            .onSuccess { firebaseUser ->
                                syncManager.bindSignedInAccount(
                                    userId = firebaseUser.uid,
                                    displayName = firebaseUser.displayName ?: session.displayName,
                                    email = firebaseUser.email ?: session.email,
                                    photoUrl = firebaseUser.photoUrl?.toString()
                                )
                                syncManager.syncNow(reason = "sign_in")
                            }
                            .onFailure { error ->
                                reportAuthFailure(
                                    source = DownAuthErrorSource.FIREBASE,
                                    code = "FIREBASE_SIGN_IN_FAILED",
                                    message = error.message ?: "Firebase sign-in failed.",
                                    cause = error
                                )
                            }
                    }
                    DownAuthOutcome.Cancelled -> Unit
                    DownAuthOutcome.NoCredentials -> {
                        reportAuthFailure(
                            source = DownAuthErrorSource.GOOGLE_SIGN_IN,
                            code = "NO_GOOGLE_CREDENTIALS",
                            message = "No Google account was returned. Choose an account and try again."
                        )
                    }
                    is DownAuthOutcome.Error -> {
                        authFeedback.report(
                            outcome.error,
                            NextStepAdvisor().adviseAuthFailure(outcome.error)
                        )
                        syncManager.refreshUiState(errorMessage = outcome.error.message)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                reportAuthFailure(
                    source = DownAuthErrorSource.GOOGLE_SIGN_IN,
                    code = "GOOGLE_SIGN_IN_UNEXPECTED_FAILURE",
                    message = error.message ?: "Google Sign-In failed before completing.",
                    cause = error
                )
            } finally {
                authInFlight = false
            }
        }
    }

    fun switchAccount(activityContext: Context) {
        if (authInFlight) return
        authFeedback.clear()
        if (!ensureGoogleClientIdConfigured()) return
        authInFlight = true

        viewModelScope.launch {
            try {
                val pipeline = DownAuthId.require()
                // Force full account chooser by disabling auto-select.
                val outcome = authFeedback.runGuardedAuth(
                    adaptiveConfig = adaptiveAuthConfig,
                    sourceHint = DownAuthErrorSource.GOOGLE_SIGN_IN
                ) {
                    pipeline.signInWithGoogle(
                        activityContext = activityContext,
                        autoSelectEnabled = false
                    )
                }

                if (outcome is DownAuthOutcome.Success) {
                    val session = outcome.session
                    app.firebaseAuthGateway.signInWithGoogleIdToken(session.idToken)
                        .onSuccess { firebaseUser ->
                            syncManager.bindSignedInAccount(
                                userId = firebaseUser.uid,
                                displayName = firebaseUser.displayName ?: session.displayName,
                                email = firebaseUser.email ?: session.email,
                                photoUrl = firebaseUser.photoUrl?.toString()
                            )
                            syncManager.syncNow(reason = "account_switch")
                        }
                        .onFailure { error ->
                            reportAuthFailure(
                                source = DownAuthErrorSource.FIREBASE,
                                code = "FIREBASE_ACCOUNT_SWITCH_FAILED",
                                message = error.message ?: "Firebase account switch failed.",
                                cause = error
                            )
                        }
                } else if (outcome is DownAuthOutcome.NoCredentials) {
                    reportAuthFailure(
                        source = DownAuthErrorSource.GOOGLE_SIGN_IN,
                        code = "NO_GOOGLE_CREDENTIALS",
                        message = "No Google account was returned. Choose an account and try again."
                    )
                } else if (outcome is DownAuthOutcome.Error) {
                    authFeedback.report(
                        outcome.error,
                        NextStepAdvisor().adviseAuthFailure(outcome.error)
                    )
                    syncManager.refreshUiState(errorMessage = outcome.error.message)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                reportAuthFailure(
                    source = DownAuthErrorSource.GOOGLE_SIGN_IN,
                    code = "GOOGLE_ACCOUNT_SWITCH_UNEXPECTED_FAILURE",
                    message = error.message ?: "Google account switching failed.",
                    cause = error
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
                DownAuthId.getOrNull()?.signOut(includeRestoreKey = true)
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
    fun dismissAuthFeedback() = authFeedback.clear()
}
