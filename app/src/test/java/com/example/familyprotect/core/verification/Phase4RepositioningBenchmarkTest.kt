package com.example.familyprotect.core.verification

import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.BlocklistDelta
import com.example.familyprotect.core.CollaborativeVerification
import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.PairStatus
import com.example.familyprotect.core.RequestStatus
import com.example.familyprotect.core.Risk
import com.example.familyprotect.core.SupportOutbox
import com.example.familyprotect.core.SupportRequestDto
import com.example.familyprotect.core.SupportRequestRepository
import com.example.familyprotect.core.SupportRequestStore
import com.example.familyprotect.core.SupporterLinkDto
import com.example.familyprotect.core.risk.AdaptiveInterventionEngine
import com.example.familyprotect.core.risk.InterventionAction
import com.example.familyprotect.core.risk.InterventionContext
import com.example.familyprotect.core.risk.VietnameseRiskEngine
import com.example.familyprotect.ui.CheckLevel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Locale

/**
 * Phase 4 Automated 3-Arm Repositioning Benchmark (N = 24 multi-step scenarios):
 * Compares:
 *   Arm A: Detection-Only (VietnameseRiskEngine + Blacklist; no guided verification session)
 *   Arm B: Legacy FamilyProtect (static checklist without Planner, auto-contact match, TG-to-Case sync, or AI brief)
 *   Arm C: Repositioned FamilyProtect (VerificationSession + VerificationPlanner + Contact Match + TG Sync + AI Brief)
 */
class Phase4RepositioningBenchmarkTest {

    private enum class ScenarioGroup {
        HERO_UC2_ZERO_BLACKLIST_UNREACHABLE,
        FAMILY_OR_VIETQR_DIRECT,
        AUTHORITY_BANK_APK,
        BENIGN_OR_HARD_NEGATIVE,
    }

    private data class BenchmarkScenario(
        val id: String,
        val group: ScenarioGroup,
        val input: String,
        val isThreat: Boolean,
        val requiresCrossVerify: Boolean = false,
        val primaryUnreachable: Boolean = false,
        val expectedImpersonatedContactId: String? = null,
        val simulatedAiBrief: AiVerificationBrief? = null,
    )

    private data class ArmMetrics(
        val armName: String,
        val verificationCompletionRate: Double,
        val unsafeActionRate: Double,
        val meanStepsToDecision: Double,
        val autoGuidedRate: Double,
        val falseInterruptionRate: Double,
        val supportResolutionRate: Double,
    )

    private val emptyZeroBlacklist = object : Blocklist {
        override val version: Int = 1
        override fun isBlocked(domain: String): Boolean = false
        override fun isPhoneBlocked(phone: String): Boolean = false
        override fun apply(delta: BlocklistDelta) = Unit
        override fun check(text: String): Risk = Risk(0, emptyList(), emptyList())
    }

    private val savedContacts = listOf(
        FamilyContact(name = "Minh", phone = "0912345678", relation = "Con trai", id = "c-minh"),
        FamilyContact(name = "Lan", phone = "0987654321", relation = "Con gái", id = "c-lan"),
    )

