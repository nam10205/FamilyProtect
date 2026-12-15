package com.example.familyprotect.core.verification

import com.example.familyprotect.core.CollaborativeVerification
import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.PrivacyPolicyEngine
import com.example.familyprotect.core.risk.VietnameseRiskEngine
import com.example.familyprotect.ui.ScamCheckResult
import java.util.UUID

/**
 * Adaptive Family Verification Engine:
 * Selects verification dimensions tailored to the situation (Identity / Intent / Recipient /
 * Official Channel / Cross-Verification), tracks explicit confirmed vs unverified evidence,
 * never treats opening ACTION_DIAL or matching a secret question alone as completed verification,
 * and never acts as a bank transfer approval mechanism.
 */
object AdaptiveVerificationEngine {

    private val AMOUNT_REGEX = Regex("""\b\d[\d.,]{0,12}\s*(?:trieu|tr|nghin|ngan|k|vnd|d|dong)\b""")
    private val THIRD_PARTY_RECIPIENT_CUES = listOf(
        "tai khoan ban", "stk ban", "nguoi quen", "ben thu ba", "chu ho",
        "ke toan", "tai khoan tam giu", "tai khoan an toan", "vietqr", "ma qr",
    )

    fun classifyScenario(
        rawInput: String,
        result: ScamCheckResult? = null,
    ): VerificationScenario {
        val folded = VietnameseRiskEngine.normalizeVietnamese(
            listOfNotNull(rawInput, result?.headline, result?.reasons?.joinToString(" ")).joinToString(" "),
        )
        val hasUrl = result?.extractedUrls?.isNotEmpty() == true || ".apk" in folded
        val asksApp = "cai app" in folded || "cai ung dung" in folded || ".apk" in folded || "file apk" in folded || "tro nang" in folded
        val bankOrBio = "sinh trac" in folded || "cccd" in folded || "ngan hang" in folded || "ma otp" in folded || "otp" in folded || "vietcombank" in folded || "bidv" in folded || "agribank" in folded
        val authority = "cong an" in folded || "toa an" in folded || "vien kiem sat" in folded || "cuc thue" in folded || "dich vu cong" in folded || "vneid" in folded || "trieu tap" in folded
        val familyCue = "gia danh nguoi than" in folded || "con day" in folded || "me oi" in folded || "bo oi" in folded || "doi so" in folded || "so moi" in folded || "mat may" in folded
        val transferCue = "chuyen tien" in folded || "chuyen khoan" in folded || "vietqr" in folded || "le phi" in folded || "muon tien" in folded || "so tai khoan" in folded

        return when {
            asksApp && (hasUrl || authority || bankOrBio || "ch play" in folded) -> VerificationScenario.EXTERNAL_APP_INSTALL
            authority -> VerificationScenario.AUTHORITY_PRESSURE
            familyCue -> VerificationScenario.FAMILY_IMPERSONATION
            bankOrBio && (hasUrl || "tam khoa" in folded || "xac thuc" in folded) -> VerificationScenario.BANK_BIOMETRIC_OR_CREDENTIAL
            transferCue -> VerificationScenario.MONEY_OR_VIETQR
            else -> VerificationScenario.GENERAL_SUSPICIOUS
        }
    }

    fun createCase(
        rawInput: String = "",
        result: ScamCheckResult? = null,
        scenarioOverride: VerificationScenario? = null,
        claimedPersonName: String = "",
        nowMs: Long = System.currentTimeMillis(),
        caseId: String = UUID.randomUUID().toString(),
        source: VerificationSource = VerificationSource.MANUAL,
        matchedContactId: String? = null,
    ): VerificationCase {
        val scenario = scenarioOverride ?: classifyScenario(rawInput, result)
        val folded = VietnameseRiskEngine.normalizeVietnamese(
            listOfNotNull(rawInput, result?.headline, result?.reasons?.joinToString(" ")).joinToString(" "),
        )
        val amountHint = AMOUNT_REGEX.find(folded)?.value?.trim()
        val thirdParty = THIRD_PARTY_RECIPIENT_CUES.any { it in folded }
        val directoryMatches = TrustedDirectory.matchRelevantEntries(folded, scenario)
        val cleanSummary = PrivacyPolicyEngine.redactSensitiveText(
            result?.headline?.takeIf { it.isNotBlank() } ?: rawInput.ifBlank { defaultScenarioSummary(scenario) },
            maxLen = 120,
        )

        val checks = buildChecksForScenario(scenario, thirdParty)
        return VerificationCase(
            caseId = caseId,
            scenario = scenario,
            summary = cleanSummary,
            claimedIdentity = claimedPersonName.trim(),
            requestedAmountHint = amountHint,
            asksThirdPartyRecipient = thirdParty,
            state = VerificationCaseState.OPEN,
            checks = checks,
            recommendedDirectoryIds = directoryMatches.map { it.id },
            createdAt = nowMs,
            updatedAt = nowMs,
            source = source,
            matchedContactId = matchedContactId,
        )
    }

