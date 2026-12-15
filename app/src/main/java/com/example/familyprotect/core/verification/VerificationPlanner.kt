package com.example.familyprotect.core.verification

import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.risk.VietnameseRiskEngine
import kotlin.math.max
import kotlin.math.min

enum class PlannedActionType {
    CALL_SAVED_CONTACT,
    CONFIRM_INTENT_AND_RECIPIENT,
    CHECK_OFFICIAL_CHANNEL,
    CROSS_VERIFY_FAMILY,
    REVIEW_SECRET_CLUE,
    CONCLUDE_LIKELY_SCAM,
    CONCLUDE_HOLD_ACTION,
    CONCLUDE_VERIFIED,
    ESCALATE_INCIDENT,
}

data class PlannerContext(
    val hasSavedContact: Boolean = true,
    val hasAlternativeContact: Boolean = false,
    val hasActiveSupporter: Boolean = false,
    val hasSecretClue: Boolean = false,
    val hasOfficialDirectoryMatch: Boolean = false,
    val online: Boolean = true,
    val lambda: Double = 0.35,
)

data class ActionScore(
    val action: PlannedActionType,
    val expectedInfoGain: Double,
    val cost: Double,
    val utility: Double,
)

data class VerificationPlanStep(
    val stepNumber: Int,
    val totalSteps: Int,
    val primaryAction: PlannedActionType,
    val targetDimension: VerificationDimension?,
    val titleVi: String,
    val titleEn: String,
    val subtitleVi: String,
    val subtitleEn: String,
    val guardNoteVi: String,
    val guardNoteEn: String,
    val rankedCandidates: List<ActionScore>,
)

/**
 * Deterministic verification planner:
 * Selects the next verification action maximizing expected evidence gain minus user friction:
 * a* = argmax_a [ \Delta I(V | a) - \lambda C(a) ]
 */
object VerificationPlanner {

