package com.example.familyprotect.core

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.io.File

object AlertSender {
    private const val TAG = "AlertSender"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var queue: EventQueue? = null

    internal fun init(context: Context) {
        val ctx = context.applicationContext ?: context
        appContext = ctx
        queue = EventQueue(File(ctx.filesDir, SendWorker.QUEUE_FILE))
    }

    fun pendingCount(): Int = queue?.peekAll()?.size ?: 0

    fun clearQueue() {
        queue?.clear()
    }

    fun send(event: Event) {
        if (!PrivacyPolicyEngine.canShareAlert(
                paired = FamilyStore.paired,
                shareAlertsEnabled = FamilyStore.shareAlertsEnabled,
                pendingServerRevoke = FamilyStore.pendingServerRevoke,
                consentSyncPending = FamilyStore.consentSyncPending,
            )
        ) {
            return
        }
        val ctx = appContext
        val q = queue
        if (ctx == null || q == null) {
            logCoreWarn(TAG, "AlertSender not initialized; dropping event ${event.id}")
            return
        }
        val safeEvent = PrivacyPolicyEngine.sanitizeEventForSharing(event)
        q.add(safeEvent)
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<SendWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                SendWorker.WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request,
            )
        }.onFailure {
            logCoreWarn(TAG, "Failed to enqueue SendWorker for event ${event.id}", it)
        }
    }
}
