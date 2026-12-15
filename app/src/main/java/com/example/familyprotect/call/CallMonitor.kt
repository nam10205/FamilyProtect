package com.example.familyprotect.call

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.familyprotect.core.DeviceContacts
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.Phones
import com.example.familyprotect.core.ProtectionPrefs
import com.example.familyprotect.core.Screens
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.event
import com.example.familyprotect.core.risk.AdaptiveInterventionEngine
import com.example.familyprotect.core.risk.RiskSessionManager
import com.example.familyprotect.core.risk.SessionDecision
import com.example.familyprotect.ui.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

object CallMonitor {
    private const val TAG = "CallMonitor"
    private const val COMBO_CHECK_INTERVAL_MS = 5_000L

    @Volatile
    var lastIncoming: String? = null

    @Volatile
    private var appCtx: Context? = null

    @Volatile
    private var wasRinging = false

    @Volatile
    private var lastCallState = TelephonyManager.CALL_STATE_IDLE

    private val stateLock = Any()
    private val registered = AtomicBoolean(false)

    // TelephonyManager keeps only a weak reference to the callback or listener. Without a strong
    // reference here it gets garbage collected and call state updates silently stop arriving.
    private var callStateCallback: Any? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var comboJob: Job? = null

    private val _state = MutableStateFlow<CallState?>(null)
    val state: StateFlow<CallState?> = _state.asStateFlow()

    internal fun initContext(ctx: Context) {
        appCtx = ctx.applicationContext ?: ctx
    }

    fun clearIncoming() {
        synchronized(stateLock) {
            wasRinging = false
            lastIncoming = null
        }
    }

