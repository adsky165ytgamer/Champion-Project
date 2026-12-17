package com.projectdown.stack.core

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.credentials.CredentialManager
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.projectdown.stack.core.credentials.DownAuthPipeline
import com.projectdown.stack.core.credentials.DownCredentialClient
import com.projectdown.stack.core.credentials.DownCredentialManager
import com.projectdown.stack.core.credentials.DownOidcClient

data class PlayServicesStatus(
    val isAvailable: Boolean,
    val statusCode: Int,
    val isUserResolvable: Boolean
)

/**
 * Mediates Google Play Services availability checks, Project Down v3 unified CredentialManager
 * (passkeys/passwords/Google Sign-In/Restore Credentials), native OIDC, and Biometric hardware checks.
 */
class DownPlatformServices(private val context: Context) {

    val credentialManager: CredentialManager by lazy {
        CredentialManager.create(context)
    }

    val credentials: DownCredentialClient by lazy {
        DownCredentialManager(context, credentialManager)
    }

    val oidc: DownOidcClient by lazy {
        DownOidcClient()
    }

    val authPipeline: DownAuthPipeline by lazy {
        DownAuthPipeline(credentials, oidc)
    }

    fun checkPlayServices(): PlayServicesStatus {
        val api = GoogleApiAvailability.getInstance()
        val code = api.isGooglePlayServicesAvailable(context)
        return PlayServicesStatus(
            isAvailable = code == ConnectionResult.SUCCESS,
            statusCode = code,
            isUserResolvable = api.isUserResolvableError(code)
        )
    }

    fun isStrongBiometricAvailable(): Boolean {
        val manager = BiometricManager.from(context)
        return manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }
}
