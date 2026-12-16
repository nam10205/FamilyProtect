package com.example.familyprotect.call

import android.content.Context
import android.provider.Settings
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.Screens
import com.example.familyprotect.core.Services
import com.example.familyprotect.ui.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

object CallModule {
    val burstRule = BurstRule()
    private val callScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var zaloObserverJob: Job? = null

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
        )

        CallMonitor.start(appCtx)
        zaloObserverJob?.cancel()
        zaloObserverJob = observeZaloCalls(
            scope = callScope,
            canDrawOverlays = { Settings.canDrawOverlays(appCtx) },
            showBubble = { OverlayService.showBubble(appCtx) },
            hideBubble = { OverlayService.hide(appCtx) },
        )
    }

    internal fun onScreeningServiceCalled(ctx: Context) {
        CallMonitor.start(ctx)
    }

    /** Shows the SOS bubble after [CallTimer.SHOW_AFTER_MS] for active stranger Zalo calls, and hides it when ended. */
    internal fun observeZaloCalls(
        scope: CoroutineScope,
        canDrawOverlays: () -> Boolean,
        showBubble: () -> Unit,
        hideBubble: () -> Unit,
        now: () -> Long = System::currentTimeMillis,
    ): Job = scope.launch {
        var prevChannel: CallChannel? = null
        StrangerCalls.current.collectLatest { call ->
            val prev = prevChannel
            prevChannel = call?.channel

            if (call == null) {
                if (prev == CallChannel.ZALO) {
                    hideBubble()
                }
                return@collectLatest
            }

            if (call.channel != CallChannel.ZALO) {
                return@collectLatest
            }

            val remaining = (call.startedAt + CallTimer.SHOW_AFTER_MS) - now()
            if (remaining > 0L) {
                delay(remaining)
            }
            if (canDrawOverlays()) {
                showBubble()
            }
        }
    }
}