    fun planNext(
        case: VerificationCase,
        ctx: PlannerContext = PlannerContext(),
    ): VerificationPlanStep {
        val totalSteps = max(2, case.checks.count { it.required } + 1)

        if (case.state == VerificationCaseState.INCIDENT_ESCALATED) {
            return terminalStep(
                stepNumber = totalSteps,
                totalSteps = totalSteps,
                action = PlannedActionType.ESCALATE_INCIDENT,
                titleVi = "Đã chuyển sang xử lý sự cố",
                titleEn = "Escalated to incident response",
                subtitleVi = "Hãy thực hiện ngay các bước khóa tài khoản ngân hàng và ngắt mạng nếu nghi cài ứng dụng lạ.",
                subtitleEn = "Follow bank freeze and network disconnect steps immediately.",
                guardNoteVi = "Không bật Chế độ máy bay để vẫn gọi được ngân hàng và 113.",
                guardNoteEn = "Avoid Airplane mode so you can still call bank hotlines and 113.",
            )
        }

        val anyContradicted = case.checks.any { it.status == EvidenceStatus.CONTRADICTED }
        if (case.state == VerificationCaseState.RESOLVED_LIKELY_SCAM || anyContradicted) {
            return terminalStep(
                stepNumber = totalSteps,
                totalSteps = totalSteps,
                action = PlannedActionType.CONCLUDE_LIKELY_SCAM,
                titleVi = "Phát hiện mâu thuẫn — KHÔNG làm theo yêu cầu",
                titleEn = "Contradiction found — DO NOT comply",
                subtitleVi = "Thông tin đối chiếu không khớp. Tuyệt đối không chuyển tiền, không đọc mã OTP và không cài ứng dụng theo yêu cầu này.",
                subtitleEn = "Verification revealed a contradiction. Do not transfer money, share OTPs, or install apps.",
                guardNoteVi = "Dừng giao dịch ngay lập tức. Nếu đã lỡ thao tác, chuyển sang Xử lý sự cố.",
                guardNoteEn = "Stop immediately. If already paid or installed, open Incident Response.",
            )
        }

        if (case.state == VerificationCaseState.RESOLVED_USER_CONFIRMED_STOP ||
            case.state == VerificationCaseState.UNRESOLVED_HOLD_ACTION
        ) {
            return terminalStep(
                stepNumber = totalSteps,
                totalSteps = totalSteps,
                action = PlannedActionType.CONCLUDE_HOLD_ACTION,
                titleVi = "Đang giữ tạm dừng — chưa đủ bằng chứng",
                titleEn = "Action paused — not yet verified",
                subtitleVi = "Phiên xác minh đã được lưu. Hãy giữ nguyên trạng thái không chuyển tiền cho đến khi xác minh rõ ràng.",
                subtitleEn = "Session saved. Keep money and sensitive actions paused until clearly verified.",
                guardNoteVi = "Bạn có thể mở lại phiên này bất cứ lúc nào từ Trang chủ hoặc Hoạt động.",
                guardNoteEn = "You can resume this session anytime from Home or Activity.",
            )
        }

        val unverifiedRequired = AdaptiveVerificationEngine.unverifiedRequiredDimensions(case)
        if (case.state == VerificationCaseState.RESOLVED_USER_PROCEEDING_AFTER_CHECK ||
            unverifiedRequired.isEmpty()
        ) {
            return terminalStep(
                stepNumber = totalSteps,
                totalSteps = totalSteps,
                action = PlannedActionType.CONCLUDE_VERIFIED,
                titleVi = "Bạn đã hoàn tất các bước kiểm chứng",
                titleEn = "Verification checks completed",
                subtitleVi = "Các mục kiểm chứng bắt buộc cho tình huống này đã được bạn tự đối chiếu độc lập.",
                subtitleEn = "You have independently reviewed all required checks for this situation.",
                guardNoteVi = "FamilyProtect chỉ hỗ trợ đối chiếu độc lập, không tự động duyệt hay thực hiện giao dịch ngân hàng. Hãy luôn kiểm tra kỹ tên người nhận.",
                guardNoteEn = "FamilyProtect assists independent verification and never approves bank transactions. Always double-check beneficiary details.",
            )
        }

        val identityCheck = case.checks.firstOrNull { it.dimension == VerificationDimension.IDENTITY }
        val intentCheck = case.checks.firstOrNull { it.dimension == VerificationDimension.INTENT }
        val recipientCheck = case.checks.firstOrNull { it.dimension == VerificationDimension.RECIPIENT }
        val officialCheck = case.checks.firstOrNull { it.dimension == VerificationDimension.OFFICIAL_CHANNEL }
        val crossCheck = case.checks.firstOrNull { it.dimension == VerificationDimension.CROSS_VERIFICATION }

        val candidates = mutableListOf<ActionScore>()

        if (identityCheck != null &&
            identityCheck.required &&
            identityCheck.status in setOf(EvidenceStatus.UNVERIFIED, EvidenceStatus.USER_REPORTED_CONTACTED)
        ) {
            val infoGain = 0.95
            val cost = if (ctx.hasSavedContact) 0.25 else 0.85
            candidates += ActionScore(
                action = PlannedActionType.CALL_SAVED_CONTACT,
                expectedInfoGain = infoGain,
                cost = cost,
                utility = infoGain - ctx.lambda * cost,
            )
        }

        if (officialCheck != null &&
            officialCheck.required &&
            officialCheck.status in setOf(EvidenceStatus.UNVERIFIED, EvidenceStatus.USER_REPORTED_CONTACTED)
        ) {
            val infoGain = 0.95
            val cost = if (ctx.hasOfficialDirectoryMatch) 0.22 else 0.30
            candidates += ActionScore(
                action = PlannedActionType.CHECK_OFFICIAL_CHANNEL,
                expectedInfoGain = infoGain,
                cost = cost,
                utility = infoGain - ctx.lambda * cost,
            )
        }

        val identityResolvedOrOptional = identityCheck == null ||
            !identityCheck.required ||
            identityCheck.status == EvidenceStatus.INDEPENDENTLY_CONFIRMED
        val intentOrRecipientPending = listOfNotNull(intentCheck, recipientCheck).any {
            it.required && it.status in setOf(EvidenceStatus.UNVERIFIED, EvidenceStatus.USER_REPORTED_CONTACTED)
        }
        if (identityResolvedOrOptional && intentOrRecipientPending) {
            val infoGain = 0.90
            val cost = 0.20
            candidates += ActionScore(
                action = PlannedActionType.CONFIRM_INTENT_AND_RECIPIENT,
                expectedInfoGain = infoGain,
                cost = cost,
                utility = infoGain - ctx.lambda * cost,
            )
        }

        val identityUnreachable = identityCheck?.status == EvidenceStatus.UNREACHABLE ||
            case.state == VerificationCaseState.CROSS_VERIFY
        val crossPending = crossCheck != null &&
            crossCheck.status in setOf(EvidenceStatus.UNVERIFIED, EvidenceStatus.USER_REPORTED_CONTACTED)
        if (identityUnreachable || (crossCheck?.required == true && crossPending) || case.fallbackRecommended) {
            val infoGain = if (identityUnreachable) 0.96 else 0.84
            val cost = if (ctx.hasActiveSupporter || ctx.hasAlternativeContact) 0.35 else 0.70
            candidates += ActionScore(
                action = PlannedActionType.CROSS_VERIFY_FAMILY,
                expectedInfoGain = infoGain,
                cost = cost,
                utility = infoGain - ctx.lambda * cost,
            )
        }

        if (ctx.hasSecretClue) {
            val infoGain = 0.25
            val cost = 0.30
            candidates += ActionScore(
                action = PlannedActionType.REVIEW_SECRET_CLUE,
                expectedInfoGain = infoGain,
                cost = cost,
                utility = infoGain - ctx.lambda * cost,
            )
        }

        val ranked = candidates.sortedByDescending { it.utility }
        val chosen = ranked.firstOrNull()?.action ?: PlannedActionType.CROSS_VERIFY_FAMILY

        val completedRequired = case.checks.count { it.required && it.status == EvidenceStatus.INDEPENDENTLY_CONFIRMED }
        val stepNum = min(totalSteps - 1, completedRequired + 1).coerceAtLeast(1)

        val targetDim = when (chosen) {
            PlannedActionType.CALL_SAVED_CONTACT -> VerificationDimension.IDENTITY
            PlannedActionType.CHECK_OFFICIAL_CHANNEL -> VerificationDimension.OFFICIAL_CHANNEL
            PlannedActionType.CONFIRM_INTENT_AND_RECIPIENT -> {
                if (intentCheck?.required == true && intentCheck.status != EvidenceStatus.INDEPENDENTLY_CONFIRMED) {
                    VerificationDimension.INTENT
                } else {
                    VerificationDimension.RECIPIENT
                }
            }
            PlannedActionType.CROSS_VERIFY_FAMILY -> VerificationDimension.CROSS_VERIFICATION
            else -> unverifiedRequired.firstOrNull()?.dimension
        }

        return when (chosen) {
            PlannedActionType.CALL_SAVED_CONTACT -> VerificationPlanStep(
                stepNumber = stepNum,
                totalSteps = totalSteps,
                primaryAction = chosen,
                targetDimension = VerificationDimension.IDENTITY,
                titleVi = "Kiểm chứng danh tính qua số đã lưu",
                titleEn = "Verify identity via saved number",
                subtitleVi = "Hãy gọi lại bằng số điện thoại bạn đã lưu trước đây. Không gọi số mới trong tin nhắn.",
                subtitleEn = "Call back using the number you saved earlier. Never call a new number from the message.",
                guardNoteVi = "Chưa chuyển tiền cho đến khi bạn kiểm chứng xong yêu cầu.",
                guardNoteEn = "Do not transfer money until the request is verified.",
                rankedCandidates = ranked,
            )

            PlannedActionType.CHECK_OFFICIAL_CHANNEL -> VerificationPlanStep(
                stepNumber = stepNum,
                totalSteps = totalSteps,
                primaryAction = chosen,
                targetDimension = VerificationDimension.OFFICIAL_CHANNEL,
                titleVi = "Đối chiếu qua kênh chính thức",
                titleEn = "Verify via official channel",
                subtitleVi = "Tự mở ứng dụng chính thức sẵn có hoặc gọi tổng đài niêm yết bên dưới để kiểm tra.",
                subtitleEn = "Open the official app on your phone or dial the verified hotline below.",
                guardNoteVi = "Ngân hàng và cơ quan nhà nước không làm việc hay đòi chuyển tiền qua Zalo/Telegram.",
                guardNoteEn = "Banks and authorities never handle cases or request transfers over Zalo/Telegram.",
                rankedCandidates = ranked,
            )

            PlannedActionType.CONFIRM_INTENT_AND_RECIPIENT -> {
                val isIntentTarget = targetDim == VerificationDimension.INTENT
                VerificationPlanStep(
                    stepNumber = stepNum,
                    totalSteps = totalSteps,
                    primaryAction = chosen,
                    targetDimension = targetDim,
                    titleVi = if (isIntentTarget) "Xác nhận đúng mục đích yêu cầu" else "Đối chiếu tên người nhận tiền",
                    titleEn = if (isIntentTarget) "Confirm the request intent" else "Verify recipient account name",
                    subtitleVi = if (isIntentTarget) {
                        "Xác nhận trực tiếp xem họ có thực sự đưa ra yêu cầu và số tiền này hay không."
                    } else {
                        "Kiểm tra kỹ tên chủ tài khoản nhận tiền trước khi thao tác; cảnh giác nếu nhờ chuyển vào tài khoản người lạ."
                    },
                    subtitleEn = if (isIntentTarget) {
                        "Confirm directly whether they actually initiated this request and amount."
                    } else {
                        "Verify the beneficiary name carefully; be suspicious if asked to pay a third party."
                    },
                    guardNoteVi = "Nếu thấy hối thúc hoặc chuyển cho tài khoản bên thứ ba, hãy dừng lại ngay.",
                    guardNoteEn = "If rushed or asked to pay a third party, stop immediately.",
                    rankedCandidates = ranked,
                )
            }

            PlannedActionType.CROSS_VERIFY_FAMILY -> VerificationPlanStep(
                stepNumber = stepNum,
                totalSteps = totalSteps,
                primaryAction = chosen,
                targetDimension = VerificationDimension.CROSS_VERIFICATION,
                titleVi = "Nhờ người thân xác minh chéo",
                titleEn = "Cross-verify with another relative",
                subtitleVi = "Khi chưa liên hệ được trực tiếp hoặc chưa đủ chắc chắn, hãy hỏi chéo thêm một người thân tin cậy.",
                subtitleEn = "When unreachable directly or unsure, ask another trusted relative to verify.",
                guardNoteVi = "Chưa nghe máy không đồng nghĩa đồng ý — hãy giữ nguyên trạng thái tạm dừng.",
                guardNoteEn = "No answer never means approval — keep all actions paused.",
                rankedCandidates = ranked,
            )

            else -> terminalStep(
                stepNumber = stepNum,
                totalSteps = totalSteps,
                action = chosen,
                titleVi = "Tiếp tục kiểm chứng",
                titleEn = "Continue verification",
                subtitleVi = "Kiểm chứng các thông tin còn lại trước khi quyết định.",
                subtitleEn = "Review remaining verification checks before deciding.",
                guardNoteVi = "Chưa chuyển tiền khi chưa rõ.",
                guardNoteEn = "Pause action until clarified.",
                ranked = ranked,
            )
        }
    }

