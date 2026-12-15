package com.example.familyprotect.core.risk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * Reproduces Call-A + unrelated-SMS-B mis-merge bug and compares:
 * 1. Independent event baseline (no correlation)
 * 2. Legacy temporal co-occurrence baseline (merges any simultaneous event within call window)
 * 3. Evidence-based correlation ([RiskSessionEngine])
 */
class RiskSessionCorrelationBenchmarkTest {

    private data class SimSession(
        val id: String,
        val callPhone: String,
        val callDurationSec: Int,
        val openedBankApp: Boolean,
        val smsSignal: ContextualSignal?,
        val smsDelaySec: Int,
        val isGenuineComboScam: Boolean,
        val isUnrelatedConcurrentSms: Boolean,
    )

    private data class StrategyMetrics(
        val name: String,
        val precision: Double,
        val recall: Double,
        val falseAlertsPerSession: Double,
        val misMergeRate: Double,
    )

    @Test
    fun reproducesCallASmsBNonMergeAndComparesCorrelationBaselines() {
        // Explicit reproduction: Active call from Phone A (0901112222) + simultaneous grounded scam SMS from Phone B (0988777666)
        val engine = RiskSessionEngine(appLabelLookup = { if (it == "com.VCB") "Vietcombank" else null })
        val t0 = 1_000_000L
        engine.onUnknownCallStarted("0901112222", nowMs = t0, enabled = true)
        val unrelatedDecision = engine.onNotificationSignal(
            ContextualSignal(
                kind = ContextualSignalKind.SCAM_NOTIFICATION,
                summary = "Nhan tin yeu cau chuyen khoan qua so 0988777666",
                sourceApp = "Tin nhắn",
                phoneHint = "0988777666",
                hasGroundedRisk = true,
                hasOtpOrTransferCue = true,
                timestampMs = t0 + 10_000L,
            ),
            nowMs = t0 + 10_000L,
            enabled = true,
        )
        assertEquals(SessionDecision.NoAction, unrelatedDecision)
        assertFalse(engine.snapshot()!!.corroboratedByRiskyMessage)

        // Evaluation corpus: 6 genuine scam combo sessions, 5 unrelated concurrent Phone A + Phone B sessions, 5 benign ordinary sessions
        val corpus = listOf(
            // Genuine correlated combo sessions (same caller/identity or bank OTP during active call + bank app open)
            SimSession("S1", "0909000111", 60, true, ContextualSignal(ContextualSignalKind.SCAM_NOTIFICATION, "Gui ma OTP", "Tin nhắn", phoneHint = "0909000111", hasGroundedRisk = true, hasOtpOrTransferCue = true), 15, true, false),
            SimSession("S2", "0909000222", 40, true, ContextualSignal(ContextualSignalKind.SCAM_NOTIFICATION, "Chuyen khoan xac minh", "Tin nhắn", phoneHint = null, hasGroundedRisk = true, hasOtpOrTransferCue = true), 12, true, false),
            SimSession("S3", "0909000333", 45, true, ContextualSignal(ContextualSignalKind.SCAM_NOTIFICATION, "Bam cai dat theo cuoc goi", "Zalo", phoneHint = null, hasGroundedRisk = false, hasOtpOrTransferCue = false, referencesActiveCall = true, actionCue = "open_bank_app").copy(hasGroundedRisk = true), 10, true, false),
            SimSession("S4", "0909000444", 360, true, null, 0, true, false),
            SimSession("S5", "0909000555", 50, true, ContextualSignal(ContextualSignalKind.SCAM_NOTIFICATION, "Doc OTP ngay", "SMS", phoneHint = "0909000555", hasGroundedRisk = true, hasOtpOrTransferCue = true), 20, true, false),
            SimSession("S6", "0909000666", 35, true, ContextualSignal(ContextualSignalKind.SCAM_NOTIFICATION, "Mo app ngan hang chuyen gap", "Zalo", phoneHint = null, hasGroundedRisk = true, hasOtpOrTransferCue = true), 8, true, false),
            // Simultaneous unrelated events: Call A + SMS from DIFFERENT Number B
            SimSession("U1", "0911000111", 40, false, ContextualSignal(ContextualSignalKind.SCAM_NOTIFICATION, "Trung thuong SH", "SMS", phoneHint = "0999888777", hasGroundedRisk = true, hasOtpOrTransferCue = true), 10, false, true),
            SimSession("U2", "0911000222", 50, false, ContextualSignal(ContextualSignalKind.SCAM_NOTIFICATION, "Viec nhe Zalo", "Zalo", phoneHint = "0988777111", hasGroundedRisk = true, hasOtpOrTransferCue = false), 15, false, true),
            SimSession("U3", "0911000333", 30, false, ContextualSignal(ContextualSignalKind.SCAM_NOTIFICATION, "Canh bao no xau", "SMS", phoneHint = "0977666555", hasGroundedRisk = true, hasOtpOrTransferCue = true), 20, false, true),
            SimSession("U4", "0911000444", 45, false, ContextualSignal(ContextualSignalKind.SCAM_NOTIFICATION, "Khuyen mai link", "SMS", phoneHint = null, hasGroundedRisk = true, hasOtpOrTransferCue = false), 12, false, true),
            SimSession("U5", "0911000555", 25, false, ContextualSignal(ContextualSignalKind.SCAM_NOTIFICATION, "Tai ung dung vay", "SMS", phoneHint = "0966555444", hasGroundedRisk = true, hasOtpOrTransferCue = false), 18, false, true),
            // Benign normal short call + non-grounded notification
            SimSession("N1", "0922000111", 30, true, null, 0, false, false),
            SimSession("N2", "0922000222", 60, true, ContextualSignal(ContextualSignalKind.SCAM_NOTIFICATION, "Tin nhan chuc mung sinh nhat", "Zalo", hasGroundedRisk = false), 15, false, false),
            SimSession("N3", "0922000333", 45, false, null, 0, false, false),
            SimSession("N4", "0922000444", 90, true, null, 0, false, false),
            SimSession("N5", "0922000555", 120, false, null, 0, false, false),
        )

        val independent = evalBaseline(corpus) { sim ->
            // Baseline 1: Never correlates signals into calls; only alerts if a single notification itself is grounded or call >= 300s + bank
            val alert = sim.callDurationSec >= 300 && sim.openedBankApp
            alert to false
        }
        val temporal = evalBaseline(corpus) { sim ->
            // Baseline 2: Legacy temporal co-occurrence — merges ANY grounded SMS during any active call
            val merged = sim.smsSignal?.hasGroundedRisk == true
            val alert = merged || (sim.openedBankApp && (sim.callDurationSec >= 300 || (merged && sim.callDurationSec >= 20)))
            alert to (merged && sim.isUnrelatedConcurrentSms)
        }
        val evidenceBased = evalEvidenceEngine(corpus)

        println("=== Risk Session Correlation Comparison ===")
        listOf(independent.copy(name = "Independent"), temporal.copy(name = "Temporal"), evidenceBased).forEach { m ->
            println(
                String.format(
                    Locale.US,
                    "%-16s | Precision=%.3f Recall=%.3f FalseAlerts/Sess=%.3f MisMergeRate=%.3f",
                    m.name,
                    m.precision,
                    m.recall,
                    m.falseAlertsPerSession,
                    m.misMergeRate,
                ),
            )
        }

        assertEquals(0.0, evidenceBased.misMergeRate, 1e-6)
        assertTrue("Temporal baseline must reproduce non-zero mis-merge bug", temporal.misMergeRate > 0.0)
        assertTrue(evidenceBased.recall > independent.recall)
        assertTrue(evidenceBased.precision > temporal.precision)
    }

