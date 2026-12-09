package com.healthindia360.app

import android.app.Application
import android.content.ComponentCallbacks2
import com.projectdown.stack.adaptive.DeviceProfileEngine
import com.projectdown.stack.adaptive.NextStep
import com.projectdown.stack.adaptive.NextStepAdvisor
import com.projectdown.stack.adaptive.PreflightReport
import com.projectdown.stack.adaptive.PreflightSystemScanner
import com.projectdown.stack.ai.DownAiPipeline
import com.projectdown.stack.ai.DownSharedAiPool
import com.projectdown.stack.optimizer.DownOptimizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class HealthIndia360App : Application() {

    lateinit var downOptimizer: DownOptimizer
        private set

    @Volatile
    private var aiPoolInitialized = false

    val downSharedAiPool: DownSharedAiPool by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        DownSharedAiPool(applicationContext, downOptimizer).also {
            aiPoolInitialized = true
        }
    }

    val downAiPipeline: DownAiPipeline by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        DownAiPipeline(downSharedAiPool)
    }

    private val _preflightReport = MutableStateFlow<PreflightReport?>(null)
    val preflightReport: StateFlow<PreflightReport?> = _preflightReport.asStateFlow()

    private val _nextSteps = MutableStateFlow<List<NextStep>>(emptyList())
    val nextSteps: StateFlow<List<NextStep>> = _nextSteps.asStateFlow()

    fun evictIdleAiAssets() {
        if (aiPoolInitialized) {
            downSharedAiPool.evictUnused()
        }
    }

    override fun onCreate() {
        super.onCreate()
        downOptimizer = DownOptimizer(this)
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            runCatching {
                val report = PreflightSystemScanner(applicationContext).scan()
                _preflightReport.value = report
                val decision = DeviceProfileEngine().classifyAndTune(report, downOptimizer)
                downOptimizer.pressureMonitor.reportThermalStatus(report.telemetry.thermalStatus)
                val profileStatus = runCatching { downOptimizer.profileBridge.checkCompilationStatus() }.getOrNull()
                _nextSteps.value = NextStepAdvisor().advise(report, decision, profileStatus)
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::downOptimizer.isInitialized) {
            downOptimizer.pressureMonitor.reportMemoryTrim(level)
        }
        if (aiPoolInitialized && level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            downSharedAiPool.evictUnused()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (::downOptimizer.isInitialized) {
            @Suppress("DEPRECATION")
            downOptimizer.pressureMonitor.reportMemoryTrim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        }
        if (aiPoolInitialized) {
            downSharedAiPool.evictUnused()
        }
    }
}
