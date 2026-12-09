package com.example.familyprotect.call

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder

class OverlayService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_SHOW_INCOMING = "com.example.familyprotect.call.SHOW_INCOMING"
        const val ACTION_SHOW_BUBBLE = "com.example.familyprotect.call.SHOW_BUBBLE"
        const val ACTION_HIDE = "com.example.familyprotect.call.HIDE"
        const val EXTRA_PHONE = "phone"

        fun showIncoming(ctx: Context, phone: String?) {
            val intent = Intent(ctx, OverlayService::class.java).apply {
                action = ACTION_SHOW_INCOMING
                putExtra(EXTRA_PHONE, phone)
            }
            runCatching { ctx.startService(intent) }
        }

        fun showBubble(ctx: Context) {
            val intent = Intent(ctx, OverlayService::class.java).apply {
                action = ACTION_SHOW_BUBBLE
            }
            runCatching { ctx.startService(intent) }
        }

        fun hide(ctx: Context) {
            val intent = Intent(ctx, OverlayService::class.java).apply {
                action = ACTION_HIDE
            }
            runCatching { ctx.startService(intent) }
        }
    }
}
