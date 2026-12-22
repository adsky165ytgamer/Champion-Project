package com.healthindia360.app.supercore

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.RemoteException
import android.util.Log
import com.supercore.service.pkg.ISuperCoreConnector
import com.supercore.service.pkg.IUpdateStatusCallback

/**
 * Thin client for the installed SuperCore service.
 *
 * The client owns no download, metadata parsing, or installer logic. It only
 * binds to SuperCore, registers its GitHub repository, and observes status.
 */
class SuperCoreClient(
    private val context: Context,
    private val onStatus: (Status) -> Unit = {}
) {
    data class Status(
        val packageName: String,
        val state: String,
        val detail: String
    )

    private var connector: ISuperCoreConnector? = null
    private var bound = false

    private val callback = object : IUpdateStatusCallback.Stub() {
        override fun onStatus(packageName: String, state: String, detail: String) {
            val status = Status(packageName, state, detail)
            Log.i(TAG, "SuperCore status=$state package=$packageName detail=$detail")
            onStatus(status)
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service == null) return
            connector = ISuperCoreConnector.Stub.asInterface(service)
            runCatching {
                connector?.registerAndCheckUpdate(HEALTH_REPOSITORY_URL, callback)
                connector?.onAppSessionStart()
            }.onFailure {
                Log.w(TAG, "SuperCore registration failed", it)
                onStatus(Status(context.packageName, STATE_ERROR, it.message ?: "Registration failed"))
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            connector = null
            onStatus(Status(context.packageName, STATE_ERROR, "SuperCore disconnected"))
        }

        override fun onBindingDied(name: ComponentName?) {
            connector = null
            onStatus(Status(context.packageName, STATE_ERROR, "SuperCore binding died"))
        }

        override fun onNullBinding(name: ComponentName?) {
            connector = null
            onStatus(Status(context.packageName, STATE_ERROR, "SuperCore returned no binder"))
        }
    }

    fun start() {
        if (bound) return
        val intent = Intent(ACTION_BIND_CORE).setPackage(SUPERCORE_PACKAGE)
        bound = try {
            context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        } catch (error: SecurityException) {
            Log.w(TAG, "SuperCore is unavailable or signature-mismatched", error)
            onStatus(Status(context.packageName, STATE_ERROR, "SuperCore unavailable"))
            false
        }
    }

    fun stop() {
        if (!bound) return
        runCatching { connector?.unregisterApp() }
            .onFailure { error ->
                if (error !is RemoteException) Log.w(TAG, "SuperCore unregister failed", error)
            }
        connector = null
        runCatching { context.unbindService(connection) }
        bound = false
    }

    companion object {
        private const val TAG = "SuperCoreClient"
        private const val SUPERCORE_PACKAGE = "com.supercore.service.package"
        private const val ACTION_BIND_CORE =
            "com.supercore.service.package.ACTION_BIND_CORE"
        private const val HEALTH_REPOSITORY_URL =
            "https://github.com/adsky165ytgamer/Champion-Project"
        const val STATE_ERROR = "ERROR"
    }
}
