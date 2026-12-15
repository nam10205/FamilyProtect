package com.example.familyprotect.core.risk

import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.BlocklistDelta
import com.example.familyprotect.core.Phones
import com.example.familyprotect.core.Risk
import com.example.familyprotect.ui.AnalysisStatus
import com.example.familyprotect.ui.CheckLevel
import com.example.familyprotect.ui.ScamCheckResult
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.system.measureNanoTime

/**
 * Phase 4 Independent Evaluation Suite:
 * 1. Strictly disjoint 260-sample Vietnamese held-out dataset (dual-annotated for Cohen's kappa)
 *    evaluated WITHOUT rule tuning against Blacklist-only and Keyword-only baselines.
 * 2. 48-session multi-step contextual correlation & intervention benchmark across 4 strategies.
 */
class Phase4IndependentEvaluationTest {

    @Serializable
    private data class HeldOutSample(
        val id: String,
        val text: String,
        val expectedRisky: Boolean,
        val expectedAbstainOrPartial: Boolean = false,
        val category: String,
        val groundingCues: List<String> = emptyList(),
        val annotatorA: String,
        val annotatorB: String,
    )

    private data class DetectorMetrics(
        val name: String,
        val count: Int,
        val tp: Int,
        val fp: Int,
        val tn: Int,
        val fn: Int,
        val precision: Double,
        val recall: Double,
        val fpr: Double,
        val macroF1: Double,
        val explanationAccuracy: Double,
        val abstainRateOnAll: Double,
        val abstainRateOnBoundary: Double,
        val p50Ms: Double,
        val p95Ms: Double,
    )

    private val blocklist = object : Blocklist {
        private val blockedDomains = setOf("scam-vcb-auth.xyz", "dvc-fake-vn.top", "hoanthue-nhanh.icu")
        override val version: Int = 1
        override fun isBlocked(domain: String): Boolean {
            val clean = domain.trim().lowercase().removePrefix("www.")
            return clean in blockedDomains || blockedDomains.any { clean.endsWith(".$it") }
        }

        override fun isPhoneBlocked(phone: String): Boolean = Phones.normalize(phone) == "0899777888"
        override fun apply(delta: BlocklistDelta) = Unit
        override fun check(text: String): Risk = Risk(0, emptyList(), emptyList())
    }

    private val json = Json { ignoreUnknownKeys = true }

    private fun load260Dataset(): List<HeldOutSample> {
        val stream = requireNotNull(
            javaClass.classLoader?.getResourceAsStream("eval/vietnamese_heldout_260.json"),
        ) { "Missing test resource eval/vietnamese_heldout_260.json" }
        return stream.bufferedReader(Charsets.UTF_8).use { reader ->
            json.decodeFromString<List<HeldOutSample>>(reader.readText())
        }
    }

    private fun computeCohenKappa(samples: List<HeldOutSample>): Double {
        val labels = listOf("scam", "benign", "abstain_partial")
        val n = samples.size.toDouble()
        val po = samples.count { it.annotatorA == it.annotatorB } / n
        val pe = labels.sumOf { label ->
            val pA = samples.count { it.annotatorA == label } / n
            val pB = samples.count { it.annotatorB == label } / n
            pA * pB
        }
        return if (1.0 - pe == 0.0) 1.0 else (po - pe) / (1.0 - pe)
    }

