package com.example.familyprotect.core.risk

import com.example.familyprotect.core.verification.AdaptiveVerificationEngine
import com.example.familyprotect.core.verification.TrustedDirectory
import com.example.familyprotect.core.verification.VerificationScenario
import com.example.familyprotect.ui.AnalysisStatus
import com.example.familyprotect.ui.CheckLevel
import com.example.familyprotect.ui.ScamCheckResult

enum class UncertaintyLevel {
    LOW,
    MEDIUM,
    HIGH,
}

enum class InterventionAction {
    OPEN_INCIDENT_RESPONSE,
    PAUSE_AND_VERIFY_IN_SESSION,
    OPEN_OFFICIAL_CHANNEL,
    LAUNCH_CROSS_VERIFICATION,
    LAUNCH_DIRECT_VERIFICATION,
    REQUEST_MORE_CONTEXT,
    GENTLE_REMINDER,
    NO_INTERRUPTION,
}

data class InterventionContext(
    val scenario: VerificationScenario? = null,
    val callActive: Boolean = false,
    val bankAppResumed: Boolean = false,
    val sessionDecision: SessionDecision = SessionDecision.NoAction,
    val alreadyTakenDamage: Boolean = false,
    val directVerifyUnreachable: Boolean = false,
    val hasTrustedContacts: Boolean = true,
    val hasActiveSupporter: Boolean = false,
    val online: Boolean = true,
)

data class InterventionPolicyDecision(
    val action: InterventionAction,
    val riskLevel: CheckLevel,
    val uncertainty: UncertaintyLevel,
    val scenario: VerificationScenario,
    val isInterruptive: Boolean,
    val estimatedFriction: Double,
    val headlineVi: String,
    val headlineEn: String,
    val rationaleVi: String,
    val rationaleEn: String,
    val primaryCtaVi: String,
    val primaryCtaEn: String,
    val secondaryCtaVi: String? = null,
    val secondaryCtaEn: String? = null,
    val recommendedDirectoryIds: List<String> = emptyList(),
)

data class PolicyCostWeights(
    val lambdaMiss: Double = 5.0,
    val lambdaFalse: Double = 2.0,
    val lambdaFriction: Double = 1.0,
)

enum class PolicyVariant {
    FIXED_RED_ALERT,
    DETECTION_ONLY_THRESHOLD,
    ADAPTIVE_POLICY,
}

data class PolicyEvalCase(
    val id: String,
    val rawInput: String,
    val result: ScamCheckResult,
    val context: InterventionContext = InterventionContext(),
    val isThreat: Boolean,
    val expectedAction: InterventionAction,
)

data class PolicyEvalMetrics(
    val variant: PolicyVariant,
    val totalCases: Int,
    val threatCases: Int,
    val benignCases: Int,
    val threatRecall: Double,
    val missRate: Double,
    val falseInterruptionRate: Double,
    val meanBenignFriction: Double,
    val actionRoutingAccuracy: Double,
    val totalCostJ: Double,
)

/**
 * Adaptive Intervention Engine:
 * Separates risk estimation $r_t$ (`VietnameseRiskEngine` / `UrlReputationChecker` / `RiskSessionEngine`)
 * from deterministic intervention policy $a_t = \pi(r_t, u_t, c_t)$, avoiding alarm fatigue on
 * incomplete/negated/unrelated-overlap cases while prioritizing immediate action on genuine threats.
 */
object AdaptiveInterventionEngine {

    private val HIGH_IMPACT_CUES = listOf(
        "chuyen tien",
        "chuyen khoan",
        "vietqr",
        "ma otp",
        "otp",
        ".apk",
        "cai app",
        "cai ung dung",
        "sinh trac",
        "cong an",
        "trieu tap",
        "doi so",
        "so moi",
        "tai khoan tam giu",
        "tai khoan an toan",
        "quyen tro nang",
        "tro nang",
    )

    fun computeUncertainty(result: ScamCheckResult): UncertaintyLevel = when {
        result.level == CheckLevel.INSUFFICIENT_INFO ||
            result.level == CheckLevel.ERROR ||
            result.analysisStatus == AnalysisStatus.UNAVAILABLE ||
            result.analysisStatus == AnalysisStatus.FAILED ||
            result.isTruncated ||
            (result.analysisStatus == AnalysisStatus.PARTIAL && result.checksUnavailable.isNotEmpty()) ->
            UncertaintyLevel.HIGH

        result.analysisStatus == AnalysisStatus.PARTIAL || result.checksUnavailable.isNotEmpty() ->
            UncertaintyLevel.MEDIUM

        else -> UncertaintyLevel.LOW
    }