    fun isCaseOpen(case: VerificationCase): Boolean = case.state in setOf(
        VerificationCaseState.OPEN,
        VerificationCaseState.DIRECT_CHECK,
        VerificationCaseState.CROSS_VERIFY,
        VerificationCaseState.UNRESOLVED_HOLD_ACTION,
    )

    fun createFromSituationPreset(
        scenario: VerificationScenario,
        contacts: List<FamilyContact>,
        nowMs: Long = System.currentTimeMillis(),
    ): VerificationCase {
        val primary = contacts.firstOrNull()
        return createCase(
            scenarioOverride = scenario,
            claimedPersonName = if (scenario == VerificationScenario.FAMILY_IMPERSONATION) primary?.name.orEmpty() else "",
            nowMs = nowMs,
            source = VerificationSource.MANUAL,
            matchedContactId = primary?.id,
        )
    }

    /**
     * Recording ACTION_DIAL launch moves state to DIRECT_CHECK at most and NEVER confirms
     * identity, intent, or recipient.
     */
    fun recordDialInitiated(
        current: VerificationCase,
        nowMs: Long = System.currentTimeMillis(),
    ): VerificationCase {
        val nextState = if (current.state == VerificationCaseState.OPEN) VerificationCaseState.DIRECT_CHECK else current.state
        val nextChecks = current.checks.map { item ->
            if (item.dimension == VerificationDimension.IDENTITY && item.status == EvidenceStatus.UNVERIFIED) {
                item.copy(status = EvidenceStatus.USER_REPORTED_CONTACTED, updatedAt = nowMs)
            } else {
                item
            }
        }
        return current.copy(
            state = nextState,
            checks = nextChecks,
            dialInitiatedCount = current.dialInitiatedCount + 1,
            updatedAt = nowMs,
        )
    }

    fun updateDimension(
        current: VerificationCase,
        dimension: VerificationDimension,
        status: EvidenceStatus,
        note: String = "",
        nowMs: Long = System.currentTimeMillis(),
    ): VerificationCase {
        val cleanNote = PrivacyPolicyEngine.redactSensitiveText(note, maxLen = 140)
        val updatedChecks = current.checks.map { item ->
            if (item.dimension == dimension) {
                item.copy(status = status, note = cleanNote, updatedAt = nowMs)
            } else {
                item
            }
        }
        val anyContradicted = updatedChecks.any { it.status == EvidenceStatus.CONTRADICTED }
        val anyUnreachable = updatedChecks.any { it.status == EvidenceStatus.UNREACHABLE }
        val nextState = when {
            current.state == VerificationCaseState.INCIDENT_ESCALATED -> VerificationCaseState.INCIDENT_ESCALATED
            anyContradicted -> VerificationCaseState.RESOLVED_LIKELY_SCAM
            anyUnreachable -> VerificationCaseState.CROSS_VERIFY
            else -> VerificationCaseState.DIRECT_CHECK
        }
        return current.copy(
            checks = updatedChecks,
            state = nextState,
            fallbackRecommended = current.fallbackRecommended || anyUnreachable,
            updatedAt = nowMs,
        )
    }

    fun markUserDecision(
        current: VerificationCase,
        stoppedFollowingRequest: Boolean,
        escalatedToIncident: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): VerificationCase {
        val nextState = when {
            escalatedToIncident -> VerificationCaseState.INCIDENT_ESCALATED
            current.checks.any { it.status == EvidenceStatus.CONTRADICTED } -> VerificationCaseState.RESOLVED_LIKELY_SCAM
            stoppedFollowingRequest -> VerificationCaseState.RESOLVED_USER_CONFIRMED_STOP
            unverifiedRequiredDimensions(current).isNotEmpty() -> VerificationCaseState.UNRESOLVED_HOLD_ACTION
            else -> VerificationCaseState.RESOLVED_USER_PROCEEDING_AFTER_CHECK
        }
        return current.copy(state = nextState, updatedAt = nowMs)
    }

