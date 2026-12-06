package com.projectdown.stack.adaptive

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.projectdown.stack.core.DownPlatformServices
import com.projectdown.stack.core.PlayServicesStatus

data class HardwareTelemetry(
    val apiLevel: Int,
    val isLowRamDevice: Boolean,
    val memoryClassMb: Int,
    val totalRamMb: Long,
    val cpuCores: Int,
    val thermalStatus: Int,
    val animatorDurationScale: Float,
    val supportedAbis: List<String>,
    val is64BitUserSpace: Boolean
)

data class SystemFeaturesReport(
    val hasVulkan: Boolean,
    val hasCamera: Boolean,
    val hasBiometric: Boolean,
    val hasNfc: Boolean,
    val hasBle: Boolean
)

data class ComponentPreflightRequirement(
    val componentId: String,
    val requiresPlayServices: Boolean = false,
    val requiredSystemFeatures: List<String> = emptyList()
)

data class PreflightReport(
    val telemetry: HardwareTelemetry,
    val features: SystemFeaturesReport,
    val playServices: PlayServicesStatus,
    val unsupportedComponents: Map<String, List<String>>
)

/**
 * Runs at startup to inspect Google Play Services, Android system features,
 * hardware telemetry, ABI user space, and registered component requirements.
 */
class PreflightSystemScanner(
    private val context: Context,
    private val platformServices: DownPlatformServices = DownPlatformServices(context)
) {

    fun scan(componentRequirements: List<ComponentPreflightRequirement> = emptyList()): PreflightReport {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val pm = context.packageManager
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager

        val animScale = runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f)
        }.getOrDefault(1.0f)

        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val is64Bit = abis.any { it == "arm64-v8a" || it == "x86_64" }

        val telemetry = HardwareTelemetry(
            apiLevel = Build.VERSION.SDK_INT,
            isLowRamDevice = am.isLowRamDevice,
            memoryClassMb = am.memoryClass,
            totalRamMb = memInfo.totalMem / (1024L * 1024L),
            cpuCores = Runtime.getRuntime().availableProcessors(),
            thermalStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                power?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
            } else {
                PowerManager.THERMAL_STATUS_NONE
            },
            animatorDurationScale = animScale,
            supportedAbis = abis,
            is64BitUserSpace = is64Bit
        )

        val features = SystemFeaturesReport(
            hasVulkan = pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL),
            hasCamera = pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY),
            hasBiometric = platformServices.isStrongBiometricAvailable(),
            hasNfc = pm.hasSystemFeature(PackageManager.FEATURE_NFC),
            hasBle = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
        )

        val playServices = platformServices.checkPlayServices()

        val unsupported = mutableMapOf<String, List<String>>()
        for (req in componentRequirements) {
            val missing = mutableListOf<String>()
            if (req.requiresPlayServices && !playServices.isAvailable) {
                missing += "Google Play Services unavailable (code=${playServices.statusCode})"
            }
            for (feature in req.requiredSystemFeatures) {
                if (!pm.hasSystemFeature(feature)) {
                    missing += "Missing system feature: $feature"
                }
            }
            if (missing.isNotEmpty()) {
                unsupported[req.componentId] = missing
            }
        }

        return PreflightReport(
            telemetry = telemetry,
            features = features,
            playServices = playServices,
            unsupportedComponents = unsupported
        )
    }
}
