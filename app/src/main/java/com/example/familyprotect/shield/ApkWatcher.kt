package com.example.familyprotect.shield

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.familyprotect.MainActivity
import com.example.familyprotect.R
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.ProtectionPrefs
import com.example.familyprotect.core.Screens
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.event
import com.example.familyprotect.core.risk.RiskSessionManager
import com.example.familyprotect.core.risk.SessionDecision
import com.example.familyprotect.ui.Screen

/**
 * Inspects newly installed packages and flags risky sideloaded apps.
 */
class ApkWatcher : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_PACKAGE_ADDED) return
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
        if (!ProtectionPrefs.apkCheck.value) return

        val pkg = intent.data?.schemeSpecificPart?.takeIf { it.isNotBlank() } ?: return
        if (pkg == context.packageName) return

        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS

        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, flags)
            }
        }.onFailure {
            Log.w(TAG, "Failed to inspect package $pkg: ${it.message}")
        }.getOrNull() ?: return

        val installer = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(pkg).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(pkg)
            }
        }.getOrNull()

        val reasons = ApkRisk.dangerousReasons(
            installer = installer,
            requested = info.requestedPermissions?.toList().orEmpty(),
            servicePerms = info.services?.mapNotNull { it.permission }.orEmpty(),
            receiverPerms = info.receivers?.mapNotNull { it.permission }.orEmpty(),
            enabled = ProtectionPrefs.apkCheck.value,
        )
        if (reasons.isEmpty()) return
        if (!deduper.shouldReport(pkg)) return

        val label = info.applicationInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
        val sessionDecision = RiskSessionManager.onRiskyApkInstalled(
            pkg = pkg,
            label = label,
            enabled = ProtectionPrefs.apkCheck.value,
        )
        EventBus.recordLocalOnly(
            event(
                type = EventType.APK_RISK,
                severity = Severity.DANGER,
                title = if (sessionDecision is SessionDecision.InterveneLocal) {
                    "Cài $label trong lúc đang có cuộc gọi/cảnh báo lạ"
                } else {
                    "Ứng dụng ngoài CH Play cần chú ý: $label"
                },
                detail = if (sessionDecision is SessionDecision.InterveneLocal) {
                    sessionDecision.explanationLinesVi.joinToString(" · ")
                } else {
                    reasons.joinToString()
                },
                pkg = pkg,
            ),
        )
        val reasonsArg = reasons.joinToString(",")
        runCatching {
            Screens.open(
                context,
                Screen.Apk,
                mapOf("pkg" to pkg, "name" to label, "reasons" to reasonsArg),
            )
        }.onFailure {
            Log.w(TAG, "Failed to open Apk warning screen directly: ${it.message}")
        }
        postApkWarningNotification(context, pkg, label, reasons.joinToString(), reasonsArg)
    }

    private fun postApkWarningNotification(
        ctx: Context,
        pkg: String,
        label: String,
        reasonsText: String,
        reasonsArg: String,
    ) {
        val manager = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(ALERT_CHANNEL_ID) == null
        ) {
            manager.createNotificationChannel(
                NotificationChannel(
                    ALERT_CHANNEL_ID,
                    "Cảnh báo bảo mật",
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            )
        }
        val args = Bundle().apply {
            putString("pkg", pkg)
            putString("name", label)
            putString("reasons", reasonsArg)
        }
        val openIntent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(Screens.EXTRA_SCREEN, Screen.Apk.name)
            putExtra(Screens.EXTRA_ARGS, args)
        }
        val pi = PendingIntent.getActivity(
            ctx,
            pkg.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(ctx, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fp)
            .setContentTitle("Cảnh báo ứng dụng nguy hiểm: $label")
            .setContentText("Ứng dụng ngoài CH Play xin quyền: $reasonsText")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        manager.notify(ALERT_NOTIF_BASE + (pkg.hashCode() and 0x7FFF), notification)
    }

    companion object {
        private const val TAG = "FpShield"
        private const val ALERT_CHANNEL_ID = "shield_alerts"
        private const val ALERT_NOTIF_BASE = 4000
        private val deduper = Deduper(windowMs = 10_000)
    }
}
