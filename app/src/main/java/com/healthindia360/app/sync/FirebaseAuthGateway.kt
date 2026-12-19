package com.healthindia360.app.sync

import android.content.Context
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/** Connects the existing Project Down Google credential to Firebase Authentication lazily. */
class FirebaseAuthGateway(
    private val appContext: Context? = null,
    private val authProvider: () -> FirebaseAuth = {
        FirebaseAuth.getInstance(FirebaseSyncTransport.ensureFirebaseApp(appContext))
    }
) {
    private val auth: FirebaseAuth?
        get() = runCatching { authProvider() }.getOrNull()

    val currentUser: FirebaseUser?
        get() = auth?.currentUser

    suspend fun signInWithGoogleIdToken(idToken: String?): Result<FirebaseUser> {
        return try {
            val firebaseAuth = authProvider()
            val token = idToken?.takeIf { it.isNotBlank() }
                ?: error("Google did not return an ID token for Firebase sign-in.")
            val credential = GoogleAuthProvider.getCredential(token, null)
            val result = firebaseAuth.signInWithCredential(credential).await()
            val user = result.user ?: error("Firebase sign-in completed without a Firebase user.")
            // Pre-warm the Firebase ID token before Firestore opens its gRPC channel.
            runCatching { user.getIdToken(false).await() }
            Log.d(TAG, "Firebase Google sign-in ready uid=${user.uid} email=${user.email}")
            Result.success(user)
        } catch (e: CancellationException) {
            throw e
        } catch (error: Throwable) {
            Log.e(TAG, "Firebase Google sign-in failed: ${error.message}", error)
            Result.failure(error)
        }
    }

    fun signOut() {
        Log.d(TAG, "Signing out Firebase user uid=${auth?.currentUser?.uid}")
        auth?.signOut()
    }

    private companion object {
        const val TAG = "FirebaseAuth"
    }
}
