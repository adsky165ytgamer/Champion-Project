package com.healthindia360.app.supercore

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Relays notification dispatch requests to the trusted external SuperCore broker (`com.supercore.app`),
 * enforcing trust verification and payload byte limits (`MAX_LARGE_ICON_BYTES = 64 KB`).
 */
object SuperCoreRelay {

    private const val TAG = "SuperCoreRelay"

    fun dispatchNotification(
        context: Context,
        title: String,
        body: String,
        channelId: String = SuperCoreFcmContract.CHANNEL_GENERAL,
        notificationId: Int = 0,
        largeIconBytes: ByteArray? = null,
        priority: Int = 0,
        routeKey: String? = null,
        entityId: String? = null,
        trustChecker: (Context) -> Boolean = { SuperCoreTrustGuard.isTrustedSuperCoreInstalled(it) }
    ): Boolean {
        if (!trustChecker(context)) {
            Log.w(TAG, "Blocked notification relay: trusted SuperCore is not installed.")
            return false
        }

        val intent = Intent(SuperCoreContract.ACTION_DISPATCH_NOTIFICATION).apply {
            setPackage(SuperCoreContract.SUPERCORE_PACKAGE)
            putExtra(SuperCoreContract.EXTRA_CALLER_PACKAGE, context.packageName)
            putExtra(SuperCoreFcmContract.EXTRA_PAYLOAD_VERSION, SuperCoreContract.PAYLOAD_VERSION)
            putExtra(SuperCoreFcmContract.EXTRA_TARGET_PACKAGE, context.packageName)
            putExtra(SuperCoreFcmContract.EXTRA_NOTIFICATION_TITLE, title)
            putExtra(SuperCoreFcmContract.EXTRA_NOTIFICATION_BODY, body)
            putExtra(SuperCoreFcmContract.EXTRA_CHANNEL_ID, channelId)
            putExtra(SuperCoreFcmContract.EXTRA_NOTIFICATION_ID, notificationId)
            putExtra(SuperCoreFcmContract.EXTRA_PRIORITY, priority)
            if (!routeKey.isNullOrBlank()) {
                putExtra(SuperCoreFcmContract.EXTRA_ROUTE_KEY, routeKey)
            }
            if (!entityId.isNullOrBlank()) {
                putExtra(SuperCoreFcmContract.EXTRA_ENTITY_ID, entityId)
            }
            if (largeIconBytes != null) {
                if (largeIconBytes.size <= SuperCoreContract.MAX_LARGE_ICON_BYTES) {
                    putExtra(SuperCoreFcmContract.EXTRA_LARGE_ICON_BYTES, largeIconBytes)
                } else {
                    Log.w(
                        TAG,
                        "Dropping oversized largeIconBytes (${largeIconBytes.size} > ${SuperCoreContract.MAX_LARGE_ICON_BYTES})."
                    )
                }
            }
        }

        return try {
            context.sendBroadcast(intent)
            true
        } catch (error: SecurityException) {
            Log.w(TAG, "Failed to relay notification to SuperCore.", error)
            false
        } catch (error: Throwable) {
            Log.w(TAG, "Unexpected failure relaying notification to SuperCore.", error)
            false
        }
    }
}

/**
 * Minimal client permission helper covering only `POST_NOTIFICATIONS` (API 33+)
 * and foreground location permissions (`ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`).
 */
object ClientPermissionHelper {

    fun hasNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    fun hasCoarseLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    fun hasFineLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    fun hasAnyLocationPermission(context: Context): Boolean =
        hasCoarseLocationPermission(context) || hasFineLocationPermission(context)

    fun missingPermissions(context: Context): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !hasNotificationPermission(context)
        ) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (!hasCoarseLocationPermission(context)) {
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (!hasFineLocationPermission(context)) {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun isTrustedSuperCoreAvailable(context: Context): Boolean =
        SuperCoreTrustGuard.isTrustedSuperCoreInstalled(context)
}
