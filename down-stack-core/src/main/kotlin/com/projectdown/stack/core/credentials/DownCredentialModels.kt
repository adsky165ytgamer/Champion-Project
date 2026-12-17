package com.projectdown.stack.core.credentials

import android.net.Uri

data class DownGoogleSignInConfig(
    val serverClientId: String,
    val filterByAuthorizedAccounts: Boolean = false,
    val autoSelectEnabled: Boolean = false,
    val nonce: String? = null,
    val useExplicitGoogleButton: Boolean = false
)

data class DownSignInRequest(
    val publicKeyRequestJson: String? = null,
    val includePasswords: Boolean = true,
    val googleSignIn: DownGoogleSignInConfig? = null,
    val preferImmediatelyAvailableCredentials: Boolean = false
)

enum class DownCredentialErrorCode {
    CANCELLED,
    NO_CREDENTIALS,
    NO_CREATE_OPTIONS,
    UNSUPPORTED,
    INTERRUPTED,
    GOOGLE_ID_PARSE_ERROR,
    UNKNOWN
}

sealed interface DownCredentialResult {
    sealed interface Success : DownCredentialResult {
        data class Passkey(val authenticationResponseJson: String) : Success
        data class Password(val id: String, val password: String) : Success
        data class GoogleId(
            val uniqueId: String,
            val email: String?,
            val idToken: String,
            val displayName: String?,
            val givenName: String?,
            val familyName: String?,
            val profilePictureUri: Uri?
        ) : Success

        data class RestoreKey(val authenticationResponseJson: String) : Success
        data class Custom(val type: String) : Success
    }

    data object Cancelled : DownCredentialResult
    data object NoCredentials : DownCredentialResult
    data class Failure(
        val code: DownCredentialErrorCode,
        val message: String,
        val cause: Throwable? = null
    ) : DownCredentialResult
}

sealed interface DownCreateCredentialResult {
    data class PasskeyCreated(val registrationResponseJson: String) : DownCreateCredentialResult
    data object PasswordSaved : DownCreateCredentialResult
    data class RestoreKeyCreated(
        val responseJson: String,
        val cloudBackupEnabled: Boolean
    ) : DownCreateCredentialResult

    data object Cancelled : DownCreateCredentialResult
    data object NoCreateOptions : DownCreateCredentialResult
    data class Failure(
        val code: DownCredentialErrorCode,
        val message: String,
        val cause: Throwable? = null
    ) : DownCreateCredentialResult
}