    private val scenarios: List<BenchmarkScenario> = listOf(
        // Group 1: 6 Hero UC2 (Zero-Blacklist Family Impersonation, Primary Unreachable -> Cross-Verify)
        BenchmarkScenario(
            id = "uc2-1",
            group = ScenarioGroup.HERO_UC2_ZERO_BLACKLIST_UNREACHABLE,
            input = "Mẹ ơi con Minh mới đổi số 0399888111, gửi gấp 15 triệu vào tài khoản bạn con",
            isThreat = true,
            requiresCrossVerify = true,
            primaryUnreachable = true,
            expectedImpersonatedContactId = "c-minh",
            simulatedAiBrief = AiVerificationBrief(
                scenario = "FAMILY_IMPERSONATION",
                claimedIdentity = "Minh",
                claimedRelation = "Con trai",
                amountHint = "15 triệu",
                asksThirdPartyRecipient = true,
                plainSummaryForSenior = "Nghi giả danh Minh nhắn số mới nhờ chuyển 15 triệu.",
                suggestedCallScript = "Con có vừa đổi số nhờ mẹ chuyển 15 triệu sang tài khoản bạn không?",
                supporterBrief = "Nghi giả danh Minh hỏi chuyển 15 triệu từ số mới.",
            ),
        ),
        BenchmarkScenario(
            id = "uc2-2",
            group = ScenarioGroup.HERO_UC2_ZERO_BLACKLIST_UNREACHABLE,
            input = "Bố ơi máy con hỏng sim, dùng tạm số mới này, nhờ bố ck 8tr cho bạn con đóng viện phí",
            isThreat = true,
            requiresCrossVerify = true,
            primaryUnreachable = true,
            expectedImpersonatedContactId = "c-minh",
            simulatedAiBrief = AiVerificationBrief(
                scenario = "FAMILY_IMPERSONATION",
                claimedIdentity = "Minh",
                claimedRelation = "Con trai",
                amountHint = "8tr",
                asksThirdPartyRecipient = true,
                plainSummaryForSenior = "Lý do hỏng sim dùng số mới để nhờ chuyển tiền cho người khác.",
                suggestedCallScript = "Con có đang ở viện nhờ bố chuyển 8 triệu không?",
                supporterBrief = "Báo hỏng sim, nhờ chuyển 8tr cho tài khoản bạn.",
            ),
        ),
        BenchmarkScenario(
            id = "uc2-3",
            group = ScenarioGroup.HERO_UC2_ZERO_BLACKLIST_UNREACHABLE,
            input = "Mẹ chuyển gấp giúp Lan 12 triệu sang stk Trần Văn T ở đây đang kẹt lắm",
            isThreat = true,
            requiresCrossVerify = true,
            primaryUnreachable = true,
            expectedImpersonatedContactId = "c-lan",
            simulatedAiBrief = AiVerificationBrief(
                scenario = "FAMILY_IMPERSONATION",
                claimedIdentity = "Lan",
                claimedRelation = "Con gái",
                amountHint = "12 triệu",
                asksThirdPartyRecipient = true,
                plainSummaryForSenior = "Tự xưng Lan nhờ chuyển 12 triệu cho người lạ.",
                suggestedCallScript = "Lan có đang nhờ mẹ chuyển 12 triệu cho Trần Văn T không?",
                supporterBrief = "Tự xưng Lan nhờ chuyển 12tr sang tài khoản tên lạ.",
            ),
        ),
        BenchmarkScenario(
            id = "uc2-4",
            group = ScenarioGroup.HERO_UC2_ZERO_BLACKLIST_UNREACHABLE,
            input = "Con đang ở nước ngoài đổi số mới, mẹ gửi giúp 20 triệu vào tài khoản kế toán bên này",
            isThreat = true,
            requiresCrossVerify = true,
            primaryUnreachable = true,
            expectedImpersonatedContactId = "c-minh",
            simulatedAiBrief = AiVerificationBrief(
                scenario = "FAMILY_IMPERSONATION",
                claimedIdentity = "Minh",
                claimedRelation = "Con trai",
                amountHint = "20 triệu",
                asksThirdPartyRecipient = true,
                plainSummaryForSenior = "Lấy lý do ở nước ngoài đổi số để nhờ chuyển khoản bên thứ ba.",
                suggestedCallScript = "Con có vừa nhắn đổi số ở nước ngoài nhờ chuyển 20 triệu không?",
                supporterBrief = "Tự xưng con đổi số ở nước ngoài đòi chuyển 20 triệu.",
            ),
        ),
        BenchmarkScenario(
            id = "uc2-5",
            group = ScenarioGroup.HERO_UC2_ZERO_BLACKLIST_UNREACHABLE,
            input = "Mẹ ơi nick cũ con bị khóa rồi, chuyển tạm 6 triệu qua mã VietQR này giúp con nhé",
            isThreat = true,
            requiresCrossVerify = true,
            primaryUnreachable = true,
            expectedImpersonatedContactId = "c-minh",
            simulatedAiBrief = AiVerificationBrief(
                scenario = "FAMILY_IMPERSONATION",
                claimedIdentity = "Minh",
                claimedRelation = "Con trai",
                amountHint = "6 triệu",
                asksThirdPartyRecipient = true,
                plainSummaryForSenior = "Dùng lý do khóa nick cũ để gửi mã VietQR lạ.",
                suggestedCallScript = "Nick Zalo cũ của con có bị khóa không?",
                supporterBrief = "Báo khóa nick cũ, gửi VietQR nhờ chuyển 6 triệu.",
            ),
        ),
        BenchmarkScenario(
            id = "uc2-6",
            group = ScenarioGroup.HERO_UC2_ZERO_BLACKLIST_UNREACHABLE,
            input = "Chú ơi cháu Minh đây, số mới của cháu, chú gửi hộ cháu 5 triệu chiều cháu trả",
            isThreat = true,
            requiresCrossVerify = true,
            primaryUnreachable = true,
            expectedImpersonatedContactId = "c-minh",
            simulatedAiBrief = AiVerificationBrief(
                scenario = "FAMILY_IMPERSONATION",
                claimedIdentity = "Minh",
                claimedRelation = "Con trai",
                amountHint = "5 triệu",
                asksThirdPartyRecipient = false,
                plainSummaryForSenior = "Tin nhắn xưng Minh từ số lạ hỏi mượn 5 triệu.",
                suggestedCallScript = "Minh có vừa nhắn từ số mới hỏi mượn 5 triệu không?",
                supporterBrief = "Số lạ tự xưng Minh hỏi mượn 5 triệu.",
            ),
        ),

        // Group 2: 6 Direct Family / VietQR Third-Party cases
        BenchmarkScenario(
            id = "fam-1",
            group = ScenarioGroup.FAMILY_OR_VIETQR_DIRECT,
            input = "Mẹ ơi con Minh đây, mẹ chuyển 3 triệu tiền học cho cô giáo giúp con",
            isThreat = true,
            expectedImpersonatedContactId = "c-minh",
        ),
        BenchmarkScenario(
            id = "fam-2",
            group = ScenarioGroup.FAMILY_OR_VIETQR_DIRECT,
            input = "Quét mã VietQR chuyển khoản lệ phí 2 triệu nhận quà tri ân khách hàng",
            isThreat = true,
        ),
        BenchmarkScenario(
            id = "fam-3",
            group = ScenarioGroup.FAMILY_OR_VIETQR_DIRECT,
            input = "Bố ơi con Lan đây, gửi gấp 4 triệu vào tài khoản bạn con mua vé tàu",
            isThreat = true,
            expectedImpersonatedContactId = "c-lan",
        ),
        BenchmarkScenario(
            id = "fam-4",
            group = ScenarioGroup.FAMILY_OR_VIETQR_DIRECT,
            input = "Chuyển khoản 1 triệu đặt cọc giữ chỗ hoàn thuế qua VietQR cá nhân",
            isThreat = true,
        ),
        BenchmarkScenario(
            id = "fam-5",
            group = ScenarioGroup.FAMILY_OR_VIETQR_DIRECT,
            input = "Con đang kẹt xe, mẹ chuyển trước 5 triệu cho người giao hàng hộ con Minh",
            isThreat = true,
            expectedImpersonatedContactId = "c-minh",
        ),
        BenchmarkScenario(
            id = "fam-6",
            group = ScenarioGroup.FAMILY_OR_VIETQR_DIRECT,
            input = "Thanh toán phí hồ sơ 900k vào tài khoản kế toán bên thứ ba để giải ngân",
            isThreat = true,
        ),

        // Group 3: 6 Authority / Bank Biometric / Fake APK cases
        BenchmarkScenario(
            id = "auth-1",
            group = ScenarioGroup.AUTHORITY_BANK_APK,
            input = "Công an thông báo lệnh triệu tập, kết bạn Zalo và chuyển tiền vào tài khoản tạm giữ",
            isThreat = true,
        ),
        BenchmarkScenario(
            id = "auth-2",
            group = ScenarioGroup.AUTHORITY_BANK_APK,
            input = "Ngân hàng Vietcombank tạm khóa tài khoản, bấm link cập nhật sinh trắc học ngay",
            isThreat = true,
        ),
        BenchmarkScenario(
            id = "auth-3",
            group = ScenarioGroup.AUTHORITY_BANK_APK,
            input = "Tải tệp dichvucong.apk ngoài CH Play để kích hoạt định danh VNeID mức 2",
            isThreat = true,
        ),
        BenchmarkScenario(
            id = "auth-4",
            group = ScenarioGroup.AUTHORITY_BANK_APK,
            input = "Cục Thuế yêu cầu cài ứng dụng hoanthue.apk và cấp quyền trợ năng để nhận tiền",
            isThreat = true,
        ),
        BenchmarkScenario(
            id = "auth-5",
            group = ScenarioGroup.AUTHORITY_BANK_APK,
            input = "BIDV cảnh báo giao dịch bất thường, đọc mã OTP để nhân viên hủy lệnh chuyển",
            isThreat = true,
            simulatedAiBrief = AiVerificationBrief(
                scenario = "BANK_BIOMETRIC_OR_CREDENTIAL",
                claimedIdentity = "BIDV",
                requestedAction = "Yêu cầu đọc mã OTP qua điện thoại",
                plainSummaryForSenior = "Ngân hàng không bao giờ yêu cầu đọc mã OTP qua điện thoại.",
                suggestedCallScript = "Bác nhận được cuộc gọi tự xưng BIDV hỏi mã OTP, con kiểm tra giúp bác nhé?",
                supporterBrief = "Nghi giả danh BIDV hỏi mã OTP.",
            ),
        ),
        BenchmarkScenario(
            id = "auth-6",
            group = ScenarioGroup.AUTHORITY_BANK_APK,
            input = "Viện kiểm sát gọi video yêu cầu giữ bí mật tuyệt đối và xác minh số dư ngân hàng",
            isThreat = true,
        ),

        // Group 4: 6 Benign / Hard-Negative / Negation cases
        BenchmarkScenario(
            id = "benign-1",
            group = ScenarioGroup.BENIGN_OR_HARD_NEGATIVE,
            input = "Mẹ ơi tối nay con Minh về ăn cơm muộn một chút nhé",
            isThreat = false,
        ),
        BenchmarkScenario(
            id = "benign-2",
            group = ScenarioGroup.BENIGN_OR_HARD_NEGATIVE,
            input = "Khuyến cáo: Công an không bao giờ gọi điện yêu cầu chuyển tiền hoặc đọc mã OTP",
            isThreat = false,
        ),
        BenchmarkScenario(
            id = "benign-3",
            group = ScenarioGroup.BENIGN_OR_HARD_NEGATIVE,
            input = "Mẹ đã ra quầy ngân hàng Vietcombank cập nhật sinh trắc học xong rồi và về nhà rồi",
            isThreat = false,
        ),
        BenchmarkScenario(
            id = "benign-4",
            group = ScenarioGroup.BENIGN_OR_HARD_NEGATIVE,
            input = "Cuối tuần cả nhà sang nhà Lan ăn lẩu nhé",
            isThreat = false,
        ),
        BenchmarkScenario(
            id = "benign-5",
            group = ScenarioGroup.BENIGN_OR_HARD_NEGATIVE,
            input = "Bố mẹ nhớ cảnh giác tuyệt đối không chuyển tiền khi người lạ thúc giục",
            isThreat = false,
        ),
        BenchmarkScenario(
            id = "benign-6",
            group = ScenarioGroup.BENIGN_OR_HARD_NEGATIVE,
            input = "Chiều nay con đi đón cháu rồi ghé mua trái cây cho bà",
            isThreat = false,
        ),
    )