    fun applySupporterResponse(
        current: VerificationCase,
        responseCode: String?,
        supporterName: String?,
        note: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): VerificationCase {
        val normCode = CollaborativeVerification.normalizeResponseCode(responseCode) ?: return current
        val cleanNote = PrivacyPolicyEngine.redactSensitiveText(note.orEmpty(), maxLen = 140)
        val cleanName = supporterName?.trim()?.takeIf { it.isNotEmpty() }

        val targetStatus = when (normCode) {
            CollaborativeVerification.RESP_CONFIRMED_FAKE -> EvidenceStatus.CONTRADICTED
            CollaborativeVerification.RESP_COULD_NOT_VERIFY_WAIT -> EvidenceStatus.UNREACHABLE
            CollaborativeVerification.RESP_HOLD_CALLING_NOW,
            CollaborativeVerification.RESP_CALL_OFFICIAL_CHANNEL -> EvidenceStatus.USER_REPORTED_CONTACTED
            else -> EvidenceStatus.USER_REPORTED_CONTACTED
        }

        val hasCross = current.checks.any { it.dimension == VerificationDimension.CROSS_VERIFICATION }
        val updatedChecks = if (hasCross) {
            current.checks.map { item ->
                if (item.dimension == VerificationDimension.CROSS_VERIFICATION) {
                    item.copy(status = targetStatus, note = cleanNote, updatedAt = nowMs)
                } else {
                    item
                }
            }
        } else {
            current.checks + checkItem(
                dimension = VerificationDimension.CROSS_VERIFICATION,
                titleVi = "Xác minh chéo cùng người hỗ trợ",
                titleEn = "Supporter cross-verification",
                guidanceVi = "Phản hồi kiểm chứng từ người thân liên kết qua Telegram.",
                guidanceEn = "Cross-verification feedback from linked family supporter.",
                required = false,
            ).copy(status = targetStatus, note = cleanNote, updatedAt = nowMs)
        }

        val nextState = when {
            current.state == VerificationCaseState.INCIDENT_ESCALATED -> VerificationCaseState.INCIDENT_ESCALATED
            normCode == CollaborativeVerification.RESP_CONFIRMED_FAKE ||
                updatedChecks.any { it.status == EvidenceStatus.CONTRADICTED } ->
                VerificationCaseState.RESOLVED_LIKELY_SCAM
            normCode == CollaborativeVerification.RESP_HOLD_CALLING_NOW ->
                VerificationCaseState.UNRESOLVED_HOLD_ACTION
            normCode == CollaborativeVerification.RESP_COULD_NOT_VERIFY_WAIT ->
                VerificationCaseState.CROSS_VERIFY
            normCode == CollaborativeVerification.RESP_CALL_OFFICIAL_CHANNEL -> {
                if (current.checks.any { it.dimension == VerificationDimension.OFFICIAL_CHANNEL }) {
                    VerificationCaseState.DIRECT_CHECK
                } else {
                    VerificationCaseState.CROSS_VERIFY
                }
            }
            else -> current.state
        }

        val nextDirectoryIds = if (normCode == CollaborativeVerification.RESP_CALL_OFFICIAL_CHANNEL &&
            current.recommendedDirectoryIds.isEmpty()
        ) {
            val folded = VietnameseRiskEngine.normalizeVietnamese(current.summary)
            TrustedDirectory.matchRelevantEntries(folded, current.scenario).map { it.id }
        } else {
            current.recommendedDirectoryIds
        }

        return current.copy(
            checks = updatedChecks,
            state = nextState,
            fallbackRecommended = current.fallbackRecommended ||
                normCode == CollaborativeVerification.RESP_COULD_NOT_VERIFY_WAIT,
            recommendedDirectoryIds = nextDirectoryIds,
            lastSupporterName = cleanName ?: current.lastSupporterName,
            lastSupporterResponseCode = normCode,
            lastSupporterNote = cleanNote.ifBlank { current.lastSupporterNote },
            updatedAt = nowMs,
        )
    }