    fun hasHighImpactActionCue(
        rawInput: String,
        result: ScamCheckResult,
    ): Boolean {
        if (result.level == CheckLevel.HIGH_RISK || result.urgentIncident) return true
        val combined = VietnameseRiskEngine.normalizeVietnamese(
            listOfNotNull(rawInput, result.headline, result.reasons.joinToString(" ")).joinToString(" "),
        )
        return HIGH_IMPACT_CUES.any { cue -> cue in combined }
    }

    fun decide(
        result: ScamCheckResult,
        rawInput: String = "",
        context: InterventionContext = InterventionContext(),
    ): InterventionPolicyDecision {
        val scenario = context.scenario ?: AdaptiveVerificationEngine.classifyScenario(rawInput, result)
        val uncertainty = computeUncertainty(result)
        val highImpact = hasHighImpactActionCue(rawInput, result)
        val folded = VietnameseRiskEngine.normalizeVietnamese("$rawInput ${result.headline}")
        val directoryIds = TrustedDirectory.matchRelevantEntries(folded, scenario).map { it.id }

        if (context.alreadyTakenDamage || result.urgentIncident) {
            return InterventionPolicyDecision(
                action = InterventionAction.OPEN_INCIDENT_RESPONSE,
                riskLevel = result.level,
                uncertainty = uncertainty,
                scenario = scenario,
                isInterruptive = true,
                estimatedFriction = 0.95,
                headlineVi = "Cần xử lý sự cố ngay lập tức",
                headlineEn = "Immediate incident response required",
                rationaleVi = "Có dấu hiệu đã phát sinh thao tác rủi ro (chuyển tiền hoặc cài ứng dụng lạ). Mở ngay hướng dẫn khóa tài khoản và liên hệ đường dây nóng.",
                rationaleEn = "Signs of damage or sideloaded app detected. Open emergency bank/113 steps now.",
                primaryCtaVi = "Mở hướng dẫn xử lý sự cố",
                primaryCtaEn = "Open incident response",
                secondaryCtaVi = "Gọi người thân ngay",
                secondaryCtaEn = "Call saved family",
                recommendedDirectoryIds = directoryIds,
            )
        }

        if (context.sessionDecision is SessionDecision.InterveneLocal) {
            return InterventionPolicyDecision(
                action = InterventionAction.PAUSE_AND_VERIFY_IN_SESSION,
                riskLevel = result.level,
                uncertainty = uncertainty,
                scenario = scenario,
                isInterruptive = true,
                estimatedFriction = 0.95,
                headlineVi = "Tạm dừng thao tác trong lúc đang nghe số lạ",
                headlineEn = "Pause action during suspicious call session",
                rationaleVi = context.sessionDecision.explanationLinesVi.firstOrNull()
                    ?: "Phát hiện ngữ cảnh cuộc gọi số lạ gắn trực tiếp với thao tác nhạy cảm.",
                rationaleEn = context.sessionDecision.explanationLinesEn.firstOrNull()
                    ?: "Corroborated unknown-call risk session active alongside sensitive action.",
                primaryCtaVi = "Dừng lại & xác minh qua số đã lưu",
                primaryCtaEn = "Pause & verify with saved family",
                secondaryCtaVi = if (context.hasActiveSupporter) "Nhờ người hỗ trợ xem" else null,
                secondaryCtaEn = if (context.hasActiveSupporter) "Ask supporter to review" else null,
                recommendedDirectoryIds = directoryIds,
            )
        }

        if (context.directVerifyUnreachable &&
            context.hasActiveSupporter &&
            (result.level == CheckLevel.HIGH_RISK || result.level == CheckLevel.NEEDS_VERIFICATION || highImpact)
        ) {
            return InterventionPolicyDecision(
                action = InterventionAction.LAUNCH_CROSS_VERIFICATION,
                riskLevel = result.level,
                uncertainty = uncertainty,
                scenario = scenario,
                isInterruptive = true,
                estimatedFriction = 0.75,
                headlineVi = "Chưa gọi được trực tiếp — hãy hỏi chéo người hỗ trợ",
                headlineEn = "Unreachable directly — cross-check with supporter",
                rationaleVi = "Khi chưa liên hệ được qua số cũ, giữ nguyên trạng thái tạm dừng và gửi tóm tắt để người thân hỗ trợ xác minh chéo.",
                rationaleEn = "Keep actions paused and send an anonymized summary for supporter cross-verification.",
                primaryCtaVi = "Nhờ người hỗ trợ kiểm chứng chéo",
                primaryCtaEn = "Send for supporter cross-check",
                secondaryCtaVi = "Thử gọi người thân khác",
                secondaryCtaEn = "Call another saved contact",
                recommendedDirectoryIds = directoryIds,
            )
        }

        if (result.level == CheckLevel.INSUFFICIENT_INFO ||
            result.level == CheckLevel.ERROR ||
            (uncertainty == UncertaintyLevel.HIGH && result.level != CheckLevel.HIGH_RISK && !highImpact)
        ) {
            return InterventionPolicyDecision(
                action = InterventionAction.REQUEST_MORE_CONTEXT,
                riskLevel = result.level,
                uncertainty = uncertainty,
                scenario = scenario,
                isInterruptive = false,
                estimatedFriction = 0.35,
                headlineVi = "Chưa đủ thông tin — cần bổ sung thêm ngữ cảnh",
                headlineEn = "Need more context before concluding",
                rationaleVi = "Dữ liệu kiểm tra hiện còn ngắn, bị cắt hoặc chưa đủ tín hiệu để kết luận an toàn hay lừa đảo. Hãy dán thêm đoạn hội thoại trước/sau hoặc chụp màn hình.",
                rationaleEn = "Input is incomplete, truncated, or unavailable for full check. Add surrounding context or screenshot.",
                primaryCtaVi = "Bổ sung thêm nội dung",
                primaryCtaEn = "Add more context",
                secondaryCtaVi = "Xác minh qua số đã lưu",
                secondaryCtaEn = "Verify via saved number",
                recommendedDirectoryIds = directoryIds,
            )
        }

        if ((result.level == CheckLevel.HIGH_RISK || result.level == CheckLevel.NEEDS_VERIFICATION) &&
            scenario in setOf(
                VerificationScenario.AUTHORITY_PRESSURE,
                VerificationScenario.BANK_BIOMETRIC_OR_CREDENTIAL,
                VerificationScenario.EXTERNAL_APP_INSTALL,
            )
        ) {
            return InterventionPolicyDecision(
                action = InterventionAction.OPEN_OFFICIAL_CHANNEL,
                riskLevel = result.level,
                uncertainty = uncertainty,
                scenario = scenario,
                isInterruptive = true,
                estimatedFriction = 0.75,
                headlineVi = "Đối chiếu qua kênh chính thức trước khi thao tác",
                headlineEn = "Verify via official organization channel first",
                rationaleVi = "Tình huống liên quan đến ngân hàng, cơ quan nhà nước hoặc yêu cầu cài app. Chỉ mở app chính thức trên máy hoặc gọi tổng đài trong Danh mục chính thức.",
                rationaleEn = "Involves banking, authority claim, or app installation. Check solely via official apps or verified hotlines.",
                primaryCtaVi = "Mở danh mục & kiểm chứng chính thức",
                primaryCtaEn = "Open official verification guide",
                secondaryCtaVi = if (context.hasActiveSupporter) "Nhờ người thân xem giúp" else "Gọi số người thân",
                secondaryCtaEn = if (context.hasActiveSupporter) "Ask supporter to review" else "Call trusted family",
                recommendedDirectoryIds = directoryIds,
            )
        }

        if (result.level == CheckLevel.HIGH_RISK ||
            (result.level == CheckLevel.NEEDS_VERIFICATION &&
                (highImpact || scenario in setOf(VerificationScenario.FAMILY_IMPERSONATION, VerificationScenario.MONEY_OR_VIETQR)))
        ) {
            return InterventionPolicyDecision(
                action = InterventionAction.LAUNCH_DIRECT_VERIFICATION,
                riskLevel = result.level,
                uncertainty = uncertainty,
                scenario = scenario,
                isInterruptive = true,
                estimatedFriction = 0.75,
                headlineVi = "Cần xác minh độc lập với người thân trước khi làm theo",
                headlineEn = "Independently verify with family before acting",
                rationaleVi = "Xuất hiện dấu hiệu rủi ro kèm yêu cầu chuyển tiền, đổi số hoặc thông tin nhạy cảm. Hãy kiểm chứng rõ cả danh tính, lý do và tên chủ tài khoản nhận.",
                rationaleEn = "High-impact action requested. Confirm identity, intent, and recipient details independently.",
                primaryCtaVi = "Xác minh qua số đã lưu",
                primaryCtaEn = "Verify via saved number",
                secondaryCtaVi = "Gửi nhờ xem",
                secondaryCtaEn = "Send for family review",
                recommendedDirectoryIds = directoryIds,
            )
        }

        if (result.level == CheckLevel.NEEDS_VERIFICATION) {
            return InterventionPolicyDecision(
                action = InterventionAction.GENTLE_REMINDER,
                riskLevel = result.level,
                uncertainty = uncertainty,
                scenario = scenario,
                isInterruptive = false,
                estimatedFriction = 0.25,
                headlineVi = "Nhắc nhẹ — kiểm tra kỹ nguồn gửi trước khi tin",
                headlineEn = "Gentle reminder — double-check sender",
                rationaleVi = "Chỉ ghi nhận dấu hiệu nhẹ, chưa có yêu cầu chuyển tiền, OTP hay cài ứng dụng. Đọc kỹ nguồn gửi nếu thấy còn băn khoăn.",
                rationaleEn = "Low-intensity cue detected without transfer, OTP, or app install pressure.",
                primaryCtaVi = "Xác minh nếu còn nghi ngờ",
                primaryCtaEn = "Verify if still unsure",
                secondaryCtaVi = "Gửi nhờ xem",
                secondaryCtaEn = "Send for review",
                recommendedDirectoryIds = directoryIds,
            )
        }

        if (uncertainty != UncertaintyLevel.LOW) {
            return InterventionPolicyDecision(
                action = InterventionAction.REQUEST_MORE_CONTEXT,
                riskLevel = result.level,
                uncertainty = uncertainty,
                scenario = scenario,
                isInterruptive = false,
                estimatedFriction = 0.30,
                headlineVi = "Mới kiểm tra được một phần — giữ thận trọng",
                headlineEn = "Partial check only — stay cautious",
                rationaleVi = "Không thấy dấu hiệu rõ rệt trong phần kiểm tra cục bộ, nhưng một số bước đối chiếu trực tuyến chưa hoàn tất. Không mặc định tin tưởng tuyệt đối.",
                rationaleEn = "No clear sign locally, though some online checks remain unavailable. Never assume guaranteed safety.",
                primaryCtaVi = "Bổ sung thêm nội dung",
                primaryCtaEn = "Add more context",
                secondaryCtaVi = "Xác minh qua số đã lưu",
                secondaryCtaEn = "Verify via saved number",
                recommendedDirectoryIds = directoryIds,
            )
        }

        return InterventionPolicyDecision(
            action = InterventionAction.NO_INTERRUPTION,
            riskLevel = result.level,
            uncertainty = uncertainty,
            scenario = scenario,
            isInterruptive = false,
            estimatedFriction = 0.0,
            headlineVi = "Không cần gián đoạn — chưa ghi nhận dấu hiệu bất thường",
            headlineEn = "No interruption — no suspicious cue recorded",
            rationaleVi = "Nội dung đã kiểm tra không mang dấu hiệu lừa đảo phổ biến. Vẫn giữ thói quen đối chiếu nếu sau đó có yêu cầu tiền hoặc OTP.",
            rationaleEn = "Checked content shows no common scam cues. Stay alert if money or OTP is requested later.",
            primaryCtaVi = "Kiểm chứng người thân nếu cần",
            primaryCtaEn = "Verify with family if needed",
            secondaryCtaVi = "Gửi nhờ xem",
            secondaryCtaEn = "Send for review",
            recommendedDirectoryIds = directoryIds,
        )
    }

