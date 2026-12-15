package com.example.familyprotect.call

import android.content.Context
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.Screens
import com.example.familyprotect.core.Services
import com.example.familyprotect.ui.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

object CallModule {
    val burstRule = BurstRule()
    private val callScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun install(ctx: Context) {
        val appCtx = ctx.applicationContext ?: ctx
        CallMonitor.initContext(appCtx)
        CallNotifications.ensureChannels(appCtx)

        val telecom = AndroidTelecom(appCtx)
        val sequencer = CallSequencer(
            scope = callScope,
            dial = telecom::placeCall,
            callEnded = { CallMonitor.state.value?.active != true },
        )

        Services.call = LegacyCallController(
            telecom = telecom,
            sequencer = { contacts ->
                CallMonitor.start(appCtx)
                sequencer.start(contacts)
            },
            report = EventBus::report,
            openDontPay = { phone ->
                Screens.open(appCtx, Screen.DontPay, mapOf("phone" to (phone ?: "")))
            },
            currentCall = { CallMonitor.state.value },
            appsSince = CallMonitor::appsSince,
            onCancelSequencer = sequencer::cancel,
        )

        CallMonitor.start(appCtx)
    }

    internal fun onScreeningServiceCalled(ctx: Context) {
        CallMonitor.start(ctx)
    }
}
