package com.example.familyprotect.shield

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.VpnService
import android.os.Build
import com.example.familyprotect.core.Services
import java.util.concurrent.atomic.AtomicBoolean

object ShieldModule {
    private val installed = AtomicBoolean(false)

    fun install(ctx: Context) {
        val appCtx = ctx.applicationContext ?: ctx
        Services.blocklist = BlocklistImpl.load(appCtx)

        if (installed.compareAndSet(false, true)) {
            val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
                addDataScheme("package")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appCtx.registerReceiver(ApkWatcher(), filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                appCtx.registerReceiver(ApkWatcher(), filter)
            }
        }

        A11yWorker.schedule(appCtx)
        if (runCatching { VpnService.prepare(appCtx) == null }.getOrDefault(false)) {
            DnsVpnService.start(appCtx)
        }
    }
}