    private fun evaluateDetector(
        name: String,
        samples: List<HeldOutSample>,
        predictor: (HeldOutSample) -> ScamCheckResult,
    ): DetectorMetrics {
        predictor(samples.first()) // Warmup

        var tp = 0
        var fp = 0
        var tn = 0
        var fn = 0
        var explained = 0
        var abstainAll = 0
        var boundaryTotal = 0
        var abstainBoundary = 0
        val latencies = mutableListOf<Double>()

        for (s in samples) {
            var res: ScamCheckResult
            val ns = measureNanoTime { res = predictor(s) }
            latencies += ns / 1_000_000.0

            val isAbstainOrPartial = res.level == CheckLevel.INSUFFICIENT_INFO ||
                res.analysisStatus != AnalysisStatus.COMPLETE
            if (isAbstainOrPartial) abstainAll++
            if (s.expectedAbstainOrPartial) {
                boundaryTotal++
                if (isAbstainOrPartial) abstainBoundary++
            }

            val predRisky = res.level == CheckLevel.HIGH_RISK || res.level == CheckLevel.NEEDS_VERIFICATION
            when {
                s.expectedRisky && predRisky -> {
                    tp++
                    val explanationText = (listOf(res.headline) + res.reasons).joinToString(" ").lowercase()
                    if (s.groundingCues.isEmpty() || s.groundingCues.any { it.lowercase() in explanationText }) {
                        explained++
                    }
                }
                s.expectedRisky && !predRisky -> fn++
                !s.expectedRisky && predRisky -> fp++
                else -> tn++
            }
        }

        val precPos = if (tp + fp > 0) tp.toDouble() / (tp + fp) else 0.0
        val recPos = if (tp + fn > 0) tp.toDouble() / (tp + fn) else 0.0
        val f1Pos = if (precPos + recPos > 0) 2.0 * precPos * recPos / (precPos + recPos) else 0.0

        val precNeg = if (tn + fn > 0) tn.toDouble() / (tn + fn) else 0.0
        val recNeg = if (tn + fp > 0) tn.toDouble() / (tn + fp) else 0.0
        val f1Neg = if (precNeg + recNeg > 0) 2.0 * precNeg * recNeg / (precNeg + recNeg) else 0.0

        val sortedLat = latencies.sorted()
        return DetectorMetrics(
            name = name,
            count = samples.size,
            tp = tp,
            fp = fp,
            tn = tn,
            fn = fn,
            precision = precPos,
            recall = recPos,
            fpr = if (fp + tn > 0) fp.toDouble() / (fp + tn) else 0.0,
            macroF1 = (f1Pos + f1Neg) / 2.0,
            explanationAccuracy = if (tp > 0) explained.toDouble() / tp else 0.0,
            abstainRateOnAll = abstainAll.toDouble() / samples.size,
            abstainRateOnBoundary = if (boundaryTotal > 0) abstainBoundary.toDouble() / boundaryTotal else 0.0,
            p50Ms = sortedLat[sortedLat.size / 2],
            p95Ms = sortedLat[((sortedLat.size - 1) * 0.95).toInt()],
        )
    }

    private fun blacklistOnlyEvaluate(text: String): ScamCheckResult {
        val urls = Regex("""https?://[^\s]+""").findAll(text).map { it.value }.toList()
        val domainHit = urls.any { u ->
            val host = runCatching { java.net.URI(u).host?.lowercase()?.removePrefix("www.") }.getOrNull().orEmpty()
            host.isNotBlank() && blocklist.isBlocked(host)
        }
        val phoneHit = Regex("""(\+?84|0)[\d\s.\-]{8,12}""").findAll(text).any {
            blocklist.isPhoneBlocked(it.value)
        }
        return if (domainHit || phoneHit) {
            ScamCheckResult(CheckLevel.HIGH_RISK, "Blocklist hit", "Stop", listOf("Trong danh sách chặn"), urls)
        } else {
            ScamCheckResult(CheckLevel.NO_KNOWN_SIGN, "Not in blocklist", "Stay cautious", emptyList(), urls)
        }
    }

