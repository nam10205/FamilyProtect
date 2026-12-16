package com.example.familyprotect.call

/**
 * Formatting and visibility rules for the unknown-call duration timer on the SOS bubble.
 */
object CallTimer {
    const val SHOW_AFTER_MS = 600_000L

    /** Returns the elapsed minutes label once [elapsedMs] reaches [SHOW_AFTER_MS], or null earlier. */
    fun bubbleText(elapsedMs: Long, vi: Boolean): String? {
        if (elapsedMs < SHOW_AFTER_MS) return null
        val minutes = elapsedMs / 60_000L
        return if (vi) "$minutes phút" else "$minutes min"
    }

    /** Returns true when the overlay bubble must be removed because a banking app is in front. */
    fun shouldHide(foregroundPkg: String?): Boolean =
        foregroundPkg != null && foregroundPkg in RiskyApps.banks
}
