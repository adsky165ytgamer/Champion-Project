package com.projectdown.stack.optimizer

import android.content.Context
import androidx.profileinstaller.ProfileInstaller
import androidx.profileinstaller.ProfileVerifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class BaselineProfileStatus(
    val isCompiledWithProfile: Boolean,
    val hasProfileEnqueuedForCompilation: Boolean,
    val resultCode: Int
)

/**
 * Bridges Jetpack [ProfileInstaller] and [ProfileVerifier] so the runtime can
 * inspect ART AOT Baseline Profile compilation status on-device.
 */
class ProfileInstallerBridge(private val context: Context) {

    fun triggerBackgroundInstall() {
        ProfileInstaller.writeProfile(context)
    }

    suspend fun checkCompilationStatus(): BaselineProfileStatus = withContext(Dispatchers.IO) {
        val status = ProfileVerifier.getCompilationStatusAsync().get()
        BaselineProfileStatus(
            isCompiledWithProfile = status.isCompiledWithProfile,
            hasProfileEnqueuedForCompilation = status.hasProfileEnqueuedForCompilation(),
            resultCode = status.profileInstallResultCode
        )
    }
}
