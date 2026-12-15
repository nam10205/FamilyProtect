package com.example.familyprotect.core

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Single source of truth for dialing a trusted family contact safely across Home, Family,
 * Verify, Check Result, Activity, and Incident screens.
 *
 * Always re-reads the contact by stable [FamilyContact.id] and verifies [FamilyContact.version]
 * & [FamilyContact.phone] before opening [Intent.ACTION_DIAL]. Never falls back to a stale phone,
 * and never concludes a call or identity verification succeeded merely because the dialer opened.
 */
object TrustedContactDialUseCase {

    sealed interface DialCheckResult {
        data class Ready(val contact: FamilyContact, val dialUri: String) : DialCheckResult
        data class Changed(val shown: FamilyContact, val latest: FamilyContact) : DialCheckResult
        data class Missing(val shown: FamilyContact) : DialCheckResult
        data class InvalidPhone(val contact: FamilyContact) : DialCheckResult
    }

    fun prepareDial(shown: FamilyContact): DialCheckResult {
        val latest = FamilyStore.findContactById(shown.id)
            ?: return DialCheckResult.Missing(shown)
        if (latest.version != shown.version ||
            latest.phone != shown.phone ||
            !latest.name.equals(shown.name, ignoreCase = false)
        ) {
            return DialCheckResult.Changed(shown = shown, latest = latest)
        }
        return validateForDial(latest)
    }

    fun validateForDial(contact: FamilyContact): DialCheckResult {
        val normalized = Phones.normalize(contact.phone)
        if (normalized.isEmpty()) {
            return DialCheckResult.InvalidPhone(contact)
        }
        return DialCheckResult.Ready(contact = contact, dialUri = "tel:$normalized")
    }

    fun executeDial(
        context: Context,
        ready: DialCheckResult.Ready,
        vi: Boolean,
        launchDialer: (Intent) -> Unit = { intent -> context.startActivity(intent) },
    ): Boolean {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse(ready.dialUri))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launched = runCatching { launchDialer(intent) }.isSuccess
        if (launched) {
            // Opening the Android dialer is NEVER treated as a completed call or verified identity
            SupportRequestStore.recordActivity(
                kind = ActivityKind.FAMILY_VERIFY,
                title = if (vi) {
                    "Bắt đầu gọi xác minh: ${ready.contact.name}"
                } else {
                    "Started verification call: ${ready.contact.name}"
                },
                statusLabel = if (vi) {
                    "Đã mở trình quay số (chưa xác nhận kết quả)"
                } else {
                    "Opened dialer (outcome unconfirmed)"
                },
            )
        }
        return launched
    }
}