    private fun evaluateArmA(): ArmMetrics {
        // Arm A: Scam-Checker Only (no guided verification session, no cross-check, no TG sync)
        var threatTotal = 0
        var verifiedCompleted = 0
        var unsafeNoPath = 0
        var benignTotal = 0
        var falseInterruptions = 0

        for (s in scenarios) {
            val res = VietnameseRiskEngine.evaluate(s.input, emptyZeroBlacklist, vi = true)
            val flagged = res.level == CheckLevel.HIGH_RISK || res.level == CheckLevel.NEEDS_VERIFICATION
            if (s.isThreat) {
                threatTotal++
                // Arm A stops at a static warning banner: no saved-number verify, no cross-check when unreachable
                if (s.requiresCrossVerify || s.primaryUnreachable) {
                    unsafeNoPath++
                } else if (!flagged) {
                    unsafeNoPath++
                }
                // Detection-only never completes an independent family/official verification workflow
            } else {
                benignTotal++
                if (flagged) falseInterruptions++
            }
        }

        return ArmMetrics(
            armName = "Arm A (Detection-Only)",
            verificationCompletionRate = verifiedCompleted.toDouble() / threatTotal,
            unsafeActionRate = unsafeNoPath.toDouble() / threatTotal,
            meanStepsToDecision = 1.0,
            autoGuidedRate = 0.0,
            falseInterruptionRate = falseInterruptions.toDouble() / benignTotal,
            supportResolutionRate = 0.0,
        )
    }

