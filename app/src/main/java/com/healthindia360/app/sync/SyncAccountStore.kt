package com.healthindia360.app.sync

import android.content.Context
import android.content.SharedPreferences
import java.io.File

data class BoundSyncAccount(
    val userId: String,
    val displayName: String?,
    val email: String?,
    val photoUrl: String?
)

data class AccountSyncMetadata(
    val lastSyncedAtEpochMs: Long = 0L,
    val lastPullCursorEpochMs: Long = 0L,
    val dirty: Boolean = false,
    val pendingChangesCount: Int = 0,
    val cloudCopySizeBytes: Long? = null,
    val autoSyncEnabled: Boolean = true,
    val wifiOnlyEnabled: Boolean = false,
    val fcmNudgeEnabled: Boolean = true
)

/**
 * Strictly scopes every sync cursor, dirty flag, preference toggle, and pre-compiled
 * GZIP payload cache file by [userId] (`GoogleIdTokenCredential.uniqueId`) so switching
 * from Account A to Account B never mixes records or cursors.
 */
class SyncAccountStore(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val cacheRootDir: File
        get() = File(context.noBackupFilesDir, SYNC_CACHE_DIR).apply { mkdirs() }

    fun getActiveAccount(): BoundSyncAccount? {
        val userId = prefs.getString(KEY_ACTIVE_USER_ID, null)?.takeIf { it.isNotBlank() } ?: return null
        return BoundSyncAccount(
            userId = userId,
            displayName = prefs.getString(key(userId, "display_name"), null),
            email = prefs.getString(key(userId, "email"), null),
            photoUrl = prefs.getString(key(userId, "photo_url"), null)
        )
    }

    fun bindActiveAccount(account: BoundSyncAccount) {
        prefs.edit()
            .putString(KEY_ACTIVE_USER_ID, account.userId)
            .putString(key(account.userId, "display_name"), account.displayName)
            .putString(key(account.userId, "email"), account.email)
            .putString(key(account.userId, "photo_url"), account.photoUrl)
            .apply()
    }

    fun clearActiveAccountBinding() {
        prefs.edit().remove(KEY_ACTIVE_USER_ID).apply()
    }

    fun getMetadata(userId: String): AccountSyncMetadata {
        val sizeVal = prefs.getLong(key(userId, "cloud_size_bytes"), -1L)
        return AccountSyncMetadata(
            lastSyncedAtEpochMs = prefs.getLong(key(userId, "last_synced_at"), 0L),
            lastPullCursorEpochMs = prefs.getLong(key(userId, "last_pull_cursor"), 0L),
            dirty = prefs.getBoolean(key(userId, "dirty"), false),
            pendingChangesCount = prefs.getInt(key(userId, "pending_count"), 0),
            cloudCopySizeBytes = sizeVal.takeIf { it >= 0L },
            autoSyncEnabled = prefs.getBoolean(key(userId, "auto_sync"), true),
            wifiOnlyEnabled = prefs.getBoolean(key(userId, "wifi_only"), false),
            fcmNudgeEnabled = prefs.getBoolean(key(userId, "fcm_nudge"), true)
        )
    }

    fun updateMetadata(userId: String, transform: (AccountSyncMetadata) -> AccountSyncMetadata): AccountSyncMetadata {
        val next = transform(getMetadata(userId))
        prefs.edit()
            .putLong(key(userId, "last_synced_at"), next.lastSyncedAtEpochMs)
            .putLong(key(userId, "last_pull_cursor"), next.lastPullCursorEpochMs)
            .putBoolean(key(userId, "dirty"), next.dirty)
            .putInt(key(userId, "pending_count"), next.pendingChangesCount.coerceAtLeast(0))
            .putLong(key(userId, "cloud_size_bytes"), next.cloudCopySizeBytes ?: -1L)
            .putBoolean(key(userId, "auto_sync"), next.autoSyncEnabled)
            .putBoolean(key(userId, "wifi_only"), next.wifiOnlyEnabled)
            .putBoolean(key(userId, "fcm_nudge"), next.fcmNudgeEnabled)
            .apply()
        return next
    }

    fun precompiledPayloadFile(userId: String): File {
        val safeName = userId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(cacheRootDir, "payload_$safeName.gz")
    }

    fun savePrecompiledPayload(userId: String, compressedBytes: ByteArray) {
        val target = precompiledPayloadFile(userId)
        target.parentFile?.mkdirs()
        target.writeBytes(compressedBytes)
    }

    fun loadPrecompiledPayload(userId: String): ByteArray? {
        val target = precompiledPayloadFile(userId)
        return if (target.exists() && target.length() > 0L) target.readBytes() else null
    }

    fun deletePrecompiledPayload(userId: String) {
        val target = precompiledPayloadFile(userId)
        if (target.exists()) target.delete()
    }

    fun recordTimestamp(userId: String, namespace: String, recordId: String): Long =
        prefs.getLong(recordTsKey(userId, namespace, recordId), 0L)

    fun setRecordTimestamp(userId: String, namespace: String, recordId: String, updatedAt: Long) {
        prefs.edit().putLong(recordTsKey(userId, namespace, recordId), updatedAt).apply()
    }

    private fun key(userId: String, field: String): String = "acct_${userId}_$field"

    private fun recordTsKey(userId: String, namespace: String, recordId: String): String =
        "ts_${userId}_${namespace}_$recordId"

    private companion object {
        const val PREFS_NAME = "healthindia360_cloud_sync_prefs"
        const val KEY_ACTIVE_USER_ID = "active_user_id"
        const val SYNC_CACHE_DIR = "sync_payloads"
    }
}
