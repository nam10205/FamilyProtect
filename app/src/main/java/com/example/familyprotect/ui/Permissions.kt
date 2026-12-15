package com.example.familyprotect.ui

import android.Manifest
import android.app.Activity
import android.app.AppOpsManager
import android.app.role.RoleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.familyprotect.call.CallMonitor
import com.example.familyprotect.shield.DnsVpnService
import java.util.concurrent.atomic.AtomicInteger

enum class Perm(val vi: String, val en: String) {
    CALL_SCREENING("Lọc cuộc gọi lừa đảo", "Screen scam calls"),
    PHONE("Nhận biết cuộc gọi đến", "Detect incoming calls"),
    CALL_PHONE("Gọi nhanh cho người thân", "Call family quickly"),
    CONTACTS("Nhận ra số người quen", "Recognize saved contacts"),
    NOTIFICATIONS("Hiện thông báo bảo vệ", "Show protection alerts"),
    LOCAL_NETWORK("Kết nối máy chủ bảo vệ", "Connect to protection server"),
    OVERLAY("Hiện cảnh báo trên màn hình", "Show alerts on screen"),
    NOTIF_LISTENER("Quét tin nhắn lừa đảo", "Scan scam messages"),
    VPN("Chặn trang web lừa đảo", "Block scam websites"),
    USAGE("Cảnh báo khi mở ngân hàng", "Guard banking apps"),
    BATTERY("Chạy nền liên tục", "Keep running in background"),
}

private const val API_LOCAL_NETWORK = 37
private val nextLaunchId = AtomicInteger(0)

/** Unwraps [ContextWrapper] layers to locate the hosting [ComponentActivity], if any. */
tailrec fun Context.findComponentActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findComponentActivity()
    else -> null
}

/** Returns whether this permission or special app access is currently granted. */
fun Perm.granted(ctx: Context): Boolean = when (this) {
    Perm.CALL_SCREENING -> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) true
        else ctx.getSystemService(RoleManager::class.java)
            ?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
    }

    Perm.PHONE -> phonePermissions().all { hasPermission(ctx, it) }
    Perm.CALL_PHONE -> hasPermission(ctx, Manifest.permission.CALL_PHONE)
    Perm.CONTACTS -> hasPermission(ctx, Manifest.permission.READ_CONTACTS)
    Perm.NOTIFICATIONS -> {
        val runtimeGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            hasPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
        runtimeGranted && NotificationManagerCompat.from(ctx).areNotificationsEnabled()
    }

    Perm.LOCAL_NETWORK -> {
        Build.VERSION.SDK_INT < API_LOCAL_NETWORK ||
            hasPermission(ctx, Manifest.permission.ACCESS_LOCAL_NETWORK)
    }

    Perm.OVERLAY -> Settings.canDrawOverlays(ctx)
    Perm.NOTIF_LISTENER -> NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
    Perm.VPN -> runCatching { VpnService.prepare(ctx) == null }.getOrDefault(false)
    Perm.USAGE -> hasUsageAccess(ctx)
    Perm.BATTERY -> {
        ctx.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(ctx.packageName) == true
    }
}

/** Launches the system prompt or settings screen to request this permission. */
fun Perm.request(activity: ComponentActivity) {
    request(activity) {}
}

