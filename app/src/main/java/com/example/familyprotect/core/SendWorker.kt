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
        for (event in queue.peekAll()) {
            if (Backend.sendEvent(event)) {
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
