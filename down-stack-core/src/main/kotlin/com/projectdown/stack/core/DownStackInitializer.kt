package com.projectdown.stack.core

import android.content.Context
import androidx.startup.Initializer

/**
 * Aggregated Part 1 platform stack services initialized once at cold start
 * via Jetpack App Startup ([androidx.startup.Initializer]).
 */
class DownStackServices(
    val sdkPolicy: SdkPolicy,
    val storage: DownStorage,
    val permissions: PermissionBridge,
    val workScheduler: DownWorkScheduler,
    val network: DownNetworkClient,
    val platformServices: DownPlatformServices,
    val aiQuotaManager: AiQuotaManager
)

class DownStackInitializer : Initializer<DownStackServices> {
    override fun create(context: Context): DownStackServices {
        val appContext = context.applicationContext
        return DownStackServices(
            sdkPolicy = SdkPolicy(),
            storage = DownStorage(appContext),
            permissions = PermissionBridge(appContext),
            workScheduler = DownWorkScheduler(appContext),
            network = DownNetworkClient(appContext.cacheDir),
            platformServices = DownPlatformServices(appContext),
            aiQuotaManager = AiQuotaManager(appContext)
        )
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