    @SuppressLint("MissingPermission")
    fun start(ctx: Context) {
        val context = ctx.applicationContext ?: ctx
        appCtx = context
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_PHONE_STATE,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        if (!registered.compareAndSet(false, true)) return

        val tm = context.getSystemService(TelephonyManager::class.java)
        if (tm == null) {
            registered.set(false)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) {
                        handleCallState(context, state)
                    }
                }
                callStateCallback = callback
                tm.registerTelephonyCallback(context.mainExecutor, callback)
            } catch (e: SecurityException) {
                Log.w(TAG, "Failed to register TelephonyCallback", e)
                registered.set(false)
            }
        } else {
            Handler(Looper.getMainLooper()).post {
                try {
                    @Suppress("DEPRECATION")
                    val listener = object : PhoneStateListener() {
                        @Deprecated("Deprecated in Java")
                        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                            handleCallState(context, state)
                        }
                    }
                    @Suppress("DEPRECATION")
                    callStateCallback = listener
                    tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
                } catch (e: SecurityException) {
                    Log.w(TAG, "Failed to register PhoneStateListener", e)
                    registered.set(false)
                }
            }
        }
    }

    fun appsSince(start: Long): Set<String> {
        val context = appCtx ?: return emptySet()
        if (!hasUsageAccess(context)) return emptySet()
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptySet()

        val now = System.currentTimeMillis()
        if (start <= 0L || now < start) return emptySet()

        val resumedType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            UsageEvents.Event.ACTIVITY_RESUMED
        } else {
            @Suppress("DEPRECATION")
            UsageEvents.Event.MOVE_TO_FOREGROUND
        }

        return runCatching {
            val events = usm.queryEvents(start, now) ?: return emptySet()
            val pkgs = LinkedHashSet<String>()
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == resumedType && !event.packageName.isNullOrBlank()) {
                    pkgs += event.packageName
                }
            }
            pkgs
        }.getOrElse {
            Log.w(TAG, "UsageStatsManager.queryEvents failed", it)
            emptySet()
        }
    }

    private fun handleCallState(ctx: Context, callState: Int) {
        var shouldShowBubble = false
        var bubblePhone: String? = null
        var shouldHideAll = false

        synchronized(stateLock) {
            when (callState) {
                TelephonyManager.CALL_STATE_RINGING -> {
                    wasRinging = true
                    lastCallState = callState
                    val phone = lastIncoming
                    _state.value = CallState(
                        active = false,
                        phone = phone,
                        startedAt = 0L,
                        unknown = isUnknown(phone),
                    )
                }

                TelephonyManager.CALL_STATE_OFFHOOK -> {
                    if (lastCallState == TelephonyManager.CALL_STATE_OFFHOOK) return
                    lastCallState = callState
                    val isIncoming = wasRinging
                    wasRinging = false
                    val phone = if (isIncoming) lastIncoming else null
                    val unknown = isIncoming && isUnknown(phone)
                    val startedAt = System.currentTimeMillis()
                    val activeState = CallState(
                        active = true,
                        phone = phone,
                        startedAt = startedAt,
                        unknown = unknown,
                    )
                    _state.value = activeState

                    comboJob?.cancel()
                    if (unknown) {
                        shouldShowBubble = shouldShowUnknownCallOverlay(unknown, ProtectionPrefs.callFilter.value)
                        bubblePhone = phone
                        val session = RiskSessionManager.onUnknownCallStarted(
                            phone = phone,
                            nowMs = startedAt,
                            enabled = ProtectionPrefs.bankGuard.value || ProtectionPrefs.callFilter.value,
                        )
                        comboJob = if (session != null && ProtectionPrefs.bankGuard.value) {
                            startSessionMonitorLoop(session.startedAt)
                        } else {
                            null
                        }
                    } else {
                        comboJob = null
                    }
                }

                TelephonyManager.CALL_STATE_IDLE -> {
                    val prev = lastCallState
                    lastCallState = callState
                    wasRinging = false
                    lastIncoming = null
                    val endDecision = RiskSessionManager.onCallEnded()
                    if (endDecision is SessionDecision.StopMonitoring) {
                        comboJob?.cancel()
                        comboJob = null
                    }
                    _state.value = null
                    if (prev != TelephonyManager.CALL_STATE_IDLE) {
                        shouldHideAll = true
                    }
                }
            }
        }

        if (shouldShowBubble) {
            OverlayService.showBubble(ctx)
            CallNotifications.showOngoingCallAlert(ctx, bubblePhone)
        } else if (shouldHideAll) {
            OverlayService.hide(ctx)
            CallNotifications.cancelCallAlert(ctx)
        }
    }

    private fun startSessionMonitorLoop(sessionStartedAt: Long): Job = scope.launch {
        while (isActive) {
            val pollWaitMs = RiskSessionManager.recommendedPollIntervalMs(FamilyStore.comboMinSeconds)
            if (pollWaitMs <= 0L) break
            delay(pollWaitMs)

            val apps = appsSince(sessionStartedAt)
            when (
                val decision = RiskSessionManager.onForegroundAppsObserved(
                    resumedPkgs = apps,
                    minCallSeconds = FamilyStore.comboMinSeconds,
                    bankGuardEnabled = ProtectionPrefs.bankGuard.value,
                )
            ) {
                is SessionDecision.StopMonitoring -> break
                SessionDecision.NoAction -> Unit
                is SessionDecision.InterveneLocal -> {
                    val label = decision.appLabel ?: "Ngân hàng"
                    val pkg = decision.packageName ?: ""
                    val title = decision.explanationLinesVi.firstOrNull()
                        ?: "Phát hiện đang nghe số lạ và mở $label"
                    // Strictly local intervention — never upload banking app usage automatically
                    EventBus.recordLocalOnly(
                        event(
                            type = EventType.COMBO_RISK,
                            severity = Severity.DANGER,
                            title = title,
                            detail = decision.explanationLinesVi.joinToString(" · "),
                            phone = decision.phone,
                            pkg = pkg.ifEmpty { null },
                        ),
                    )
                    val policyDecision = AdaptiveInterventionEngine.decideForSession(
                        sessionDecision = decision,
                        hasTrustedContacts = FamilyStore.contacts.value.isNotEmpty(),
                        hasActiveSupporter = FamilyStore.paired,
                    )
                    appCtx?.let { ctx ->
                        CallNotifications.showComboRiskAlert(ctx, decision.phone, label, pkg)
                        Screens.open(
                            ctx,
                            Screen.Bank,
                            mapOf(
                                "real" to "1",
                                "sessionId" to decision.sessionId,
                                "phone" to (decision.phone ?: ""),
                                "bank" to label,
                                "pkg" to pkg,
                                "reasons" to decision.explanationLinesVi.joinToString("\n"),
                                "interventionAction" to policyDecision.action.name,
                            ),
                        )
                    }
                    break
                }
            }
        }
    }

    internal fun shouldShowUnknownCallOverlay(unknown: Boolean, callFilterEnabled: Boolean): Boolean =
        unknown && callFilterEnabled

    private fun isUnknown(phone: String?): Boolean {
        val norm = phone?.let(Phones::normalize).orEmpty()
        if (norm.isEmpty()) return true
        if (FamilyStore.isWhitelisted(norm)) return false
        return appCtx?.let { DeviceContacts.isSavedContact(it, norm) } != true
    }

    private fun hasUsageAccess(ctx: Context): Boolean {
        val appOps = ctx.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                ctx.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                ctx.packageName,
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }
}
