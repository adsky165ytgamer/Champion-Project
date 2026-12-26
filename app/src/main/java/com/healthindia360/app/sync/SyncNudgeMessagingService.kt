package com.healthindia360.app.sync

import android.content.Context
import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.healthindia360.app.HealthIndia360App
import com.healthindia360.app.supercore.SuperCoreContract
import com.healthindia360.app.supercore.SuperCoreNotifyClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONArray

/**
 * Receives data-only Firebase messages:
 * - Triggers cloud sync pull on `health_sync_nudge` / `sync` messages.
 * - Relays verified v1 notification data payloads to SuperCore (`ACTION_RELAY_NOTIFICATION`)
 *   with target-package checks, channel slugs, actions, and sensitive-token redaction.
 */
class SyncNudgeMessagingService : FirebaseMessagingService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(message: RemoteMessage) {
        val app = application as? HealthIndia360App ?: return
        handleDataPayload(
            context = app,
            data = message.data,
            onSyncNudge = {
                serviceScope.launch {
                    app.syncManager.onRemoteNudgeReceived()
                }
            }
        )
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    internal companion object {
        private const val TAG = "SyncNudgeFcm"

        fun handleDataPayload(
            context: Context,
            data: Map<String, String>,
            onSyncNudge: () -> Unit
        ): Boolean {
            if (data.isEmpty()) return false
            val targetPackage = data["target_package"]?.trim()
            if (!targetPackage.isNullOrEmpty() && targetPackage != context.packageName) {
                Log.w(TAG, "Ignoring FCM data payload addressed to target_package=$targetPackage")
                return false
            }

            var handled = false
            val msgType = data["type"] ?: data["event_type"]
            if (msgType.equals("health_sync_nudge", ignoreCase = true) ||
                msgType.equals("sync", ignoreCase = true)
            ) {
                onSyncNudge()
                handled = true
            }

            val payloadVersion = data["payload_version"]?.trim()
            val title = data["title"]?.trim()
            val body = data["body"]?.trim()
            if (payloadVersion == SuperCoreContract.PAYLOAD_VERSION &&
                !title.isNullOrEmpty() &&
                !body.isNullOrEmpty()
            ) {
                val shape = runCatching {
                    SuperCoreNotifyClient.Shape.valueOf(
                        (data["shape"] ?: "STANDARD").trim().uppercase()
                    )
                }.getOrDefault(SuperCoreNotifyClient.Shape.STANDARD)
                val channelSlug = data["channel_slug"]
                    ?.takeIf { it.isNotBlank() }
                    ?: SuperCoreNotifyClient.SLUG_APPOINTMENTS
                val routeUri = data["route_uri"] ?: data["deep_link"]
                val actions = parseActionsJson(data["actions_json"])

                SuperCoreNotifyClient.post(
                    context = context,
                    title = title,
                    body = body,
                    channelSlug = channelSlug,
                    shape = shape,
                    subtext = data["subtext"],
                    routeUri = routeUri,
                    tag = data["tag"] ?: data["collapse_key"],
                    collapseKey = data["collapse_key"],
                    messageId = data["message_id"],
                    groupKey = data["group_key"],
                    priority = data["priority_hint"] ?: "default",
                    actions = actions
                )
                handled = true
            }
            return handled
        }

        private fun parseActionsJson(rawJson: String?): List<SuperCoreNotifyClient.ActionButton> {
            val candidate = rawJson?.trim()?.takeIf { it.startsWith("[") } ?: return emptyList()
            return runCatching {
                val arr = JSONArray(candidate)
                buildList {
                    for (i in 0 until minOf(arr.length(), 3)) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val title = obj.optString("title", "").trim()
                        val uri = obj.optString("route_uri", "").trim()
                        if (title.isNotEmpty() && uri.isNotEmpty()) {
                            add(SuperCoreNotifyClient.ActionButton(title, uri))
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}