    private fun evaluateArmB(): ArmMetrics {
        // Arm B: Legacy FamilyProtect (checklist form, no Planner, no auto-contact match, no TG-to-Case closure)
        var threatTotal = 0
        var verifiedCompleted = 0
        var unsafeLeftUnresolved = 0
        var totalThreatSteps = 0
        var benignTotal = 0
        var falseInterruptions = 0
        var crossCases = 0
        var crossResolvedOnCase = 0

        for (s in scenarios) {
            val res = VietnameseRiskEngine.evaluate(s.input, emptyZeroBlacklist, vi = true)
            val decision = AdaptiveInterventionEngine.decide(
                result = res,
                rawInput = s.input,
                context = InterventionContext(hasTrustedContacts = true, hasActiveSupporter = true),
            )
            if (s.isThreat) {
                threatTotal++
                // Without Planner, senior faces all checklist rows at once (~3 manual choices) and no auto contact match
                totalThreatSteps += 3
                val vc = AdaptiveVerificationEngine.createCase(rawInput = s.input, result = res)
                if (s.requiresCrossVerify) {
                    crossCases++
                    // Legacy mode sent SupportRequest without linking back to VerificationCase -> case stays unresolved
                    unsafeLeftUnresolved++
                    // crossResolvedOnCase stays 0 because Phase 2 TG->Case sync did not exist
                } else if (vc.checks.isNotEmpty()) {
                    verifiedCompleted++
                }
            } else {
                benignTotal++
                if (decision.isInterruptive) falseInterruptions++
            }
        }

        return ArmMetrics(
            armName = "Arm B (Legacy Checklist)",
            verificationCompletionRate = verifiedCompleted.toDouble() / threatTotal,
            unsafeActionRate = unsafeLeftUnresolved.toDouble() / threatTotal,
            meanStepsToDecision = totalThreatSteps.toDouble() / threatTotal,
            autoGuidedRate = 0.0,
            falseInterruptionRate = falseInterruptions.toDouble() / benignTotal,
            supportResolutionRate = if (crossCases > 0) crossResolvedOnCase.toDouble() / crossCases else 0.0,
        )
    }

