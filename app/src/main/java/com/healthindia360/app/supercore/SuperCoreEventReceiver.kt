package com.healthindia360.app.supercore

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

data class SuperCoreSyncEvent(
    val action: String,
    val payloadVersion: String,
    val targetPackage: String?,
    val eventType: String,
    val routeKey: String?,
    val entityId: String?,
    val receivedAtMillis: Long = System.currentTimeMillis()
)

object SuperCoreSyncBus {
    private val _events = MutableSharedFlow<SuperCoreSyncEvent>(
        replay = 0,
        extraBufferCapacity = 32
    )
    val events: SharedFlow<SuperCoreSyncEvent> = _events.asSharedFlow()

    fun emit(event: SuperCoreSyncEvent): Boolean = _events.tryEmit(event)
}

/**
 * Receives structured sync/hook events from the trusted SuperCore broker (`com.supercore.app`).
 * Verifies action, sender package (`sentFromPackage` on Android 14+/API 34+), SuperCore signing
 * certificate trust, payload version, and target package before emitting to [SuperCoreSyncBus].
 */
class SuperCoreEventReceiver : BroadcastReceiver() {

    internal var trustChecker: (Context) -> Boolean = {
        SuperCoreTrustGuard.isTrustedSuperCoreInstalled(it)
    }

    internal var sentFromPackageResolver: (SuperCoreEventReceiver) -> String? = { receiver ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            receiver.sentFromPackage
        } else {
            null
        }
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        if (intent.action != SuperCoreContract.ACTION_FCM_EVENT) {
            Log.d(TAG, "Ignoring unsupported action=${intent.action}")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val sender = sentFromPackageResolver(this)
            if (sender != SuperCoreContract.SUPERCORE_PACKAGE) {
                Log.w(TAG, "Rejecting ACTION_FCM_EVENT from unexpected sender=$sender")
                return
            }
        }

        if (!trustChecker(context)) {
            Log.w(TAG, "Rejecting ACTION_FCM_EVENT because SuperCore failed trust guard.")
            return
        }

        val payloadVersion = intent.getStringExtra(SuperCoreFcmContract.EXTRA_PAYLOAD_VERSION)
        if (payloadVersion != SuperCoreContract.PAYLOAD_VERSION) {
            Log.w(TAG, "Rejecting ACTION_FCM_EVENT with unsupported payload_version=$payloadVersion")
            return
        }

        val targetPackage = intent.getStringExtra(SuperCoreFcmContract.EXTRA_TARGET_PACKAGE)
        if (!targetPackage.isNullOrBlank() && targetPackage != context.packageName) {
            Log.w(TAG, "Rejecting ACTION_FCM_EVENT addressed to target_package=$targetPackage")
            return
        }

        val eventType = intent.getStringExtra(SuperCoreFcmContract.EXTRA_EVENT_TYPE)
            ?.takeIf { it.isNotBlank() }
            ?: "sync"
        val routeKey = intent.getStringExtra(SuperCoreFcmContract.EXTRA_ROUTE_KEY)
            ?.takeIf { it.isNotBlank() }
        val entityId = intent.getStringExtra(SuperCoreFcmContract.EXTRA_ENTITY_ID)
            ?.takeIf { it.isNotBlank() }

        SuperCoreSyncBus.emit(
            SuperCoreSyncEvent(
                action = intent.action ?: SuperCoreContract.ACTION_FCM_EVENT,
                payloadVersion = payloadVersion,
                targetPackage = targetPackage,
                eventType = eventType,
                routeKey = routeKey,
                entityId = entityId
            )
        )
    }

    private companion object {
        const val TAG = "SuperCoreEventReceiver"
    }
}
