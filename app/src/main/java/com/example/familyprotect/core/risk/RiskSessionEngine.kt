package com.example.familyprotect.core.risk

import com.example.familyprotect.call.RiskyApps
import com.example.familyprotect.core.Phones
import java.util.UUID

enum class RiskSessionState {
    ACTIVE,
    INTERVENED,
    EXPIRED,
    CLOSED,
}

enum class ContextualSignalKind {
    UNKNOWN_CALL,
    SCAM_NOTIFICATION,
    BANK_OR_REMOTE_APP,
    RISKY_APK_INSTALL,
}

enum class CorrelationReason {
    LONG_UNKNOWN_CALL_WITH_BANK_APP,
    CORROBORATED_CALL_WITH_BANK_APP,
    CALL_WITH_GROUNDED_SCAM_SMS,
    APK_INSTALL_DURING_RISK_SESSION,
}

data class ContextualSignal(
    val kind: ContextualSignalKind,
    val summary: String,
    val sourceApp: String = "",
    val phoneHint: String? = null,
    val hasGroundedRisk: Boolean = false,
    val hasOtpOrTransferCue: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis(),
    val senderId: String? = null,
    val sessionToken: String? = null,
    val referencesActiveCall: Boolean = false,
    val actionCue: String? = null,
)

data class RiskSessionSnapshot(
    val sessionId: String,
    val phone: String?,
    val startedAt: Long,
    val expiresAt: Long,
    val state: RiskSessionState,
    val callActive: Boolean,
    val corroboratedByRiskyMessage: Boolean,
    val corroboratedSummary: String? = null,
    val notifIntervened: Boolean = false,
    val intervenedPackages: Set<String> = emptySet(),
    val apkIntervenedPackages: Set<String> = emptySet(),
)

sealed interface SessionDecision {
    data object NoAction : SessionDecision
    data class StopMonitoring(val reason: String) : SessionDecision
    data class InterveneLocal(
        val sessionId: String,
        val reason: CorrelationReason,
        val phone: String?,
        val packageName: String? = null,
        val appLabel: String? = null,
        val explanationLinesVi: List<String>,
        val explanationLinesEn: List<String>,
    ) : SessionDecision
}

/**
 * Stateful, deterministic Contextual Risk Session Engine.
 * Correlates active unknown calls with grounded risky SMS/Zalo signals, banking/remote apps,
 * and sideloaded APKs under strict session TTL, deduplication, and alert cooldowns.
 * Never correlates unrelated ordinary events merely by temporal proximity.
 */
