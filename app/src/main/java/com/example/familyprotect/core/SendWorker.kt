package com.example.familyprotect.core

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.io.File

class SendWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val queue = EventQueue(File(applicationContext.filesDir, QUEUE_FILE))
        if (FamilyStore.consentSyncPending) {
            val synced = Backend.syncConsent() ?: return Result.retry()
            FamilyStore.confirmConsentSynced(synced)
        }
        if (!PrivacyPolicyEngine.canShareAlert(
                paired = FamilyStore.paired,
                shareAlertsEnabled = FamilyStore.shareAlertsEnabled,
                pendingServerRevoke = FamilyStore.pendingServerRevoke,
                consentSyncPending = FamilyStore.consentSyncPending,
            )
        ) {
            queue.clear()
            return Result.success()
        }
        for (event in queue.peekAll()) {
            if (!PrivacyPolicyEngine.canShareAlert(
                    paired = FamilyStore.paired,
                    shareAlertsEnabled = FamilyStore.shareAlertsEnabled,
                    pendingServerRevoke = FamilyStore.pendingServerRevoke,
                    consentSyncPending = FamilyStore.consentSyncPending,
                )
            ) {
                queue.clear()
                return Result.success()
            }
            val safeEvent = PrivacyPolicyEngine.sanitizeEventForSharing(event)
            if (Backend.sendEvent(safeEvent)) {
                queue.remove(event.id)
            } else {
                return Result.retry()
            }
        }
        return Result.success()
    }

    companion object {
        const val QUEUE_FILE = "queue.json"
        const val WORK_NAME = "send-events"
    }
}