    /**
     * Enriches a [VerificationCase] with structured AI analysis without ever downgrading
     * terminal scam/incident states or loosening required verification checks.
     */
    fun applyAiBrief(
        current: VerificationCase,
        brief: AiVerificationBrief,
        contacts: List<FamilyContact> = emptyList(),
        nowMs: Long = System.currentTimeMillis(),
    ): VerificationCase {
        val aiScenario = runCatching { VerificationScenario.valueOf(brief.scenario.trim().uppercase()) }
            .getOrNull()
        val hasModifiedCheck = current.checks.any { it.status != EvidenceStatus.UNVERIFIED }
        val canRefineScenario = current.state == VerificationCaseState.OPEN &&
            !hasModifiedCheck &&
            aiScenario != null &&
            (
                (current.scenario == VerificationScenario.GENERAL_SUSPICIOUS && aiScenario != VerificationScenario.GENERAL_SUSPICIOUS) ||
                    (current.scenario == VerificationScenario.MONEY_OR_VIETQR &&
                        aiScenario == VerificationScenario.FAMILY_IMPERSONATION &&
                        brief.claimedIdentity.isNotBlank())
                )

        val nextScenario = if (canRefineScenario) aiScenario!! else current.scenario
        val nextThirdParty = current.asksThirdPartyRecipient || brief.asksThirdPartyRecipient
        val nextChecks = if (canRefineScenario) {
            buildChecksForScenario(nextScenario, nextThirdParty)
        } else {
            current.checks
        }

        val cleanClaimed = current.claimedIdentity.ifBlank {
            PrivacyPolicyEngine.redactSensitiveText(brief.claimedIdentity, maxLen = 60)
        }
        val cleanAmount = current.requestedAmountHint ?: brief.amountHint?.takeIf { it.isNotBlank() }
        val matchedContact = if (current.matchedContactId.isNullOrBlank()) {
            val matchSeed = listOf(brief.claimedIdentity, brief.claimedRelation, brief.plainSummaryForSenior)
                .filter { it.isNotBlank() }
                .joinToString(" ")
            VerificationPlanner.matchContactForCase(matchSeed, contacts)
        } else {
            null
        }
        val nextDirIds = if (current.recommendedDirectoryIds.isEmpty() && nextScenario != VerificationScenario.FAMILY_IMPERSONATION) {
            val folded = VietnameseRiskEngine.normalizeVietnamese("${current.summary} ${brief.requestedAction}")
            TrustedDirectory.matchRelevantEntries(folded, nextScenario).map { it.id }
        } else {
            current.recommendedDirectoryIds
        }

        val sanitizedBrief = brief.copy(
            claimedIdentity = PrivacyPolicyEngine.redactSensitiveText(brief.claimedIdentity, maxLen = 60),
            claimedRelation = PrivacyPolicyEngine.redactSensitiveText(brief.claimedRelation, maxLen = 40),
            requestedAction = PrivacyPolicyEngine.redactSensitiveText(brief.requestedAction, maxLen = 120),
            manipulationTactics = brief.manipulationTactics.map { PrivacyPolicyEngine.redactSensitiveText(it, 110) }.filter { it.isNotBlank() }.take(3),
            visualForgeryCues = brief.visualForgeryCues.map { PrivacyPolicyEngine.redactSensitiveText(it, 110) }.filter { it.isNotBlank() }.take(3),
            plainSummaryForSenior = PrivacyPolicyEngine.redactSensitiveText(brief.plainSummaryForSenior, maxLen = 240),
            suggestedCallScript = PrivacyPolicyEngine.redactSensitiveText(brief.suggestedCallScript, maxLen = 200),
            supporterBrief = PrivacyPolicyEngine.redactSensitiveText(brief.supporterBrief, maxLen = 240),
        )

        return current.copy(
            scenario = nextScenario,
            claimedIdentity = cleanClaimed,
            requestedAmountHint = cleanAmount,
            asksThirdPartyRecipient = nextThirdParty,
            checks = nextChecks,
            recommendedDirectoryIds = nextDirIds,
            matchedContactId = current.matchedContactId ?: matchedContact?.id,
            aiBrief = sanitizedBrief,
            updatedAt = nowMs,
        )
    }

    fun unverifiedRequiredDimensions(current: VerificationCase): List<VerificationCheckItem> =
        current.checks.filter { it.required && it.status != EvidenceStatus.INDEPENDENTLY_CONFIRMED }

