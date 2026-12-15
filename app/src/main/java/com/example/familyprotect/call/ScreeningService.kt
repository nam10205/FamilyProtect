package com.example.familyprotect.call

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import com.example.familyprotect.core.DeviceContacts
import com.example.familyprotect.core.EventBus
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.ProtectionPrefs
import com.example.familyprotect.core.Services
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.event

class ScreeningService : CallScreeningService() {
    override fun onScreenCall(callDetails: Call.Details) {
        CallModule.onScreeningServiceCalled(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            callDetails.callDirection != Call.Details.DIRECTION_INCOMING
        ) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val phone = callDetails.handle?.schemeSpecificPart?.takeIf { it.isNotBlank() }
        CallMonitor.lastIncoming = phone

        val decider = ScreeningDecider(
            isWhitelisted = { FamilyStore.isWhitelisted(it) || DeviceContacts.isSavedContact(this, it) },
            isBlocked = Services.blocklist::isPhoneBlocked,
            isTempBlocked = FamilyStore::isTempBlocked,
            isEnabled = { ProtectionPrefs.callFilter.value },
        )
        val decision = decider.decide(phone)
        if (decision == Decision.ALLOW) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        if (decision == Decision.OVERLAY &&
            CallModule.burstRule.onIncoming(phone, System.currentTimeMillis())
        ) {
            respondToCall(callDetails, rejectResponse())
            EventBus.report(
                event(
                    type = EventType.CALL_BURST,
                    severity = Severity.DANGER,
                    title = "Một số lạ gọi dồn dập 3 lần trong 10 phút",
                    phone = phone,
                ),
            )
            Services.call.callFamily(LegacyCallController.BURST_REASON, phone)
            return
        }

        when (decision) {
            Decision.REJECT -> {
                respondToCall(callDetails, rejectResponse())
                EventBus.report(
                    event(
                        type = EventType.CALL_BLOCKED,
                        severity = Severity.WARN,
                        title = "Đã chặn cuộc gọi lừa đảo",
                        phone = phone,
                    ),
                )
            }

            Decision.OVERLAY -> {
                respondToCall(callDetails, CallResponse.Builder().build())
                OverlayService.showIncoming(this, phone)
            }

            Decision.ALLOW -> respondToCall(callDetails, CallResponse.Builder().build())
        }
    }

    private fun rejectResponse(): CallResponse =
        CallResponse.Builder()
            .setDisallowCall(true)
            .setRejectCall(true)
            .setSkipNotification(false)
            .build()
}
