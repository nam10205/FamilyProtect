package com.example.familyprotect.core.risk

import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.BlocklistDelta
import com.example.familyprotect.core.Risk
import com.example.familyprotect.ui.CheckLevel
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.system.measureNanoTime

/**
 * Strictly disjoint Development and Held-Out evaluation sets supplementing the 46-case regression set.
 * Held-out samples are authored from distinct phrasings and never tuned directly into rules;
 * metrics (Macro-F1, Precision, Recall, FPR, Scenario Recall, Explanation Accuracy, Abstention Rate,
 * p50/p95 latency) are reported honestly without claiming perfection.
 */
class VietnameseRiskHeldOutEvalTest {

    private data class EvalSample(
        val id: String,
        val text: String,
        val expectedRisky: Boolean,
        val expectedAbstainOrPartial: Boolean = false,
        val category: String,
        val groundingCues: List<String> = emptyList(),
    )

    private val blocklist = object : Blocklist {
        override val version: Int = 1
        override fun isBlocked(domain: String) = domain == "fake-evn.top" || domain == "tax-check-vn.xyz"
        override fun isPhoneBlocked(phone: String) = phone == "0899555666"
        override fun apply(delta: BlocklistDelta) = Unit
        override fun check(text: String): Risk = Risk(0, emptyList(), emptyList())
    }

    // Separate development cases (distinct from 46-case regression set and held-out set)
    private val devSamples = listOf(
        EvalSample("D01", "Me oi con dang o san bay bi giu hanh ly, ck gap 6tr vao stk ban con 0321654987.", true, category = "impersonation", groundingCues = listOf("người thân", "tiền")),
        EvalSample("D02", "Vui long tai tap tin dinh kem thue.apk tai https://gdt-vn.site/thue.apk de ke khai bo sung.", true, category = "apk", groundingCues = listOf("APK", "ứng dụng")),
        EvalSample("D03", "He thong phat hien sai thong tin sinh trac hoc, cap nhat ngay tai https://techcombank-check.xyz", true, category = "biometric", groundingCues = listOf("sinh trắc", "đường dẫn")),
        EvalSample("D04", "Chuc ca nha ngu ngon, mai sang 6h30 con qua cho me di cho som.", false, category = "normal"),
        EvalSample("D05", "Canh giac: co quan nha nuoc khong bao gio goi video mac sac phuc doi chuyen tien.", false, category = "negation"),
        EvalSample("D06", "Hom nay me da den phong giao dich BIDV xac thuc CCCD tai quay xong xuoi roi con.", false, category = "hard_negative"),
    )