    fun decideForSession(
        sessionDecision: SessionDecision,
        hasTrustedContacts: Boolean = true,
        hasActiveSupporter: Boolean = false,
    ): InterventionPolicyDecision {
        val dummyResult = ScamCheckResult(
            level = if (sessionDecision is SessionDecision.InterveneLocal) CheckLevel.HIGH_RISK else CheckLevel.NO_KNOWN_SIGN,
            headline = "",
            advice = "",
            reasons = emptyList(),
            extractedUrls = emptyList(),
        )
        return decide(
            result = dummyResult,
            rawInput = "",
            context = InterventionContext(
                scenario = VerificationScenario.MONEY_OR_VIETQR,
                callActive = sessionDecision is SessionDecision.InterveneLocal,
                bankAppResumed = sessionDecision is SessionDecision.InterveneLocal,
                sessionDecision = sessionDecision,
                hasTrustedContacts = hasTrustedContacts,
                hasActiveSupporter = hasActiveSupporter,
            ),
        )
    }

    fun evaluatePolicy(
        variant: PolicyVariant,
        cases: List<PolicyEvalCase>,
        weights: PolicyCostWeights = PolicyCostWeights(),
    ): PolicyEvalMetrics {
        if (cases.isEmpty()) {
            return PolicyEvalMetrics(
                variant = variant,
                totalCases = 0,
                threatCases = 0,
                benignCases = 0,
                threatRecall = 0.0,
                missRate = 0.0,
                falseInterruptionRate = 0.0,
                meanBenignFriction = 0.0,
                actionRoutingAccuracy = 0.0,
                totalCostJ = 0.0,
            )
        }

        var threatTotal = 0
        var threatCaught = 0
        var benignTotal = 0
        var benignInterrupted = 0
        var benignFrictionSum = 0.0
        var routingMatches = 0

        for (item in cases) {
            val (chosenAction, interruptive, friction) = when (variant) {
                PolicyVariant.FIXED_RED_ALERT -> {
                    val temporalCoincide = item.context.callActive && item.context.bankAppResumed
                    val triggersAlert = item.context.alreadyTakenDamage ||
                        item.result.urgentIncident ||
                        item.result.level != CheckLevel.NO_KNOWN_SIGN ||
                        item.result.analysisStatus != AnalysisStatus.COMPLETE ||
                        temporalCoincide
                    if (item.context.alreadyTakenDamage || item.result.urgentIncident) {
                        Triple(InterventionAction.OPEN_INCIDENT_RESPONSE, true, 0.95)
                    } else if (triggersAlert) {
                        Triple(InterventionAction.LAUNCH_DIRECT_VERIFICATION, true, 0.95)
                    } else {
                        Triple(InterventionAction.NO_INTERRUPTION, false, 0.0)
                    }
                }

                PolicyVariant.DETECTION_ONLY_THRESHOLD -> {
                    val temporalCoincide = item.context.callActive && item.context.bankAppResumed
                    when {
                        item.context.alreadyTakenDamage || item.result.urgentIncident ->
                            Triple(InterventionAction.OPEN_INCIDENT_RESPONSE, true, 0.95)
                        temporalCoincide || item.context.sessionDecision is SessionDecision.InterveneLocal ->
                            Triple(InterventionAction.PAUSE_AND_VERIFY_IN_SESSION, true, 0.95)
                        item.result.level == CheckLevel.HIGH_RISK || item.result.level == CheckLevel.NEEDS_VERIFICATION ->
                            Triple(InterventionAction.LAUNCH_DIRECT_VERIFICATION, true, 0.80)
                        item.result.level == CheckLevel.INSUFFICIENT_INFO || item.result.level == CheckLevel.ERROR ->
                            Triple(InterventionAction.REQUEST_MORE_CONTEXT, false, 0.35)
                        else -> Triple(InterventionAction.NO_INTERRUPTION, false, 0.0)
                    }
                }

                PolicyVariant.ADAPTIVE_POLICY -> {
                    val d = decide(item.result, item.rawInput, item.context)
                    Triple(d.action, d.isInterruptive, d.estimatedFriction)
                }
            }

            if (item.isThreat) {
                threatTotal++
                if (interruptive) threatCaught++
            } else {
                benignTotal++
                if (interruptive) benignInterrupted++
                benignFrictionSum += friction
            }

            if (chosenAction == item.expectedAction) {
                routingMatches++
            }
        }

        val recall = if (threatTotal == 0) 1.0 else threatCaught.toDouble() / threatTotal
        val missRate = 1.0 - recall
        val falseInterruptionRate = if (benignTotal == 0) 0.0 else benignInterrupted.toDouble() / benignTotal
        val meanBenignFriction = if (benignTotal == 0) 0.0 else benignFrictionSum / benignTotal
        val routingAcc = routingMatches.toDouble() / cases.size
        val costJ = weights.lambdaMiss * missRate +
            weights.lambdaFalse * falseInterruptionRate +
            weights.lambdaFriction * meanBenignFriction

        return PolicyEvalMetrics(
            variant = variant,
            totalCases = cases.size,
            threatCases = threatTotal,
            benignCases = benignTotal,
            threatRecall = recall,
            missRate = missRate,
            falseInterruptionRate = falseInterruptionRate,
            meanBenignFriction = meanBenignFriction,
            actionRoutingAccuracy = routingAcc,
            totalCostJ = costJ,
        )
    }
}
