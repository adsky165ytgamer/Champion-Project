package com.healthindia360.app

import android.content.Context
import androidx.startup.Initializer
import com.healthindia360.app.python.PythonBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Starts the Chaquopy Python interpreter on a background coroutine via Jetpack
 * App Startup, keeping Application.onCreate() off the main-thread critical path.
 *
 * The interpreter is NOT on the critical path: every bridge reports
 * [PythonBridge.isAvailable] == false until startup completes and falls back
 * to equivalent Kotlin logic, so the first Compose frame and splash handoff
 * happen immediately. Once Python is ready the bridges transparently use it.
 *
 * App Startup discovers this via the manifest <provider> for
 * InitializationProvider, so no manual call from Application is needed.
 */
class PythonInitializer : Initializer<Unit> {

    override fun create(context: Context) {
        // Fire-and-forget on Dispatchers.IO — Chaquopy's Python.start is heavy
        // (extracts/loads the embedded interpreter) and must not block the
        // main thread during cold start.
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            PythonBridge.init(context.applicationContext)
        }
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
