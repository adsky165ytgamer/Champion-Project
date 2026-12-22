package com.healthindia360.app.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.healthindia360.app.BuildConfig
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "AppCheckInit"

private val appCheckLock = Any()
private val appCheckInstalled = AtomicBoolean(false)

/**
 * Ensures default [FirebaseApp] is initialized without throwing when Firebase config
 * is absent (for example, in isolated unit tests).
 */
fun ensureFirebaseAppInitialized(context: Context): FirebaseApp? {
    return try {
        val appContext = context.applicationContext ?: context
        FirebaseApp.getApps(appContext).firstOrNull()
            ?: FirebaseApp.initializeApp(appContext)
    } catch (t: Throwable) {
        Log.w(TAG, "FirebaseApp initialization skipped/failed; continuing offline-first.", t)
        null
    }
}

/**
 * Configures Firebase App Check once before Compose UI, ViewModels, or Firebase SDK calls run.
 *
 * - Debug builds (`BuildConfig.DEBUG`) install `DebugAppCheckProviderFactory` (via `src/debug`)
 *   and persist any launch-intent `FIREBASE_APPCHECK_DEBUG_TOKEN` synchronously via `commit()`.
 * - Release builds install `PlayIntegrityAppCheckProviderFactory` (via `src/release`).
 * - Failures never crash startup or block offline local-first features.
 */
fun configureAppCheck(context: Context, intent: Intent? = null) {
    if (appCheckInstalled.get()) return
    synchronized(appCheckLock) {
        if (appCheckInstalled.get()) return
        try {
            val appContext = context.applicationContext ?: context
            val firebaseApp = ensureFirebaseAppInitialized(appContext)
            if (firebaseApp == null) {
                Log.w(TAG, "FirebaseApp unavailable; skipping App Check provider installation.")
                return
            }

            installVariantAppCheckProvider(appContext, firebaseApp, intent)
            appCheckInstalled.set(true)

            // Non-blocking token diagnostic check so attestation rejections surface clearly
            // in Logcat without blocking startup or local-first features.
            runCatching {
                FirebaseAppCheck.getInstance(firebaseApp)
                    .getAppCheckToken(false)
                    .addOnFailureListener { error ->
                        val guidance = if (BuildConfig.DEBUG) {
                            "Register the App Check debug token from Logcat under Firebase Console > App Check."
                        } else {
                            "Verify the release SHA-256 certificate in Firebase Console and Play Integrity API status; " +
                                "sideloaded APKs outside Google Play may fail Play Integrity attestation."
                        }
                        Log.w(
                            TAG,
                            "Firebase App Check token fetch failed (${error.message}). " +
                                "Offline/local features stay active. $guidance",
                            error
                        )
                    }
            }.onFailure { error ->
                Log.w(TAG, "Unable to attach App Check diagnostic token check.", error)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Firebase App Check setup failed; continuing with local-first features.", t)
        }
    }
}

/**
 * Idempotent guard for lazy background Firebase consumers (FCM service, sync transport,
 * auth gateway, Remote Config) when started before [MainActivity].
 */
fun ensureAppCheckConfigured(context: Context) {
    if (!appCheckInstalled.get()) {
        configureAppCheck(context, null)
    }
}

internal fun resetAppCheckForTesting() {
    synchronized(appCheckLock) {
        appCheckInstalled.set(false)
    }
}