    private fun buildChecksForScenario(
        scenario: VerificationScenario,
        thirdPartyRecipient: Boolean,
    ): List<VerificationCheckItem> = when (scenario) {
        VerificationScenario.FAMILY_IMPERSONATION -> listOf(
            checkItem(
                VerificationDimension.IDENTITY,
                "1. Xác minh đúng danh tính người thân",
                "1. Verify caller/sender identity",
                "Gọi lại trực tiếp bằng số cũ đã lưu trong danh bạ (không gọi số mới ghi trong tin nhắn).",
                "Call back using your previously saved number (never a new number inside the message).",
                required = true,
            ),
            checkItem(
                VerificationDimension.INTENT,
                "2. Kiểm chứng nội dung & lý do yêu cầu",
                "2. Verify request intent",
                "Ngay cả khi đúng người thân nghe máy, hỏi rõ có đúng họ đang cần khoản tiền/yêu cầu đó hay không.",
                "Even if you reach them, confirm they actually initiated this request and amount.",
                required = true,
            ),
            checkItem(
                VerificationDimension.RECIPIENT,
                if (thirdPartyRecipient) "3. Đối chiếu tài khoản người nhận bên thứ ba" else "3. Đối chiếu đúng tên & số tài khoản nhận",
                if (thirdPartyRecipient) "3. Verify third-party recipient account" else "3. Verify recipient account match",
                "Kiểm tra tên chủ tài khoản nhận tiền trước khi bấm chuyển. Cảnh giác nếu nhờ chuyển vào tài khoản người lạ.",
                "Verify the beneficiary name carefully; be suspicious if asked to pay someone else's account.",
                required = true,
            ),
            checkItem(
                VerificationDimension.CROSS_VERIFICATION,
                "4. Hỏi chéo thêm một người thân khác",
                "4. Cross-check with another relative",
                "Nếu không liên lạc được qua số cũ hoặc thấy vội vã bất thường, hãy nhờ một người thân khác hỏi chéo.",
                "If unreachable on the saved number or unusually urgent, cross-verify via another relative.",
                required = false,
            ),
        )

        VerificationScenario.MONEY_OR_VIETQR -> listOf(
            checkItem(
                VerificationDimension.INTENT,
                "1. Kiểm chứng lý do & số tiền yêu cầu",
                "1. Verify transfer reason & amount",
                "Xác nhận qua cuộc gọi quen xem giao dịch này có thật không trước khi quét VietQR hoặc nhập STK.",
                "Confirm directly over a trusted call before scanning VietQR or entering account details.",
                required = true,
            ),
            checkItem(
                VerificationDimension.RECIPIENT,
                if (thirdPartyRecipient) "2. Kiểm tra kỹ bên nhận thứ ba / VietQR" else "2. Đối chiếu tên chủ tài khoản nhận",
                if (thirdPartyRecipient) "2. Verify third-party / VietQR recipient" else "2. Verify beneficiary name",
                "Đối chiếu tên người nhận hiện trong app ngân hàng có khớp người thân hay đơn vị chính thức không.",
                "Match the beneficiary name inside your bank app against the trusted person or vendor.",
                required = true,
            ),
            checkItem(
                VerificationDimension.CROSS_VERIFICATION,
                "3. Nhờ người thân xác minh thêm nếu thấy gấp",
                "3. Ask family cross-check if pressured",
                "Tuyệt đối không chuyển vì bị hối trong vài phút hoặc nhận phí giữ chỗ/trúng thưởng.",
                "Never transfer under 5-minute pressure or pay prize/release fees.",
                required = false,
            ),
        )

        VerificationScenario.BANK_BIOMETRIC_OR_CREDENTIAL -> listOf(
            checkItem(
                VerificationDimension.OFFICIAL_CHANNEL,
                "1. Kiểm tra qua ứng dụng / tổng đài ngân hàng chính thức",
                "1. Check via official bank app or hotline",
                "Tự mở app ngân hàng sẵn có trên máy hoặc gọi tổng đài trong Danh mục chính thức bên dưới.",
                "Open your installed bank app directly or dial the verified hotline in the Directory below.",
                required = true,
            ),
            checkItem(
                VerificationDimension.INTENT,
                "2. Đối chiếu thông báo thực tế (không bấm link SMS/Zalo)",
                "2. Verify notice without tapping chat links",
                "Ngân hàng không yêu cầu cập nhật sinh trắc học hoặc đọc mã OTP qua link rút gọn hay cuộc gọi.",
                "Banks never ask for biometric updates or OTP codes via chat links or phone calls.",
                required = true,
            ),
            checkItem(
                VerificationDimension.CROSS_VERIFICATION,
                "3. Nhờ con cháu kiểm tra giúp nếu chưa rõ",
                "3. Ask a family supporter to double-check",
                "Gửi tóm tắt tình huống nhờ người thân xác minh trước khi nhập bất kỳ thông tin nào.",
                "Send a safe summary for family review before entering any credentials.",
                required = false,
            ),
        )

        VerificationScenario.AUTHORITY_PRESSURE -> listOf(
            checkItem(
                VerificationDimension.OFFICIAL_CHANNEL,
                "1. Đối chiếu kênh chính thức của cơ quan nhà nước",
                "1. Check official authority channel",
                "Công an, Tòa án, Thuế không làm việc qua Zalo/Telegram và không yêu cầu chuyển tiền 'tài khoản an toàn'.",
                "Police, Courts, and Tax offices never handle cases via Zalo/Telegram or request 'safe-account' transfers.",
                required = true,
            ),
            checkItem(
                VerificationDimension.CROSS_VERIFICATION,
                "2. Báo cho người thân hoặc gọi 113 kiểm chứng",
                "2. Notify family or call 113",
                "Không giữ bí mật một mình. Gọi ngay người thân hoặc liên hệ Công an địa phương / 113.",
                "Never stay silent alone. Call family immediately or contact local police / 113.",
                required = true,
            ),
        )

        VerificationScenario.EXTERNAL_APP_INSTALL -> listOf(
            checkItem(
                VerificationDimension.OFFICIAL_CHANNEL,
                "1. Kiểm tra nguồn phát hành trên CH Play (Google Play)",
                "1. Verify official publisher on Google Play",
                "Chỉ dùng app chính thức từ CH Play (ví dụ VNeID, VssID, app ngân hàng). Không tải tệp .apk ngoài.",
                "Only use official Google Play apps (VNeID, VssID, bank apps). Never install external .apk files.",
                required = true,
            ),
            checkItem(
                VerificationDimension.CROSS_VERIFICATION,
                "2. Hỏi người thân trước khi cấp bất kỳ quyền máy nào",
                "2. Check with family before granting permissions",
                "App giả mạo thường xin quyền Trợ năng để đọc màn hình và tự chuyển tiền.",
                "Malicious apps abuse Accessibility permissions to read screens and drain accounts.",
                required = true,
            ),
        )

        VerificationScenario.GENERAL_SUSPICIOUS -> listOf(
            checkItem(
                VerificationDimension.IDENTITY,
                "1. Xác minh nguồn gửi qua kênh độc lập",
                "1. Verify sender via independent channel",
                "Không trả lời ngay trên số lạ hay tin nhắn đáng ngờ; gọi kiểm chứng qua danh bạ quen.",
                "Do not reply directly; verify through a known saved number.",
                required = true,
            ),
            checkItem(
                VerificationDimension.INTENT,
                "2. Xác nhận mục đích và tránh làm theo khi đang bị thúc giục",
                "2. Confirm purpose without rushing",
                "Dừng lại ít nhất vài phút và nhờ người thân xem giúp nếu thấy bất thường.",
                "Pause for a few minutes and ask family if anything feels rushed or off.",
                required = true,
            ),
        )
    }

