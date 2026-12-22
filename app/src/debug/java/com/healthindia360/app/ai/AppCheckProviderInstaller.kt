package com.healthindia360.app.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"

internal fun installVariantAppCheckProvider(
    context: Context,
    firebaseApp: FirebaseApp,
    intent: Intent?
) {
    val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
    if (!debugToken.isNullOrBlank()) {
        val prefs = context.applicationContext.getSharedPreferences(
            "$DEBUG_STORE_PREFIX${firebaseApp.persistenceKey}",
            Context.MODE_PRIVATE
        )
        // Must use commit() synchronously so DebugAppCheckProviderFactory reads
        // the injected debug secret before initializing its internal token cache.
        prefs.edit()
            .putString(DEBUG_SECRET_KEY, debugToken)
            .commit()
        Log.d(TAG, "Persisted App Check debug secret from launch intent.")
    } else {
        Log.d(
            TAG,
            "No FIREBASE_APPCHECK_DEBUG_TOKEN extra in launch intent; " +
                "DebugAppCheckProviderFactory will emit or reuse the local debug secret."
        )
    }

    FirebaseAppCheck.getInstance(firebaseApp).installAppCheckProviderFactory(
        DebugAppCheckProviderFactory.getInstance()
    )
    Log.i(TAG, "DebugAppCheckProviderFactory installed.")
}
