package com.projectdown.stack.core

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.credentials.CredentialManager
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability

data class PlayServicesStatus(
    val isAvailable: Boolean,
    val statusCode: Int,
    val isUserResolvable: Boolean
)

/**
 * Mediates Google Play Services availability checks, CredentialManager (passkeys/passwords),
 * and Biometric hardware availability.
 */
class DownPlatformServices(private val context: Context) {

    val credentialManager: CredentialManager by lazy {
        CredentialManager.create(context)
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
