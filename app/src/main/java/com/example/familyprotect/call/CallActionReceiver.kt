package com.example.familyprotect.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.familyprotect.core.Services

class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_SOS) return

        val phone = intent.getStringExtra(EXTRA_PHONE)
            ?: CallMonitor.state.value?.phone
            ?: CallMonitor.lastIncoming
        val isRinging = intent.getBooleanExtra(EXTRA_IS_RINGING, false)

        if (isRinging) {
            Services.call.rejectRinging()
            Services.call.callFamily("Từ chối cuộc gọi lạ", phone)
        } else {
            Services.call.endActive()
            Services.call.callFamily("Tắt cuộc gọi đang nói", phone)
        }

        CallMonitor.clearIncoming()
        OverlayService.hide(context)
        CallNotifications.cancelCallAlert(context)
    }

    companion object {
        const val ACTION_SOS = "com.example.familyprotect.call.ACTION_SOS"
        const val EXTRA_PHONE = "phone"
        const val EXTRA_IS_RINGING = "is_ringing"
    }
}
