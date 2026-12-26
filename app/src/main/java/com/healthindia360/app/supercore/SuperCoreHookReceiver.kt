package com.healthindia360.app.supercore

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

/**
 * Passive discovery hook (`ACTION_CLIENT_HOOK`) and verified SuperCore event receiver
 * (`ACTION_FCM_EVENT`, `ACTION_RELAY_FCM_DATA`) declared in `AndroidManifest.xml`.
 *
 * Verifies `sentFromPackage` (API 34+), pinned SuperCore signing certificate trust,
 * `extra_payload_version == "1"`, and target package before emitting parsed events onto
 * [SuperCoreSyncBus].
 */
class SuperCoreHookReceiver : BroadcastReceiver() {

    internal var trustChecker: (Context) -> Boolean = {
        SuperCoreTrustGuard.isSuperCoreTrusted(it)
    }

    internal var sentFromPackageResolver: (SuperCoreHookReceiver) -> String? = { receiver ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            receiver.sentFromPackage
        } else {
            null
        }
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            SuperCoreContract.ACTION_CLIENT_HOOK -> {
                Log.d(TAG, "Received SuperCore passive discovery hook.")
                return
            }
            SuperCoreContract.ACTION_FCM_EVENT,
            SuperCoreContract.ACTION_RELAY_FCM_DATA -> Unit
            else -> {
                Log.d(TAG, "Ignoring unsupported action=${intent.action}")
                return
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val sender = sentFromPackageResolver(this)
            if (sender != SuperCoreTrustGuard.SUPERCORE_PACKAGE) {
                Log.w(TAG, "Rejecting ${intent.action} from unexpected sender=$sender")
                return
            }
        }

        if (!trustChecker(context)) {
            Log.w(TAG, "Rejecting ${intent.action} because SuperCore failed trust guard.")
            return
        }

        processVerifiedFcmEvent(context, intent, TAG)
    }

    private companion object {
        const val TAG = "SuperCoreHookReceiver"
    }
}

internal fun processVerifiedFcmEvent(context: Context, intent: Intent, logTag: String): Boolean {
    val payloadVersion = intent.getStringExtra(SuperCoreFcmContract.EXTRA_PAYLOAD_VERSION)
    if (payloadVersion != SuperCoreContract.PAYLOAD_VERSION) {
        Log.w(logTag, "Rejecting ${intent.action} with unsupported payload_version=$payloadVersion")
        return false
    }

    val targetPackage = intent.getStringExtra(SuperCoreFcmContract.EXTRA_TARGET_PACKAGE)
    if (!targetPackage.isNullOrBlank() && targetPackage != context.packageName) {
        Log.w(logTag, "Rejecting ${intent.action} addressed to target_package=$targetPackage")
        return false
    }

    val rawRouteUri = intent.getStringExtra(SuperCoreFcmContract.EXTRA_ROUTE_URI)
        ?: intent.getStringExtra(SuperCoreFcmContract.EXTRA_DEEP_LINK)
    val sanitizedRouteUri = SuperCoreNotifyClient.sanitizeRouteUri(rawRouteUri, context.packageName)
    val parsedDeepLink = SuperCoreDeepLinkRouter.parse(sanitizedRouteUri, context.packageName)

    val eventType = intent.getStringExtra(SuperCoreFcmContract.EXTRA_EVENT_TYPE)
        ?.takeIf { it.isNotBlank() }
        ?: "sync"
    val routeKey = intent.getStringExtra(SuperCoreFcmContract.EXTRA_ROUTE_KEY)
        ?.takeIf { it.isNotBlank() }
        ?: parsedDeepLink?.routeKey
    val entityId = intent.getStringExtra(SuperCoreFcmContract.EXTRA_ENTITY_ID)
        ?.takeIf { it.isNotBlank() }
        ?: parsedDeepLink?.entityId
    val title = intent.getStringExtra(SuperCoreFcmContract.EXTRA_TITLE)
        ?.let(SuperCoreNotifyClient::redactSensitiveTokens)
        ?.takeIf { it.isNotBlank() }
    val body = intent.getStringExtra(SuperCoreFcmContract.EXTRA_BODY)
        ?.let(SuperCoreNotifyClient::redactSensitiveTokens)
        ?.takeIf { it.isNotBlank() }
    val shape = intent.getStringExtra(SuperCoreFcmContract.EXTRA_SHAPE)
        ?.takeIf { it.isNotBlank() }
    val collapseKey = intent.getStringExtra(SuperCoreFcmContract.EXTRA_COLLAPSE_KEY)
        ?.takeIf { it.isNotBlank() }
    val channelSlug = intent.getStringExtra(SuperCoreFcmContract.EXTRA_CHANNEL_SLUG)
        ?.takeIf { it.isNotBlank() }
        ?.let(SuperCoreNotifyClient::sanitizeChannelSlug)
    val priorityHint = intent.getStringExtra(SuperCoreFcmContract.EXTRA_PRIORITY_HINT)
        ?.takeIf { it.isNotBlank() }
    val messageId = intent.getStringExtra(SuperCoreFcmContract.EXTRA_MESSAGE_ID)
        ?.takeIf { it.isNotBlank() }
    val actionsJson = intent.getStringExtra(SuperCoreFcmContract.EXTRA_ACTIONS_JSON)
        ?.takeIf { it.isNotBlank() }

    return SuperCoreSyncBus.emit(
        SuperCoreSyncEvent(
            action = intent.action ?: SuperCoreContract.ACTION_FCM_EVENT,
            payloadVersion = payloadVersion,
            targetPackage = targetPackage,
            eventType = eventType,
            routeKey = routeKey,
            entityId = entityId,
            title = title,
            body = body,
            routeUri = sanitizedRouteUri,
            shape = shape,
            collapseKey = collapseKey,
            channelSlug = channelSlug,
            priorityHint = priorityHint,
            messageId = messageId,
            actionsJson = actionsJson
        )
    )
}
