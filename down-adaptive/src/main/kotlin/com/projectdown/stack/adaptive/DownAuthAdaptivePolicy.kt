package com.projectdown.stack.adaptive

import com.projectdown.stack.core.credentials.DownAuthDeclaration
import com.projectdown.stack.core.credentials.DownAuthErrorSource
import com.projectdown.stack.core.credentials.DownAuthException
import kotlinx.coroutines.CancellationException

enum class NextStepSeverity { ACTION, WARN, INFO }

data class NextStep(
    val id: String,
    val severity: NextStepSeverity,
    val title: String,
    val detail: String
)

data class DownAuthAdaptiveConfig(
    val preventAuthCrash: Boolean = false,
    val allowLegacyFallback: Boolean = false
)

enum class DownAuthExecutionPath {
    MODERN_CREDENTIAL_MANAGER,
    EXPLICIT_GOOGLE_BUTTON,
    NATIVE_OIDC,
    LEGACY_FALLBACK,
    BLOCKED_NO_GMS
}

data class DownAuthExecutionPlan(
    val primaryPath: DownAuthExecutionPath,
    val allowPasskeys: Boolean,
    val allowPasswords: Boolean,
    val allowGoogleId: Boolean,
    val allowRestoreCredentials: Boolean,
    val allowOidc: Boolean,
    val allowLegacyFallback: Boolean,
    val advisorySteps: List<NextStep>
)

class DownAdaptiveAuthInterceptedException(
    val authError: DownAuthException,
    val nextStep: NextStep
) : RuntimeException(authError.message, authError)

class NextStepAdvisor {

    fun planAuthExecution(
        report: PreflightReport,
        declaration: DownAuthDeclaration,
        config: DownAuthAdaptiveConfig = DownAuthAdaptiveConfig()
    ): DownAuthExecutionPlan {
        val steps = mutableListOf<NextStep>()
        val hasGms = report.playServices.isAvailable
        val hasOidc = declaration.oidcConfig != null
        val googleServerClientId = declaration.googleServerClientId
        val wantsGoogle = !googleServerClientId.isNullOrBlank() &&
            !googleServerClientId.contains("YOUR_GOOGLE_WEB_CLIENT_ID")

        val primaryPath = when {
            hasGms -> DownAuthExecutionPath.MODERN_CREDENTIAL_MANAGER
            hasOidc -> DownAuthExecutionPath.NATIVE_OIDC
            config.allowLegacyFallback -> DownAuthExecutionPath.LEGACY_FALLBACK
            else -> DownAuthExecutionPath.BLOCKED_NO_GMS
        }

        if (!hasGms) {
            steps += NextStep(
                id = "auth-no-gms",
                severity = if (hasOidc || config.allowLegacyFallback) NextStepSeverity.WARN else NextStepSeverity.ACTION,
                title = "Google Play Services unavailable for Credential Manager",
                detail = when {
                    hasOidc -> "Routing authentication to native OIDC because Play Services is unavailable."
                    config.allowLegacyFallback -> "Legacy fallback enabled; using non-GMS authentication path."
                    else -> "Enable allowLegacyFallback or configure native OIDC to support non-GMS devices."
                }
            )
        }

        if (!report.features.hasBiometric && declaration.enablePasskeys) {
            steps += NextStep(
                id = "auth-passkey-no-biometric",
                severity = NextStepSeverity.INFO,
                title = "No strong biometric enrolled",
                detail = "Credential Manager will fall back to device PIN/pattern/password for passkey verification."
            )
        }

        return DownAuthExecutionPlan(
            primaryPath = primaryPath,
            allowPasskeys = hasGms && declaration.enablePasskeys,
            allowPasswords = hasGms && declaration.enablePasswordManager,
            allowGoogleId = hasGms && wantsGoogle,
            allowRestoreCredentials = hasGms && declaration.enableRestoreCredentials,
            allowOidc = hasOidc,
            allowLegacyFallback = config.allowLegacyFallback,
            advisorySteps = steps
        )
    }

