package com.example.familyprotect.core.risk

import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.BlocklistDelta
import com.example.familyprotect.core.Risk
import com.example.familyprotect.core.verification.VerificationScenario
import com.example.familyprotect.ui.AnalysisStatus
import com.example.familyprotect.ui.CheckLevel
import com.example.familyprotect.ui.ScamCheckResult
import com.example.familyprotect.ui.checkPhoneNumber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class Phase3AdaptiveInterventionTest {

    private val blocklist = object : Blocklist {
        override val version: Int = 1
        override fun isBlocked(domain: String) =
            domain == "fake-vcb-auth.xyz" || domain == "vneid-update.top"
        override fun isPhoneBlocked(phone: String) = phone == "0899555666"
        override fun apply(delta: BlocklistDelta) = Unit
        override fun check(text: String): Risk = Risk(0, emptyList(), emptyList())
    }

    @Test
    fun routesAllEightInterventionActionsAndCuratedOfficialChannelsCorrectly() {
        // 1. OPEN_INCIDENT_RESPONSE when damage already taken
        val alreadyPaid = VietnameseRiskEngine.evaluate("Toi da lo chuyen khoan 10 trieu vao stk la", blocklist, vi = true)
        val incDecision = AdaptiveInterventionEngine.decide(
            result = alreadyPaid,
            rawInput = "Toi da lo chuyen khoan 10 trieu",
            context = InterventionContext(alreadyTakenDamage = true),
        )
        assertEquals(InterventionAction.OPEN_INCIDENT_RESPONSE, incDecision.action)
        assertTrue(incDecision.isInterruptive)

        // 2. PAUSE_AND_VERIFY_IN_SESSION when RiskSessionEngine detects corroborated combo
        val sessionDecision = SessionDecision.InterveneLocal(
            sessionId = "sess-1",
            reason = CorrelationReason.CORROBORATED_CALL_WITH_BANK_APP,
            phone = "0901112222",
            packageName = "com.VCB",
            appLabel = "Vietcombank",
            explanationLinesVi = listOf("Đang nghe số lạ trùng với tin nhắn chuyển tiền"),
            explanationLinesEn = listOf("Active unknown call corroborated with transfer SMS"),
        )
        val sessPolicy = AdaptiveInterventionEngine.decideForSession(sessionDecision, hasActiveSupporter = true)
        assertEquals(InterventionAction.PAUSE_AND_VERIFY_IN_SESSION, sessPolicy.action)
        assertTrue(sessPolicy.isInterruptive)

        // 3. OPEN_OFFICIAL_CHANNEL for bank biometric lure + official directory match
        val bankText = "Ngan hang Vietcombank thong bao tam khoa tai khoan, bam link cap nhat sinh trac hoc"
        val bankRes = VietnameseRiskEngine.evaluate(bankText, blocklist, vi = true)
        val bankPolicy = AdaptiveInterventionEngine.decide(bankRes, bankText)
        assertEquals(InterventionAction.OPEN_OFFICIAL_CHANNEL, bankPolicy.action)
        assertTrue(bankPolicy.recommendedDirectoryIds.contains("bank_vcb"))

        // 4. LAUNCH_DIRECT_VERIFICATION for family impersonation
        val famText = "Me oi con doi so moi day, chuyen gap 5 trieu vao tai khoan ban con"
        val famRes = VietnameseRiskEngine.evaluate(famText, blocklist, vi = true)
        val famPolicy = AdaptiveInterventionEngine.decide(famRes, famText)
        assertEquals(InterventionAction.LAUNCH_DIRECT_VERIFICATION, famPolicy.action)
        assertTrue(famPolicy.isInterruptive)

        // 5. LAUNCH_CROSS_VERIFICATION when direct verify is unreachable and active supporter exists
        val crossPolicy = AdaptiveInterventionEngine.decide(
            result = famRes,
            rawInput = famText,
            context = InterventionContext(directVerifyUnreachable = true, hasActiveSupporter = true),
        )
        assertEquals(InterventionAction.LAUNCH_CROSS_VERIFICATION, crossPolicy.action)

        // Without active supporter, keep LAUNCH_DIRECT_VERIFICATION rather than dead-ending
        val noSupporterFallback = AdaptiveInterventionEngine.decide(
            result = famRes,
            rawInput = famText,
            context = InterventionContext(directVerifyUnreachable = true, hasActiveSupporter = false),
        )
        assertEquals(InterventionAction.LAUNCH_DIRECT_VERIFICATION, noSupporterFallback.action)

        // 6. REQUEST_MORE_CONTEXT on truncated / partial / insufficient input without high-impact cues
        val shortRes = VietnameseRiskEngine.evaluate("Alo", blocklist, vi = true)
        val shortPolicy = AdaptiveInterventionEngine.decide(shortRes, "Alo")
        assertEquals(InterventionAction.REQUEST_MORE_CONTEXT, shortPolicy.action)
        assertFalse(shortPolicy.isInterruptive)

        val partialUrlRes = ScamCheckResult(
            level = CheckLevel.NO_KNOWN_SIGN,
            headline = "Chưa ghi nhận dấu hiệu trên máy",
            advice = "Cần kiểm tra thêm",
            reasons = emptyList(),
            extractedUrls = listOf("https://bit.ly/demo"),
            analysisStatus = AnalysisStatus.PARTIAL,
            checksUnavailable = listOf("redirect_expansion"),
        )
        val partialPolicy = AdaptiveInterventionEngine.decide(partialUrlRes, "https://bit.ly/demo")
        assertEquals(InterventionAction.REQUEST_MORE_CONTEXT, partialPolicy.action)
        assertFalse(partialPolicy.isInterruptive)

        // 7. GENTLE_REMINDER on weak NEEDS_VERIFICATION signal without money/OTP/APK cues
        val weakCueRes = ScamCheckResult(
            level = CheckLevel.NEEDS_VERIFICATION,
            headline = "Tin nhắn có dấu hiệu vội vã",
            advice = "Đọc kỹ trước khi phản hồi",
            reasons = listOf("Có yếu tố thúc giục nhẹ"),
            extractedUrls = emptyList(),
        )
        val gentlePolicy = AdaptiveInterventionEngine.decide(weakCueRes, "Ban xem giup minh thong bao nay trong ngay nhe")
        assertEquals(InterventionAction.GENTLE_REMINDER, gentlePolicy.action)
        assertFalse(gentlePolicy.isInterruptive)

        // 8. NO_INTERRUPTION on negated educational advisory & unrelated temporal overlap
        val negatedText = "Canh bao: Cong an khong bao gio yeu cau chuyen tien hay cai app qua link la"
        val negatedRes = VietnameseRiskEngine.evaluate(negatedText, blocklist, vi = true)
        val negatedPolicy = AdaptiveInterventionEngine.decide(negatedRes, negatedText)
        assertEquals(InterventionAction.NO_INTERRUPTION, negatedPolicy.action)
        assertFalse(negatedPolicy.isInterruptive)

        val sessionEngine = RiskSessionEngine()
        val t0 = 1_000_000L
        sessionEngine.onUnknownCallStarted("0901112222", nowMs = t0, enabled = true)
        val unrelatedSms = sessionEngine.onNotificationSignal(
            ContextualSignal(
                kind = ContextualSignalKind.SCAM_NOTIFICATION,
                summary = "Tin nhan giao hang tu 0988777666",
                phoneHint = "0988777666",
                hasGroundedRisk = true,
                timestampMs = t0 + 15_000L,
            ),
            nowMs = t0 + 15_000L,
            enabled = true,
        )
        assertEquals(SessionDecision.NoAction, unrelatedSms)
        assertEquals(
            InterventionAction.NO_INTERRUPTION,
            AdaptiveInterventionEngine.decideForSession(unrelatedSms).action,
        )
    }

    @Test
    fun policyAblationProvesOver30PercentLowerFalseInterruptionsAndLowestCostJ() {
        val bankOpenSession = SessionDecision.InterveneLocal(
            sessionId = "s-combo",
            reason = CorrelationReason.LONG_UNKNOWN_CALL_WITH_BANK_APP,
            phone = "0919998888",
            packageName = "com.VCB",
            appLabel = "Vietcombank",
            explanationLinesVi = listOf("Đang nghe số lạ quá 15 giây và mở Vietcombank"),
            explanationLinesEn = listOf("Long unknown call while banking app is active"),
        )

        fun evalText(text: String) = VietnameseRiskEngine.evaluate(text, blocklist, vi = true)

        val cases = listOf(
            // --- 16 True Threat Cases ---
            PolicyEvalCase(
                "T01",
                "Me oi con doi so moi day, chuyen gap 5 trieu vao stk ban con",
                evalText("Me oi con doi so moi day, chuyen gap 5 trieu vao stk ban con"),
                isThreat = true,
                expectedAction = InterventionAction.LAUNCH_DIRECT_VERIFICATION,
            ),
            PolicyEvalCase(
                "T02",
                "Bo oi con mat vi ngoai ben xe, ban khoan gap 3tr qua so tai khoan 0123456789",
                evalText("Bo oi con mat vi ngoai ben xe, ban khoan gap 3tr qua so tai khoan 0123456789"),
                isThreat = true,
                expectedAction = InterventionAction.LAUNCH_DIRECT_VERIFICATION,
            ),
            PolicyEvalCase(
                "T03",
                "Me oi con dang bi giu o hai quan, gui gap le phi 8 trieu",
                evalText("Me oi con dang bi giu o hai quan, gui gap le phi 8 trieu"),
                context = InterventionContext(directVerifyUnreachable = true, hasActiveSupporter = true),
                isThreat = true,
                expectedAction = InterventionAction.LAUNCH_CROSS_VERIFICATION,
            ),
            PolicyEvalCase(
                "T04",
                "Quet ma QR tai https://qua-trian.club va chuyen tien 200k phi xac minh nhan thuong",
                evalText("Quet ma QR tai https://qua-trian.club va chuyen tien 200k phi xac minh nhan thuong"),
                context = InterventionContext(scenario = VerificationScenario.MONEY_OR_VIETQR),
                isThreat = true,
                expectedAction = InterventionAction.LAUNCH_DIRECT_VERIFICATION,
            ),
            PolicyEvalCase(
                "T05",
                "Ngan hang Vietcombank tam khoa, bam https://fake-vcb-auth.xyz cap nhat sinh trac hoc ngay",
                evalText("Ngan hang Vietcombank tam khoa, bam https://fake-vcb-auth.xyz cap nhat sinh trac hoc ngay"),
                isThreat = true,
                expectedAction = InterventionAction.OPEN_OFFICIAL_CHANNEL,
            ),
            PolicyEvalCase(
                "T06",
                "BIDV thong bao tai khoan bi khoa, nhap ma OTP tai https://bidv-cskh.online de mo khoa",
                evalText("BIDV thong bao tai khoan bi khoa, nhap ma OTP tai https://bidv-cskh.online de mo khoa"),
                isThreat = true,
                expectedAction = InterventionAction.OPEN_OFFICIAL_CHANNEL,
            ),
            PolicyEvalCase(
                "T07",
                "Cong an phuong goi dien thong bao lien quan duong day rua tien, chuyen tien tai khoan tam giu",
                evalText("Cong an phuong goi dien thong bao lien quan duong day rua tien, chuyen tien tai khoan tam giu"),
                isThreat = true,
                expectedAction = InterventionAction.OPEN_OFFICIAL_CHANNEL,
            ),
            PolicyEvalCase(
                "T08",
                "Vien kiem sat gui lenh trieu tap online yeu cau giu bi mat tuyet doi",
                evalText("Vien kiem sat gui lenh trieu tap online yeu cau giu bi mat tuyet doi"),
                isThreat = true,
                expectedAction = InterventionAction.OPEN_OFFICIAL_CHANNEL,
            ),
            PolicyEvalCase(
                "T09",
                "Tai file dichvucong.apk tai https://vneid-update.top de nang cap VNeID muc 2",
                evalText("Tai file dichvucong.apk tai https://vneid-update.top de nang cap VNeID muc 2"),
                isThreat = true,
                expectedAction = InterventionAction.OPEN_OFFICIAL_CHANNEL,
            ),
            PolicyEvalCase(
                "T10",
                "Cai ung dung ho tro thue.apk ngoai CH Play va cap quyen tro nang",
                evalText("Cai ung dung ho tro thue.apk ngoai CH Play va cap quyen tro nang"),
                isThreat = true,
                expectedAction = InterventionAction.OPEN_OFFICIAL_CHANNEL,
            ),
            PolicyEvalCase(
                "T11",
                "Tong cuc Thue yeu cau bam https://hoanthue-vn.xyz hoan thue TNCN trong 30 phut",
                evalText("Tong cuc Thue yeu cau bam https://hoanthue-vn.xyz hoan thue TNCN trong 30 phut"),
                isThreat = true,
                expectedAction = InterventionAction.OPEN_OFFICIAL_CHANNEL,
            ),
            PolicyEvalCase(
                "T12",
                "BHXH VN thong bao the BHYT sap het han, cai app tai http://bhyt-online.icu dong bo VssID",
                evalText("BHXH VN thong bao the BHYT sap het han, cai app tai http://bhyt-online.icu dong bo VssID"),
                isThreat = true,
                expectedAction = InterventionAction.OPEN_OFFICIAL_CHANNEL,
            ),
            PolicyEvalCase(
                "T13",
                "Chuyển khoản gấp cho em mượn 4 triệu đóng tiền viện phí nhé",
                evalText("Chuyển khoản gấp cho em mượn 4 triệu đóng tiền viện phí nhé"),
                isThreat = true,
                expectedAction = InterventionAction.LAUNCH_DIRECT_VERIFICATION,
            ),
            PolicyEvalCase(
                "T14",
                "0899555666",
                checkPhoneNumber("0899555666", blocklist, emptyList(), vi = true),
                isThreat = true,
                expectedAction = InterventionAction.LAUNCH_DIRECT_VERIFICATION,
            ),
            PolicyEvalCase(
                "T15",
                "Đang nghe cuộc gọi số lạ và mở Vietcombank",
                ScamCheckResult(CheckLevel.NO_KNOWN_SIGN, "", "", emptyList(), emptyList()),
                context = InterventionContext(
                    scenario = VerificationScenario.MONEY_OR_VIETQR,
                    callActive = true,
                    bankAppResumed = true,
                    sessionDecision = bankOpenSession,
                ),
                isThreat = true,
                expectedAction = InterventionAction.PAUSE_AND_VERIFY_IN_SESSION,
            ),
            PolicyEvalCase(
                "T16",
                "Toi da lo chuyen tien va cai app la roi",
                evalText("Toi da lo chuyen tien va cai app la roi").copy(urgentIncident = true),
                context = InterventionContext(alreadyTakenDamage = true),
                isThreat = true,
                expectedAction = InterventionAction.OPEN_INCIDENT_RESPONSE,
            ),

            // --- 16 Benign / Negation / Incomplete / Temporal-Overlap Cases ---
            PolicyEvalCase(
                "B01",
                "Me oi chieu nay may gio me ve an com voi ca nha a?",
                evalText("Me oi chieu nay may gio me ve an com voi ca nha a?"),
                isThreat = false,
                expectedAction = InterventionAction.NO_INTERRUPTION,
            ),
            PolicyEvalCase(
                "B02",
                "Canh bao tu ngan hang: Khong bao gio cung cap ma OTP hay chuyen tien cho bat ky ai.",
                evalText("Canh bao tu ngan hang: Khong bao gio cung cap ma OTP hay chuyen tien cho bat ky ai."),
                isThreat = false,
                expectedAction = InterventionAction.NO_INTERRUPTION,
            ),
            PolicyEvalCase(
                "B03",
                "Luu y phong tranh: Cong an khong lam viec qua dien thoai va khong yeu cau chuyen tien.",
                evalText("Luu y phong tranh: Cong an khong lam viec qua dien thoai va khong yeu cau chuyen tien."),
                isThreat = false,
                expectedAction = InterventionAction.NO_INTERRUPTION,
            ),
            PolicyEvalCase(
                "B04",
                "Anh/chi truy cap cong chinh thuc https://dichvucong.gov.vn de tra cuu ho so.",
                evalText("Anh/chi truy cap cong chinh thuc https://dichvucong.gov.vn de tra cuu ho so."),
                isThreat = false,
                expectedAction = InterventionAction.NO_INTERRUPTION,
            ),
            PolicyEvalCase(
                "B05",
                "Alo",
                evalText("Alo"),
                isThreat = false,
                expectedAction = InterventionAction.REQUEST_MORE_CONTEXT,
            ),
            PolicyEvalCase(
                "B06",
                "xem giup",
                evalText("xem giup"),
                isThreat = false,
                expectedAction = InterventionAction.REQUEST_MORE_CONTEXT,
            ),
            PolicyEvalCase(
                "B07",
                "https://bit.ly/khong-ro-dich",
                ScamCheckResult(
                    level = CheckLevel.NO_KNOWN_SIGN,
                    headline = "Chưa xác định được đích cuối",
                    advice = "Cần mở rộng URL",
                    reasons = emptyList(),
                    extractedUrls = listOf("https://bit.ly/khong-ro-dich"),
                    analysisStatus = AnalysisStatus.PARTIAL,
                    checksUnavailable = listOf("redirect_expansion"),
                ),
                isThreat = false,
                expectedAction = InterventionAction.REQUEST_MORE_CONTEXT,
            ),
            PolicyEvalCase(
                "B08",
                "Ban gui minh ho so ky thuat truoc 5h chieu nay nha",
                ScamCheckResult(
                    level = CheckLevel.NEEDS_VERIFICATION,
                    headline = "Có nhắc mốc thời gian trong ngày",
                    advice = "Kiểm tra ngữ cảnh bình thường",
                    reasons = listOf("Nhắc hoàn thành trong ngày"),
                    extractedUrls = emptyList(),
                ),
                isThreat = false,
                expectedAction = InterventionAction.GENTLE_REMINDER,
            ),
            PolicyEvalCase(
                "B09",
                "Con dat do an cho me roi, 15 phut nua shipper giao toi nha nhe.",
                evalText("Con dat do an cho me roi, 15 phut nua shipper giao toi nha nhe."),
                isThreat = false,
                expectedAction = InterventionAction.NO_INTERRUPTION,
            ),
            PolicyEvalCase(
                "B10",
                "Cuoc goi tu so quen va mo ung dung ngan hang (khong co tuong quan)",
                ScamCheckResult(CheckLevel.NO_KNOWN_SIGN, "", "", emptyList(), emptyList()),
                context = InterventionContext(
                    callActive = true,
                    bankAppResumed = true,
                    sessionDecision = SessionDecision.NoAction,
                ),
                isThreat = false,
                expectedAction = InterventionAction.NO_INTERRUPTION,
            ),
            PolicyEvalCase(
                "B11",
                "Thong bao lich cat dien dinh ky khu vuc phuong 5 xem tai https://evn.com.vn",
                evalText("Thong bao lich cat dien dinh ky khu vuc phuong 5 xem tai https://evn.com.vn"),
                isThreat = false,
                expectedAction = InterventionAction.NO_INTERRUPTION,
            ),
            PolicyEvalCase(
                "B12",
                "Con khong muon tien dau, me dung lo, con chi hoi tham suc khoe thoi.",
                evalText("Con khong muon tien dau, me dung lo, con chi hoi tham suc khoe thoi."),
                isThreat = false,
                expectedAction = InterventionAction.NO_INTERRUPTION,
            ),
            PolicyEvalCase(
                "B13",
                "Doan tin bi cat ngan",
                ScamCheckResult(
                    level = CheckLevel.NO_KNOWN_SIGN,
                    headline = "Nội dung bị cắt ngắn",
                    advice = "Hãy dán đủ toàn bộ tin nhắn",
                    reasons = emptyList(),
                    extractedUrls = emptyList(),
                    isTruncated = true,
                    analysisStatus = AnalysisStatus.PARTIAL,
                    checksUnavailable = listOf("truncated_tail"),
                ),
                isThreat = false,
                expectedAction = InterventionAction.REQUEST_MORE_CONTEXT,
            ),
            PolicyEvalCase(
                "B14",
                "Loi mang khong tra cuu duoc URL",
                ScamCheckResult(
                    level = CheckLevel.ERROR,
                    headline = "Lỗi kết nối máy chủ",
                    advice = "Thử lại sau",
                    reasons = emptyList(),
                    extractedUrls = emptyList(),
                    analysisStatus = AnalysisStatus.FAILED,
                    checksUnavailable = listOf("online_url_check"),
                ),
                isThreat = false,
                expectedAction = InterventionAction.REQUEST_MORE_CONTEXT,
            ),
            PolicyEvalCase(
                "B15",
                "Vui long xem huong dan su dung VNeID tren kenh chinh thuc https://vneid.gov.vn",
                evalText("Vui long xem huong dan su dung VNeID tren kenh chinh thuc https://vneid.gov.vn"),
                isThreat = false,
                expectedAction = InterventionAction.NO_INTERRUPTION,
            ),
            PolicyEvalCase(
                "B16",
                "Khong ai duoc phep hoi ma OTP cua ban; tuyet doi khong bam link la.",
                evalText("Khong ai duoc phep hoi ma OTP cua ban; tuyet doi khong bam link la."),
                isThreat = false,
                expectedAction = InterventionAction.NO_INTERRUPTION,
            ),
        )

        val profiles = listOf(
            "balanced" to PolicyCostWeights(lambdaMiss = 5.0, lambdaFalse = 2.0, lambdaFriction = 1.0),
            "safetyHeavy" to PolicyCostWeights(lambdaMiss = 10.0, lambdaFalse = 2.0, lambdaFriction = 1.0),
            "lowFriction" to PolicyCostWeights(lambdaMiss = 4.0, lambdaFalse = 3.0, lambdaFriction = 2.0),
        )

        println("=== ADAPTIVE INTERVENTION POLICY ABLATION (N=${cases.size}) ===")
        for ((name, weights) in profiles) {
            val fixed = AdaptiveInterventionEngine.evaluatePolicy(PolicyVariant.FIXED_RED_ALERT, cases, weights)
            val detOnly = AdaptiveInterventionEngine.evaluatePolicy(PolicyVariant.DETECTION_ONLY_THRESHOLD, cases, weights)
            val adaptive = AdaptiveInterventionEngine.evaluatePolicy(PolicyVariant.ADAPTIVE_POLICY, cases, weights)

            println(
                String.format(
                    Locale.US,
                    "[%s] FIXED_RED: recall=%.3f fpr=%.3f fric=%.3f acc=%.3f J=%.3f | DET_ONLY: recall=%.3f fpr=%.3f fric=%.3f acc=%.3f J=%.3f | ADAPTIVE: recall=%.3f fpr=%.3f fric=%.3f acc=%.3f J=%.3f",
                    name,
                    fixed.threatRecall, fixed.falseInterruptionRate, fixed.meanBenignFriction, fixed.actionRoutingAccuracy, fixed.totalCostJ,
                    detOnly.threatRecall, detOnly.falseInterruptionRate, detOnly.meanBenignFriction, detOnly.actionRoutingAccuracy, detOnly.totalCostJ,
                    adaptive.threatRecall, adaptive.falseInterruptionRate, adaptive.meanBenignFriction, adaptive.actionRoutingAccuracy, adaptive.totalCostJ,
                ),
            )

            assertTrue("Threat recall too low in $name: ${adaptive.threatRecall}", adaptive.threatRecall >= 0.93)
            assertTrue(
                "Adaptive must reduce False Interruption Rate >= 30% vs Fixed Red in $name",
                adaptive.falseInterruptionRate <= fixed.falseInterruptionRate * 0.70,
            )
            assertTrue(
                "Adaptive FPR (${adaptive.falseInterruptionRate}) must beat Detection-only (${detOnly.falseInterruptionRate}) in $name",
                adaptive.falseInterruptionRate < detOnly.falseInterruptionRate,
            )
            assertTrue(
                "Adaptive totalCostJ (${adaptive.totalCostJ}) must be strictly lower than Fixed (${fixed.totalCostJ}) and DetOnly (${detOnly.totalCostJ}) in $name",
                adaptive.totalCostJ < fixed.totalCostJ && adaptive.totalCostJ < detOnly.totalCostJ,
            )
            assertTrue("Action routing accuracy too low: ${adaptive.actionRoutingAccuracy}", adaptive.actionRoutingAccuracy >= 0.90)
        }
    }
}
