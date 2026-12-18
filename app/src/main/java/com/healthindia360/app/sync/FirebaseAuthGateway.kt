package com.healthindia360.app.sync

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.tasks.await

/** Connects the existing Project Down Google credential to Firebase Authentication. */
class FirebaseAuthGateway(
    private val authProvider: () -> FirebaseAuth = { FirebaseAuth.getInstance() }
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
            Result.success(result.user ?: error("Firebase sign-in completed without a Firebase user."))
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    fun signOut() {
        auth?.signOut()
    }
}
