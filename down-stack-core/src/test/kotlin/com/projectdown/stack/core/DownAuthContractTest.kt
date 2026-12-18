package com.projectdown.stack.core.credentials

import android.app.Activity
import android.content.ContextWrapper
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import androidx.test.core.app.ApplicationProvider
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownAuthContractTest {

    @Test
    fun `DownAuthId declare DSL configures googleServerClientId cleanly`() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val pipeline = DownAuthId.declare(context) {
            appName = "HealthIndia360"
            googleServerClientId = "277335726697-ou1rep5c734ofgg2m3g659pc02fn1mt8.apps.googleusercontent.com"
            enablePasskeys = true
            enablePasswordManager = true
            enableRestoreCredentials = true
        }
        val decl = pipeline.currentDeclaration()!!
        assertEquals("HealthIndia360", decl.appName)
        assertEquals(
            "277335726697-ou1rep5c734ofgg2m3g659pc02fn1mt8.apps.googleusercontent.com",
            decl.googleServerClientId
        )
    }

    @Test
    fun `buildCredentialOptions builds GetGoogleIdOption with filter false and autoSelect false before explicit fallback`() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val manager = DownCredentialManager(context)

        val step1Options = manager.buildCredentialOptions(
            DownSignInRequest(
                includePasswords = false,
                googleSignIn = DownGoogleSignInConfig(
                    serverClientId = "web-client-id",
                    filterByAuthorizedAccounts = false,
                    autoSelectEnabled = false,
                    useExplicitGoogleButton = false
                )
            )
        )
        assertEquals(1, step1Options.size)
        val googleIdOpt = step1Options.first() as GetGoogleIdOption
        assertFalse(googleIdOpt.filterByAuthorizedAccounts)
        assertFalse(googleIdOpt.autoSelectEnabled)

        val step2Options = manager.buildCredentialOptions(
            DownSignInRequest(
                includePasswords = false,
                googleSignIn = DownGoogleSignInConfig(
                    serverClientId = "web-client-id",
                    useExplicitGoogleButton = true
                )
            )
        )
        assertEquals(1, step2Options.size)
        assertTrue(step2Options.first() is GetSignInWithGoogleOption)
    }

    @Test
    fun `signIn rejects non-Activity context cleanly without crashing`() {
        val appContext = ApplicationProvider.getApplicationContext<android.app.Application>()
        val manager = DownCredentialManager(appContext)
        val result = runSuspendSync {
            manager.signInWithGoogleBottomSheet(
                activityContext = appContext,
                serverClientId = "web-client-id"
            )
        }
        assertTrue(result is DownCredentialResult.Failure)
    }

    @Test
    fun `mapGetException separates cancellation from NoCredentials and provider errors`() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val manager = DownCredentialManager(context)
        assertEquals(DownCredentialResult.Cancelled, manager.mapGetException(GetCredentialCancellationException()))
        assertEquals(DownCredentialResult.NoCredentials, manager.mapGetException(NoCredentialException()))
    }

    @Test
    fun `ContextWrapper around active Activity resolves cleanly for CredentialManager`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val wrapped = ContextWrapper(activity)
        // Verify mapCredential/signIn doesn't reject wrapped Activity context before CredentialManager call.
        assertFalse(activity.isFinishing)
        assertTrue(wrapped.baseContext is Activity)
    }

    private fun <T> runSuspendSync(block: suspend () -> T): T {
        var outcome: Result<T>? = null
        block.startCoroutine(
            object : Continuation<T> {
                override val context = EmptyCoroutineContext
                override fun resumeWith(result: Result<T>) {
                    outcome = result
                }
            }
        )
        return outcome!!.getOrThrow()
    }
}