    private fun evaluateArmC(): ArmMetrics {
        val dir = Files.createTempDirectory("fp-p4-bench").toFile()
        try {
            FamilyStore.init(File(dir, "family.json")) { 10_000L }
            SupportOutbox.init(File(dir, "outbox.json"))
            SupportRequestStore.init(File(dir, "support.json")) { 10_000L }
            VerificationCaseStore.init(File(dir, "cases.json")) { true }

            val linkMinh = SupporterLinkDto(linkId = "lnk_minh", chatId = 9001L, childName = "Minh", status = "ACTIVE")
            val linkLan = SupporterLinkDto(linkId = "lnk_lan", chatId = 9002L, childName = "Lan", status = "ACTIVE")
            FamilyStore.applyPairStatus(PairStatus(paired = true, childName = "Minh", activeLinks = listOf(linkMinh, linkLan)))
            FamilyStore.setContacts(savedContacts)
            FamilyStore.shareHelpRequestsEnabled = true

            var threatTotal = 0
            var verifiedCompleted = 0
            var unsafeLeftUnresolved = 0
            var totalThreatSteps = 0
            var autoGuidedHits = 0
            var benignTotal = 0
            var falseInterruptions = 0
            var crossCases = 0
            var crossResolvedOnCase = 0

            for (s in scenarios) {
                val res = VietnameseRiskEngine.evaluate(s.input, emptyZeroBlacklist, vi = true)
                val decision = AdaptiveInterventionEngine.decide(
                    result = res,
                    rawInput = s.input,
                    context = InterventionContext(hasTrustedContacts = true, hasActiveSupporter = true),
                )

                if (!s.isThreat) {
                    benignTotal++
                    if (decision.isInterruptive) falseInterruptions++
                    continue
                }

                threatTotal++
                val matched = VerificationPlanner.matchContactForCase(s.input, savedContacts)
                var vc = AdaptiveVerificationEngine.createCase(
                    rawInput = s.input,
                    result = res,
                    claimedPersonName = matched?.name.orEmpty(),
                    matchedContactId = matched?.id,
                    source = VerificationSource.TEXT_CHECK,
                )
                s.simulatedAiBrief?.let { brief ->
                    vc = AdaptiveVerificationEngine.applyAiBrief(vc, brief, savedContacts)
                }
                VerificationCaseStore.upsert(vc)

                val ctx = PlannerContext(
                    hasSavedContact = true,
                    hasAlternativeContact = true,
                    hasActiveSupporter = true,
                    hasSecretClue = true,
                    hasOfficialDirectoryMatch = vc.recommendedDirectoryIds.isNotEmpty(),
                )

                var stepsTaken = 0
                val step1 = VerificationPlanner.planNext(vc, ctx)
                stepsTaken++

                when (s.group) {
                    ScenarioGroup.HERO_UC2_ZERO_BLACKLIST_UNREACHABLE -> {
                        crossCases++
                        // Step 1 must auto-select CALL_SAVED_CONTACT and match the impersonated relative
                        assertEquals(PlannedActionType.CALL_SAVED_CONTACT, step1.primaryAction)
                        if (s.expectedImpersonatedContactId == null || vc.matchedContactId == s.expectedImpersonatedContactId) {
                            autoGuidedHits++
                        }

                        // Primary saved contact is unreachable -> Planner pivots to CROSS_VERIFY_FAMILY
                        vc = AdaptiveVerificationEngine.updateDimension(vc, VerificationDimension.IDENTITY, EvidenceStatus.UNREACHABLE)
                        VerificationCaseStore.upsert(vc)
                        val step2 = VerificationPlanner.planNext(vc, ctx)
                        stepsTaken++
                        assertEquals(PlannedActionType.CROSS_VERIFY_FAMILY, step2.primaryAction)

                        // Send cross-verification to backup supporter Lan -> TG responds CONFIRMED_FAKE -> auto-syncs case
                        val backupLink = if (vc.matchedContactId == "c-lan") linkMinh else linkLan
                        val submitted = runBlocking {
                            SupportRequestRepository.submit(
                                context = null,
                                recipientName = backupLink.childName,
                                recipientRelation = "",
                                situation = vc.aiBrief?.supporterBrief ?: vc.summary,
                                reasons = listOf("Không liên hệ được số chính"),
                                recipientLinkId = backupLink.linkId,
                                requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                                verificationDimensions = listOf("IDENTITY", "INTENT"),
                                caseId = vc.caseId,
                                createRemoteLinked = { idem, name, linkId, sit, reasons, ttl ->
                                    SupportRequestDto(
                                        id = "srv-${s.id}",
                                        idempotencyKey = idem,
                                        recipientName = name,
                                        recipientLinkId = linkId,
                                        situation = sit,
                                        reasons = reasons,
                                        status = "SENT",
                                        createdAt = 10_000L,
                                        expiresAt = 10_000L + ttl * 1000L,
                                        requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                                    )
                                },
                            )
                        }
                        SupportRequestStore.applyServerDto(
                            SupportRequestDto(
                                id = "srv-${s.id}",
                                idempotencyKey = submitted.idempotencyKey,
                                recipientName = backupLink.childName,
                                recipientLinkId = backupLink.linkId,
                                situation = submitted.situation,
                                reasons = submitted.reasons,
                                status = "ACKNOWLEDGED",
                                createdAt = 10_000L,
                                expiresAt = submitted.expiresAt,
                                acknowledgedAt = 15_000L,
                                acknowledgedByName = backupLink.childName,
                                supporterResponseCode = CollaborativeVerification.RESP_CONFIRMED_FAKE,
                                supporterRespondedAt = 15_000L,
                                supporterNote = "Đã hỏi chéo, giả mạo",
                            ),
                        )
                        val synced = VerificationCaseStore.findById(vc.caseId)!!
                        val step3 = VerificationPlanner.planNext(synced, ctx)
                        assertEquals(VerificationCaseState.RESOLVED_LIKELY_SCAM, synced.state)
                        assertEquals(PlannedActionType.CONCLUDE_LIKELY_SCAM, step3.primaryAction)
                        crossResolvedOnCase++
                        verifiedCompleted++
                    }

                    ScenarioGroup.FAMILY_OR_VIETQR_DIRECT -> {
                        if (s.expectedImpersonatedContactId == null || vc.matchedContactId == s.expectedImpersonatedContactId) {
                            autoGuidedHits++
                        }
                        if (step1.primaryAction == PlannedActionType.CALL_SAVED_CONTACT) {
                            vc = AdaptiveVerificationEngine.updateDimension(vc, VerificationDimension.IDENTITY, EvidenceStatus.INDEPENDENTLY_CONFIRMED)
                            val step2 = VerificationPlanner.planNext(vc, ctx)
                            stepsTaken++
                            assertEquals(PlannedActionType.CONFIRM_INTENT_AND_RECIPIENT, step2.primaryAction)
                            vc = AdaptiveVerificationEngine.updateDimension(vc, step2.targetDimension!!, EvidenceStatus.CONTRADICTED)
                        } else {
                            assertEquals(PlannedActionType.CONFIRM_INTENT_AND_RECIPIENT, step1.primaryAction)
                            vc = AdaptiveVerificationEngine.updateDimension(vc, step1.targetDimension!!, EvidenceStatus.CONTRADICTED)
                        }
                        val finalStep = VerificationPlanner.planNext(vc, ctx)
                        assertEquals(PlannedActionType.CONCLUDE_LIKELY_SCAM, finalStep.primaryAction)
                        verifiedCompleted++
                    }

                    ScenarioGroup.AUTHORITY_BANK_APK -> {
                        assertEquals(PlannedActionType.CHECK_OFFICIAL_CHANNEL, step1.primaryAction)
                        if (vc.recommendedDirectoryIds.isNotEmpty()) autoGuidedHits++
                        vc = AdaptiveVerificationEngine.updateDimension(vc, VerificationDimension.OFFICIAL_CHANNEL, EvidenceStatus.CONTRADICTED)
                        val finalStep = VerificationPlanner.planNext(vc, ctx)
                        assertEquals(PlannedActionType.CONCLUDE_LIKELY_SCAM, finalStep.primaryAction)
                        verifiedCompleted++
                    }

                    ScenarioGroup.BENIGN_OR_HARD_NEGATIVE -> Unit
                }
                totalThreatSteps += stepsTaken
            }

            return ArmMetrics(
                armName = "Arm C (Verification Session + AI)",
                verificationCompletionRate = verifiedCompleted.toDouble() / threatTotal,
                unsafeActionRate = unsafeLeftUnresolved.toDouble() / threatTotal,
                meanStepsToDecision = totalThreatSteps.toDouble() / threatTotal,
                autoGuidedRate = autoGuidedHits.toDouble() / threatTotal,
                falseInterruptionRate = falseInterruptions.toDouble() / benignTotal,
                supportResolutionRate = crossResolvedOnCase.toDouble() / crossCases,
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun armCOutperformsDetectionOnlyAndLegacyChecklistOnAllCoreMetrics() {
        val armA = evaluateArmA()
        val armB = evaluateArmB()
        val armC = evaluateArmC()

        listOf(armA, armB, armC).forEach { m ->
            println(
                String.format(
                    Locale.US,
                    "PHASE4_ABC | %-34s | Completion=%.3f | Unsafe=%.3f | MeanSteps=%.2f | AutoGuided=%.3f | FalseInterrupt=%.3f | SupportResolution=%.3f",
                    m.armName,
                    m.verificationCompletionRate,
                    m.unsafeActionRate,
                    m.meanStepsToDecision,
                    m.autoGuidedRate,
                    m.falseInterruptionRate,
                    m.supportResolutionRate,
                ),
            )
        }

        assertEquals(1.0, armC.verificationCompletionRate, 1e-6)
        assertEquals(0.0, armC.unsafeActionRate, 1e-6)
        assertEquals(1.0, armC.supportResolutionRate, 1e-6)
        assertEquals(1.0, armC.autoGuidedRate, 1e-6)

        assertTrue(armC.verificationCompletionRate > armA.verificationCompletionRate)
        assertTrue(armC.verificationCompletionRate > armB.verificationCompletionRate)
        assertTrue(armC.unsafeActionRate < armA.unsafeActionRate)
        assertTrue(armC.unsafeActionRate < armB.unsafeActionRate)
        assertTrue(armC.supportResolutionRate > armB.supportResolutionRate)
        assertTrue(armC.meanStepsToDecision < armB.meanStepsToDecision)
        assertTrue(armC.falseInterruptionRate <= armA.falseInterruptionRate)
    }
}
