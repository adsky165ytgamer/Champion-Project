package com.healthindia360.app.supercore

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
    val title: String? = null,
    val body: String? = null,
    val routeUri: String? = null,
    val shape: String? = null,
    val collapseKey: String? = null,
    val channelSlug: String? = null,
    val priorityHint: String? = null,
    val messageId: String? = null,
    val actionsJson: String? = null,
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
