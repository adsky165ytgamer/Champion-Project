package com.projectdown.stack.core

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

data class PermissionStatus(
    val permission: DownPermission,
    val androidPermissions: List<String>,
    val isGranted: Boolean
)

/**
 * Translates [DownPermission] declarations into Android OS runtime permission checks
 * across Android 11 (API 30) through Android 17 (API 37).
 */
class PermissionBridge(
    private val context: Context,
    private val apiLevel: Int = Build.VERSION.SDK_INT
) {

    fun check(permission: DownPermission): PermissionStatus {
        val mapped = permission.toAndroidPermissions(apiLevel)
        val granted = mapped.all { androidPerm ->
            ContextCompat.checkSelfPermission(context, androidPerm) == PackageManager.PERMISSION_GRANTED
        }
        return PermissionStatus(
            permission = permission,
            androidPermissions = mapped,
            isGranted = granted
        )
    }

    fun missingAndroidPermissions(permissions: Iterable<DownPermission>): Array<String> =
        permissions
            .flatMap { it.toAndroidPermissions(apiLevel) }
            .distinct()
            .filter { androidPerm ->
                ContextCompat.checkSelfPermission(context, androidPerm) != PackageManager.PERMISSION_GRANTED
            }
            .toTypedArray()

    /**
     * Checks Android 13+ runtime notification permission (`POST_NOTIFICATIONS`).
     * Always returns `true` on API < 33 where notifications are install-time granted.
     */
    fun canPostNotifications(): Boolean {
        if (apiLevel < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    /** Returns the Android runtime permission array required to post notifications on this API level. */
    fun notificationPermissions(): Array<String> =
        if (apiLevel >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            emptyArray()
        }
}
