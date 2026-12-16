package com.example.familyprotect.shield

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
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
import com.example.familyprotect.ui.Screen
import java.security.MessageDigest

/**
 * Inspects newly installed packages and flags risky sideloaded or impersonating apps.
 */
class ApkWatcher : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_PACKAGE_ADDED) return
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
        if (!ProtectionPrefs.apkCheck.value) return

        val pkg = intent.data?.schemeSpecificPart?.takeIf { it.isNotBlank() } ?: return
        if (pkg == context.packageName) return

        val pm = context.packageManager
        val certFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val flags = PackageManager.GET_PERMISSIONS or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            certFlag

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

        val label = info.applicationInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
        val certs = extractCertSha256(info)
        val (officialApps, badCerts) = officialData(context)
        val imp = ApkRisk.impersonation(
            label = label,
            pkg = pkg,
            installer = installer,
            certs = certs,
            official = officialApps,
            badCerts = badCerts,
        )

        val permReasons = ApkRisk.dangerousReasons(
            installer = installer,
            requested = info.requestedPermissions?.toList().orEmpty(),
            servicePerms = info.services?.mapNotNull { it.permission }.orEmpty(),
            receiverPerms = info.receivers?.mapNotNull { it.permission }.orEmpty(),
            enabled = ProtectionPrefs.apkCheck.value,
        )
        val reasons = buildList {
            if (imp != null) add(imp.reason)
            addAll(permReasons)
        }
        if (reasons.isEmpty()) return
        if (!deduper.shouldReport(pkg)) return

        val fakeOfficial = imp?.official
        val eventTitle = if (fakeOfficial != null) {
            "Ứng dụng giả mạo $fakeOfficial: $label"
        } else {
            "Ứng dụng nguy hiểm vừa được cài: $label"
        }
        EventBus.report(
            event(
                type = EventType.APK_RISK,
                severity = Severity.DANGER,
                title = eventTitle,
                detail = reasons.joinToString(),
                pkg = pkg,
            ),
        )
        val reasonsArg = reasons.joinToString(",")
        val screenArgs = buildMap {
            put("pkg", pkg)
            put("name", label)
            put("reasons", reasonsArg)
            if (fakeOfficial != null) put("fake", fakeOfficial)
        }
        runCatching {
            Screens.open(context, Screen.Apk, screenArgs)
        }.onFailure {
            Log.w(TAG, "Failed to open Apk warning screen directly: ${it.message}")
        }
        postApkWarningNotification(
            ctx = context,
            pkg = pkg,
            label = label,
            reasonsText = reasons.joinToString(),
            reasonsArg = reasonsArg,
            fakeOfficial = fakeOfficial,
        )
    }

    private fun extractCertSha256(info: PackageInfo): List<String> {
        val signers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        }
        return signers?.mapNotNull { sig ->
            runCatching { sha256Hex(sig.toByteArray()) }.getOrNull()
        }.orEmpty()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    private fun postApkWarningNotification(
        ctx: Context,
        pkg: String,
        label: String,
        reasonsText: String,
        reasonsArg: String,
        fakeOfficial: String?,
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
            if (fakeOfficial != null) putString("fake", fakeOfficial)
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
        val notifTitle = if (fakeOfficial != null) {
            "Ứng dụng giả mạo $fakeOfficial: $label"
        } else {
            "Cảnh báo ứng dụng nguy hiểm: $label"
        }
        val notifText = if (fakeOfficial != null) {
            reasonsText
        } else {
            "Ứng dụng ngoài CH Play xin quyền: $reasonsText"
        }
        val notification = NotificationCompat.Builder(ctx, ALERT_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(notifTitle)
            .setContentText(notifText)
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
        private const val HEX_CHARS = "0123456789abcdef"
        private val deduper = Deduper(windowMs = 10_000)

        @Volatile
        private var cachedOfficial: Pair<List<OfficialApp>, Set<String>>? = null

        private fun officialData(ctx: Context): Pair<List<OfficialApp>, Set<String>> {
            cachedOfficial?.let { return it }
            return synchronized(this) {
                cachedOfficial ?: OfficialApps.load(ctx.applicationContext ?: ctx).also {
                    cachedOfficial = it
                }
            }
        }
    }
}
