package com.example.familyprotect.core

import android.app.KeyguardManager
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.provider.Settings
import com.example.familyprotect.ui.Perm
import com.example.familyprotect.ui.granted

data class DeviceSafetyReport(
    val screenLockEnabled: Boolean,
    val notificationsEnabled: Boolean,
    val usbDebuggingEnabled: Boolean,
    val playStoreInstalled: Boolean,
    val chromeInstalled: Boolean,
    val trustedContactsCount: Int,
    val playProtectCheckedDate: String?,
    val chromeSafeCheckedDate: String?,
    val unknownSourcesCheckedDate: String?,
)

/**
 * Verifies observable local device safety signals using only standard read-only APIs
 * (no new monitoring permissions) and pairs them with explicit manual self-check items
 * for OS/browser settings Android does not expose programmatically.
 */
object DeviceSafetyCheckup {

    fun evaluateDeviceSafety(ctx: Context, prefs: SharedPreferences): DeviceSafetyReport {
        val km = ctx.getSystemService(KeyguardManager::class.java)
        val screenLock = runCatching { km?.isDeviceSecure == true }.getOrDefault(false)
        val notifOn = Perm.NOTIFICATIONS.granted(ctx)
        val adbOn = runCatching {
            Settings.Global.getInt(ctx.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)

        return DeviceSafetyReport(
            screenLockEnabled = screenLock,
            notificationsEnabled = notifOn,
            usbDebuggingEnabled = adbOn,
            playStoreInstalled = isPackageInstalled(ctx, "com.android.vending"),
            chromeInstalled = isPackageInstalled(ctx, "com.android.chrome"),
            trustedContactsCount = FamilyStore.contacts.value.size,
            playProtectCheckedDate = if (prefs.getBoolean("play_protect", false)) prefs.getString("play_protect_date", null) else null,
            chromeSafeCheckedDate = if (prefs.getBoolean("chrome_safe", false)) prefs.getString("chrome_safe_date", null) else null,
            unknownSourcesCheckedDate = if (prefs.getBoolean("unknown_sources", false)) prefs.getString("unknown_sources_date", null) else null,
        )
    }

    /**
     * Returns `(verifiedOkCount, verifiedTotalChecks)` strictly for OS signals that Android
     * lets the app observe directly — never asserts an overall safety percentage.
     */
    fun summarizeCheckup(report: DeviceSafetyReport): Pair<Int, Int> {
        var ok = 0
        val total = 4
        if (report.screenLockEnabled) ok++
        if (report.notificationsEnabled) ok++
        if (!report.usbDebuggingEnabled) ok++
        if (report.trustedContactsCount > 0) ok++
        return ok to total
    }

    private fun isPackageInstalled(ctx: Context, pkg: String): Boolean =
        runCatching {
            @Suppress("DEPRECATION")
            ctx.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
        }.recoverCatching {
            @Suppress("DEPRECATION")
            ctx.packageManager.getPackageInfo(pkg, 0)
        }.isSuccess
}
