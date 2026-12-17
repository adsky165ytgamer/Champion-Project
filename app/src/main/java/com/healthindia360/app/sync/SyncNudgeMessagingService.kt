package com.healthindia360.app.sync

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.healthindia360.app.HealthIndia360App
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Receives data-only Firebase nudges and asks the existing manager to pull newer data. */
class SyncNudgeMessagingService : FirebaseMessagingService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["type"] != "health_sync_nudge") return
        val app = application as? HealthIndia360App ?: return
        serviceScope.launch {
            app.syncManager.onRemoteNudgeReceived()
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
