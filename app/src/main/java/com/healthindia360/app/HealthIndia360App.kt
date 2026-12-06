package com.healthindia360.app

import android.app.Application
import com.projectdown.stack.adaptive.DeviceProfileEngine
import com.projectdown.stack.adaptive.PreflightSystemScanner
import com.projectdown.stack.optimizer.DownOptimizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application entry point.
 *
 * Deliberately lean: the heavy Chaquopy Python interpreter startup is NOT done
 * here on the main thread. It is delegated to [PythonInitializer] via Jetpack
 * App Startup, which launches it on a background coroutine so the process reaches
 * its first Compose frame (and the splash screen handoff) as fast as possible.
 *
 * Python is not on the critical path: every bridge falls back to equivalent
 * Kotlin logic until the interpreter is ready, so the UI is fully functional
 * immediately and simply gains Python-computed values once it finishes loading.
 */
class HealthIndia360App : Application() {
    lateinit var downOptimizer: DownOptimizer
        private set

    override fun onCreate() {
        super.onCreate()
        downOptimizer = DownOptimizer(this)
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            runCatching {
                val report = PreflightSystemScanner(applicationContext).scan()
                DeviceProfileEngine().classifyAndTune(report, downOptimizer)
            }
        }
    }
}
