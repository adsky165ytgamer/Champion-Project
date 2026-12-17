package com.projectdown.stack.core.credentials

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CreateRestoreCredentialRequest
import androidx.credentials.CreateRestoreCredentialResponse
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialOption
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPasswordOption
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.GetRestoreCredentialOption
import androidx.credentials.PasswordCredential
import androidx.credentials.PublicKeyCredential
import androidx.credentials.RestoreCredential
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialInterruptedException
import androidx.credentials.exceptions.CreateCredentialNoCreateOptionException
import androidx.credentials.exceptions.CreateCredentialUnsupportedException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.exceptions.restorecredential.E2eeUnavailableException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import java.io.File
import kotlinx.coroutines.CancellationException

interface DownCredentialClient {
    suspend fun signIn(activityContext: Context, request: DownSignInRequest): DownCredentialResult

    suspend fun signInWithGoogleBottomSheet(
        activityContext: Context,
        serverClientId: String,
        nonce: String? = null,
        autoSelectEnabled: Boolean = true
    ): DownCredentialResult

    suspend fun createPasskey(
        activityContext: Context,
        registrationRequestJson: String,
        preferImmediatelyAvailableCredentials: Boolean = false
    ): DownCreateCredentialResult

    suspend fun savePassword(
        activityContext: Context,
        username: String,
        password: String
    ): DownCreateCredentialResult

    suspend fun createRestoreKey(creationRequestJson: String): DownCreateCredentialResult

    suspend fun restoreSession(retrievalRequestJson: String): DownCredentialResult

    fun hasLocalRestoreSyncMarker(): Boolean

    fun clearLocalRestoreSyncMarker()

    suspend fun signOut(includeRestoreKey: Boolean = true): Result<Unit>
}