class RiskSessionEngine(
    private val appLabelLookup: (String) -> String? = RiskyApps::labelOf,
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
) {
    private var currentSession: RiskSessionSnapshot? = null
    private val notifDedupTimestamps = HashMap<String, Long>()
    private val recentGroundedSignals = ArrayDeque<ContextualSignal>()
    private val cooldownUntilByKey = HashMap<String, Long>()

    @Synchronized
    fun snapshot(): RiskSessionSnapshot? = currentSession

    @Synchronized
    fun resetForTests() {
        currentSession = null
        notifDedupTimestamps.clear()
        recentGroundedSignals.clear()
        cooldownUntilByKey.clear()
    }

    @Synchronized
    fun onUnknownCallStarted(
        phone: String?,
        nowMs: Long,
        enabled: Boolean,
    ): RiskSessionSnapshot? {
        pruneCaches(nowMs)
        if (!enabled) {
            currentSession = currentSession?.copy(state = RiskSessionState.CLOSED, callActive = false)
            return null
        }

        val cleanPhone = phone?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedPhone = cleanPhone?.let(Phones::normalize)?.takeIf { it.length >= 4 }

        // Link pre-call grounded signals inside 90s ONLY with identity match or explicit call reference (never mere temporal proximity or different phone)
        val matchedPreSignal = recentGroundedSignals.lastOrNull { sig ->
            if (!sig.hasGroundedRisk || nowMs - sig.timestampMs > PRE_CALL_WINDOW_MS) return@lastOrNull false
            val sigNorm = sig.phoneHint?.let(Phones::normalize)?.takeIf { it.length >= 4 }
            if (sigNorm != null && normalizedPhone != null && sigNorm != normalizedPhone) return@lastOrNull false
            (sigNorm != null && normalizedPhone != null && sigNorm == normalizedPhone) || sig.referencesActiveCall
        }

        val session = RiskSessionSnapshot(
            sessionId = idFactory(),
            phone = cleanPhone,
            startedAt = nowMs,
            expiresAt = nowMs + MAX_ACTIVE_CALL_TTL_MS,
            state = RiskSessionState.ACTIVE,
            callActive = true,
            corroboratedByRiskyMessage = matchedPreSignal != null,
            corroboratedSummary = matchedPreSignal?.summary,
        )
        currentSession = session
        return session
    }

    @Synchronized
    fun onNotificationSignal(
        signal: ContextualSignal,
        nowMs: Long,
        enabled: Boolean,
    ): SessionDecision {
        pruneCaches(nowMs)
        if (!enabled || !signal.hasGroundedRisk) return SessionDecision.NoAction

        val dedupKey = "${signal.sourceApp}|${signal.summary.trim().lowercase()}"
        val lastSeen = notifDedupTimestamps[dedupKey]
        if (lastSeen != null && nowMs - lastSeen < NOTIF_DEDUP_WINDOW_MS) {
            return SessionDecision.NoAction
        }
        notifDedupTimestamps[dedupKey] = nowMs

        val stampedSignal = if (signal.timestampMs == 0L) signal.copy(timestampMs = nowMs) else signal
        recentGroundedSignals.addLast(stampedSignal)

        val cur = currentSession ?: return SessionDecision.NoAction
        if (cur.state == RiskSessionState.CLOSED || cur.state == RiskSessionState.EXPIRED) {
            return SessionDecision.NoAction
        }
        if (nowMs >= cur.expiresAt) {
            currentSession = cur.copy(state = RiskSessionState.EXPIRED, callActive = false)
            return SessionDecision.NoAction
        }

        // Evidence-based correlation: reject conflicting Phone A vs Phone B signals and reject mere temporal co-occurrence
        if (!hasCorrelationEvidence(cur.phone, cur.sessionId, cur.callActive, stampedSignal)) {
            return SessionDecision.NoAction
        }

        val updated = cur.copy(
            corroboratedByRiskyMessage = true,
            corroboratedSummary = cur.corroboratedSummary ?: stampedSignal.summary,
        )
        currentSession = updated

        val cooldownKey = "notif|${updated.phone ?: updated.sessionId}"
        if (updated.notifIntervened || isWithinCooldown(cooldownKey, nowMs)) {
            return SessionDecision.NoAction
        }

        currentSession = updated.copy(
            state = RiskSessionState.INTERVENED,
            notifIntervened = true,
        )
        setCooldown(cooldownKey, nowMs)

        val appText = stampedSignal.sourceApp.ifBlank { "tin nhắn" }
        return SessionDecision.InterveneLocal(
            sessionId = updated.sessionId,
            reason = CorrelationReason.CALL_WITH_GROUNDED_SCAM_SMS,
            phone = updated.phone,
            explanationLinesVi = listOf(
                "Đang có phiên cuộc gọi từ số chưa lưu trong danh bạ",
                "Đồng thời xuất hiện thông báo có dấu hiệu lừa đảo từ $appText",
                "Tuyệt đối không đọc OTP hay mở ứng dụng ngân hàng theo hướng dẫn",
            ),
            explanationLinesEn = listOf(
                "Active or recent session with an unsaved phone number",
                "Simultaneous grounded scam notification detected in $appText",
                "Do not share OTPs or open banking apps as instructed",
            ),
        )
    }

    @Synchronized
    fun onForegroundAppsObserved(
        resumedPkgs: Set<String>,
        nowMs: Long,
        minCallSeconds: Int,
        bankGuardEnabled: Boolean,
    ): SessionDecision {
        pruneCaches(nowMs)
        if (!bankGuardEnabled) return SessionDecision.StopMonitoring("bank_guard_disabled")

        val cur = currentSession ?: return SessionDecision.StopMonitoring("no_session")
        if (cur.state == RiskSessionState.CLOSED || cur.state == RiskSessionState.EXPIRED) {
            return SessionDecision.StopMonitoring("session_inactive")
        }
        if (nowMs >= cur.expiresAt) {
            currentSession = cur.copy(state = RiskSessionState.EXPIRED, callActive = false)
            return SessionDecision.StopMonitoring("session_expired")
        }
        if (!cur.callActive && !cur.corroboratedByRiskyMessage) {
            currentSession = cur.copy(state = RiskSessionState.CLOSED)
            return SessionDecision.StopMonitoring("call_ended_uncorroborated")
        }

        val elapsedMs = (nowMs - cur.startedAt).coerceAtLeast(0L)
        val requiredMs = if (cur.corroboratedByRiskyMessage) {
            minOf(minCallSeconds * 1000L, CORROBORATED_MIN_CALL_MS)
        } else {
            minCallSeconds * 1000L
        }
        if (elapsedMs < requiredMs) {
            return SessionDecision.NoAction
        }

        val matched = resumedPkgs.firstNotNullOfOrNull { pkg ->
            appLabelLookup(pkg)?.let { label -> pkg to label }
        } ?: return SessionDecision.NoAction

        val (pkg, label) = matched
        val cooldownKey = "bank|${cur.phone ?: cur.sessionId}|$pkg"
        if (pkg in cur.intervenedPackages || isWithinCooldown(cooldownKey, nowMs)) {
            return SessionDecision.NoAction
        }

        currentSession = cur.copy(
            state = RiskSessionState.INTERVENED,
            intervenedPackages = cur.intervenedPackages + pkg,
        )
        setCooldown(cooldownKey, nowMs)

        val mins = (elapsedMs / 60_000L).toInt()
        val secs = ((elapsedMs % 60_000L) / 1000L).toInt()
        val durationText = if (mins > 0) "${mins} phút" else "${secs} giây"

        val reason = if (cur.corroboratedByRiskyMessage) {
            CorrelationReason.CORROBORATED_CALL_WITH_BANK_APP
        } else {
            CorrelationReason.LONG_UNKNOWN_CALL_WITH_BANK_APP
        }

        val linesVi = buildList {
            add("Đang nghe cuộc gọi số lạ ($durationText) đồng thời mở $label")
            if (cur.corroboratedByRiskyMessage && !cur.corroboratedSummary.isNullOrBlank()) {
                add("Trước đó vừa xuất hiện nội dung đáng ngờ: ${cur.corroboratedSummary}")
            } else {
                add("Ngân hàng và công an không bao giờ hướng dẫn mở app chuyển tiền qua cuộc gọi lạ")
            }
        }
        val linesEn = buildList {
            add("Opened $label during an unsaved call ($durationText)")
            if (cur.corroboratedByRiskyMessage && !cur.corroboratedSummary.isNullOrBlank()) {
                add("Preceded by suspicious message cue: ${cur.corroboratedSummary}")
            } else {
                add("Banks and authorities never instruct transfers over unsolicited calls")
            }
        }

        return SessionDecision.InterveneLocal(
            sessionId = cur.sessionId,
            reason = reason,
            phone = cur.phone,
            packageName = pkg,
            appLabel = label,
            explanationLinesVi = linesVi,
            explanationLinesEn = linesEn,
        )
    }

    @Synchronized
    fun onRiskyApkInstalled(
        pkg: String,
        label: String,
        nowMs: Long,
        enabled: Boolean,
    ): SessionDecision {
        pruneCaches(nowMs)
        if (!enabled) return SessionDecision.NoAction
        val cur = currentSession ?: return SessionDecision.NoAction
        if (cur.state == RiskSessionState.CLOSED || cur.state == RiskSessionState.EXPIRED || nowMs >= cur.expiresAt) {
            return SessionDecision.NoAction
        }
        val cooldownKey = "apk|${cur.phone ?: cur.sessionId}|$pkg"
        if (pkg in cur.apkIntervenedPackages || isWithinCooldown(cooldownKey, nowMs)) {
            return SessionDecision.NoAction
        }
        currentSession = cur.copy(
            state = RiskSessionState.INTERVENED,
            apkIntervenedPackages = cur.apkIntervenedPackages + pkg,
        )
        setCooldown(cooldownKey, nowMs)
        return SessionDecision.InterveneLocal(
            sessionId = cur.sessionId,
            reason = CorrelationReason.APK_INSTALL_DURING_RISK_SESSION,
            phone = cur.phone,
            packageName = pkg,
            appLabel = label,
            explanationLinesVi = listOf(
                "Ứng dụng ngoài CH Play ($label) vừa được cài trong lúc có phiên cuộc gọi/cảnh báo lạ",
                "Không cấp quyền Trợ năng hoặc mở ứng dụng ngân hàng cho tới khi kiểm tra lại với người thân",
            ),
            explanationLinesEn = listOf(
                "Sideloaded app ($label) was installed during an active suspicious call session",
                "Do not grant Accessibility permissions or open banking apps before confirming with family",
            ),
        )
    }

    @Synchronized
    fun onCallEnded(nowMs: Long): SessionDecision {
        pruneCaches(nowMs)
        val cur = currentSession ?: return SessionDecision.StopMonitoring("no_session")
        if (cur.corroboratedByRiskyMessage && cur.state == RiskSessionState.ACTIVE && nowMs < cur.expiresAt) {
            currentSession = cur.copy(
                callActive = false,
                expiresAt = minOf(cur.expiresAt, nowMs + POST_CALL_GRACE_MS),
            )
            return SessionDecision.NoAction
        }
        currentSession = cur.copy(
            state = RiskSessionState.CLOSED,
            callActive = false,
        )
        return SessionDecision.StopMonitoring("call_ended")
    }

    @Synchronized
    fun dismissSession(sessionId: String?, nowMs: Long) {
        val cur = currentSession ?: return
        if (sessionId == null || cur.sessionId == sessionId) {
            currentSession = cur.copy(state = RiskSessionState.CLOSED, callActive = false)
            cur.phone?.let { setCooldown("dismiss|$it", nowMs) }
        }
    }

    @Synchronized
    fun recommendedPollIntervalMs(nowMs: Long, minCallSeconds: Int): Long {
        val cur = currentSession ?: return 0L
        if (cur.state == RiskSessionState.CLOSED || cur.state == RiskSessionState.EXPIRED || nowMs >= cur.expiresAt) {
            return 0L
        }
        if (!cur.callActive && !cur.corroboratedByRiskyMessage) return 0L

        val thresholdMs = if (cur.corroboratedByRiskyMessage) {
            minOf(minCallSeconds * 1000L, CORROBORATED_MIN_CALL_MS)
        } else {
            minCallSeconds * 1000L
        }
        val remaining = thresholdMs - (nowMs - cur.startedAt)
        return if (cur.corroboratedByRiskyMessage || remaining <= 30_000L) {
            FAST_POLL_INTERVAL_MS
        } else {
            SLOW_POLL_INTERVAL_MS
        }
    }

    private fun hasCorrelationEvidence(
        sessionPhone: String?,
        sessionId: String,
        callActive: Boolean,
        sig: ContextualSignal,
    ): Boolean {
        val sigNorm = sig.phoneHint?.let(Phones::normalize)?.takeIf { it.length >= 4 }
        val callNorm = sessionPhone?.let(Phones::normalize)?.takeIf { it.length >= 4 }
        // Conflicting sender identities (e.g., Call from Number A + SMS from Number B) MUST NEVER merge
        if (sigNorm != null && callNorm != null && sigNorm != callNorm) {
            return false
        }
        val identityMatched = (sigNorm != null && callNorm != null && sigNorm == callNorm) ||
            (sig.sessionToken != null && sig.sessionToken == sessionId)
        if (identityMatched) return true

        val explicitCallOrActionEvidence = sig.referencesActiveCall || !sig.actionCue.isNullOrBlank()
        if (explicitCallOrActionEvidence) return true

        // Unattributed bank/OTP notification occurring WHILE unknown call is live
        return sigNorm == null && callActive && sig.hasOtpOrTransferCue
    }

    private fun isWithinCooldown(key: String, nowMs: Long): Boolean {
        val until = cooldownUntilByKey[key] ?: return false
        return nowMs < until
    }

    private fun setCooldown(key: String, nowMs: Long) {
        cooldownUntilByKey[key] = nowMs + INTERVENTION_COOLDOWN_MS
    }

    private fun pruneCaches(nowMs: Long) {
        notifDedupTimestamps.entries.removeIf { nowMs - it.value > NOTIF_DEDUP_WINDOW_MS }
        cooldownUntilByKey.entries.removeIf { nowMs >= it.value }
        while (recentGroundedSignals.isNotEmpty() && nowMs - recentGroundedSignals.first().timestampMs > PRE_CALL_WINDOW_MS) {
            recentGroundedSignals.removeFirst()
        }
    }

    companion object {
        const val MAX_ACTIVE_CALL_TTL_MS = 20L * 60_000L
        const val POST_CALL_GRACE_MS = 60_000L
        const val CORROBORATED_MIN_CALL_MS = 20_000L
        const val INTERVENTION_COOLDOWN_MS = 180_000L
        const val NOTIF_DEDUP_WINDOW_MS = 60_000L
        const val PRE_CALL_WINDOW_MS = 90_000L
        const val FAST_POLL_INTERVAL_MS = 5_000L
        const val SLOW_POLL_INTERVAL_MS = 10_000L
    }
}

