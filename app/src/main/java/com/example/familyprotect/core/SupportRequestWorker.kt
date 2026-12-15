package com.example.familyprotect.core

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * WorkManager worker draining `SupportOutbox` with exponential backoff and expiry handling.
 */
class SupportRequestWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val retryAgain = SupportRequestRepository.drainOutbox()
        return if (retryAgain) Result.retry() else Result.success()
    }

    companion object {
        const val WORK_NAME = "support-request-outbox"

        fun schedule(context: Context, delayMs: Long = 0L) {
            runCatching {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val builder = OneTimeWorkRequestBuilder<SupportRequestWorker>()
                    .setConstraints(constraints)
                if (delayMs > 0L) {
                    builder.setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                }
                WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                    WORK_NAME,
                    ExistingWorkPolicy.REPLACE,
                    builder.build(),
                )
            }
        }
    }
}