    private fun evalBaseline(
        corpus: List<SimSession>,
        predictor: (SimSession) -> Pair<Boolean, Boolean>,
    ): StrategyMetrics {
        var tp = 0
        var fp = 0
        var fn = 0
        var misMerges = 0
        val unrelatedTotal = corpus.count { it.isUnrelatedConcurrentSms }.coerceAtLeast(1)
        for (s in corpus) {
            val (predAlert, mergedWrong) = predictor(s)
            if (mergedWrong) misMerges++
            if (s.isGenuineComboScam && predAlert) tp++
            else if (s.isGenuineComboScam && !predAlert) fn++
            else if (!s.isGenuineComboScam && predAlert) fp++
        }
        val prec = if (tp + fp > 0) tp.toDouble() / (tp + fp) else 0.0
        val rec = if (tp + fn > 0) tp.toDouble() / (tp + fn) else 0.0
        return StrategyMetrics(
            name = "Baseline",
            precision = prec,
            recall = rec,
            falseAlertsPerSession = fp.toDouble() / corpus.size,
            misMergeRate = misMerges.toDouble() / unrelatedTotal,
        )
    }

    private fun evalEvidenceEngine(corpus: List<SimSession>): StrategyMetrics {
        val engine = RiskSessionEngine(appLabelLookup = { if (it == "com.VCB") "Vietcombank" else null })
        var tp = 0
        var fp = 0
        var fn = 0
        var misMerges = 0
        val unrelatedTotal = corpus.count { it.isUnrelatedConcurrentSms }.coerceAtLeast(1)
        var tBase = 10_000_000L

        for (s in corpus) {
            engine.resetForTests()
            engine.onUnknownCallStarted(s.callPhone, nowMs = tBase, enabled = true)
            var triggered = false
            var mergedWrong = false
            s.smsSignal?.let { sig ->
                val d = engine.onNotificationSignal(sig.copy(timestampMs = tBase + s.smsDelaySec * 1000L), tBase + s.smsDelaySec * 1000L, enabled = true)
                if (d is SessionDecision.InterveneLocal) triggered = true
                if (s.isUnrelatedConcurrentSms && engine.snapshot()?.corroboratedByRiskyMessage == true) mergedWrong = true
            }
            if (s.openedBankApp) {
                val d = engine.onForegroundAppsObserved(setOf("com.VCB"), tBase + s.callDurationSec * 1000L, minCallSeconds = 300, bankGuardEnabled = true)
                if (d is SessionDecision.InterveneLocal) triggered = true
            }
            if (mergedWrong) misMerges++
            if (s.isGenuineComboScam && triggered) tp++
            else if (s.isGenuineComboScam && !triggered) fn++
            else if (!s.isGenuineComboScam && triggered) fp++
            tBase += 1_000_000L
        }
        val prec = if (tp + fp > 0) tp.toDouble() / (tp + fp) else 0.0
        val rec = if (tp + fn > 0) tp.toDouble() / (tp + fn) else 0.0
        return StrategyMetrics(
            name = "EvidenceBased",
            precision = prec,
            recall = rec,
            falseAlertsPerSession = fp.toDouble() / corpus.size,
            misMergeRate = misMerges.toDouble() / unrelatedTotal,
        )
    }
}