/** Launches the system prompt or settings screen and invokes [onComplete] when an activity-result flow returns. */
fun Perm.request(activity: ComponentActivity, onComplete: () -> Unit) {
    when (this) {
        Perm.CALL_SCREENING -> requestCallScreeningRole(activity, onComplete)
        Perm.PHONE -> requestRuntimePermissions(activity, phonePermissions()) {
            CallMonitor.start(activity)
            onComplete()
        }
        Perm.CALL_PHONE -> requestRuntimePermissions(activity, arrayOf(Manifest.permission.CALL_PHONE), onComplete)
        Perm.CONTACTS -> requestRuntimePermissions(activity, arrayOf(Manifest.permission.READ_CONTACTS), onComplete)
        Perm.NOTIFICATIONS -> {
            val runtimeGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                hasPermission(activity, Manifest.permission.POST_NOTIFICATIONS)
            if (!runtimeGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requestRuntimePermissions(activity, arrayOf(Manifest.permission.POST_NOTIFICATIONS)) {
                    if (!NotificationManagerCompat.from(activity).areNotificationsEnabled()) {
                        openAppNotificationSettings(activity)
                    }
                    onComplete()
                }
            } else if (!NotificationManagerCompat.from(activity).areNotificationsEnabled()) {
                openAppNotificationSettings(activity)
            } else {
                onComplete()
            }
        }

        Perm.LOCAL_NETWORK -> {
            if (Build.VERSION.SDK_INT >= API_LOCAL_NETWORK) {
                requestRuntimePermissions(activity, arrayOf(Manifest.permission.ACCESS_LOCAL_NETWORK), onComplete)
            } else {
                onComplete()
            }
        }

        Perm.OVERLAY -> openSettings(
            activity,
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri(activity)),
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
        )

        Perm.NOTIF_LISTENER -> openSettings(
            activity,
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
        )

        Perm.VPN -> requestVpn(activity, onComplete)
        Perm.USAGE -> openSettings(
            activity,
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, packageUri(activity)),
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
        )

        Perm.BATTERY -> openSettings(
            activity,
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri(activity)),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        )
    }
}

private fun phonePermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS)
    } else {
        arrayOf(Manifest.permission.READ_PHONE_STATE)
    }

private fun hasPermission(ctx: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED

private fun hasUsageAccess(ctx: Context): Boolean {
    val appOps = ctx.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
    } else {
        @Suppress("DEPRECATION")
        appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
    }
    return mode == AppOpsManager.MODE_ALLOWED
}

private fun requestCallScreeningRole(activity: ComponentActivity, onComplete: () -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        onComplete()
        return
    }
    val roleManager = activity.getSystemService(RoleManager::class.java)
    if (roleManager == null || roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
        onComplete()
        return
    }
    if (roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
        launchForResult(activity, roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)) {
            onComplete()
        }
    } else {
        openSettings(activity, Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        onComplete()
    }
}

private fun requestVpn(activity: ComponentActivity, onComplete: () -> Unit) {
    val prepareIntent = runCatching { VpnService.prepare(activity) }.getOrNull()
    if (prepareIntent == null) {
        if (Perm.VPN.granted(activity)) {
            runCatching { activity.startService(Intent(activity, DnsVpnService::class.java)) }
        }
        onComplete()
        return
    }
    launchForResult(activity, prepareIntent) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            runCatching { activity.startService(Intent(activity, DnsVpnService::class.java)) }
        }
        onComplete()
    }
}

private fun requestRuntimePermissions(
    activity: ComponentActivity,
    permissions: Array<String>,
    onComplete: () -> Unit,
) {
    val key = "fp_perm_${nextLaunchId.incrementAndGet()}"
    var launcher: ActivityResultLauncher<Array<String>>? = null
    launcher = activity.activityResultRegistry.register(
        key,
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        launcher?.unregister()
        onComplete()
    }
    runCatching {
        launcher.launch(permissions)
    }.onFailure {
        launcher.unregister()
        onComplete()
    }
}

private fun launchForResult(
    activity: ComponentActivity,
    intent: Intent,
    onResult: (ActivityResult) -> Unit,
) {
    val key = "fp_perm_${nextLaunchId.incrementAndGet()}"
    var launcher: ActivityResultLauncher<Intent>? = null
    launcher = activity.activityResultRegistry.register(
        key,
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        launcher?.unregister()
        onResult(result)
    }
    runCatching {
        launcher.launch(intent)
    }.onFailure {
        launcher.unregister()
    }
}

fun openAppNotificationSettings(activity: ComponentActivity) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(activity))
    }
    openSettings(activity, intent, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(activity)))
}

private fun openSettings(activity: ComponentActivity, primary: Intent, fallback: Intent? = null) {
    val launched = runCatching { activity.startActivity(primary) }.isSuccess
    if (!launched && fallback != null) {
        runCatching { activity.startActivity(fallback) }
    }
}

private fun packageUri(ctx: Context): Uri = Uri.parse("package:${ctx.packageName}")