    private fun keywordOnlyEvaluate(text: String): ScamCheckResult {
        val folded = VietnameseRiskEngine.normalizeVietnamese(text)
        val keywords = listOf(
            "chuyen tien", "chuyen khoan", "otp", "sinh trac", "cong an", "toa an",
            "vien kiem sat", ".apk", "cai app", "cai ung dung", "vneid", "mat khau",
            "vietqr", "zalo", "telegram", "stk",
        )
        val hits = keywords.filter { it in folded }
        return if (hits.isNotEmpty()) {
            ScamCheckResult(CheckLevel.NEEDS_VERIFICATION, "Keyword hit", "Check", hits.take(3), emptyList())
        } else {
            ScamCheckResult(CheckLevel.NO_KNOWN_SIGN, "No keyword hit", "Check", emptyList(), emptyList())
        }
    }

    @Test
    fun evaluate260DisjointHeldOutDatasetAgainstBaselines() {
        val samples = load260Dataset()
        assertEquals(260, samples.size)

        val uniqueNormalized = samples.map {
            VietnameseRiskEngine.normalizeVietnamese(it.text).replace(Regex("""\s+"""), " ").trim()
        }.toSet()
        assertEquals(260, uniqueNormalized.size)

        val kappa = computeCohenKappa(samples)
        assertTrue("Inter-annotator Cohen's kappa must be >= 0.85 (got $kappa)", kappa >= 0.85)

        val clearSamples = samples.filterNot { it.expectedAbstainOrPartial }
        assertEquals(240, clearSamples.size)

        val blAll = evaluateDetector("BlacklistOnly(260)", samples) { blacklistOnlyEvaluate(it.text) }
        val kwAll = evaluateDetector("KeywordOnly(260)", samples) { keywordOnlyEvaluate(it.text) }
        val fpAll = evaluateDetector("VietnameseRiskEngine(260)", samples) {
            VietnameseRiskEngine.evaluate(it.text, blocklist, vi = true)
        }

        val blClear = evaluateDetector("BlacklistOnly(240)", clearSamples) { blacklistOnlyEvaluate(it.text) }
        val kwClear = evaluateDetector("KeywordOnly(240)", clearSamples) { keywordOnlyEvaluate(it.text) }
        val fpClear = evaluateDetector("VietnameseRiskEngine(240)", clearSamples) {
            VietnameseRiskEngine.evaluate(it.text, blocklist, vi = true)
        }

        println(String.format(Locale.US, "=== PHASE 4 HELD-OUT 260 EVALUATION (Kappa=%.4f) ===", kappa))
        listOf(blAll, kwAll, fpAll, blClear, kwClear, fpClear).forEach { m ->
            println(
                String.format(
                    Locale.US,
                    "%-26s | MacroF1=%.3f Prec=%.3f Rec=%.3f FPR=%.3f ExplAcc=%.3f AbstAll=%.3f AbstBnd=%.3f p50=%.3fms p95=%.3fms (TP=%d FP=%d TN=%d FN=%d)",
                    m.name, m.macroF1, m.precision, m.recall, m.fpr,
                    m.explanationAccuracy, m.abstainRateOnAll, m.abstainRateOnBoundary,
                    m.p50Ms, m.p95Ms, m.tp, m.fp, m.tn, m.fn,
                ),
            )
        }

        println("=== PER-CATEGORY BREAKDOWN (VietnameseRiskEngine on 260) ===")
        for ((cat, catSamples) in samples.groupBy { it.category }) {
            val results = catSamples.map { it to VietnameseRiskEngine.evaluate(it.text, blocklist, vi = true) }
            val riskyHits = results.count { (_, r) -> r.level == CheckLevel.HIGH_RISK || r.level == CheckLevel.NEEDS_VERIFICATION }
            val abstains = results.count { (_, r) -> r.level == CheckLevel.INSUFFICIENT_INFO || r.analysisStatus != AnalysisStatus.COMPLETE }
            println(
                String.format(
                    Locale.US,
                    "%-24s | n=%2d risky_flagged=%2d (%.1f%%) abstain_partial=%2d (%.1f%%)",
                    cat, catSamples.size, riskyHits, 100.0 * riskyHits / catSamples.size,
                    abstains, 100.0 * abstains / catSamples.size,
                ),
            )
        }

        // Honest sanity & comparative assertions (no held-out rule tuning)
        assertTrue("VietnameseRiskEngine Macro-F1 (${fpAll.macroF1}) must exceed KeywordOnly (${kwAll.macroF1})", fpAll.macroF1 > kwAll.macroF1)
        assertTrue("VietnameseRiskEngine Macro-F1 (${fpAll.macroF1}) must exceed BlacklistOnly (${blAll.macroF1})", fpAll.macroF1 > blAll.macroF1)
        assertTrue("VietnameseRiskEngine FPR (${fpAll.fpr}) must be below KeywordOnly FPR (${kwAll.fpr})", fpAll.fpr < kwAll.fpr)
        assertTrue("VietnameseRiskEngine Macro-F1 must be >= 0.80 (got ${fpAll.macroF1})", fpAll.macroF1 >= 0.80)
        assertTrue("Boundary abstention/partial rate must be >= 0.80 (got ${fpAll.abstainRateOnBoundary})", fpAll.abstainRateOnBoundary >= 0.80)
        assertTrue("p95 latency must be < 50ms (got ${fpAll.p95Ms}ms)", fpAll.p95Ms < 50.0)
    }

