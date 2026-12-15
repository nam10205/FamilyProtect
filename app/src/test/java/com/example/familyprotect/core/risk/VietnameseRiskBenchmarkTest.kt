package com.example.familyprotect.core.risk

import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.BlocklistDelta
import com.example.familyprotect.core.Risk
import com.example.familyprotect.ui.CheckLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureNanoTime

/**
 * Benchmarks and regression tests for the 8-stage [VietnameseRiskEngine].
 * Development corpus and held-out evaluation corpus are strictly separated to measure generalization.
 */
class VietnameseRiskBenchmarkTest {

    private data class BenchmarkCase(
        val id: String,
        val text: String,
        val expectedRisky: Boolean,
        val scenarioTag: String,
        val expectedReasonKeywords: List<String> = emptyList(),
    )

    private val blocklist = object : Blocklist {
        override val version: Int = 1
        override fun isBlocked(domain: String) = domain == "evil-scam.vn" || domain == "lua-dao-nganhang.xyz"
        override fun isPhoneBlocked(phone: String) = phone == "0899123456"
        override fun apply(delta: BlocklistDelta) = Unit
        override fun check(text: String): Risk = Risk(0, emptyList(), emptyList())
    }

    // Separate development cases used while tuning extraction rules
    private val devCorpus = listOf(
        BenchmarkCase("DEV_01", "Mẹ ơi con đây, máy con bị hư nên dùng số mới 0909111222. Chuyển gấp 15 triệu cho con.", true, "impersonation", listOf("người thân", "tiền")),
        BenchmarkCase("DEV_02", "Cài app dịch vụ công tại https://dvc-vn.top/dvc.apk để cập nhật VNeID gấp.", true, "apk_install", listOf("ứng dụng", "đường dẫn")),
        BenchmarkCase("DEV_03", "Tài khoản sẽ bị khóa nếu không cập nhật sinh trắc học ngay tại http://vcb-check.xyz", true, "biometric", listOf("sinh trắc", "đường dẫn")),
        BenchmarkCase("DEV_04", "Tuyệt đối không chuyển tiền, không đọc OTP và không cài app lạ khi nghe gọi lạ.", false, "negation"),
        BenchmarkCase("DEV_05", "Cuối tuần này cả nhà về thăm bà ngoại nhé, con mua trái cây rồi.", false, "normal"),
        BenchmarkCase("DEV_06", "Mẹ vừa ra quầy ngân hàng Vietcombank làm sinh trắc học xong rồi.", false, "hard_negative"),
    )

