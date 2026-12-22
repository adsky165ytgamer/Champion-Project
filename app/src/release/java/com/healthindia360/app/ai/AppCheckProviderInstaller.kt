package com.healthindia360.app.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

private const val TAG = "AppCheckInit"

internal fun installVariantAppCheckProvider(
    context: Context,
    firebaseApp: FirebaseApp,
    intent: Intent?
) {
    FirebaseAppCheck.getInstance(firebaseApp).installAppCheckProviderFactory(
        PlayIntegrityAppCheckProviderFactory.getInstance()
    )
    Log.i(TAG, "PlayIntegrityAppCheckProviderFactory installed.")
}