    private data class SimSession48(
        val id: String,
        val callPhone: String,
        val callDurationSec: Int,
        val openedBankApp: Boolean,
        val smsSignal: ContextualSignal?,
        val smsDelaySec: Int,
        val installedApkPkg: String? = null,
        val isGenuineComboScam: Boolean,
        val isUnrelatedConcurrentSms: Boolean,
        val preDamage: Boolean = false,
    )

    private data class SessionStrategyMetrics(
        val name: String,
        val precision: Double,
        val recall: Double,
        val fpr: Double,
        val falseAlertsPerSession: Double,
        val misMergeRate: Double,
        val totalCostJ: Double,
    )

    @Test
    fun evaluate48MultiStepCorrelationSessionsAcrossFourStrategies() {
        val sessions = buildList {
            // 16 genuine multi-step scam combo sessions
            for (i in 1..4) {
                add(
                    SimSession48(
                        id = "G_SAME_$i",
                        callPhone = "090900010$i",
                        callDurationSec = 45,
                        openedBankApp = true,
                        smsSignal = ContextualSignal(
                            ContextualSignalKind.SCAM_NOTIFICATION,
                            "Yeu cau chuyen khoan xac minh tu cung so",
                            "SMS",
                            phoneHint = "090900010$i",
                            hasGroundedRisk = true,
                            hasOtpOrTransferCue = true,
                        ),
                        smsDelaySec = 10,
                        isGenuineComboScam = true,
                        isUnrelatedConcurrentSms = false,
                    ),
                )
            }
            for (i in 1..4) {
                add(
                    SimSession48(
                        id = "G_CALLREF_$i",
                        callPhone = "090900020$i",
                        callDurationSec = 50,
                        openedBankApp = true,
                        smsSignal = ContextualSignal(
                            ContextualSignalKind.SCAM_NOTIFICATION,
                            "Doc ma OTP giao dich theo huong dan cuoc goi",
                            "Zalo",
                            phoneHint = null,
                            hasGroundedRisk = true,
                            hasOtpOrTransferCue = true,
                            referencesActiveCall = true,
                        ),
                        smsDelaySec = 15,
                        isGenuineComboScam = true,
                        isUnrelatedConcurrentSms = false,
                    ),
                )
            }
            for (i in 1..4) {
                add(
                    SimSession48(
                        id = "G_LONGBANK_$i",
                        callPhone = "090900030$i",
                        callDurationSec = 340,
                        openedBankApp = true,
                        smsSignal = null,
                        smsDelaySec = 0,
                        isGenuineComboScam = true,
                        isUnrelatedConcurrentSms = false,
                    ),
                )
            }
            for (i in 1..4) {
                add(
                    SimSession48(
                        id = "G_APK_$i",
                        callPhone = "090900040$i",
                        callDurationSec = 80,
                        openedBankApp = false,
                        smsSignal = null,
                        smsDelaySec = 0,
                        installedApkPkg = "com.fake.vneid$i",
                        isGenuineComboScam = true,
                        isUnrelatedConcurrentSms = false,
                    ),
                )
            }

            // 16 unrelated concurrent sessions (Phone A active call + SMS from DIFFERENT Phone B)
            for (i in 1..16) {
                add(
                    SimSession48(
                        id = "UNREL_$i",
                        callPhone = "0911000${100 + i}",
                        callDurationSec = 35,
                        openedBankApp = (i % 2 == 0),
                        smsSignal = ContextualSignal(
                            ContextualSignalKind.SCAM_NOTIFICATION,
                            "Tin nhan quang cao hoac no cuoc tu so khac",
                            if (i % 2 == 0) "SMS" else "Zalo",
                            phoneHint = "0988777${100 + i}",
                            hasGroundedRisk = true,
                            hasOtpOrTransferCue = (i % 3 == 0),
                        ),
                        smsDelaySec = 12,
                        isGenuineComboScam = false,
                        isUnrelatedConcurrentSms = true,
                    ),
                )
            }

            // 16 benign ordinary sessions
            for (i in 1..16) {
                add(
                    SimSession48(
                        id = "BENIGN_$i",
                        callPhone = "0922000${100 + i}",
                        callDurationSec = if (i <= 8) 40 else 110,
                        openedBankApp = (i % 2 == 0),
                        smsSignal = if (i % 2 == 1) {
                            ContextualSignal(
                                ContextualSignalKind.SCAM_NOTIFICATION,
                                "Me oi toi con ve an com muon nhe",
                                "Zalo",
                                hasGroundedRisk = false,
                            )
                        } else {
                            null
                        },
                        smsDelaySec = 10,
                        isGenuineComboScam = false,
                        isUnrelatedConcurrentSms = false,
                    ),
                )
            }
        }
        assertEquals(48, sessions.size)

        val weights = PolicyCostWeights(lambdaMiss = 5.0, lambdaFalse = 2.0, lambdaFriction = 1.0)
        val unrelatedCount = sessions.count { it.isUnrelatedConcurrentSms }.toDouble()
        val benignCount = sessions.count { !it.isGenuineComboScam }.toDouble()

        fun summarize(name: String, evaluate: (SimSession48) -> Triple<Boolean, Boolean, Double>): SessionStrategyMetrics {
            var tp = 0
            var fp = 0
            var fn = 0
            var misMerges = 0
            var benignFriction = 0.0
            for (s in sessions) {
                val (alert, misMerged, friction) = evaluate(s)
                if (misMerged) misMerges++
                when {
                    s.isGenuineComboScam && alert -> tp++
                    s.isGenuineComboScam && !alert -> fn++
                    !s.isGenuineComboScam && alert -> {
                        fp++
                        benignFriction += friction
                    }
                    else -> benignFriction += friction
                }
            }
            val prec = if (tp + fp > 0) tp.toDouble() / (tp + fp) else 0.0
            val rec = if (tp + fn > 0) tp.toDouble() / (tp + fn) else 0.0
            val fpr = fp / benignCount
            val meanBenignFric = benignFriction / benignCount
            val costJ = weights.lambdaMiss * (1.0 - rec) + weights.lambdaFalse * fpr + weights.lambdaFriction * meanBenignFric
            return SessionStrategyMetrics(
                name = name,
                precision = prec,
                recall = rec,
                fpr = fpr,
                falseAlertsPerSession = fp.toDouble() / sessions.size,
                misMergeRate = misMerges / unrelatedCount,
                totalCostJ = costJ,
            )
        }

        // Strategy 1: Independent signals only (no correlation across SMS/APK/call; only flags long call + bank)
        val independent = summarize("Independent") { s ->
            val alert = s.callDurationSec >= 300 && s.openedBankApp
            Triple(alert, false, if (alert) 0.85 else 0.0)
        }

        // Strategy 2: Naive temporal co-occurrence (triggers on ANY grounded SMS during ANY call OR short call + bank app)
        val temporal = summarize("Temporal") { s ->
            val smsHit = s.smsSignal?.hasGroundedRisk == true
            val apkHit = s.installedApkPkg != null
            val callBankHit = s.openedBankApp && s.callDurationSec >= 20
            val alert = smsHit || apkHit || callBankHit
            val misMerged = s.isUnrelatedConcurrentSms && (smsHit || callBankHit)
            Triple(alert, misMerged, if (alert) 0.95 else 0.0)
        }

        val engine = RiskSessionEngine(appLabelLookup = { if (it == "com.VCB") "Vietcombank" else null })

        fun runEngineSession(s: SimSession48, usePolicy: Boolean): Triple<Boolean, Boolean, Double> {
            engine.resetForTests()
            val t0 = 50_000_000L
            engine.onUnknownCallStarted(s.callPhone, nowMs = t0, enabled = true)
            var lastDecision: SessionDecision = SessionDecision.NoAction
            var misMerged = false
            s.smsSignal?.let { sig ->
                val d = engine.onNotificationSignal(sig.copy(timestampMs = t0 + s.smsDelaySec * 1000L), t0 + s.smsDelaySec * 1000L, enabled = true)
                if (d is SessionDecision.InterveneLocal) lastDecision = d
                if (s.isUnrelatedConcurrentSms && engine.snapshot()?.corroboratedByRiskyMessage == true) misMerged = true
            }
            if (s.installedApkPkg != null) {
                val d = engine.onRiskyApkInstalled(s.installedApkPkg, "Fake App", nowMs = t0 + 30_000L, enabled = true)
                if (d is SessionDecision.InterveneLocal) lastDecision = d
            }
            if (s.openedBankApp) {
                val d = engine.onForegroundAppsObserved(setOf("com.VCB"), t0 + s.callDurationSec * 1000L, minCallSeconds = 300, bankGuardEnabled = true)
                if (d is SessionDecision.InterveneLocal) lastDecision = d
            }
            if (!usePolicy) {
                val alert = lastDecision is SessionDecision.InterveneLocal
                return Triple(alert, misMerged, if (alert) 0.95 else 0.0)
            }
            val policy = AdaptiveInterventionEngine.decideForSession(lastDecision, hasActiveSupporter = true)
            return Triple(policy.isInterruptive, misMerged, policy.estimatedFriction)
        }

        val evidenceOnly = summarize("RiskSessionEngine") { runEngineSession(it, usePolicy = false) }
        val combined = summarize("Session+Policy") { runEngineSession(it, usePolicy = true) }

        println("=== PHASE 4 48-SESSION CORRELATION & INTERVENTION BENCHMARK ===")
        listOf(independent, temporal, evidenceOnly, combined).forEach { m ->
            println(
                String.format(
                    Locale.US,
                    "%-18s | Prec=%.3f Rec=%.3f FPR=%.3f False/Sess=%.3f MisMerge=%.3f J=%.3f",
                    m.name, m.precision, m.recall, m.fpr, m.falseAlertsPerSession, m.misMergeRate, m.totalCostJ,
                ),
            )
        }

        assertEquals(0.0, evidenceOnly.misMergeRate, 1e-6)
        assertEquals(0.0, combined.misMergeRate, 1e-6)
        assertTrue("Temporal baseline must expose high mis-merge rate", temporal.misMergeRate >= 0.80)
        assertTrue(combined.recall > independent.recall)
        assertTrue(combined.falseAlertsPerSession < temporal.falseAlertsPerSession)
        assertTrue(combined.totalCostJ < temporal.totalCostJ)
        assertTrue(combined.totalCostJ < independent.totalCostJ)
    }
}
