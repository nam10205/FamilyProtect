package com.example.familyprotect.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.example.familyprotect.MainActivity
import com.example.familyprotect.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal suspend fun runHeartbeatLoopWhenPaired(
    pairedFlow: Flow<Boolean>,
    intervalMs: Long = GuardService.HEARTBEAT_INTERVAL_MS,
    sendHeartbeat: suspend () -> Boolean = Backend::heartbeat,
    waitMs: suspend (Long) -> Unit = { delay(it) },
) {
    pairedFlow.collectLatest { isPaired ->
        if (isPaired) {
            while (currentCoroutineContext().isActive) {
                sendHeartbeat()
                waitMs(intervalMs)
            }
        }
    }
}

class GuardService : LifecycleService() {
    private var heartbeatObserverJob: Job? = null
    private var revokeObserverJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        ensureForeground()
        startHeartbeatObserver()
        startRevokeObserver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        ensureForeground()
        startHeartbeatObserver()
        startRevokeObserver()
        return START_STICKY
    }

    private fun startHeartbeatObserver() {
        if (heartbeatObserverJob?.isActive == true) return
        val canHeartbeatFlow = combine(
            FamilyStore.pairedFlow,
            FamilyStore.shareAlertsEnabledFlow,
            FamilyStore.pendingServerRevokeFlow,
        ) { paired, shareAlerts, pendingRevoke ->
            paired && shareAlerts && !pendingRevoke
        }
        heartbeatObserverJob = lifecycleScope.launch {
            runHeartbeatLoopWhenPaired(canHeartbeatFlow)
        }
    }

    private fun startRevokeObserver() {
        if (revokeObserverJob?.isActive == true) return
        revokeObserverJob = lifecycleScope.launch {
            FamilyStore.pendingServerRevokeFlow.collectLatest { pending ->
                while (pending && currentCoroutineContext().isActive && FamilyStore.pendingServerRevoke) {
                    if (runCatching { Backend.revokePair() }.getOrDefault(false)) {
                        FamilyStore.confirmServerRevoked()
                        break
                    }
                    delay(15_000L)
                }
            }
        }
    }

    private fun ensureForeground() {
        createChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "FamilyProtect",
                    NotificationManager.IMPORTANCE_LOW,
                )
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fp)
            .setContentTitle("FamilyProtect")
            .setContentText("FamilyProtect đang bảo vệ")
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    companion object {
        private const val TAG = "GuardService"
        private const val CHANNEL_ID = "guard"
        private const val NOTIF_ID = 1001
        internal const val HEARTBEAT_INTERVAL_MS = 60_000L

        fun start(context: Context) {
            val appCtx = context.applicationContext ?: context
            val intent = Intent(appCtx, GuardService::class.java)
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }.onFailure {
                Log.w(TAG, "Failed to start GuardService", it)
            }
        }
    }
}
