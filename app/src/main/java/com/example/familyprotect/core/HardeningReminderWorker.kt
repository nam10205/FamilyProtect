package com.example.familyprotect.core

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.familyprotect.MainActivity
import com.example.familyprotect.R
import com.example.familyprotect.ui.Perm
import com.example.familyprotect.ui.Screen
import com.example.familyprotect.ui.granted
import java.util.concurrent.TimeUnit

enum class ReminderCadence(val days: Long) {
    OFF(0L),
    EVERY_14_DAYS(14L),
    EVERY_30_DAYS(30L),
    ;

    companion object {
        fun fromDays(days: Long): ReminderCadence = when (days) {
            14L -> EVERY_14_DAYS
            30L -> EVERY_30_DAYS
            else -> OFF
        }
    }
}

object HardeningReminderScheduler {
    private const val PREFS_NAME = "fp_hardening"
    private const val KEY_REMINDER_DAYS = "reminder_days"
    const val WORK_NAME = "fp_hardening_reminder"

    fun getCadence(ctx: Context): ReminderCadence {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return ReminderCadence.fromDays(prefs.getLong(KEY_REMINDER_DAYS, 0L))
    }

    fun setCadence(ctx: Context, cadence: ReminderCadence) {
        val appCtx = ctx.applicationContext ?: ctx
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_REMINDER_DAYS, cadence.days)
            .apply()

        runCatching {
            val wm = WorkManager.getInstance(appCtx)
            if (cadence == ReminderCadence.OFF) {
                wm.cancelUniqueWork(WORK_NAME)
            } else {
                val request = PeriodicWorkRequestBuilder<HardeningReminderWorker>(
                    cadence.days,
                    TimeUnit.DAYS,
                ).build()
                wm.enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request,
                )
            }
        }
    }
}

class HardeningReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    @SuppressLint("MissingPermission")
    override suspend fun doWork(): Result {
        if (HardeningReminderScheduler.getCadence(applicationContext) == ReminderCadence.OFF) {
            return Result.success()
        }
        if (!Perm.NOTIFICATIONS.granted(applicationContext)) {
            return Result.success()
        }

        val manager = applicationContext.getSystemService(NotificationManager::class.java)
            ?: return Result.success()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(CHANNEL_ID) == null
        ) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Nhắc kiểm tra an toàn định kỳ",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
        }

        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(Screens.EXTRA_SCREEN, Screen.Hardening.name)
            putExtra(Screens.EXTRA_ARGS, Bundle())
        }
        val pi = PendingIntent.getActivity(
            applicationContext,
            NOTIF_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notif = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fp)
            .setContentTitle("Đến lịch rà soát an toàn điện thoại")
            .setContentText("Mở để kiểm tra nhanh Play Protect, Chrome và liên hệ tin cậy.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(NOTIF_ID, notif)
        }
        return Result.success()
    }

    private companion object {
        const val CHANNEL_ID = "hardening_reminders"
        const val NOTIF_ID = 5001
    }
}
