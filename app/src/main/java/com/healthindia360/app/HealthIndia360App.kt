package com.healthindia360.app

import android.app.Application
import android.content.ComponentCallbacks2
import com.healthindia360.app.ai.configureAppCheck
import com.healthindia360.app.ai.ensureFirebaseAppInitialized
import com.healthindia360.app.data.HomeLayoutStore
import com.healthindia360.app.data.UiPreferences
import com.healthindia360.app.sdui.SduiRemoteConfigRepository
import com.healthindia360.app.sync.FirebaseAuthGateway
import com.healthindia360.app.sync.FirebaseSyncTransport
import com.healthindia360.app.sync.HealthSyncManager
import com.projectdown.stack.adaptive.DeviceProfileEngine
import com.projectdown.stack.adaptive.DownUiAuthFeedback
import com.projectdown.stack.adaptive.PreflightSystemScanner
import com.projectdown.stack.ai.DownAiPipeline
import com.projectdown.stack.ai.DownSharedAiPool
import com.projectdown.stack.core.credentials.DownAuthId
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
 * [downAiPool] and [downAiPipeline] are also lightweight holders: no `.task` model
 * or MediaPipe/JNI engine is loaded until an explicit inference call passes disk/RAM/thermal gates.
 */
class HealthIndia360App : Application() {
    lateinit var downOptimizer: DownOptimizer
        private set

    lateinit var downAiPool: DownSharedAiPool
        private set

    lateinit var downAiPipeline: DownAiPipeline
        private set

    lateinit var authFeedback: DownUiAuthFeedback
        private set

    val uiPreferences: UiPreferences by lazy {
        UiPreferences(this)
    }

    val homeLayoutStore: HomeLayoutStore by lazy {
        HomeLayoutStore(this)
    }

    val firebaseAuthGateway: FirebaseAuthGateway by lazy {
        FirebaseAuthGateway(appContext = this)
    }

    val sduiRepository: SduiRemoteConfigRepository by lazy {
        SduiRemoteConfigRepository(appContext = this)
    }

    val syncManager: HealthSyncManager by lazy {
        HealthSyncManager(
            context = this,
            transport = FirebaseSyncTransport(
                appContext = this,
                databaseId = getString(R.string.firestore_database_id)
            ),
            downOptimizer = if (::downOptimizer.isInitialized) downOptimizer else null
        )
    }

    override fun onCreate() {
        super.onCreate()
        ensureFirebaseAppInitialized(this)
        if (!BuildConfig.DEBUG) {
            // Release builds have no launch-intent debug token; install Play Integrity immediately
            // so background FCM/services also have App Check installed before any Firebase call.
            configureAppCheck(this, null)
        }
        downOptimizer = DownOptimizer(this)
        downAiPool = DownSharedAiPool(this, downOptimizer)
        downAiPipeline = DownAiPipeline(downAiPool)

        authFeedback = DownUiAuthFeedback()
        DownAuthId.declare(this) {
            appName = getString(R.string.app_name)
            googleServerClientId = getString(R.string.google_web_client_id)
            enablePasskeys = true
            enablePasswordManager = true
            enableRestoreCredentials = true
            backend = null
        }

        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            runCatching {
                val report = PreflightSystemScanner(applicationContext).scan()
                DeviceProfileEngine().classifyAndTune(report, downOptimizer)
                downOptimizer.pressureMonitor.reportThermalStatus(report.telemetry.thermalStatus)
            }
            runCatching {
                com.healthindia360.app.supercore.SuperCoreNotifyClient.declareAppChannels(applicationContext)
                com.healthindia360.app.supercore.SuperCoreNotifyClient.retireLegacyLocalChannels(applicationContext)
                com.healthindia360.app.supercore.SuperCoreNotifyClient.syncPermissionSnapshot(applicationContext)
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::downOptimizer.isInitialized) {
            downOptimizer.pressureMonitor.reportMemoryTrim(level)
            if (downOptimizer.pressureMonitor.state.value.shouldEvictIdleAssets) {
                downOptimizer.snapshotStreamer.teardown()
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (::downOptimizer.isInitialized) {
            @Suppress("DEPRECATION")
            downOptimizer.pressureMonitor.reportMemoryTrim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
            downOptimizer.snapshotStreamer.teardown()
        }
    }
}
