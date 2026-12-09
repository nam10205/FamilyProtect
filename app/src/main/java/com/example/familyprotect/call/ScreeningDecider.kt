package com.example.familyprotect.call

import com.example.familyprotect.core.Phones

enum class Decision { ALLOW, REJECT, OVERLAY }

/**
 * Pure decision logic for incoming call screening.
 */
class ScreeningDecider(
    private val isWhitelisted: (String) -> Boolean,
    private val isBlocked: (String) -> Boolean,
    private val isTempBlocked: (String) -> Boolean,
    private val isEnabled: () -> Boolean = { true },
) {
    fun decide(rawPhone: String?): Decision {
        if (!isEnabled()) return Decision.ALLOW
        val norm = rawPhone?.let(Phones::normalize).orEmpty()
        if (norm.isEmpty()) return Decision.OVERLAY
        if (isWhitelisted(norm)) return Decision.ALLOW
        if (isBlocked(norm) || isTempBlocked(norm)) return Decision.REJECT
        return Decision.OVERLAY
    }
}
