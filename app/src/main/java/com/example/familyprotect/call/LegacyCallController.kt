package com.example.familyprotect.call

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.familyprotect.core.CallController
import com.example.familyprotect.core.Event
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.event

interface Telecom {
    fun endCall(): Boolean
    fun placeCall(phone: String)
}

class AndroidTelecom(ctx: Context) : Telecom {
    private val appCtx = ctx.applicationContext ?: ctx
    private val telecomManager = appCtx.getSystemService(TelecomManager::class.java)

    @SuppressLint("MissingPermission")
    override fun endCall(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val granted = ContextCompat.checkSelfPermission(
            appCtx,
            Manifest.permission.ANSWER_PHONE_CALLS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return false
        return try {
            @Suppress("DEPRECATION")
            telecomManager?.endCall() == true
        } catch (e: SecurityException) {
            Log.w(TAG, "endCall failed due to missing permission", e)
            false
        }
    }

    @SuppressLint("MissingPermission")
    override fun placeCall(phone: String) {
        val uri = Uri.fromParts("tel", phone, null)
        val granted = ContextCompat.checkSelfPermission(
            appCtx,
            Manifest.permission.CALL_PHONE,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            Log.w(TAG, "CALL_PHONE not granted; opening system dialer")
            openDialer(uri)
            return
        }
        try {
            telecomManager?.placeCall(uri, Bundle())
        } catch (e: SecurityException) {
            Log.w(TAG, "placeCall failed; falling back to system dialer", e)
            openDialer(uri)
        }
    }

    private fun openDialer(uri: Uri) {
        runCatching {
            val intent = Intent(Intent.ACTION_DIAL, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appCtx.startActivity(intent)
        }.onFailure {
            Log.w(TAG, "Failed to open dialer", it)
        }
    }

    private companion object {
        const val TAG = "AndroidTelecom"
    }
}

class LegacyCallController(
    private val telecom: Telecom,
    private val sequencer: (List<FamilyContact>) -> Unit,
    private val report: (Event) -> Unit = EventBus::report,
    private val openDontPay: (String?) -> Unit,
    private val currentCall: () -> CallState? = { null },
    private val appsSince: (Long) -> Set<String> = { emptySet() },
    private val now: () -> Long = System::currentTimeMillis,
    private val onCancelSequencer: () -> Unit = {},
) : CallController {
    @Volatile
    private var lastEndFailed = false

    override fun rejectRinging(): Boolean {
        val ended = telecom.endCall()
        lastEndFailed = !ended
        return ended
    }

    override fun endActive(): Boolean {
        val ended = telecom.endCall()
        lastEndFailed = !ended
        return ended
    }

    override fun callFamily(reason: String, phone: String?) {
        val call = currentCall()
        val endFailed = lastEndFailed
        lastEndFailed = false

        if (!phone.isNullOrBlank()) {
            FamilyStore.blockFor24h(phone)
        }

        if (reason != BURST_REASON) {
            reportSos(reason, phone, call, endFailed)
        }

        val contacts = FamilyStore.contacts.value
        if (contacts.isNotEmpty()) {
            sequencer(contacts)
        }

        if (reason != HOME_REASON) {
            openDontPay(phone)
        }
    }

    override fun cancelFamilyCall() {
        onCancelSequencer()
        telecom.endCall()
    }

    private fun reportSos(
        reason: String,
        phone: String?,
        call: CallState?,
        endFailed: Boolean,
    ) {
        val durationSec = if (call != null && call.startedAt > 0L) {
            ((now() - call.startedAt).coerceAtLeast(0L)) / 1000L
        } else {
            0L
        }
        val openedApps = if (call != null && call.startedAt > 0L) {
            appsSince(call.startedAt)
        } else {
            emptySet()
        }

        val detailParts = mutableListOf(reason, "thời lượng $durationSec giây")
        if (endFailed) {
            detailParts += "không ngắt được cuộc gọi"
        }
        if (openedApps.isNotEmpty()) {
            val labels = openedApps.map { RiskyApps.labelOf(it) ?: it }.distinct()
            detailParts += "đã mở: ${labels.joinToString(", ")}"
        }

        report(
            event(
                type = EventType.CALL_SOS,
                severity = Severity.DANGER,
                title = "Bố/mẹ vừa bấm gọi con",
                detail = detailParts.joinToString("; "),
                phone = phone,
            ),
        )
    }

    companion object {
        const val BURST_REASON = "Gọi dồn dập"
        const val HOME_REASON = "Bố/mẹ bấm gọi con"
    }
}
