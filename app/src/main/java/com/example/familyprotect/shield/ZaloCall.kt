package com.example.familyprotect.shield

enum class ZaloCallPhase { NONE, RINGING, ACTIVE }

/**
 * Classifies Zalo notifications into call phases without altering message scanning.
 */
object ZaloCall {
    /** Classifies a Zalo notification as no call, ringing, or active ongoing call. */
    fun phase(
        category: String?,
        title: String,
        text: String,
        ongoing: Boolean,
        hasFullScreen: Boolean,
        usesChronometer: Boolean,
    ): ZaloCallPhase {
        if (!NotifScanner.isZaloCall(category, title, text, ongoing, hasFullScreen)) {
            return ZaloCallPhase.NONE
        }
        return if (usesChronometer || (ongoing && !hasFullScreen)) {
            ZaloCallPhase.ACTIVE
        } else {
            ZaloCallPhase.RINGING
        }
    }
}