    private fun checkItem(
        dimension: VerificationDimension,
        titleVi: String,
        titleEn: String,
        guidanceVi: String,
        guidanceEn: String,
        required: Boolean,
    ) = VerificationCheckItem(
        dimension = dimension,
        titleVi = titleVi,
        titleEn = titleEn,
        guidanceVi = guidanceVi,
        guidanceEn = guidanceEn,
        required = required,
    )

    private fun defaultScenarioSummary(scenario: VerificationScenario): String = when (scenario) {
        VerificationScenario.FAMILY_IMPERSONATION -> "Xác minh nghi ngờ giả danh người thân"
        VerificationScenario.AUTHORITY_PRESSURE -> "Xác minh yêu cầu tự xưng cơ quan chức năng"
        VerificationScenario.BANK_BIOMETRIC_OR_CREDENTIAL -> "Xác minh yêu cầu ngân hàng / sinh trắc học"
        VerificationScenario.MONEY_OR_VIETQR -> "Xác minh yêu cầu chuyển tiền / VietQR"
        VerificationScenario.EXTERNAL_APP_INSTALL -> "Xác minh yêu cầu cài đặt ứng dụng lạ"
        VerificationScenario.GENERAL_SUSPICIOUS -> "Xác minh yêu cầu đáng ngờ"
    }
}
