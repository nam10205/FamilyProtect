package com.example.familyprotect.call

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.familyprotect.MainActivity
import com.example.familyprotect.R
import com.example.familyprotect.core.Screens
import com.example.familyprotect.ui.Screen

object CallNotifications {
    private const val TAG = "CallNotifications"
    const val CHANNEL_CALL = "call"
    const val CHANNEL_OVERLAY = "call_overlay"
    const val NOTIF_ID_OVERLAY = 2001
    const val NOTIF_ID_CALL_ALERT = 2002
    const val NOTIF_ID_COMBO_ALERT = 2003

    private const val REQ_FULLSCREEN_INCOMING = 2101
    private const val REQ_ACTION_INCOMING = 2102
    private const val REQ_TAP_INCALL = 2103
    private const val REQ_ACTION_ACTIVE = 2104
    private const val REQ_FULLSCREEN_COMBO = 2105
    private const val REQ_ACTION_COMBO = 2106

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_CALL) == null) {
            val callChannel = NotificationChannel(
                CHANNEL_CALL,
                "Cảnh báo cuộc gọi",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Thông báo khẩn cấp khi có cuộc gọi từ số lạ"
            }
            manager.createNotificationChannel(callChannel)
        }
        if (manager.getNotificationChannel(CHANNEL_OVERLAY) == null) {
            val overlayChannel = NotificationChannel(
                CHANNEL_OVERLAY,
                "Lớp bảo vệ cuộc gọi",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Hiển thị nút bảo vệ trên màn hình khi gọi số lạ"
            }
            manager.createNotificationChannel(overlayChannel)
        }
    }

    fun overlayForegroundNotification(ctx: Context, isIncoming: Boolean): Notification {
        ensureChannels(ctx)
        val text = if (isIncoming) {
            "Đang hiển thị nút TỪ CHỐI & GỌI CON"
        } else {
            "Đang hiển thị nút TẮT & GỌI CON"
        }
        val openIntent = mainActivityIntent(ctx, if (isIncoming) Screen.Incoming else Screen.InCall, null)
        val contentPi = PendingIntent.getActivity(
            ctx,
            NOTIF_ID_OVERLAY,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(ctx, CHANNEL_OVERLAY)
            .setSmallIcon(R.drawable.ic_stat_fp)
            .setContentTitle("FamilyProtect")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(contentPi)
            .build()
    }

    @SuppressLint("MissingPermission")
    fun showIncomingFullScreenAlert(ctx: Context, phone: String?) {
        ensureChannels(ctx)
        if (!canPostNotifications(ctx)) {
            Log.w(TAG, "POST_NOTIFICATIONS missing; cannot show incoming full-screen alert")
            return
        }

        val fullScreenIntent = mainActivityIntent(ctx, Screen.Incoming, phone)
        val fullScreenPi = PendingIntent.getActivity(
            ctx,
            REQ_FULLSCREEN_INCOMING,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val actionPi = sosActionPendingIntent(
            ctx = ctx,
            requestCode = REQ_ACTION_INCOMING,
            phone = phone,
            isRinging = true,
        )
        val text = if (!phone.isNullOrBlank()) {
            "Số lạ: $phone"
        } else {
            "Số ẩn không có trong danh bạ"
        }

        val notification = NotificationCompat.Builder(ctx, CHANNEL_CALL)
            .setSmallIcon(R.drawable.ic_stat_fp)
            .setContentTitle("Cuộc gọi từ số lạ")
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenPi)
            .setFullScreenIntent(fullScreenPi, true)
            .addAction(0, "TỪ CHỐI & GỌI CON", actionPi)
            .build()

        runCatching {
            NotificationManagerCompat.from(ctx).notify(NOTIF_ID_CALL_ALERT, notification)
        }.onFailure {
            Log.w(TAG, "Failed to post incoming call notification", it)
        }
    }

    @SuppressLint("MissingPermission")
    fun showOngoingCallAlert(ctx: Context, phone: String?) {
        ensureChannels(ctx)
        if (!canPostNotifications(ctx)) {
            Log.w(TAG, "POST_NOTIFICATIONS missing; cannot show ongoing call alert")
            return
        }

        val openIntent = mainActivityIntent(ctx, Screen.InCall, phone)
        val contentPi = PendingIntent.getActivity(
            ctx,
            REQ_TAP_INCALL,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val actionPi = sosActionPendingIntent(
            ctx = ctx,
            requestCode = REQ_ACTION_ACTIVE,
            phone = phone,
            isRinging = false,
        )
        val text = if (!phone.isNullOrBlank()) {
            "Số $phone — Bấm nút bên dưới nếu nghi ngờ lừa đảo"
        } else {
            "Số lạ — Bấm nút bên dưới nếu nghi ngờ lừa đảo"
        }

        val notification = NotificationCompat.Builder(ctx, CHANNEL_CALL)
            .setSmallIcon(R.drawable.ic_stat_fp)
            .setContentTitle("Đang nghe cuộc gọi từ số lạ")
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(contentPi)
            .addAction(0, "TẮT & GỌI CON", actionPi)
            .build()

        runCatching {
            NotificationManagerCompat.from(ctx).notify(NOTIF_ID_CALL_ALERT, notification)
        }.onFailure {
            Log.w(TAG, "Failed to post ongoing call notification", it)
        }
    }

    @SuppressLint("MissingPermission")
    fun showComboRiskAlert(ctx: Context, phone: String?, bankLabel: String, pkg: String) {
        ensureChannels(ctx)
        if (!canPostNotifications(ctx)) {
            Log.w(TAG, "POST_NOTIFICATIONS missing; cannot show combo risk alert")
            return
        }

        val args = Bundle().apply {
            putString("real", "1")
            putString("phone", phone.orEmpty())
            putString("bank", bankLabel)
            putString("pkg", pkg)
        }
        val fullScreenIntent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(Screens.EXTRA_SCREEN, Screen.Bank.name)
            putExtra(Screens.EXTRA_ARGS, args)
        }
        val fullScreenPi = PendingIntent.getActivity(
            ctx,
            REQ_FULLSCREEN_COMBO,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val actionPi = sosActionPendingIntent(
            ctx = ctx,
            requestCode = REQ_ACTION_COMBO,
            phone = phone,
            isRinging = false,
        )
        val text = "Đang gọi số lạ mà mở $bankLabel — Tuyệt đối không chuyển tiền hay đọc OTP."

        val notification = NotificationCompat.Builder(ctx, CHANNEL_CALL)
            .setSmallIcon(R.drawable.ic_stat_fp)
            .setContentTitle("Cảnh báo nguy cơ cao")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(fullScreenPi)
            .setFullScreenIntent(fullScreenPi, true)
            .addAction(0, "TẮT & GỌI CON", actionPi)
            .build()

        runCatching {
            NotificationManagerCompat.from(ctx).notify(NOTIF_ID_COMBO_ALERT, notification)
        }.onFailure {
            Log.w(TAG, "Failed to post combo risk notification", it)
        }
    }

    fun cancelCallAlert(ctx: Context) {
        runCatching {
            NotificationManagerCompat.from(ctx).cancel(NOTIF_ID_CALL_ALERT)
        }
    }

    private fun mainActivityIntent(ctx: Context, screen: Screen, phone: String?): Intent {
        val args = Bundle().apply {
            putString("phone", phone.orEmpty())
        }
        return Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(Screens.EXTRA_SCREEN, screen.name)
            putExtra(Screens.EXTRA_ARGS, args)
        }
    }

    private fun sosActionPendingIntent(
        ctx: Context,
        requestCode: Int,
        phone: String?,
        isRinging: Boolean,
    ): PendingIntent {
        val intent = Intent(ctx, CallActionReceiver::class.java).apply {
            action = CallActionReceiver.ACTION_SOS
            putExtra(CallActionReceiver.EXTRA_PHONE, phone)
            putExtra(CallActionReceiver.EXTRA_IS_RINGING, isRinging)
        }
        return PendingIntent.getBroadcast(
            ctx,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun canPostNotifications(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
}
