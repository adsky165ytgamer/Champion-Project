package com.healthindia360.app.ai

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.FirebaseApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppCheckInitTest {

    @Test
    fun `configureAppCheck persists launch intent debug token synchronously without crashing`() {
        resetAppCheckForTesting()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val firebaseApp = ensureFirebaseAppInitialized(context)
        assertNotNull(firebaseApp)

        val testSecret = "00000000-0000-0000-0000-000000000001"
        val launchIntent = Intent().putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", testSecret)

        configureAppCheck(context, launchIntent)
        // Idempotent second call must also remain safe
        configureAppCheck(context, null)

        val prefs = context.getSharedPreferences(
            "com.google.firebase.appcheck.debug.store.${firebaseApp!!.persistenceKey}",
            Context.MODE_PRIVATE
        )
        assertEquals(
            testSecret,
            prefs.getString("com.google.firebase.appcheck.debug.DEBUG_SECRET", null)
        )
    }

    @Test
    fun `firebase app package matches healthindia360 applicationId`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = ensureFirebaseAppInitialized(context) ?: FirebaseApp.getInstance()
        assertEquals("com.healthindia360.app", context.packageName)
        assertNotNull(app.options.applicationId)
        assertNotNull(app.options.projectId)
    }
}