    /**
     * Matches a saved [FamilyContact] mentioned inside a suspicious message (by name or relation).
     * Requires at least 2-character normalized token match to avoid spurious single-letter hits.
     */
    fun matchContactForCase(
        rawInput: String,
        contacts: List<FamilyContact>,
    ): FamilyContact? {
        if (rawInput.isBlank() || contacts.isEmpty()) return null
        val folded = VietnameseRiskEngine.normalizeVietnamese(rawInput)
        if (folded.isBlank()) return null

        // 1. Exact whole-word match on contact name (highest priority)
        contacts.firstOrNull { contact ->
            val nameNorm = VietnameseRiskEngine.normalizeVietnamese(contact.name)
            nameNorm.length >= 2 && Regex("""\b${Regex.escape(nameNorm)}\b""").containsMatchIn(folded)
        }?.let { return it }

        // 2. Match on last token of multi-word name (e.g., "Nguyễn Minh" -> "Minh")
        contacts.firstOrNull { contact ->
            val lastToken = VietnameseRiskEngine.normalizeVietnamese(contact.name)
                .split(' ')
                .lastOrNull { it.length >= 2 }
                ?: return@firstOrNull false
            Regex("""\b${Regex.escape(lastToken)}\b""").containsMatchIn(folded)
        }?.let { return it }

        // 3. Match on relation (e.g., "con trai", "con gai")
        return contacts.firstOrNull { contact ->
            val relNorm = VietnameseRiskEngine.normalizeVietnamese(contact.relation)
            relNorm.length >= 3 && Regex("""\b${Regex.escape(relNorm)}\b""").containsMatchIn(folded)
        }
    }

    private fun terminalStep(
        stepNumber: Int,
        totalSteps: Int,
        action: PlannedActionType,
        titleVi: String,
        titleEn: String,
        subtitleVi: String,
        subtitleEn: String,
        guardNoteVi: String,
        guardNoteEn: String,
        ranked: List<ActionScore> = emptyList(),
    ) = VerificationPlanStep(
        stepNumber = stepNumber,
        totalSteps = totalSteps,
        primaryAction = action,
        targetDimension = null,
        titleVi = titleVi,
        titleEn = titleEn,
        subtitleVi = subtitleVi,
        subtitleEn = subtitleEn,
        guardNoteVi = guardNoteVi,
        guardNoteEn = guardNoteEn,
        rankedCandidates = ranked,
    )
}
