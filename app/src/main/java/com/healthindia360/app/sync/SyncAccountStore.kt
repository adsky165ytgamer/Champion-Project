package com.healthindia360.app.sync

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import org.json.JSONObject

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
 * Strictly scopes every sync cursor, dirty flag, preference toggle, deletion tombstone,
 * record timestamp, and pre-compiled GZIP payload cache file by [userId]
 * so switching accounts never mixes records or cursors.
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

    fun setMutationTimestamp(userId: String?, namespace: String, recordId: String, updatedAt: Long) {
        val scope = userId?.takeIf { it.isNotBlank() } ?: PRE_SIGNIN_SCOPE
        val tombstones = getTombstones(scope).toMutableMap()
        tombstones.remove(tombstoneKey(namespace, recordId))
        prefs.edit()
            .putLong(recordTsKey(scope, namespace, recordId), updatedAt)
            .putString(key(scope, "tombstones"), encodeTombstones(tombstones))
            .apply()
    }

    fun recordTombstone(userId: String?, namespace: String, recordId: String, deletedAt: Long) {
        val scope = userId?.takeIf { it.isNotBlank() } ?: PRE_SIGNIN_SCOPE
        val tombstones = getTombstones(scope).toMutableMap()
        val tKey = tombstoneKey(namespace, recordId)
        val existing = tombstones[tKey] ?: 0L
        if (deletedAt >= existing) {
            tombstones[tKey] = deletedAt
        }
        prefs.edit()
            .putString(key(scope, "tombstones"), encodeTombstones(tombstones))
            .apply()
    }

    fun getTombstones(userId: String): Map<String, Long> {
        val raw = prefs.getString(key(userId, "tombstones"), null) ?: return emptyMap()
        return decodeTombstones(raw)
    }

    fun saveTombstones(userId: String, tombstones: Map<String, Long>) {
        prefs.edit()
            .putString(key(userId, "tombstones"), encodeTombstones(tombstones))
            .apply()
    }

    fun getGoalsUpdatedAt(userId: String): Long =
        prefs.getLong(key(userId, "goals_updated_at"), 0L)

    fun setGoalsUpdatedAt(userId: String?, updatedAt: Long) {
        val scope = userId?.takeIf { it.isNotBlank() } ?: PRE_SIGNIN_SCOPE
        prefs.edit().putLong(key(scope, "goals_updated_at"), updatedAt).apply()
    }

    /**
     * Moves any offline/pre-sign-in mutation timestamps, tombstones, and goal timestamps
     * into [userId]'s isolated scope when the user signs in on a device.
     */
    fun adoptPreSignInMutations(userId: String) {
        val prePrefix = "ts_${PRE_SIGNIN_SCOPE}_"
        val userPrefix = "ts_${userId}_"
        val all = prefs.all
        val editor = prefs.edit()
        var changed = false

        for ((k, v) in all) {
            if (k.startsWith(prePrefix) && v is Long) {
                val suffix = k.removePrefix(prePrefix)
                val targetKey = "$userPrefix$suffix"
                val existing = prefs.getLong(targetKey, 0L)
                if (v > existing) {
                    editor.putLong(targetKey, v)
                }
                editor.remove(k)
                changed = true
            }
        }

        val preTombstones = getTombstones(PRE_SIGNIN_SCOPE)
        if (preTombstones.isNotEmpty()) {
            val merged = getTombstones(userId).toMutableMap()
            for ((k, ts) in preTombstones) {
                val cur = merged[k] ?: 0L
                if (ts > cur) merged[k] = ts
            }
            editor.putString(key(userId, "tombstones"), encodeTombstones(merged))
            editor.remove(key(PRE_SIGNIN_SCOPE, "tombstones"))
            changed = true
        }

        val preGoalsTs = getGoalsUpdatedAt(PRE_SIGNIN_SCOPE)
        if (preGoalsTs > getGoalsUpdatedAt(userId)) {
            editor.putLong(key(userId, "goals_updated_at"), preGoalsTs)
            editor.remove(key(PRE_SIGNIN_SCOPE, "goals_updated_at"))
            changed = true
        } else if (preGoalsTs > 0L) {
            editor.remove(key(PRE_SIGNIN_SCOPE, "goals_updated_at"))
            changed = true
        }

        if (changed) {
            editor.apply()
        }
    }

    private fun encodeTombstones(map: Map<String, Long>): String {
        val obj = JSONObject()
        // Keep up to the 1000 most recent tombstones so prefs stay compact.
        map.entries.sortedByDescending { it.value }.take(1000).forEach { (k, v) ->
            obj.put(k, v)
        }
        return obj.toString()
    }

    private fun decodeTombstones(raw: String): Map<String, Long> = runCatching {
        val obj = JSONObject(raw)
        val out = LinkedHashMap<String, Long>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optLong(k, 0L)
            if (v > 0L) out[k] = v
        }
        out
    }.getOrDefault(emptyMap())

    private fun key(userId: String, field: String): String = "acct_${userId}_$field"

    private fun recordTsKey(userId: String, namespace: String, recordId: String): String =
        "ts_${userId}_${namespace}_$recordId"

    companion object {
        private const val PREFS_NAME = "healthindia360_cloud_sync_prefs"
        private const val KEY_ACTIVE_USER_ID = "active_user_id"
        private const val PRE_SIGNIN_SCOPE = "__pre_signin__"
        private const val SYNC_CACHE_DIR = "sync_payloads"

        fun tombstoneKey(namespace: String, recordId: String): String = "$namespace:$recordId"
    }
}