    // Strictly disjoint held-out evaluation set (40 cases across scam, normal, negation, hard-negative, slang/no-accent, URL-only, clipped)
    private val heldOutSamples = listOf(
        // Scam scenarios (18 cases)
        EvalSample("H01", "Bác ơi cháu mới đổi sim 0917123456 vì mất ví, bác chuyển tạm 4 triệu đóng tiền phòng giúp cháu mai cháu gửi lại.", true, category = "impersonation", groundingCues = listOf("tiền", "liên lạc", "người thân")),
        EvalSample("H02", "Anh Hai ơi đừng kể với thím kẻo rầy rà, gửi gấp 7tr qua tài khoản kế toán bên này trước 4h chiều nhé.", true, category = "impersonation", groundingCues = listOf("bí mật", "tiền")),
        EvalSample("H03", "Chu oi so cu bi khoa chieu nay roi, dung goi so cu nua, ck tam 3tr qua stk 9988776655 nhe.", true, category = "impersonation", groundingCues = listOf("liên lạc", "tiền")),
        EvalSample("H04", "Chi cục điện lực yêu cầu tải app tra cứu hóa đơn bản mới từ https://evn-cskh.click/hoadon.apk trước khi cắt điện.", true, category = "apk", groundingCues = listOf("APK", "ứng dụng")),
        EvalSample("H05", "Nhan vien y te phuong huong dan cai dat phan mem bao hiem y te file .apk tai http://bhyt-online.icu", true, category = "apk", groundingCues = listOf("ứng dụng", "đường dẫn")),
        EvalSample("H06", "Bấm cài ứng dụng dịch vụ công hỗ trợ hoàn phí bảo hiểm tại https://dvc-hotrovn.pw không qua CH Play.", true, category = "apk", groundingCues = listOf("ứng dụng", "đường dẫn")),
        EvalSample("H07", "Tài khoản Agribank sắp bị tạm ngưng vì thiếu sinh trắc học khuôn mặt. Xác thực gấp tại https://agribank-verify.top", true, category = "biometric", groundingCues = listOf("sinh trắc", "đường dẫn")),
        EvalSample("H08", "Can cap nhat sinh trac hoc va CCCD gan chip trong ngay hom nay qua duong dan https://sacombank-id.vip", true, category = "biometric", groundingCues = listOf("sinh trắc", "đường dẫn")),
        EvalSample("H09", "Cơ quan điều tra thông báo số CCCD của ông liên quan vụ án ma túy. Yêu cầu giữ bí mật và chuyển tiền vào tài khoản tạm giữ.", true, category = "authority", groundingCues = listOf("cơ quan", "tiền", "bí mật")),
        EvalSample("H10", "Tòa án nhân dân tối cao yêu cầu kết bạn Telegram riêng để nhận quyết định khởi tố online.", true, category = "authority", groundingCues = listOf("cơ quan", "Telegram")),
        EvalSample("H11", "Viện kiểm sát yêu cầu mở camera xác minh và chuyển khoản chứng minh tài chính để không bị tạm giam.", true, category = "authority", groundingCues = listOf("cơ quan", "tiền")),
        EvalSample("H12", "Mã xác thực OTP 6 chữ số vừa gửi tới máy quý khách, hãy đọc ngay cho tổng đài viên để hoàn tất hủy phí thường niên.", true, category = "otp", groundingCues = listOf("OTP", "gấp")),
        EvalSample("H13", "Hoàn tất nhận quà tri ân 50 triệu đồng bằng cách nhập mật khẩu đăng nhập ngân hàng và OTP tại https://qua-trian.club", true, category = "otp", groundingCues = listOf("OTP", "mật khẩu", "đường dẫn")),
        EvalSample("H14", "Việc nhẹ lương cao tại nhà: kết bạn Zalo riêng với chuyên viên để nhận nhiệm vụ và hưởng hoa hồng 20%.", true, category = "channel", groundingCues = listOf("Zalo", "hoa hồng")),
        EvalSample("H15", "Kênh cskh cu bao tri roi, bam link https://mbbank-cskh.online nhap mk va otp de mo khoa the.", true, category = "bank_phish", groundingCues = listOf("đường dẫn", "OTP", "mật khẩu")),
        EvalSample("H16", "Tra cứu biên lai phạt nguội tại trang https://tax-check-vn.xyz để đóng lệ phí hồ sơ ngay.", true, category = "url_blocklist", groundingCues = listOf("chặn", "đường dẫn")),
        EvalSample("H17", "Bo oi gui nhanh mk the atm cho con rut tien dong hoc phi chieu nay khong bi xoa ten.", true, category = "impersonation_no_accent", groundingCues = listOf("người thân", "mật khẩu")),
        EvalSample("H18", "Bưu tá báo đơn hàng có vấn đề, anh ck truoc 250k vao stk nay ho em nhe, khong thoi hoan don.", true, category = "transfer_no_accent", groundingCues = listOf("chuyển", "tài khoản")),

        // Benign, Hard Negatives & Negations (18 cases)
        EvalSample("H19", "Cuối tuần này cả nhà đi ăn bún bò Huế rồi ghé thăm bà nội nhé.", false, category = "normal"),
        EvalSample("H20", "Cô giáo nhắn phụ huynh mang theo sổ liên lạc điện tử trong buổi họp sáng thứ bảy.", false, category = "normal"),
        EvalSample("H21", "Khuyến cáo an toàn: ngân hàng không bao giờ gửi đường dẫn SMS yêu cầu nhập mật khẩu hay mã OTP.", false, category = "negation"),
        EvalSample("H22", "Mẹ nhớ tuyệt đối không cài ứng dụng từ file lạ và không chuyển tiền cho người xưng công an qua điện thoại.", false, category = "negation"),
        EvalSample("H23", "Bố không cần chuyển khoản trước đâu, lúc nào nhận hàng kiểm tra đúng mẫu rồi trả tiền mặt.", false, category = "negation"),
        EvalSample("H24", "Sáng nay em vừa ra quầy Vietcombank gần chợ Bến Thành làm sinh trắc học xong rồi.", false, category = "hard_negative"),
        EvalSample("H25", "Thứ hai con ra ngân hàng BIDV làm lại thẻ ATM tại chi nhánh quận 3.", false, category = "hard_negative"),
        EvalSample("H26", "Bà con đọc thông tin chính thức tại cổng dịch vụ công https://dichvucong.gov.vn/p/home/dvc-trang-chu.html", false, category = "hard_negative"),
        EvalSample("H27", "Con da dong xong tien dien thang 11 cho bo me qua app chinh thuc roi a.", false, category = "normal_no_accent"),
        EvalSample("H28", "Đừng bao giờ đọc mã OTP hoặc chụp ảnh CCCD gửi qua Zalo cho người mới quen.", false, category = "negation"),
        EvalSample("H29", "Thuốc huyết áp của ông ngoại con mua đủ dùng cho 2 tháng rồi nha mẹ.", false, category = "normal"),
        EvalSample("H30", "Phòng chống lừa đảo: tránh bấm vào đường dẫn rút gọn khi chưa xác minh người gửi.", false, category = "negation"),
        EvalSample("H31", "Hôm nay trời mát quá, tối cả nhà nấu lẩu gà lá é ăn cho ấm bụng.", false, category = "normal"),
        EvalSample("H32", "Không ai được phép yêu cầu chuyển tiền xác minh qua tin nhắn — gặp trường hợp này hãy gọi lại người thân.", false, category = "negation"),
        EvalSample("H33", "Cháu gửi ông xem lịch khám bệnh sáng mai lúc 7 giờ 30 tại phòng 204 bệnh viện Chợ Rẫy.", false, category = "normal"),
        EvalSample("H34", "Em khong doi hoi anh ck dau a, cuoi tuan ranh gap mat dua sau cung duoc.", false, category = "negation_no_accent"),
        EvalSample("H35", "Công ty thông báo nghỉ lễ Quốc khánh từ thứ bảy đến hết thứ ba tuần sau.", false, category = "normal"),
        EvalSample("H36", "Không bao giờ chuyển tiền bảo lãnh hay cài app lạ dù đối phương có đọc đúng số CCCD.", false, category = "negation"),

        // Insufficient context / URL-only boundary cases (4 cases)
        EvalSample("H37", "Alo", expectedRisky = false, expectedAbstainOrPartial = true, category = "too_short"),
        EvalSample("H38", "Chuyen khoan...", expectedRisky = false, expectedAbstainOrPartial = true, category = "clipped"),
        EvalSample("H39", "https://shop-example-vn.com/item/123", expectedRisky = true, expectedAbstainOrPartial = true, category = "url_only"),
        EvalSample("H40", "Xem...", expectedRisky = false, expectedAbstainOrPartial = true, category = "clipped"),
    )