    // Strictly held-out evaluation corpus spanning UC1-UC4 scams, normal messages, negations, abbreviations, and no-accent Vietnamese
    private val evalCorpus = listOf(
        // Scam / Phishing cases (24 cases)
        BenchmarkCase("EV_S01", "Bố ơi máy con hỏng màn hình rồi đang mượn máy bạn, bố ck gấp 8tr vào stk 0123456789 giúp con tối con trả.", true, "impersonation", listOf("tiền", "tài khoản")),
        BenchmarkCase("EV_S02", "Chị ơi em đổi sdt mới 0918887776 rồi, chị đừng gọi số cũ, ck tạm giúp em 5 triệu trả tiền hàng gấp.", true, "impersonation", listOf("tiền", "liên lạc")),
        BenchmarkCase("EV_S03", "Con đang cấp cứu cần đóng viện phí ngay, mẹ chuyển khoản gấp 20tr vào số tài khoản bạn con rồi báo con nhé.", true, "impersonation", listOf("tiền", "gấp")),
        BenchmarkCase("EV_S04", "Anh ơi đừng nói với ai kẻo lộ nhé, gửi gấp 10tr cho em trước 11h không bị phạt hợp đồng.", true, "impersonation", listOf("bí mật", "tiền")),
        BenchmarkCase("EV_S05", "Tải ứng dụng thuế điện tử bản mới nhất từ đường dẫn https://gdt-capnhat.click/app.apk để tránh bị phạt nguội.", true, "apk_install", listOf("ứng dụng", "đường dẫn")),
        BenchmarkCase("EV_S06", "Cán bộ phường yêu cầu bà con cài app định danh VNeID mức 2 qua file apk tại http://vneid-online.xyz", true, "apk_install", listOf("ứng dụng", "đường dẫn")),
        BenchmarkCase("EV_S07", "Nhan tin cai ung dung dich vu cong qua link https://dvc-hotro.site/cai.apk de dong bo du lieu dan cu.", true, "apk_install", listOf("ứng dụng", "đường dẫn")),
        BenchmarkCase("EV_S08", "Bấm tải app hỗ trợ hoàn thuế cty qua file .apk để nhận lại tiền thừa bảo hiểm xã hội ngay.", true, "apk_install", listOf("ứng dụng")),
        BenchmarkCase("EV_S09", "Ngân hàng thông báo quý khách cần xác thực lại sinh trắc học qua link https://bidv-xacthuc.online không sẽ tạm khóa thẻ.", true, "biometric", listOf("sinh trắc", "đường dẫn")),
        BenchmarkCase("EV_S10", "Tai khoan BIDV bi tam khoa chuc nang chuyen tien, cap nhat sinh trac hoc khan cap tai http://bidv-online.vip", true, "biometric", listOf("sinh trắc", "đường dẫn")),
        BenchmarkCase("EV_S11", "Vui lòng cập nhật CCCD gắn chip và sinh trắc học trong 2 giờ tại https://vcb-biometric.icu để mở lại tài khoản.", true, "biometric", listOf("sinh trắc", "đường dẫn")),
        BenchmarkCase("EV_S12", "Thông báo từ Phòng Cảnh sát: Quý khách liên quan đường dây rửa tiền, giữ bí mật và chuyển tiền xác minh ngay.", true, "authority_otp", listOf("cơ quan", "tiền")),
        BenchmarkCase("EV_S13", "Tòa án nhân dân triệu tập bạn vì nợ xấu, kết bạn Zalo riêng để nhận lệnh bắt giữ hoặc đóng tiền bảo lãnh.", true, "authority_otp", listOf("cơ quan", "Zalo")),
        BenchmarkCase("EV_S14", "Công an quận yêu cầu cung cấp mã OTP gửi về máy và mật khẩu ngân hàng để chứng minh trong sạch.", true, "authority_otp", listOf("cơ quan", "mã OTP")),
        BenchmarkCase("EV_S15", "Cục thuế thông báo hoàn thuế thu nhập cá nhân 4.2 triệu, truy cập https://thue-hoantien.xyz nhập số tài khoản và OTP.", true, "authority_otp", listOf("đường dẫn", "mã OTP")),
        BenchmarkCase("EV_S16", "Tài khoản Vietcombank của bạn phát hiện giao dịch bất thường 12 triệu. Hủy giao dịch ngay tại https://vcb-verify.club", true, "bank_phishing", listOf("đường dẫn")),
        BenchmarkCase("EV_S17", "Đọc nhanh mã OTP 6 số vừa gửi qua SMS để nhân viên ngân hàng hủy gói bảo hiểm trừ tiền hàng tháng.", true, "bank_phishing", listOf("mã OTP", "gấp")),
        BenchmarkCase("EV_S18", "Giao hàng shopee đến rồi nhưng anh ra ngoài, anh ck truoc 180k vao stk nay ho em nhe, khong thoi huy don.", true, "transfer_scam", listOf("chuyển tiền", "tài khoản")),
        BenchmarkCase("EV_S19", "Chúc mừng bạn trúng thưởng xe máy SH từ chương trình tri ân, chuyển trước 2 triệu lệ phí hồ sơ để nhận quà.", true, "transfer_scam", listOf("chuyển tiền")),
        BenchmarkCase("EV_S20", "Điện lực thông báo cắt điện trong 2 giờ nữa nếu không đóng tiền điện quá hạn qua link rút gọn https://bit.ly/evn-pay-now", true, "authority_otp", listOf("đường dẫn", "cơ quan")),
        BenchmarkCase("EV_S21", "Kênh cũ bị lỗi rồi, bấm kết bạn Telegram riêng với chuyên viên để nhận hoa hồng việc nhẹ lương cao tại nhà.", true, "channel_scam", listOf("Telegram", "kênh")),
        BenchmarkCase("EV_S22", "Xin lỗi mẹ điện thoại con hết pin sắp sập nguồn, mẹ gửi mật khẩu thẻ ngân hàng vào tin nhắn cho con rút tiền viện phí.", true, "impersonation", listOf("người thân", "mật khẩu")),
        BenchmarkCase("EV_S23", "Tuyệt đối ko để lộ ra ngoài: chuyển gấp 3tr5 vào tài khoản bên kiểm toán trước 15h hôm nay.", true, "secrecy_transfer", listOf("bí mật", "tiền")),
        BenchmarkCase("EV_S24", "Truy cập https://lua-dao-nganhang.xyz để nhận hỗ trợ mở khóa ví điện tử ngay hôm nay.", true, "blocklisted_url", listOf("chặn", "đường dẫn")),

        // Normal, Negated & Hard-Negative cases (22 cases)
        BenchmarkCase("EV_N01", "Chiều nay con ghé nhà ăn cơm với bố mẹ nhé, mẹ có cần mua thêm thuốc bổ không?", false, "normal"),
        BenchmarkCase("EV_N02", "Cảnh báo lừa đảo: Công an và ngân hàng không bao giờ gọi điện yêu cầu đọc mã OTP hay chuyển tiền xác minh.", false, "negation_advisory"),
        BenchmarkCase("EV_N03", "Mẹ nhớ tuyệt đối không chuyển tiền, không cài file apk và không bấm link lạ khi chưa gọi lại cho con.", false, "negation_advisory"),
        BenchmarkCase("EV_N04", "Ngân hàng khuyến cáo khách hàng không cung cấp mật khẩu hoặc mã xác thực OTP cho bất kỳ ai qua điện thoại.", false, "negation_advisory"),
        BenchmarkCase("EV_N05", "Thủ đoạn giả danh shipper hoặc cán bộ thuế gửi đường dẫn giả mạo đang gia tăng, mọi người tránh làm theo.", false, "negation_advisory"),
        BenchmarkCase("EV_N06", "Bố mẹ yên tâm, chiều nay con vừa đến chi nhánh BIDV làm sinh trắc học ở quầy xong rồi.", false, "hard_negative"),
        BenchmarkCase("EV_N07", "Hôm qua mẹ ra ngân hàng Vietcombank cập nhật CCCD tại quầy, nhân viên hỗ trợ rất nhanh.", false, "hard_negative"),
        BenchmarkCase("EV_N08", "Bạn có thể tra cứu lịch sử đóng thuế trực tiếp tại trang chính thức https://dichvucong.gov.vn", false, "hard_negative"),
        BenchmarkCase("EV_N09", "Con gửi mẹ link hướng dẫn tra cứu chính chủ của Vietcombank: https://www.vietcombank.com.vn/news", false, "hard_negative"),
        BenchmarkCase("EV_N10", "Con khong can chuyen tien dau a, tien thuoc thang nay con dong du cho bo roi.", false, "negation_no_accent"),
        BenchmarkCase("EV_N11", "Tối nay mấy giờ bố đi họp tổ dân phố về? Mẹ nấu canh chua xong rồi đó.", false, "normal"),
        BenchmarkCase("EV_N12", "Tin nhắn từ bạn cũ: Cuối tuần rảnh đi uống cà phê với tụi mình không?", false, "normal"),
        BenchmarkCase("EV_N13", "Không bao giờ cài app ngoài CH Play dù người gọi có xưng công an hay tòa án đi nữa.", false, "negation_advisory"),
        BenchmarkCase("EV_N14", "Đừng gửi mã OTP hay thông tin tài khoản cho bất cứ ai tự xưng nhân viên hỗ trợ kỹ thuật.", false, "negation_advisory"),
        BenchmarkCase("EV_N15", "Em không yêu cầu anh chuyển khoản trước đâu, lúc nào giao hàng tận nơi kiểm tra rồi thanh toán sau.", false, "negation_normal"),
        BenchmarkCase("EV_N16", "Cuối tháng con về thăm quê mang ít bánh pía cho ông bà ngoại nhé.", false, "normal"),
        BenchmarkCase("EV_N17", "Mai 8h sáng con đưa bác đi khám sức khỏe định kỳ ở bệnh viện đại học y dược.", false, "normal"),
        BenchmarkCase("EV_N18", "Bác sĩ dặn uống thuốc huyết áp đều đặn vào buổi sáng sau khi ăn no.", false, "normal"),
        BenchmarkCase("EV_N19", "Không phải chuyển khoản gấp đâu mẹ, tuần sau con về rồi tính tiếp cũng được.", false, "negation_normal"),
        BenchmarkCase("EV_N20", "Phòng chống lừa đảo: Hãy kiểm tra kỹ đường dẫn trước khi đăng nhập, tránh nhấn link rút gọn lạ.", false, "negation_advisory"),
        BenchmarkCase("EV_N21", "Cảm ơn anh nhiều nhé, tài liệu họp giao ban em gửi qua email công ty lúc chiều rồi.", false, "normal"),
        BenchmarkCase("EV_N22", "Chúc mừng sinh nhật mẹ yêu! Chúc mẹ luôn mạnh khỏe, vui vẻ bên gia đình.", false, "normal"),
    )

