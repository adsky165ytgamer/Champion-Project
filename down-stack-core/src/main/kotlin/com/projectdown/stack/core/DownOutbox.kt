package com.projectdown.stack.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Generic local-first Outbox state machine for Project Down hosts.
 * Keeps cloud transport concepts strictly decoupled from app-specific database paths or schemas.
 */
enum class DownOutboxState(val label: String) {
    LOCAL_ONLY("Local only"),
    QUEUED("Queued"),
    SYNCING("Syncing"),
    SYNCED("Synced"),
    PAUSED_PULL("Pull paused"),
    ERROR("Sync error")
}

data class DownOutboxSnapshot(
    val state: DownOutboxState = DownOutboxState.LOCAL_ONLY,
    val pendingCount: Int = 0,
    val pullSyncEnabled: Boolean = false,
    val lastSyncedEpochMs: Long? = null,
    val lastError: String? = null
)

/**
 * Thread-safe controller managing Outbox lifecycle transitions and non-destructive reset.
 */
class DownOutboxController(
    initialPullSyncEnabled: Boolean = false
) {
    private val _snapshot = MutableStateFlow(
        DownOutboxSnapshot(
            state = if (initialPullSyncEnabled) DownOutboxState.LOCAL_ONLY else DownOutboxState.PAUSED_PULL,
            pullSyncEnabled = initialPullSyncEnabled
        )
    )
    val snapshot: StateFlow<DownOutboxSnapshot> = _snapshot.asStateFlow()

    fun markQueued(pendingCount: Int) {
        _snapshot.update { current ->
            val clamped = pendingCount.coerceAtLeast(0)
            current.copy(
                state = if (clamped > 0) DownOutboxState.QUEUED else if (current.lastSyncedEpochMs != null) {
                    DownOutboxState.SYNCED
                } else {
                    if (current.pullSyncEnabled) DownOutboxState.LOCAL_ONLY else DownOutboxState.PAUSED_PULL
                },
                pendingCount = clamped,
                lastError = null
            )
        }
    }

    fun markSyncing() {
        _snapshot.update { current ->
            current.copy(state = DownOutboxState.SYNCING, lastError = null)
        }
    }

    fun markSynced(syncedAtEpochMs: Long, remainingPending: Int = 0) {
        _snapshot.update { current ->
            val clamped = remainingPending.coerceAtLeast(0)
            current.copy(
                state = if (clamped == 0) DownOutboxState.SYNCED else DownOutboxState.QUEUED,
                pendingCount = clamped,
                lastSyncedEpochMs = syncedAtEpochMs,
                lastError = null
            )
        }
    }

    fun markPausedPull(pendingCount: Int = _snapshot.value.pendingCount) {
        _snapshot.update { current ->
            current.copy(
                state = DownOutboxState.PAUSED_PULL,
                pullSyncEnabled = false,
                pendingCount = pendingCount.coerceAtLeast(0),
                lastError = null
            )
        }
    }

    fun markError(reason: String, pendingCount: Int = _snapshot.value.pendingCount) {
        _snapshot.update { current ->
            current.copy(
                state = DownOutboxState.ERROR,
                pendingCount = pendingCount.coerceAtLeast(0),
                lastError = reason.take(180)
            )
        }
    }

    fun setPullSyncEnabled(enabled: Boolean) {
        _snapshot.update { current ->
            val nextState = when {
                !enabled && current.pendingCount == 0 -> DownOutboxState.PAUSED_PULL
                enabled && current.state == DownOutboxState.PAUSED_PULL -> DownOutboxState.LOCAL_ONLY
                else -> current.state
            }
            current.copy(pullSyncEnabled = enabled, state = nextState)
        }
    }

    /**
     * Clears remote sync bookkeeping (pending flags, errors, last sync timestamp)
     * without touching local user data owned by the host application.
     */
    fun resetSyncStateKeepLocalData() {
        _snapshot.update { current ->
            DownOutboxSnapshot(
                state = if (current.pullSyncEnabled) DownOutboxState.LOCAL_ONLY else DownOutboxState.PAUSED_PULL,
                pendingCount = 0,
                pullSyncEnabled = current.pullSyncEnabled,
                lastSyncedEpochMs = null,
                lastError = null
            )
        }
    }
}
