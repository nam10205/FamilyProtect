package com.example.familyprotect.core

import com.example.familyprotect.shield.Domains

/**
 * Shared Privacy & Sharing Policy Engine used across collection, persistence,
 * support-request formatting, and remote sharing.
 * Ensures raw SMS text, full URLs with query tokens, OTPs, and bank account numbers
 * are stripped before storing locally or sending to linked supporters.
 */
object PrivacyPolicyEngine {
    private val URL_IN_TEXT_REGEX = Regex("""https?://[^\s<>"'\[\]]+""", RegexOption.IGNORE_CASE)
    private val OTP_CONTEXT_REGEX = Regex(
        """(?i)\b(?:m[aã]\s*(?:xác\s*thực|xac\s*thuc|xác\s*nhận|xac\s*nhan|otp|code)?|otp|passcode|pin)\b\s*(?:là|la|:|=|is)?\s*\d{4,8}\b""",
    )
    private val STANDALONE_OTP_REGEX = Regex("""(?<!\d)\d{6}(?!\d)""")
    private val BANK_OR_CARD_REGEX = Regex("""(?<!\d)\d{10,19}(?!\d)""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    private val CALL_PHONE_EVENTS = setOf(
        EventType.CALL_SOS,
        EventType.CALL_BURST,
        EventType.CALL_BLOCKED,
        EventType.COMBO_RISK,
    )

    /** Extracts lowercase domain-only host, discarding scheme, userinfo, path, query, and fragment. */
    fun sanitizeDomainOnly(rawUrl: String?): String? {
        val raw = rawUrl?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return Domains.fromUrl(raw)
    }

    /** Redacts embedded full URLs (domain-only), OTP/PIN codes, and long account/card numbers. */
    fun redactSensitiveText(raw: String, maxLen: Int = 160): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        var out = URL_IN_TEXT_REGEX.replace(trimmed) { m ->
            sanitizeDomainOnly(m.value) ?: "[link]"
        }
        out = OTP_CONTEXT_REGEX.replace(out, "[OTP]")
        out = BANK_OR_CARD_REGEX.replace(out, "[STK]")
        out = STANDALONE_OTP_REGEX.replace(out, "[OTP]")
        out = WHITESPACE_REGEX.replace(out, " ").trim()
        return if (out.length <= maxLen) out else out.take(maxLen - 1).trimEnd() + "…"
    }

    /** Strips sensitive tokens from an event before storing in local history. */
    fun sanitizeEventForLocal(e: Event): Event = e.copy(
        title = redactSensitiveText(e.title, maxLen = 120),
        detail = redactSensitiveText(e.detail, maxLen = 160),
        url = sanitizeDomainOnly(e.url),
    )

    /** Applies local sanitization and enforces sharing field boundaries before queuing/sending. */
    fun sanitizeEventForSharing(e: Event): Event {
        val base = sanitizeEventForLocal(e)
        return base.copy(
            phone = if (base.type in CALL_PHONE_EVENTS) base.phone?.trim()?.takeIf { it.isNotEmpty() } else null,
        )
    }

    /** Sanitizes user-initiated support request summary and caps reasons to 3 short items. */
    fun sanitizeSupportPayload(situation: String, reasons: List<String>): Pair<String, List<String>> {
        val cleanSituation = redactSensitiveText(situation, maxLen = 120)
        val cleanReasons = reasons
            .map { redactSensitiveText(it, maxLen = 120) }
            .filter { it.isNotEmpty() }
            .take(3)
        return cleanSituation to cleanReasons
    }

    fun canStoreHistory(historyEnabled: Boolean): Boolean = historyEnabled

    fun canShareAlert(
        paired: Boolean,
        shareAlertsEnabled: Boolean,
        pendingServerRevoke: Boolean,
        consentSyncPending: Boolean = false,
    ): Boolean = paired && shareAlertsEnabled && !pendingServerRevoke && !consentSyncPending

    fun canSendSupportRequest(
        paired: Boolean,
        shareHelpRequestsEnabled: Boolean,
        pendingServerRevoke: Boolean,
        consentSyncPending: Boolean = false,
    ): Boolean = paired && shareHelpRequestsEnabled && !pendingServerRevoke && !consentSyncPending
}
