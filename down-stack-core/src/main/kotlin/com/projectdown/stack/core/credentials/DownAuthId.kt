package com.projectdown.stack.core.credentials

import android.content.Context
import kotlinx.coroutines.CancellationException

enum class DownAuthErrorSource {
    CREDENTIAL_MANAGER,
    PASSKEY,
    PASSWORD_MANAGER,
    GOOGLE_SIGN_IN,
    RESTORE_CREDENTIAL,
    OIDC,
    FIREBASE,
    PLAY_INTEGRITY,
    BACKEND,
    UNKNOWN
}

class DownAuthException(
    val source: DownAuthErrorSource,
    val code: String,
    override val message: String,
    val isRecoverable: Boolean = true,
    override val cause: Throwable? = null
) : RuntimeException(message, cause)

@DslMarker
annotation class DownAuthDsl

@DownAuthDsl
class DownAuthDeclarationBuilder {
    var appName: String = ""
    var appSubtitle: String? = null
    var googleServerClientId: String? = null
    var enablePasskeys: Boolean = true
    var enablePasswordManager: Boolean = true
    var enableRestoreCredentials: Boolean = true
    var oidcConfig: DownOidcConfig? = null
    var backend: DownAuthBackend? = null

    fun build(): DownAuthDeclaration {
        require(appName.isNotBlank()) { "appName is required in DownAuthId.declare { ... }" }
        return DownAuthDeclaration(
            appName = appName,
            appSubtitle = appSubtitle,
            googleServerClientId = googleServerClientId,
            enablePasskeys = enablePasskeys,
            enablePasswordManager = enablePasswordManager,
            enableRestoreCredentials = enableRestoreCredentials,
            oidcConfig = oidcConfig,
            backend = backend
        )
    }
}

data class DownAuthDeclaration(
    val appName: String,
    val appSubtitle: String? = null,
    val googleServerClientId: String? = null,
    val enablePasskeys: Boolean = true,
    val enablePasswordManager: Boolean = true,
    val enableRestoreCredentials: Boolean = true,
    val oidcConfig: DownOidcConfig? = null,
    val backend: DownAuthBackend? = null
)

data class DownAuthSession(
    val userId: String,
    val displayName: String? = null,
    val email: String? = null,
    val provider: DownAuthErrorSource,
    val accessToken: String? = null,
    val idToken: String? = null,
    val rawCredential: DownCredentialResult.Success? = null,
    val restoredFromNewDevice: Boolean = false
)

interface DownAuthBackend {
    suspend fun fetchPasskeyChallenge(): Result<String> =
        Result.failure(UnsupportedOperationException("Passkey challenge fetch not implemented"))

    suspend fun verifyCredential(credential: DownCredentialResult.Success): Result<DownAuthSession>

    suspend fun verifyOidcTokens(tokens: DownOidcTokens): Result<DownAuthSession> =
        Result.success(
            DownAuthSession(
                userId = "oidc-user",
                provider = DownAuthErrorSource.OIDC,
                accessToken = tokens.accessToken,
                idToken = tokens.idToken
            )
        )

    suspend fun fetchRestoreRetrievalOptions(): Result<String> =
        Result.failure(UnsupportedOperationException("Restore retrieval options fetch not implemented"))
}

sealed interface DownAuthOutcome {
    data class Success(val session: DownAuthSession) : DownAuthOutcome
    data object Cancelled : DownAuthOutcome
    data object NoCredentials : DownAuthOutcome
    data class Error(val error: DownAuthException) : DownAuthOutcome
}