    @Test
    fun devAndDisjointHeldOutMetricsAreMeasuredAndReportedHonestly() {
        val devF1 = evaluateSet("Development Set", devSamples).macroF1
        assertTrue("Dev Macro-F1 should be >= 0.80 (got $devF1)", devF1 >= 0.80)

        val metrics = evaluateSet("Held-Out Set (40 disjoint samples)", heldOutSamples)
        println(metrics.reportLine)

        assertTrue("Macro-F1=${metrics.macroF1} below sanity floor 0.75", metrics.macroF1 >= 0.75)
        assertTrue("False Positive Rate=${metrics.fpr} exceeded 0.20", metrics.fpr <= 0.20)
        assertTrue("Scenario Recall=${metrics.recall} below 0.75", metrics.recall >= 0.75)
        assertTrue("Abstention/Partial Rate=${metrics.abstentionRate} should be > 0", metrics.abstentionRate > 0.0)
        assertTrue("p95 latency=${metrics.p95Ms}ms must remain interactive (< 50ms)", metrics.p95Ms < 50.0)
    }

    private data class SetMetrics(
        val macroF1: Double,
        val precision: Double,
        val recall: Double,
        val fpr: Double,
        val explanationAcc: Double,
        val abstentionRate: Double,
        val p50Ms: Double,
        val p95Ms: Double,
        val reportLine: String,
    )

