package com.example.familyprotect.call

data class CallState(
    val active: Boolean,
    val phone: String?,
    val startedAt: Long,
    val unknown: Boolean,
)

/**
 * Detects risky combination of a long ongoing call with an unknown number and opening a
 * banking or remote-control app.
 */
class ComboRule(
    private val isEnabled: () -> Boolean = { true },
    private val minSeconds: () -> Int,
) {
    private var lastReportedCallStart: Long? = null

    fun check(call: CallState, appsSinceStart: Set<String>, now: Long): String? =
        checkMatch(call, appsSinceStart, now)?.second

    @Synchronized
    internal fun checkMatch(
        call: CallState,
        appsSinceStart: Set<String>,
        now: Long,
    ): Pair<String, String>? {
        if (!isEnabled()) return null
        if (!call.active || !call.unknown) return null
        if (lastReportedCallStart == call.startedAt) return null
        val elapsedMs = now - call.startedAt
        if (elapsedMs < minSeconds() * 1000L) return null

        val match = appsSinceStart.firstNotNullOfOrNull { pkg ->
            RiskyApps.labelOf(pkg)?.let { label -> pkg to label }
        } ?: return null

        lastReportedCallStart = call.startedAt
        return match
    }
}
