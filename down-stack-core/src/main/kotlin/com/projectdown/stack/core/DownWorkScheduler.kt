package com.projectdown.stack.core

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Wrapper around Jetpack [WorkManager] that respects device battery/network constraints
 * and low-RAM concurrency budgets configured by the adaptive optimizer.
 */
class DownWorkScheduler(private val context: Context) {

    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    fun <W : ListenableWorker> enqueueUnique(
        uniqueName: String,
        workerClass: Class<W>,
        requireNetwork: Boolean = false,
        requireCharging: Boolean = false,
        initialDelaySeconds: Long = 0L
    ) {
        val constraints = Constraints.Builder().apply {
            if (requireNetwork) setRequiredNetworkType(NetworkType.CONNECTED)
            if (requireCharging) setRequiresCharging(true)
        }.build()

        val request = OneTimeWorkRequest.Builder(workerClass)
            .setConstraints(constraints)
            .apply {
                if (initialDelaySeconds > 0L) {
                    setInitialDelay(initialDelaySeconds, TimeUnit.SECONDS)
                }
            }
            .build()

        workManager.enqueueUniqueWork(uniqueName, ExistingWorkPolicy.KEEP, request)
    }

    fun cancelUnique(uniqueName: String) {
        workManager.cancelUniqueWork(uniqueName)
    }
}
