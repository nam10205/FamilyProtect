package com.example.familyprotect.call

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.util.Log

/**
 * Queries UsageStatsManager for the app most recently resumed in the foreground.
 */
object ForegroundApp {
    private const val TAG = "ForegroundApp"
    private const val LOOKBACK_MS = CallTimer.SHOW_AFTER_MS

    /** Returns the package of the most recent ACTIVITY_RESUMED event in the past 10 minutes, or null. */
    fun latest(ctx: Context, now: Long = System.currentTimeMillis()): String? {
        if (now <= 0L) return null
        val appCtx = ctx.applicationContext ?: ctx
        if (!CallMonitor.hasUsageAccess(appCtx)) return null
        val usm = appCtx.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return null

        val start = (now - LOOKBACK_MS).coerceAtLeast(0L)
        if (start >= now) return null

        val resumedType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            UsageEvents.Event.ACTIVITY_RESUMED
        } else {
            @Suppress("DEPRECATION")
            UsageEvents.Event.MOVE_TO_FOREGROUND
        }

        return runCatching {
            val events = usm.queryEvents(start, now) ?: return null
            var latestPkg: String? = null
            var latestTs = Long.MIN_VALUE
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == resumedType &&
                    !event.packageName.isNullOrBlank() &&
                    event.timeStamp >= latestTs
                ) {
                    latestTs = event.timeStamp
                    latestPkg = event.packageName
                }
            }
            latestPkg
        }.getOrElse {
            Log.w(TAG, "UsageStatsManager.queryEvents failed", it)
            null
        }
    }
}