class DownCredentialManager(
    private val context: Context,
    private val credentialManager: CredentialManager = CredentialManager.create(context)
) : DownCredentialClient {

    private val syncMarkerFile: File
        get() = File(context.noBackupFilesDir, RESTORE_SYNC_MARKER_FILENAME)

    override suspend fun signIn(
        activityContext: Context,
        request: DownSignInRequest
    ): DownCredentialResult {
        val options = buildCredentialOptions(request)
        if (options.isEmpty()) {
            return DownCredentialResult.Failure(
                code = DownCredentialErrorCode.UNKNOWN,
                message = "At least one credential option (passkey, password, or Google Sign-In) must be enabled."
            )
        }

        val getRequest = GetCredentialRequest.Builder()
            .apply { options.forEach(::addCredentialOption) }
            .setPreferImmediatelyAvailableCredentials(request.preferImmediatelyAvailableCredentials)
            .build()

        return try {
            val response = credentialManager.getCredential(activityContext, getRequest)
            mapCredential(response.credential)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            mapGetException(e)
        }
    }

    override suspend fun signInWithGoogleBottomSheet(
        activityContext: Context,
        serverClientId: String,
        nonce: String?,
        autoSelectEnabled: Boolean
    ): DownCredentialResult {
        // Project Down's documented two-step flow: allow silent/authorized
        // accounts first, then allow every Google account for first-time auth.
        val authorizedResult = signIn(
            activityContext = activityContext,
            request = DownSignInRequest(
                includePasswords = false,
                preferImmediatelyAvailableCredentials = false,
                googleSignIn = DownGoogleSignInConfig(
                    serverClientId = serverClientId,
                    filterByAuthorizedAccounts = true,
                    autoSelectEnabled = autoSelectEnabled,
                    nonce = nonce
                )
            )
        )

        if (authorizedResult !is DownCredentialResult.NoCredentials) {
            return authorizedResult
        }

        val allAccountsResult = signIn(
            activityContext = activityContext,
            request = DownSignInRequest(
                includePasswords = false,
                preferImmediatelyAvailableCredentials = false,
                googleSignIn = DownGoogleSignInConfig(
                    serverClientId = serverClientId,
                    filterByAuthorizedAccounts = false,
                    autoSelectEnabled = false,
                    nonce = nonce
                )
            )
        )

        if (allAccountsResult !is DownCredentialResult.NoCredentials) {
            return allAccountsResult
        }

        // Some Android Credential Manager/provider combinations still return
        // NoCredentialException for GetGoogleIdOption when the user has never
        // authorized the app. Fall back to the explicit native Google button,
        // which is designed to start first-time Google sign-in.
        return signIn(
            activityContext = activityContext,
            request = DownSignInRequest(
                includePasswords = false,
                preferImmediatelyAvailableCredentials = false,
                googleSignIn = DownGoogleSignInConfig(
                    serverClientId = serverClientId,
                    filterByAuthorizedAccounts = false,
                    autoSelectEnabled = false,
                    nonce = nonce,
                    useExplicitGoogleButton = true
                )
            )
        )
    }

    override suspend fun createPasskey(
        activityContext: Context,
        registrationRequestJson: String,
        preferImmediatelyAvailableCredentials: Boolean
    ): DownCreateCredentialResult {
        return try {
            val request = CreatePublicKeyCredentialRequest(
                requestJson = registrationRequestJson,
                preferImmediatelyAvailableCredentials = preferImmediatelyAvailableCredentials
            )
            val response = credentialManager.createCredential(activityContext, request)
            val publicKeyResponse = response as? CreatePublicKeyCredentialResponse
            if (publicKeyResponse != null) {
                DownCreateCredentialResult.PasskeyCreated(publicKeyResponse.registrationResponseJson)
            } else {
                DownCreateCredentialResult.Failure(
                    code = DownCredentialErrorCode.UNKNOWN,
                    message = "Unexpected response type from passkey creation: ${response::class.java.simpleName}"
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            mapCreateException(e)
        }
    }

    override suspend fun savePassword(
        activityContext: Context,
        username: String,
        password: String
    ): DownCreateCredentialResult {
        return try {
            val request = CreatePasswordRequest(id = username, password = password)
            credentialManager.createCredential(activityContext, request)
            DownCreateCredentialResult.PasswordSaved
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            mapCreateException(e)
        }
    }

    override suspend fun createRestoreKey(creationRequestJson: String): DownCreateCredentialResult {
        return try {
            val cloudRequest = CreateRestoreCredentialRequest(
                requestJson = creationRequestJson,
                isCloudBackupEnabled = true
            )
            val response = credentialManager.createCredential(context, cloudRequest)
            val restoreResponse = response as? CreateRestoreCredentialResponse
                ?: return DownCreateCredentialResult.Failure(
                    code = DownCredentialErrorCode.UNKNOWN,
                    message = "Unexpected response type from restore key creation: ${response::class.java.simpleName}"
                )
            markLocalRestoreSynced()
            DownCreateCredentialResult.RestoreKeyCreated(
                responseJson = restoreResponse.responseJson,
                cloudBackupEnabled = true
            )
        } catch (e: E2eeUnavailableException) {
            try {
                val localD2dRequest = CreateRestoreCredentialRequest(
                    requestJson = creationRequestJson,
                    isCloudBackupEnabled = false
                )
                val response = credentialManager.createCredential(context, localD2dRequest)
                val restoreResponse = response as? CreateRestoreCredentialResponse
                    ?: return DownCreateCredentialResult.Failure(
                        code = DownCredentialErrorCode.UNKNOWN,
                        message = "Unexpected response type from local restore key creation: ${response::class.java.simpleName}"
                    )
                markLocalRestoreSynced()
                DownCreateCredentialResult.RestoreKeyCreated(
                    responseJson = restoreResponse.responseJson,
                    cloudBackupEnabled = false
                )
            } catch (fallbackError: CancellationException) {
                throw fallbackError
            } catch (fallbackError: Throwable) {
                mapCreateException(fallbackError)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            mapCreateException(e)
        }
    }

    override suspend fun restoreSession(retrievalRequestJson: String): DownCredentialResult {
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetRestoreCredentialOption(retrievalRequestJson))
            .build()

        return try {
            val response = credentialManager.getCredential(context, request)
            mapCredential(response.credential)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            mapGetException(e)
        }
    }

    override fun hasLocalRestoreSyncMarker(): Boolean = syncMarkerFile.exists()

    override fun clearLocalRestoreSyncMarker() {
        if (syncMarkerFile.exists()) {
            syncMarkerFile.delete()
        }
    }

    override suspend fun signOut(includeRestoreKey: Boolean): Result<Unit> {
        return try {
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
            if (includeRestoreKey) {
                credentialManager.clearCredentialState(
                    ClearCredentialStateRequest(
                        ClearCredentialStateRequest.TYPE_CLEAR_RESTORE_CREDENTIAL
                    )
                )
                clearLocalRestoreSyncMarker()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ClearCredentialException) {
            Result.failure(e)
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    internal fun buildCredentialOptions(request: DownSignInRequest): List<CredentialOption> {
        val options = mutableListOf<CredentialOption>()

        request.publicKeyRequestJson?.takeIf { it.isNotBlank() }?.let { json ->
            options += GetPublicKeyCredentialOption(requestJson = json)
        }

        if (request.includePasswords) {
            options += GetPasswordOption()
        }

        request.googleSignIn?.let { google ->
            options += if (google.useExplicitGoogleButton) {
                GetSignInWithGoogleOption.Builder(google.serverClientId)
                    .apply { google.nonce?.let(::setNonce) }
                    .build()
            } else {
                GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(google.filterByAuthorizedAccounts)
                    .setServerClientId(google.serverClientId)
                    .setAutoSelectEnabled(google.autoSelectEnabled)
                    .apply { google.nonce?.let(::setNonce) }
                    .build()
            }
        }

        return options
    }

    internal fun markLocalRestoreSynced() {
        syncMarkerFile.parentFile?.mkdirs()
        syncMarkerFile.writeText(System.currentTimeMillis().toString())
    }

    internal fun mapCredential(credential: Credential): DownCredentialResult {
        return when (credential) {
            is PublicKeyCredential -> DownCredentialResult.Success.Passkey(
                authenticationResponseJson = credential.authenticationResponseJson
            )

            is PasswordCredential -> DownCredentialResult.Success.Password(
                id = credential.id,
                password = credential.password
            )

            is RestoreCredential -> DownCredentialResult.Success.RestoreKey(
                authenticationResponseJson = credential.authenticationResponseJson
            )

            is CustomCredential -> {
                if (credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    try {
                        val googleId = GoogleIdTokenCredential.createFrom(credential.data)
                        DownCredentialResult.Success.GoogleId(
                            uniqueId = googleId.uniqueId,
                            email = googleId.email,
                            idToken = googleId.idToken,
                            displayName = googleId.displayName,
                            givenName = googleId.givenName,
                            familyName = googleId.familyName,
                            profilePictureUri = googleId.profilePictureUri
                        )
                    } catch (e: GoogleIdTokenParsingException) {
                        DownCredentialResult.Failure(
                            code = DownCredentialErrorCode.GOOGLE_ID_PARSE_ERROR,
                            message = e.message ?: "Failed to parse Google ID token credential.",
                            cause = e
                        )
                    } catch (e: IllegalArgumentException) {
                        DownCredentialResult.Failure(
                            code = DownCredentialErrorCode.GOOGLE_ID_PARSE_ERROR,
                            message = e.message ?: "Malformed Google ID token credential.",
                            cause = e
                        )
                    } catch (e: NullPointerException) {
                        DownCredentialResult.Failure(
                            code = DownCredentialErrorCode.GOOGLE_ID_PARSE_ERROR,
                            message = e.message ?: "Missing required Google ID token fields.",
                            cause = e
                        )
                    }
                } else {
                    DownCredentialResult.Success.Custom(type = credential.type)
                }
            }

            else -> DownCredentialResult.Success.Custom(type = credential.type)
        }
    }

    internal fun mapGetException(e: Throwable): DownCredentialResult {
        return when (e) {
            is GetCredentialCancellationException -> DownCredentialResult.Cancelled
            is NoCredentialException -> DownCredentialResult.NoCredentials
            is GetCredentialUnsupportedException -> DownCredentialResult.Failure(
                code = DownCredentialErrorCode.UNSUPPORTED,
                message = e.message ?: "Credential Manager is unsupported on this device.",
                cause = e
            )
            is GetCredentialInterruptedException -> DownCredentialResult.Failure(
                code = DownCredentialErrorCode.INTERRUPTED,
                message = e.message ?: "Credential retrieval was interrupted.",
                cause = e
            )
            is GetCredentialException -> DownCredentialResult.Failure(
                code = DownCredentialErrorCode.UNKNOWN,
                message = e.message ?: "Credential retrieval failed.",
                cause = e
            )
            else -> DownCredentialResult.Failure(
                code = DownCredentialErrorCode.UNKNOWN,
                message = e.message ?: "Unexpected credential retrieval error.",
                cause = e
            )
        }
    }

    internal fun mapCreateException(e: Throwable): DownCreateCredentialResult {
        return when (e) {
            is CreateCredentialCancellationException -> DownCreateCredentialResult.Cancelled
            is CreateCredentialNoCreateOptionException -> DownCreateCredentialResult.NoCreateOptions
            is CreateCredentialUnsupportedException -> DownCreateCredentialResult.Failure(
                code = DownCredentialErrorCode.UNSUPPORTED,
                message = e.message ?: "Credential creation is unsupported on this device.",
                cause = e
            )
            is CreateCredentialInterruptedException -> DownCreateCredentialResult.Failure(
                code = DownCredentialErrorCode.INTERRUPTED,
                message = e.message ?: "Credential creation was interrupted.",
                cause = e
            )
            is CreateCredentialException -> DownCreateCredentialResult.Failure(
                code = DownCredentialErrorCode.UNKNOWN,
                message = e.message ?: "Credential creation failed.",
                cause = e
            )
            else -> DownCreateCredentialResult.Failure(
                code = DownCredentialErrorCode.UNKNOWN,
                message = e.message ?: "Unexpected credential creation error.",
                cause = e
            )
        }
    }

    private companion object {
        const val RESTORE_SYNC_MARKER_FILENAME = "down_has_synced_restore_credential"
    }
}
