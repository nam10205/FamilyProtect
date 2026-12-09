package com.example.familyprotect.shield

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.event
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Periodically checks enabled accessibility services and alerts when a new package gains access.
 */
class A11yWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val manager = applicationContext.getSystemService(AccessibilityManager::class.java)
            ?: return Result.success()
        val enabled = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        val currentPackages = enabled
            .mapNotNull { it.resolveInfo?.serviceInfo?.packageName }
            .filter { it.isNotBlank() && it != applicationContext.packageName }
            .toSet()

        val stateFile = File(applicationContext.filesDir, STATE_FILE)
        val newlyEnabled = diffAndSaveEnabledPackages(currentPackages, stateFile)
        for (pkg in newlyEnabled) {
            val appName = resolveAppLabel(pkg)
            EventBus.report(
                event(
                    type = EventType.A11Y_ENABLED,
                    severity = Severity.DANGER,
                    title = "Ứng dụng $appName vừa được bật quyền trợ năng",
                    pkg = pkg,
                ),
            )
        }
        return Result.success()
    }

    private fun resolveAppLabel(pkg: String): String = runCatching {
        val pm = applicationContext.packageManager
        val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(pkg, 0)
        }
        appInfo.loadLabel(pm).toString().takeIf { it.isNotBlank() } ?: pkg
    }.getOrDefault(pkg)

    companion object {
        const val WORK_NAME = "a11y-check"
        private const val STATE_FILE = "shield_a11y.json"
        private const val INTERVAL_MINUTES = 15L
        private val json = Json { ignoreUnknownKeys = true }

        fun schedule(ctx: Context) {
            val appCtx = ctx.applicationContext ?: ctx
            val request = PeriodicWorkRequestBuilder<A11yWorker>(
                INTERVAL_MINUTES,
                TimeUnit.MINUTES,
            ).build()
            WorkManager.getInstance(appCtx).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        internal fun diffAndSaveEnabledPackages(current: Set<String>, stateFile: File): Set<String> {
            val isFirstRun = !stateFile.exists()
            val previous = if (!isFirstRun) {
                runCatching {
                    json.decodeFromString<Set<String>>(stateFile.readText())
                }.getOrDefault(emptySet())
            } else {
                emptySet()
            }

            runCatching {
                stateFile.parentFile?.mkdirs()
                stateFile.writeText(json.encodeToString(current))
            }

            return if (isFirstRun) emptySet() else current - previous
        }
    }
}