/**
 * Application-wide thread-safe entry point for [RiskSessionEngine].
 */
object RiskSessionManager {
    private val engine = RiskSessionEngine()

    fun snapshot(): RiskSessionSnapshot? = engine.snapshot()

    fun onUnknownCallStarted(phone: String?, nowMs: Long = System.currentTimeMillis(), enabled: Boolean = true): RiskSessionSnapshot? =
        engine.onUnknownCallStarted(phone, nowMs, enabled)

    fun onNotificationSignal(signal: ContextualSignal, nowMs: Long = System.currentTimeMillis(), enabled: Boolean = true): SessionDecision =
        engine.onNotificationSignal(signal, nowMs, enabled)

    fun onForegroundAppsObserved(
        resumedPkgs: Set<String>,
        minCallSeconds: Int,
        bankGuardEnabled: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): SessionDecision = engine.onForegroundAppsObserved(resumedPkgs, nowMs, minCallSeconds, bankGuardEnabled)

    fun onRiskyApkInstalled(pkg: String, label: String, nowMs: Long = System.currentTimeMillis(), enabled: Boolean = true): SessionDecision =
        engine.onRiskyApkInstalled(pkg, label, nowMs, enabled)

    fun onCallEnded(nowMs: Long = System.currentTimeMillis()): SessionDecision =
        engine.onCallEnded(nowMs)

    fun dismissSession(sessionId: String?, nowMs: Long = System.currentTimeMillis()) {
        engine.dismissSession(sessionId, nowMs)
    }

    fun recommendedPollIntervalMs(minCallSeconds: Int, nowMs: Long = System.currentTimeMillis()): Long =
        engine.recommendedPollIntervalMs(nowMs, minCallSeconds)
}
