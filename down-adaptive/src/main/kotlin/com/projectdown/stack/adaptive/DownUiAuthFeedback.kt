package com.projectdown.stack.adaptive

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.projectdown.stack.core.credentials.DownAuthErrorSource
import com.projectdown.stack.core.credentials.DownAuthException
import com.projectdown.stack.core.credentials.DownAuthOutcome
import com.projectdown.stack.core.credentials.DownCredentialResult
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DownAuthFeedbackEvent(
    val id: Long,
    val source: DownAuthErrorSource,
    val title: String,
    val message: String,
    val errorCode: String,
    val nextStep: NextStep? = null,
    val isRecoverable: Boolean = true
)

class DownUiAuthFeedback {

    private val eventIds = AtomicLong(0L)
    private val _currentFeedback = MutableStateFlow<DownAuthFeedbackEvent?>(null)
    val currentFeedback: StateFlow<DownAuthFeedbackEvent?> = _currentFeedback.asStateFlow()

    fun report(
        error: DownAuthException,
        nextStep: NextStep? = null
    ) {
        _currentFeedback.value = DownAuthFeedbackEvent(
            id = eventIds.incrementAndGet(),
            source = error.source,
            title = nextStep?.title ?: defaultTitleFor(error.source),
            message = error.message,
            errorCode = error.code,
            nextStep = nextStep,
            isRecoverable = error.isRecoverable
        )
    }

    fun reportIntercepted(intercepted: DownAdaptiveAuthInterceptedException) {
        report(error = intercepted.authError, nextStep = intercepted.nextStep)
    }

    /** Emits the same structured feedback from a failed Result. */
    fun reportResultFailure(result: Result<*>) {
        val error = result.exceptionOrNull() ?: return
        if (error is DownAdaptiveAuthInterceptedException) {
            reportIntercepted(error)
            return
        }
        val (authError, nextStep) = DownAuthCrashGuard().classifyFailure(error)
        report(error = authError, nextStep = nextStep)
    }

    /** Emits the same structured feedback used by the documented runtime API. */
    fun reportResultFailure(failure: DownCredentialResult.Failure) {
        val authError = DownAuthException(
            source = DownAuthErrorSource.CREDENTIAL_MANAGER,
            code = failure.code.name,
            message = failure.message,
            cause = failure.cause
        )
        report(
            error = authError,
            nextStep = NextStepAdvisor().adviseAuthFailure(authError)
        )
    }

    suspend fun runGuardedAuth(
        adaptiveConfig: DownAuthAdaptiveConfig,
        crashGuard: DownAuthCrashGuard = DownAuthCrashGuard(),
        sourceHint: DownAuthErrorSource = DownAuthErrorSource.UNKNOWN,
        block: suspend () -> DownAuthOutcome
    ): DownAuthOutcome {
        val result = crashGuard.execute(adaptiveConfig, sourceHint, block)
        return result.getOrElse { thrown ->
            if (thrown is DownAdaptiveAuthInterceptedException) {
                reportIntercepted(thrown)
                DownAuthOutcome.Error(thrown.authError)
            } else {
                throw thrown
            }
        }
    }

    fun clear() {
        _currentFeedback.value = null
    }

    private fun defaultTitleFor(source: DownAuthErrorSource): String = when (source) {
        DownAuthErrorSource.GOOGLE_SIGN_IN -> "Google Sign-In error"
        DownAuthErrorSource.PASSKEY -> "Passkey error"
        DownAuthErrorSource.PASSWORD_MANAGER -> "Password sign-in error"
        DownAuthErrorSource.RESTORE_CREDENTIAL -> "Restore credential error"
        DownAuthErrorSource.OIDC -> "OpenID Connect error"
        DownAuthErrorSource.FIREBASE -> "Firebase authentication error"
        DownAuthErrorSource.PLAY_INTEGRITY -> "Play Integrity error"
        DownAuthErrorSource.BACKEND -> "Backend verification error"
        DownAuthErrorSource.CREDENTIAL_MANAGER,
        DownAuthErrorSource.UNKNOWN -> "Authentication error"
    }
}

val LocalDownAuthFeedback = staticCompositionLocalOf<DownUiAuthFeedback?> { null }

@Composable
fun DownAuthFeedbackHost(
    feedback: DownUiAuthFeedback,
    content: @Composable (DownAuthFeedbackEvent?) -> Unit
) {
    val activeEvent by feedback.currentFeedback.collectAsState()
    CompositionLocalProvider(LocalDownAuthFeedback provides feedback) {
        content(activeEvent)
    }
}