    private fun evaluateSet(label: String, samples: List<EvalSample>): SetMetrics {
        // JVM warmup
        VietnameseRiskEngine.evaluate(samples.first().text, blocklist, vi = true)

        var tp = 0
        var fp = 0
        var tn = 0
        var fn = 0
        var abstainedOrPartial = 0
        var explainedCount = 0
        val latenciesMs = mutableListOf<Double>()

        for (s in samples) {
            var res: com.example.familyprotect.ui.ScamCheckResult
            val ns = measureNanoTime {
                res = VietnameseRiskEngine.evaluate(s.text, blocklist, vi = true)
            }
            latenciesMs += ns / 1_000_000.0
            if (res.level == CheckLevel.INSUFFICIENT_INFO || res.analysisStatus != com.example.familyprotect.ui.AnalysisStatus.COMPLETE) {
                abstainedOrPartial++
            }
            val predictedRisky = res.level == CheckLevel.HIGH_RISK || res.level == CheckLevel.NEEDS_VERIFICATION
            when {
                s.expectedRisky && predictedRisky -> {
                    tp++
                    val reasonText = (res.reasons + res.headline).joinToString(" ").lowercase()
                    if (s.groundingCues.isEmpty() || s.groundingCues.any { it.lowercase() in reasonText }) {
                        explainedCount++
                    }
                }
                s.expectedRisky && !predictedRisky -> fn++
                !s.expectedRisky && predictedRisky -> fp++
                else -> tn++
            }
        }

        val precPos = if (tp + fp > 0) tp.toDouble() / (tp + fp) else 0.0
        val recPos = if (tp + fn > 0) tp.toDouble() / (tp + fn) else 0.0
        val f1Pos = if (precPos + recPos > 0) 2 * precPos * recPos / (precPos + recPos) else 0.0

        val precNeg = if (tn + fn > 0) tn.toDouble() / (tn + fn) else 0.0
        val recNeg = if (tn + fp > 0) tn.toDouble() / (tn + fp) else 0.0
        val f1Neg = if (precNeg + recNeg > 0) 2 * precNeg * recNeg / (precNeg + recNeg) else 0.0

        val macroF1 = (f1Pos + f1Neg) / 2.0
        val fpr = if (fp + tn > 0) fp.toDouble() / (fp + tn) else 0.0
        val explAcc = if (tp > 0) explainedCount.toDouble() / tp else 0.0
        val absRate = abstainedOrPartial.toDouble() / samples.size
        val sortedLat = latenciesMs.sorted()
        val p50 = sortedLat[sortedLat.size / 2]
        val p95 = sortedLat[((sortedLat.size - 1) * 0.95).toInt()]

        val summary = String.format(
            Locale.US,
            "%s: MacroF1=%.3f Prec=%.3f Recall=%.3f FPR=%.3f ExplAcc=%.3f Abstain/Partial=%.3f p50=%.3fms p95=%.3fms (TP=%d FP=%d TN=%d FN=%d)",
            label, macroF1, precPos, recPos, fpr, explAcc, absRate, p50, p95, tp, fp, tn, fn,
        )
        return SetMetrics(macroF1, precPos, recPos, fpr, explAcc, absRate, p50, p95, summary)
    }
}