    fun adviseAuthFailure(error: DownAuthException): NextStep {
        return when (error.source) {
            DownAuthErrorSource.PLAY_INTEGRITY -> NextStep(
                id = "auth-integrity",
                severity = NextStepSeverity.ACTION,
                title = "Play Integrity verification failed",
                detail = "${error.message} (code=${error.code}). Verify Play Store installation or retry."
            )
            DownAuthErrorSource.FIREBASE -> NextStep(
                id = "auth-firebase",
                severity = NextStepSeverity.WARN,
                title = "Firebase authentication error",
                detail = "${error.message} (code=${error.code}). Retry or use an alternative sign-in method."
            )
            DownAuthErrorSource.GOOGLE_SIGN_IN -> NextStep(
                id = "auth-google",
                severity = NextStepSeverity.WARN,
                title = "Google Sign-In could not complete",
                detail = "${error.message} (code=${error.code}). Check OAuth Web Client ID or try another account."
            )
            DownAuthErrorSource.PASSKEY -> NextStep(
                id = "auth-passkey",
                severity = NextStepSeverity.WARN,
                title = "Passkey verification failed",
                detail = "${error.message} (code=${error.code}). Check Digital Asset Links or use Google Sign-In."
            )
            DownAuthErrorSource.OIDC -> NextStep(
                id = "auth-oidc",
                severity = NextStepSeverity.WARN,
                title = "OpenID Connect sign-in failed",
                detail = "${error.message} (code=${error.code}). Check issuer connectivity or retry."
            )
            DownAuthErrorSource.RESTORE_CREDENTIAL -> NextStep(
                id = "auth-restore",
                severity = NextStepSeverity.INFO,
                title = "Restore key unavailable",
                detail = "${error.message} (code=${error.code}). Continue with standard sign-in."
            )
            DownAuthErrorSource.BACKEND -> NextStep(
                id = "auth-backend",
                severity = NextStepSeverity.WARN,
                title = "Backend verification failed",
                detail = "${error.message} (code=${error.code}). Keep user signed out locally and retry."
            )
            DownAuthErrorSource.PASSWORD_MANAGER,
            DownAuthErrorSource.CREDENTIAL_MANAGER,
            DownAuthErrorSource.UNKNOWN -> NextStep(
                id = "auth-generic",
                severity = NextStepSeverity.WARN,
                title = "Authentication error",
                detail = "${error.message} (code=${error.code})."
            )
        }
    }
}

class DownAuthCrashGuard(
    private val advisor: NextStepAdvisor = NextStepAdvisor()
) {
    suspend fun <T> execute(
        config: DownAuthAdaptiveConfig,
        sourceHint: DownAuthErrorSource = DownAuthErrorSource.UNKNOWN,
        block: suspend () -> T
    ): Result<T> {
        return try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (!config.preventAuthCrash) {
                throw e
            }
            val (authError, nextStep) = classifyFailure(e, sourceHint)
            Result.failure(DownAdaptiveAuthInterceptedException(authError, nextStep))
        }
    }

    fun classifyFailure(
        error: Throwable,
        sourceHint: DownAuthErrorSource = DownAuthErrorSource.UNKNOWN
    ): Pair<DownAuthException, NextStep> {
        val authError = when (error) {
            is DownAuthException -> error
            else -> DownAuthException(
                source = detectErrorSource(error, sourceHint),
                code = error::class.java.simpleName.ifBlank { "AUTH_FAILURE" },
                message = error.message ?: "Authentication failed.",
                isRecoverable = true,
                cause = error
            )
        }
        return authError to advisor.adviseAuthFailure(authError)
    }

    private fun detectErrorSource(
        error: Throwable,
        fallback: DownAuthErrorSource
    ): DownAuthErrorSource {
        val className = error::class.java.name.lowercase()
        val message = error.message.orEmpty().lowercase()
        return when {
            "firebase" in className || "firebase" in message -> DownAuthErrorSource.FIREBASE
            "integrity" in className || "integrity" in message -> DownAuthErrorSource.PLAY_INTEGRITY
            "googleid" in className || "signin" in message -> DownAuthErrorSource.GOOGLE_SIGN_IN
            "restore" in className || "restore" in message -> DownAuthErrorSource.RESTORE_CREDENTIAL
            "publickey" in className || "passkey" in message -> DownAuthErrorSource.PASSKEY
            "credentials" in className -> DownAuthErrorSource.CREDENTIAL_MANAGER
            "oidc" in className || "oauth" in message -> DownAuthErrorSource.OIDC
            else -> fallback
        }
    }
}