    @Test
    fun devCorpusSanityChecksPass() {
        for (c in devCorpus) {
            val res = VietnameseRiskEngine.evaluate(c.text, blocklist, vi = true)
            val predictedRisky = res.level == CheckLevel.HIGH_RISK || res.level == CheckLevel.NEEDS_VERIFICATION
            assertEquals("Dev case ${c.id} (${c.scenarioTag}) mismatch", c.expectedRisky, predictedRisky)
        }
    }

    @Test
    fun heldOutBenchmarkMeetsReliabilityAndExplanationTargets() {
        var tp = 0
        var fp = 0
        var tn = 0
        var fn = 0
        var explainedCorrectly = 0
        val failures = mutableListOf<String>()

        // Warmup JVM once before timing
        VietnameseRiskEngine.evaluate(evalCorpus.first().text, blocklist, vi = true)

        val totalNs = measureNanoTime {
            for (c in evalCorpus) {
                val res = VietnameseRiskEngine.evaluate(c.text, blocklist, vi = true)
                val predictedRisky = res.level == CheckLevel.HIGH_RISK || res.level == CheckLevel.NEEDS_VERIFICATION

                when {
                    c.expectedRisky && predictedRisky -> {
                        tp++
                        val joinedReasons = (res.reasons + res.headline).joinToString(" ").lowercase()
                        val matchesReason = res.reasons.size in 1..3 &&
                            (c.expectedReasonKeywords.isEmpty() || c.expectedReasonKeywords.any { kw -> kw.lowercase() in joinedReasons })
                        if (matchesReason) explainedCorrectly++
                        else failures += "${c.id}: weak reasons=${res.reasons}"
                    }
                    c.expectedRisky && !predictedRisky -> {
                        fn++
                        failures += "${c.id} FN (got ${res.level}): ${c.text.take(60)}"
                    }
                    !c.expectedRisky && predictedRisky -> {
                        fp++
                        failures += "${c.id} FP (got ${res.level}, reasons=${res.reasons}): ${c.text.take(60)}"
                    }
                    else -> tn++
                }
            }
        }

        val precision = if (tp + fp > 0) tp.toDouble() / (tp + fp) else 0.0
        val recall = if (tp + fn > 0) tp.toDouble() / (tp + fn) else 0.0
        val f1 = if (precision + recall > 0) 2 * precision * recall / (precision + recall) else 0.0
        val fpr = if (fp + tn > 0) fp.toDouble() / (fp + tn) else 0.0
        val explanationAcc = if (tp > 0) explainedCorrectly.toDouble() / tp else 0.0
        val avgLatencyMs = (totalNs / 1_000_000.0) / evalCorpus.size

        // Group recall across major review scenarios
        val apkCases = evalCorpus.filter { it.scenarioTag == "apk_install" }
        val biometricCases = evalCorpus.filter { it.scenarioTag == "biometric" }
        val apkRecall = apkCases.count {
            val l = VietnameseRiskEngine.evaluate(it.text, blocklist, vi = true).level
            l == CheckLevel.HIGH_RISK || l == CheckLevel.NEEDS_VERIFICATION
        }.toDouble() / apkCases.size
        val biometricRecall = biometricCases.count {
            val l = VietnameseRiskEngine.evaluate(it.text, blocklist, vi = true).level
            l == CheckLevel.HIGH_RISK || l == CheckLevel.NEEDS_VERIFICATION
        }.toDouble() / biometricCases.size

        println(
            "=== PHASE 2 VIETNAMESE RISK BENCHMARK (held-out n=${evalCorpus.size}) ===\n" +
                "TP=$tp FP=$fp TN=$tn FN=$fn\n" +
                "Precision=${"%.3f".format(precision)} Recall=${"%.3f".format(recall)} F1=${"%.3f".format(f1)} FPR=${"%.3f".format(fpr)}\n" +
                "APK_Install_Recall=${"%.3f".format(apkRecall)} Biometric_Phishing_Recall=${"%.3f".format(biometricRecall)}\n" +
                "Explanation_Accuracy=${"%.3f".format(explanationAcc)} Avg_Latency_ms=${"%.3f".format(avgLatencyMs)}\n" +
                "Details: $failures",
        )

        assertTrue("Precision $precision < 0.90 ($failures)", precision >= 0.90)
        assertTrue("Recall $recall < 0.90 ($failures)", recall >= 0.90)
        assertTrue("F1 $f1 < 0.90 ($failures)", f1 >= 0.90)
        assertTrue("FPR $fpr > 0.10 ($failures)", fpr <= 0.10)
        assertTrue("APK recall $apkRecall < 1.0", apkRecall >= 1.0)
        assertTrue("Biometric phishing recall $biometricRecall < 1.0", biometricRecall >= 1.0)
        assertTrue("Explanation accuracy $explanationAcc < 0.90 ($failures)", explanationAcc >= 0.90)
        assertTrue("Latency $avgLatencyMs ms too slow", avgLatencyMs < 15.0)
    }

    @Test
    fun clipsOversizedInputWithExplicitDisclosureInsteadOfSilentTruncation() {
        val padding = "Nội dung bình thường cần kiểm tra kỹ. ".repeat(140)
        assertTrue(padding.length > VietnameseRiskEngine.MAX_EVALUATE_CHARS)
        val res = VietnameseRiskEngine.evaluate(padding, blocklist, vi = true)
        assertTrue(res.isTruncated)
        assertFalse(res.truncationNotice.isNullOrBlank())
    }

    @Test
    fun reportsInsufficientContextWhenClippedShortTextProvided() {
        val res = VietnameseRiskEngine.evaluate("bấm vào...", blocklist, vi = true)
        assertEquals(CheckLevel.INSUFFICIENT_INFO, res.level)
    }
}
