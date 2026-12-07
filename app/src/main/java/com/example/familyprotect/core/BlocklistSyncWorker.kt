package com.example.familyprotect.core

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

internal fun shouldApplyBlocklistDelta(currentVersion: Int, delta: BlocklistDelta): Boolean =
    delta.version > currentVersion

internal suspend fun syncBlocklist(
    blocklist: Blocklist = Services.blocklist,
    fetchDelta: suspend (Int) -> BlocklistDelta = Backend::blocklist,
): Boolean {
    val currentVersion = blocklist.version
    val delta = fetchDelta(currentVersion)
    if (!shouldApplyBlocklistDelta(currentVersion, delta)) {
        return false
    }
    blocklist.apply(delta)
    return true
}

class BlocklistSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        syncBlocklist()
        return Result.success()
    }

    companion object {
        const val PERIODIC_WORK_NAME = "blocklist-sync"
        const val IMMEDIATE_WORK_NAME = "blocklist-sync-now"
        private const val SYNC_INTERVAL_HOURS = 6L

        fun schedule(context: Context) {
            val appCtx = context.applicationContext ?: context
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val workManager = WorkManager.getInstance(appCtx)
            val periodicRequest = PeriodicWorkRequestBuilder<BlocklistSyncWorker>(
                SYNC_INTERVAL_HOURS,
                TimeUnit.HOURS,
            )
                .setConstraints(constraints)
                .build()

            workManager.enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                periodicRequest,
            )

            val immediateRequest = OneTimeWorkRequestBuilder<BlocklistSyncWorker>()
                .setConstraints(constraints)
                .build()

            workManager.enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                immediateRequest,
            )
        }
    }
}