class DownAuthPipeline(
    private val credentialClient: DownCredentialClient,
    private val oidcClient: DownOidcClient = DownOidcClient()
) {
    @Volatile
    private var localDeclaration: DownAuthDeclaration? = null

    fun declare(config: DownAuthDeclaration) {
        localDeclaration = config
        DownAuthId.updateSharedDeclaration(config)
    }

    fun currentDeclaration(): DownAuthDeclaration? =
        localDeclaration ?: DownAuthId.sharedDeclaration()

    suspend fun signIn(
        activityContext: Context,
        requestOverride: DownSignInRequest? = null
    ): DownAuthOutcome {
        val config = currentDeclaration() ?: throw DownAuthException(
            source = DownAuthErrorSource.CREDENTIAL_MANAGER,
            code = "DOWN_AUTH_NOT_DECLARED",
            message = "DownAuthId.declare(...) must be called before signIn().",
            isRecoverable = false
        )

        val request = requestOverride ?: buildDefaultSignInRequest(config)
        return when (val result = credentialClient.signIn(activityContext, request)) {
            is DownCredentialResult.Success -> completeWithBackend(result, config.backend)
            DownCredentialResult.Cancelled -> DownAuthOutcome.Cancelled
            DownCredentialResult.NoCredentials -> DownAuthOutcome.NoCredentials
            is DownCredentialResult.Failure -> throw DownAuthException(
                source = inferSource(request, result.code),
                code = result.code.name,
                message = result.message,
                isRecoverable = result.code != DownCredentialErrorCode.UNSUPPORTED,
                cause = result.cause
            )
        }
    }

    suspend fun signInWithGoogle(
        activityContext: Context,
        nonce: String? = null,
        autoSelectEnabled: Boolean = false
    ): DownAuthOutcome {
        val config = currentDeclaration() ?: throw DownAuthException(
            source = DownAuthErrorSource.GOOGLE_SIGN_IN,
            code = "DOWN_AUTH_NOT_DECLARED",
            message = "DownAuthId.declare(...) must be called before signInWithGoogle().",
            isRecoverable = false
        )
        val serverClientId = config.googleServerClientId?.takeIf { it.isNotBlank() }
            ?: throw DownAuthException(
                source = DownAuthErrorSource.GOOGLE_SIGN_IN,
                code = "MISSING_GOOGLE_SERVER_CLIENT_ID",
                message = "googleServerClientId is required in DownAuthDeclaration for Google Sign-In.",
                isRecoverable = false
            )

        return when (
            val result = credentialClient.signInWithGoogleBottomSheet(
                activityContext = activityContext,
                serverClientId = serverClientId,
                nonce = nonce,
                autoSelectEnabled = autoSelectEnabled
            )
        ) {
            is DownCredentialResult.Success -> completeWithBackend(result, config.backend)
            DownCredentialResult.Cancelled -> DownAuthOutcome.Cancelled
            DownCredentialResult.NoCredentials -> DownAuthOutcome.NoCredentials
            is DownCredentialResult.Failure -> throw DownAuthException(
                source = DownAuthErrorSource.GOOGLE_SIGN_IN,
                code = result.code.name,
                message = result.message,
                isRecoverable = result.code != DownCredentialErrorCode.UNSUPPORTED,
                cause = result.cause
            )
        }
    }

    suspend fun startOidcPkce(): DownOidcPkceSession {
        val config = currentDeclaration()?.oidcConfig ?: throw DownAuthException(
            source = DownAuthErrorSource.OIDC,
            code = "MISSING_OIDC_CONFIG",
            message = "oidcConfig is required in DownAuthDeclaration for OIDC.",
            isRecoverable = false
        )
        val discovery = oidcClient.discover(config)
        return oidcClient.createPkceAuthorizationRequest(config, discovery)
    }

    suspend fun completeOidcPkce(
        authorizationCode: String,
        pkceSession: DownOidcPkceSession
    ): DownAuthOutcome {
        val decl = currentDeclaration() ?: throw DownAuthException(
            source = DownAuthErrorSource.OIDC,
            code = "DOWN_AUTH_NOT_DECLARED",
            message = "DownAuthId.declare(...) must be called before completeOidcPkce().",
            isRecoverable = false
        )
        val config = decl.oidcConfig ?: throw DownAuthException(
            source = DownAuthErrorSource.OIDC,
            code = "MISSING_OIDC_CONFIG",
            message = "oidcConfig is required in DownAuthDeclaration for OIDC.",
            isRecoverable = false
        )

        val discovery = oidcClient.discover(config)
        val tokens = oidcClient.exchangeCode(
            config = config,
            discovery = discovery,
            authorizationCode = authorizationCode,
            codeVerifier = pkceSession.codeVerifier
        )

        val backend = decl.backend
        return if (backend != null) {
            val verified = backend.verifyOidcTokens(tokens).getOrElse { err ->
                throw DownAuthException(
                    source = DownAuthErrorSource.BACKEND,
                    code = "BACKEND_OIDC_VERIFY_FAILED",
                    message = err.message ?: "Backend failed to verify OIDC tokens.",
                    cause = err
                )
            }
            DownAuthOutcome.Success(verified)
        } else {
            DownAuthOutcome.Success(
                DownAuthSession(
                    userId = "oidc-local",
                    provider = DownAuthErrorSource.OIDC,
                    accessToken = tokens.accessToken,
                    idToken = tokens.idToken
                )
            )
        }
    }

    suspend fun registerPasskey(
        activityContext: Context,
        registrationRequestJson: String,
        preferImmediatelyAvailableCredentials: Boolean = false
    ): DownCreateCredentialResult {
        return credentialClient.createPasskey(
            activityContext = activityContext,
            registrationRequestJson = registrationRequestJson,
            preferImmediatelyAvailableCredentials = preferImmediatelyAvailableCredentials
        )
    }

    suspend fun savePassword(
        activityContext: Context,
        username: String,
        password: String
    ): DownCreateCredentialResult {
        return credentialClient.savePassword(activityContext, username, password)
    }

    suspend fun createRestoreKey(creationRequestJson: String): DownCreateCredentialResult {
        return credentialClient.createRestoreKey(creationRequestJson)
    }

    suspend fun restoreSession(retrievalRequestJson: String? = null): DownAuthOutcome {
        val config = currentDeclaration()
        val json = retrievalRequestJson ?: config?.backend?.fetchRestoreRetrievalOptions()?.getOrElse { err ->
            throw DownAuthException(
                source = DownAuthErrorSource.RESTORE_CREDENTIAL,
                code = "RESTORE_OPTIONS_FAILED",
                message = err.message ?: "Failed to fetch restore credential options.",
                cause = err
            )
        } ?: throw DownAuthException(
            source = DownAuthErrorSource.RESTORE_CREDENTIAL,
            code = "MISSING_RESTORE_OPTIONS",
            message = "Provide retrievalRequestJson or implement DownAuthBackend.fetchRestoreRetrievalOptions().",
            isRecoverable = false
        )

        return when (val result = credentialClient.restoreSession(json)) {
            is DownCredentialResult.Success -> {
                val outcome = completeWithBackend(result, config?.backend)
                if (outcome is DownAuthOutcome.Success) {
                    DownAuthOutcome.Success(outcome.session.copy(restoredFromNewDevice = true))
                } else {
                    outcome
                }
            }
            DownCredentialResult.Cancelled -> DownAuthOutcome.Cancelled
            DownCredentialResult.NoCredentials -> DownAuthOutcome.NoCredentials
            is DownCredentialResult.Failure -> throw DownAuthException(
                source = DownAuthErrorSource.RESTORE_CREDENTIAL,
                code = result.code.name,
                message = result.message,
                cause = result.cause
            )
        }
    }

    suspend fun signOut(includeRestoreKey: Boolean = true): Result<Unit> {
        return credentialClient.signOut(includeRestoreKey)
    }

    private suspend fun buildDefaultSignInRequest(config: DownAuthDeclaration): DownSignInRequest {
        val passkeyChallenge = if (config.enablePasskeys && config.backend != null) {
            try {
                config.backend.fetchPasskeyChallenge().getOrNull()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }

        val googleConfig = config.googleServerClientId?.takeIf { it.isNotBlank() }?.let { clientId ->
            DownGoogleSignInConfig(
                serverClientId = clientId,
                filterByAuthorizedAccounts = false,
                autoSelectEnabled = false
            )
        }

        return DownSignInRequest(
            publicKeyRequestJson = passkeyChallenge,
            includePasswords = config.enablePasswordManager,
            googleSignIn = googleConfig
        )
    }

    private suspend fun completeWithBackend(
        credential: DownCredentialResult.Success,
        backend: DownAuthBackend?
    ): DownAuthOutcome {
        if (backend != null) {
            val session = backend.verifyCredential(credential).getOrElse { err ->
                throw DownAuthException(
                    source = DownAuthErrorSource.BACKEND,
                    code = "BACKEND_CREDENTIAL_VERIFY_FAILED",
                    message = err.message ?: "Backend verification failed.",
                    cause = err
                )
            }
            return DownAuthOutcome.Success(session.copy(rawCredential = credential))
        }

        return DownAuthOutcome.Success(
            when (credential) {
                is DownCredentialResult.Success.GoogleId -> DownAuthSession(
                    userId = credential.uniqueId,
                    displayName = credential.displayName,
                    email = credential.email,
                    provider = DownAuthErrorSource.GOOGLE_SIGN_IN,
                    idToken = credential.idToken,
                    rawCredential = credential
                )
                is DownCredentialResult.Success.Passkey -> DownAuthSession(
                    userId = "passkey-local",
                    provider = DownAuthErrorSource.PASSKEY,
                    rawCredential = credential
                )
                is DownCredentialResult.Success.Password -> DownAuthSession(
                    userId = credential.id,
                    email = credential.id,
                    provider = DownAuthErrorSource.PASSWORD_MANAGER,
                    rawCredential = credential
                )
                is DownCredentialResult.Success.RestoreKey -> DownAuthSession(
                    userId = "restore-local",
                    provider = DownAuthErrorSource.RESTORE_CREDENTIAL,
                    rawCredential = credential,
                    restoredFromNewDevice = true
                )
                is DownCredentialResult.Success.Custom -> DownAuthSession(
                    userId = credential.type,
                    provider = DownAuthErrorSource.CREDENTIAL_MANAGER,
                    rawCredential = credential
                )
            }
        )
    }

    private fun inferSource(
        request: DownSignInRequest,
        code: DownCredentialErrorCode
    ): DownAuthErrorSource {
        if (code == DownCredentialErrorCode.GOOGLE_ID_PARSE_ERROR) {
            return DownAuthErrorSource.GOOGLE_SIGN_IN
        }
        return when {
            request.googleSignIn != null && request.publicKeyRequestJson == null && !request.includePasswords ->
                DownAuthErrorSource.GOOGLE_SIGN_IN
            request.publicKeyRequestJson != null && request.googleSignIn == null && !request.includePasswords ->
                DownAuthErrorSource.PASSKEY
            else -> DownAuthErrorSource.CREDENTIAL_MANAGER
        }
    }
}

object DownAuthId {
    @Volatile
    private var pipeline: DownAuthPipeline? = null

    @Volatile
    private var sharedDecl: DownAuthDeclaration? = null

    internal fun updateSharedDeclaration(config: DownAuthDeclaration) {
        sharedDecl = config
    }

    internal fun sharedDeclaration(): DownAuthDeclaration? = sharedDecl

    inline fun declare(
        context: Context,
        credentialClient: DownCredentialClient = DownCredentialManager(context.applicationContext),
        oidcClient: DownOidcClient = DownOidcClient(),
        block: DownAuthDeclarationBuilder.() -> Unit
    ): DownAuthPipeline {
        val declaration = DownAuthDeclarationBuilder().apply(block).build()
        return declare(
            context = context,
            declaration = declaration,
            credentialClient = credentialClient,
            oidcClient = oidcClient
        )
    }

    fun declare(
        context: Context,
        declaration: DownAuthDeclaration,
        credentialClient: DownCredentialClient = DownCredentialManager(context.applicationContext),
        oidcClient: DownOidcClient = DownOidcClient()
    ): DownAuthPipeline {
        sharedDecl = declaration
        val instance = DownAuthPipeline(credentialClient, oidcClient).apply {
            declare(declaration)
        }
        pipeline = instance
        return instance
    }

    fun getOrNull(): DownAuthPipeline? = pipeline

    fun require(): DownAuthPipeline = pipeline ?: throw DownAuthException(
        source = DownAuthErrorSource.CREDENTIAL_MANAGER,
        code = "DOWN_AUTH_NOT_DECLARED",
        message = "DownAuthId.declare(...) must be called before accessing DownAuthId.",
        isRecoverable = false
    )
}
