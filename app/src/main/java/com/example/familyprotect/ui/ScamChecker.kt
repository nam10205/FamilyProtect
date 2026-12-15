package com.example.familyprotect.ui

import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.Phones
import com.example.familyprotect.core.risk.VietnameseRiskEngine
import com.example.familyprotect.shield.Domains
import java.text.Normalizer

enum class CheckLevel {
    HIGH_RISK,
    NEEDS_VERIFICATION,
    INSUFFICIENT_INFO,
    NO_KNOWN_SIGN,
    ERROR,
}

enum class GuidedSituation {
    SUSPICIOUS_CALL,
    FAMILY_IMPERSONATION,
    MONEY_REQUEST,
    APP_INSTALL,
}

enum class AnalysisStatus {
    COMPLETE,
    PARTIAL,
    UNAVAILABLE,
    FAILED,
}

data class ScamCheckResult(
    val level: CheckLevel,
    val headline: String,
    val advice: String,
    val reasons: List<String>,
    val extractedUrls: List<String>,
    val sourceTag: String = "",
    val urgentIncident: Boolean = false,
    val isTruncated: Boolean = false,
    val truncationNotice: String? = null,
    val analysisStatus: AnalysisStatus = AnalysisStatus.COMPLETE,
    val checksPerformed: List<String> = emptyList(),
    val checksUnavailable: List<String> = emptyList(),
    val evidence: List<String> = emptyList(),
    val analysisSource: String = "",
)

private val SUSPICIOUS_TLDS = setOf("xyz", "top", "vip", "click", "club", "tk", "pw", "icu", "buzz")
private val PHONE_CANDIDATE_REGEX = Regex("""(\+?84|0)[\d\s.\-]{8,12}""")

private fun foldVi(raw: String): String {
    val norm = Normalizer.normalize(raw, Normalizer.Form.NFD)
    val sb = StringBuilder(norm.length)
    for (c in norm) {
        if (Character.getType(c) == Character.NON_SPACING_MARK.toInt()) continue
        sb.append(if (c == 'đ' || c == 'Đ') 'd' else c.lowercaseChar())
    }
    return sb.toString()
}

fun checkErrorResult(vi: Boolean): ScamCheckResult = ScamCheckResult(
    level = CheckLevel.ERROR,
    headline = if (vi) "Không kiểm tra được do lỗi" else "Could not complete check",
    advice = if (vi) {
        "Chưa thể kiểm tra nội dung lúc này. Đừng bấm vào đường dẫn hay chuyển tiền; hãy thử lại hoặc gọi số đã lưu để hỏi người thân."
    } else {
        "Unable to evaluate this content right now. Do not click links or send money; try again or call a saved contact."
    },
    reasons = emptyList(),
    extractedUrls = emptyList(),
    analysisStatus = AnalysisStatus.FAILED,
    checksUnavailable = listOf("risk_evaluation_failed"),
    analysisSource = "local",
)

/**
 * Runs the 8-stage on-device VietnameseRiskEngine + local blocklist over pasted text, URLs, or phone numbers.
 * Preserves full explainability, negation scope, and truncation disclosure.
 */
fun checkSuspiciousContent(
    input: String,
    blocklist: Blocklist,
    vi: Boolean,
): ScamCheckResult = VietnameseRiskEngine.evaluate(input, blocklist, vi)

private val URL_SHORTENERS = setOf("bit.ly", "tinyurl.com", "t.co", "rb.gy", "is.gd", "goo.gl", "cutt.ly", "shorturl.at")
private val LOOKALIKE_BRAND_WORDS = listOf("vcb", "vietcombank", "bidv", "techcombank", "agribank", "mbbank", "sacombank", "dichvucong", "vneid", "thuethunhap", "evn")
private val OFFICIAL_SAFE_DOMAINS = setOf("vietcombank.com.vn", "bidv.com.vn", "techcombank.com", "agribank.com.vn", "mbbank.com.vn", "sacombank.com.vn", "dichvucong.gov.vn", "gdt.gov.vn", "evn.com.vn")

/**
 * Local phone number lookup: checks the on-device scam report list and user's saved contacts.
 * Clearly distinguishes local-list absence from guaranteed safety.
 */
fun checkPhoneNumber(
    rawInput: String,
    blocklist: Blocklist,
    savedContacts: List<FamilyContact>,
    vi: Boolean,
): ScamCheckResult {
    val trimmed = rawInput.trim()
    val normalized = runCatching { Phones.normalize(trimmed) }.getOrElse { return checkErrorResult(vi) }
    val sourceTag = if (vi) "Tra cứu số điện thoại cục bộ" else "Local phone lookup"

    if (normalized.length < 9) {
        return ScamCheckResult(
            level = CheckLevel.INSUFFICIENT_INFO,
            headline = if (vi) "Chưa đủ chữ số để tra cứu" else "Not enough digits to look up",
            advice = if (vi) "Hãy nhập đầy đủ số điện thoại (ít nhất 9 chữ số) để đối chiếu danh sách cục bộ."
            else "Enter a full phone number (at least 9 digits) to look up locally.",
            reasons = emptyList(),
            extractedUrls = emptyList(),
            sourceTag = sourceTag,
        )
    }

    val isBlocked = runCatching { blocklist.isPhoneBlocked(normalized) }.getOrElse { return checkErrorResult(vi) }
    if (isBlocked) {
        return ScamCheckResult(
            level = CheckLevel.HIGH_RISK,
            headline = if (vi) "Số điện thoại nằm trong danh sách báo cáo" else "Number is in local scam list",
            advice = if (vi) "Không nghe theo yêu cầu chuyển tiền, cài app hay đọc OTP từ số này. Hãy chặn số và gọi cho người thân bằng số đã lưu."
            else "Do not follow money, app install, or OTP requests from this number. Block it and call saved family.",
            reasons = listOf(
                if (vi) "Số ${trimmed} khớp danh sách cảnh báo lừa đảo trên máy" else "$trimmed matched the local scam report list",
                if (vi) "Cần kiểm chứng độc lập nếu người gọi tự xưng người quen" else "Requires independent confirmation if claiming to know you",
            ),
            extractedUrls = emptyList(),
            sourceTag = sourceTag,
        )
    }

    val matchedContact = savedContacts.firstOrNull { Phones.normalize(it.phone) == normalized }
    if (matchedContact != null) {
        return ScamCheckResult(
            level = CheckLevel.NO_KNOWN_SIGN,
            headline = if (vi) "Trùng với số đã lưu: ${matchedContact.name}" else "Matches saved contact: ${matchedContact.name}",
            advice = if (vi) "Số này có trong danh bạ gia đình bạn. Tuy nhiên nếu cuộc gọi hỏi tiền gấp qua giọng lạ hoặc ứng dụng lạ, hãy bấm gọi lại để xác minh."
            else "Matches a saved family contact. If the caller urgently asks for money, hang up and call back directly.",
            reasons = listOf(
                if (vi) "Khớp liên hệ tin cậy (${matchedContact.name})" else "Matches trusted contact (${matchedContact.name})",
            ),
            extractedUrls = emptyList(),
            sourceTag = sourceTag,
        )
    }

    val internationalPrefix = trimmed.startsWith("+") && !trimmed.startsWith("+84") || trimmed.startsWith("00")
    if (internationalPrefix) {
        return ScamCheckResult(
            level = CheckLevel.NEEDS_VERIFICATION,
            headline = if (vi) "Số quốc tế hoặc đầu số ngoài vùng quen" else "International or unfamiliar prefix",
            advice = if (vi) "Không làm theo yêu cầu tài chính từ đầu số lạ. Nếu người gọi tự xưng người thân ở xa, hãy gọi lại kênh liên lạc thường dùng."
            else "Do not follow financial requests from unfamiliar prefixes. Verify via your regular contact method.",
            reasons = listOf(
                if (vi) "Đầu số quốc tế thường bị dùng để giả mạo tổng đài hoặc người quen" else "Foreign prefixes are frequently used in impersonation calls",
            ),
            extractedUrls = emptyList(),
            sourceTag = sourceTag,
        )
    }

    return ScamCheckResult(
        level = CheckLevel.NO_KNOWN_SIGN,
        headline = if (vi) "Chưa thấy trong danh sách báo cáo trên máy" else "Not found in local report list",
        advice = if (vi) "Số này chưa có trong dữ liệu báo cáo trên máy, nhưng không đồng nghĩa chắc chắn an toàn vì kẻ gian thường đổi số mới. Nếu có yêu cầu chuyển tiền hoặc OTP, hãy gọi người thân để hỏi lại."
        else "Not listed on this device yet. Scammers rotate numbers often — confirm with saved family before sending money or OTP.",
        reasons = listOf(
            if (vi) "Chưa có dữ liệu báo cáo xấu cho $trimmed trên máy" else "No local report match found for $trimmed",
        ),
        extractedUrls = emptyList(),
        sourceTag = sourceTag,
    )
}

/**
 * Local URL & domain safety check: inspects punycode, blocklist, suspicious TLDs, lookalike keywords, and shorteners.
 */
fun checkUrlSafety(
    rawInput: String,
    blocklist: Blocklist,
    vi: Boolean,
): ScamCheckResult {
    val trimmed = rawInput.trim()
    val sourceTag = if (vi) "Kiểm tra đường dẫn cục bộ" else "Local URL inspection"
    val candidates = runCatching {
        val direct = Domains.fromUrl(trimmed)
        if (direct != null) listOf(trimmed) else Domains.extractUrls(trimmed)
    }.getOrElse { return checkErrorResult(vi) }

    val targetUrl = candidates.firstOrNull()
    val domain = targetUrl?.let { runCatching { Domains.fromUrl(it) }.getOrNull() }
    if (targetUrl == null || domain == null) {
        return ScamCheckResult(
            level = CheckLevel.INSUFFICIENT_INFO,
            headline = if (vi) "Chưa nhận ra đường dẫn hợp lệ" else "Could not recognize a valid URL",
            advice = if (vi) "Hãy dán đúng địa chỉ trang web (ví dụ: https://... hoặc tenmien.xyz) để kiểm tra."
            else "Paste a valid website address (e.g., https://... or domain.xyz) to inspect.",
            reasons = emptyList(),
            extractedUrls = emptyList(),
            sourceTag = sourceTag,
        )
    }

    val blocked = runCatching { blocklist.isBlocked(domain) || blocklist.check(trimmed).score >= 60 }.getOrElse { return checkErrorResult(vi) }
    val punycode = Domains.isPunycode(domain)
    val tld = domain.substringAfterLast('.')
    val suspiciousTld = tld in SUSPICIOUS_TLDS || tld in setOf("site", "online")
    val isOfficialKnown = OFFICIAL_SAFE_DOMAINS.any { domain == it || domain.endsWith(".$it") }
    val lookalikeBrand = !isOfficialKnown && LOOKALIKE_BRAND_WORDS.any { it in domain }
    val isShortener = URL_SHORTENERS.any { domain == it || domain.endsWith(".$it") }
    val plainHttp = targetUrl.lowercase().startsWith("http://")

    val reasons = linkedSetOf<String>()
    if (blocked) reasons += if (vi) "Tên miền $domain có trong danh sách chặn lừa đảo" else "Domain $domain is on the local blocklist"
    if (punycode) reasons += if (vi) "Tên miền dùng ký tự giả mạo (punycode xn--)" else "Domain uses punycode lookalike characters"
    if (lookalikeBrand) reasons += if (vi) "Tên miền chứa từ khóa giống ngân hàng hoặc dịch vụ công nhưng không phải trang chính thức" else "Uses bank or government keywords on a non-official domain"
    if (suspiciousTld) reasons += if (vi) "Đuôi tên miền .$tld thường xuất hiện trong các trang giả mạo" else "Top-level domain .$tld is common in phishing campaigns"
    if (isShortener) reasons += if (vi) "Đường dẫn rút gọn che giấu địa chỉ trang web thật" else "Shortened URL hides the final destination"
    if (plainHttp) reasons += if (vi) "Trang web dùng kết nối http không mã hóa" else "Uses unencrypted http connection"

    return when {
        blocked || punycode || lookalikeBrand || (suspiciousTld && reasons.isNotEmpty()) -> ScamCheckResult(
            level = CheckLevel.HIGH_RISK,
            headline = if (vi) "Đường dẫn có dấu hiệu giả mạo" else "Suspicious or lookalike link",
            advice = if (vi) "Không mở đường dẫn này và tuyệt đối không nhập mật khẩu ngân hàng hay mã OTP. Hãy hỏi người thân nếu chưa chắc chắn."
            else "Do not open this link or enter banking passwords or OTP. Ask a family member if unsure.",
            reasons = reasons.take(3).toList(),
            extractedUrls = listOf(targetUrl),
            sourceTag = sourceTag,
            analysisStatus = AnalysisStatus.PARTIAL,
            checksPerformed = listOf("local_url_syntax", "local_blocklist"),
            checksUnavailable = listOf("online_redirect_expansion", "online_reputation"),
            evidence = listOf("domain:$domain"),
            analysisSource = "local",
        )
        isShortener || plainHttp -> ScamCheckResult(
            level = CheckLevel.NEEDS_VERIFICATION,
            headline = if (vi) "Cần kiểm chứng trước khi mở" else "Verify before opening",
            advice = if (vi) "Chưa thể thấy rõ đích đến cuối cùng của đường dẫn trên máy. Chỉ mở khi biết chắc người gửi và không nhập mật khẩu."
            else "Final destination is unclear offline. Only open if you trust the sender and avoid entering credentials.",
            reasons = reasons.take(3).toList(),
            extractedUrls = listOf(targetUrl),
            sourceTag = sourceTag,
            analysisStatus = AnalysisStatus.PARTIAL,
            checksPerformed = listOf("local_url_syntax", "local_blocklist"),
            checksUnavailable = listOf("online_redirect_expansion", "online_reputation"),
            evidence = listOf("domain:$domain"),
            analysisSource = "local",
        )
        else -> ScamCheckResult(
            level = CheckLevel.NO_KNOWN_SIGN,
            headline = if (vi) "Chưa thấy dấu hiệu giả mạo đã biết" else "No known phishing signals found",
            advice = if (vi) "Tên miền $domain chưa khớp mẫu cảnh báo trên máy (chưa kiểm tra chuyển hướng trực tuyến). Tuyệt đối không nhập mã OTP hay cài file APK từ link lạ."
            else "Domain $domain did not match local warnings (online redirect check not completed). Still avoid entering OTPs or APK downloads.",
            reasons = listOf(
                if (vi) "Tên miền được trích xuất: $domain" else "Extracted domain: $domain",
            ),
            extractedUrls = listOf(targetUrl),
            sourceTag = sourceTag,
            analysisStatus = AnalysisStatus.PARTIAL,
            checksPerformed = listOf("local_url_syntax", "local_blocklist"),
            checksUnavailable = listOf("online_redirect_expansion", "online_reputation"),
            evidence = listOf("domain:$domain"),
            analysisSource = "local",
        )
    }
}

/**
 * Evaluates a zero-typing 3-question Guided Risk Assessment for older adults.
 */
fun assessGuidedSituation(
    situation: GuidedSituation,
    answers: List<Int>,
    vi: Boolean,
): ScamCheckResult {
    val a0 = answers.getOrNull(0) ?: 0
    val a1 = answers.getOrNull(1) ?: 0
    val a2 = answers.getOrNull(2) ?: 0
    val sourceTag = if (vi) "Kiểm tra theo tình huống" else "Guided situation check"

    return when (situation) {
        GuidedSituation.SUSPICIOUS_CALL -> {
            val impersonatingAuthorityOrBank = a0 == 0 || a0 == 1
            val demandsSecretOrTransfer = a1 == 0 || a1 == 1
            val urgentActionTaken = a2 == 0
            val reasons = buildList {
                if (a0 == 0) add(if (vi) "Người gọi tự xưng công an, tòa án hoặc viện kiểm sát" else "Caller claims to be police, court, or prosecutor")
                else if (a0 == 1) add(if (vi) "Người gọi xưng nhân viên ngân hàng hoặc nhà mạng" else "Caller claims to be bank or telecom staff")
                if (a1 == 0) add(if (vi) "Đòi giữ bí mật không báo gia đình hoặc chuyển tiền chứng minh" else "Asks for secrecy or transferring money to prove innocence")
                else if (a1 == 1) add(if (vi) "Hỏi mã OTP hoặc yêu cầu bấm link xác minh" else "Requests OTP code or clicking a link")
                if (urgentActionTaken) add(if (vi) "Bạn đã cung cấp thông tin hoặc làm theo một phần yêu cầu" else "You already shared details or followed part of the request")
            }.take(3)

            when {
                urgentActionTaken -> ScamCheckResult(
                    level = CheckLevel.HIGH_RISK,
                    headline = if (vi) "Cần xử lý khẩn cấp ngay" else "Act quickly to protect your account",
                    advice = if (vi) "Không làm thêm bất kỳ bước nào theo người gọi. Hãy mở hướng dẫn xử lý sự cố ngay để khóa tài khoản ngân hàng và báo cho người thân."
                    else "Stop following the caller's steps. Open incident help immediately to contact your bank and inform family.",
                    reasons = reasons,
                    extractedUrls = emptyList(),
                    sourceTag = sourceTag,
                    urgentIncident = true,
                )
                impersonatingAuthorityOrBank && demandsSecretOrTransfer || demandsSecretOrTransfer -> ScamCheckResult(
                    level = CheckLevel.HIGH_RISK,
                    headline = if (vi) "Dấu hiệu rất cao của cuộc gọi lừa đảo" else "Strong signs of a scam call",
                    advice = if (vi) "Cơ quan công an và ngân hàng không bao giờ yêu cầu chuyển tiền hay giữ bí mật qua điện thoại. Hãy tắt máy và gọi số người thân đã lưu."
                    else "Police and banks never demand transfers or secrecy by phone. Hang up and call a saved family contact.",
                    reasons = reasons,
                    extractedUrls = emptyList(),
                    sourceTag = sourceTag,
                )
                impersonatingAuthorityOrBank -> ScamCheckResult(
                    level = CheckLevel.NEEDS_VERIFICATION,
                    headline = if (vi) "Cần kiểm chứng lại trước khi tin" else "Verify independently before trusting",
                    advice = if (vi) "Đừng tin vào lời đe dọa hoặc số hiện trên màn hình. Hãy cúp máy và hỏi lại người thân hoặc gọi tổng đài chính thức."
                    else "Do not trust caller ID alone. Hang up and ask a trusted relative or call the official hotline.",
                    reasons = reasons,
                    extractedUrls = emptyList(),
                    sourceTag = sourceTag,
                )
                else -> ScamCheckResult(
                    level = CheckLevel.NO_KNOWN_SIGN,
                    headline = if (vi) "Chưa thấy dấu hiệu ép buộc rõ rệt" else "No obvious coercion reported",
                    advice = if (vi) "Tuy chưa có dấu hiệu rủi ro cao, bạn vẫn không nên đọc OTP hay chuyển tiền cho cuộc gọi từ số lạ."
                    else "No severe pressure reported yet, though you should still avoid sharing OTPs or money on unknown calls.",
                    reasons = reasons,
                    extractedUrls = emptyList(),
                    sourceTag = sourceTag,
                )
            }
        }

        GuidedSituation.FAMILY_IMPERSONATION -> {
            val strangeAccountOrNumber = a0 == 0 || a1 == 0
            val asksMoneyUrgently = a1 == 0
            val refusedVideoOrCallback = a2 == 0 || a2 == 1
            val reasons = buildList {
                if (a0 == 0) add(if (vi) "Liên hệ từ số lạ hoặc tài khoản mới, báo mất máy / hỏng SIM" else "Uses a new number or account claiming a broken phone")
                if (asksMoneyUrgently) add(if (vi) "Hỏi vay hoặc nhờ chuyển tiền gấp ngay lập tức" else "Asks for urgent money transfer")
                if (refusedVideoOrCallback) add(if (vi) "Từ chối nghe máy nói chuyện bình thường hoặc né gọi video" else "Avoids direct voice callback or clear video confirmation")
            }.take(3)

            if (asksMoneyUrgently && (strangeAccountOrNumber || refusedVideoOrCallback)) {
                ScamCheckResult(
                    level = CheckLevel.HIGH_RISK,
                    headline = if (vi) "Rất có thể đang bị giả danh người thân" else "Likely family impersonation",
                    advice = if (vi) "Không chuyển tiền dù số tài khoản mang tên giống người quen. Hãy bấm gọi ngay vào số cũ bạn đã lưu sẵn và hỏi câu hỏi riêng gia đình."
                    else "Do not transfer money yet. Call the original saved number and ask your private family question.",
                    reasons = reasons,
                    extractedUrls = emptyList(),
                    sourceTag = sourceTag,
                )
            } else {
                ScamCheckResult(
                    level = CheckLevel.NEEDS_VERIFICATION,
                    headline = if (vi) "Hãy gọi số đã lưu để xác minh chéo" else "Call saved contact to cross-check",
                    advice = if (vi) "Luôn xác nhận bằng cuộc gọi tới số bạn đã lưu trước khi thực hiện bất kỳ yêu cầu nào về tiền bạc."
                    else "Always confirm by calling the number stored in your contacts before acting on money requests.",
                    reasons = reasons.ifEmpty { listOf(if (vi) "Cần nghe đúng giọng quen hoặc hỏi câu xác minh gia đình" else "Needs direct callback verification") },
                    extractedUrls = emptyList(),
                    sourceTag = sourceTag,
                )
            }
        }

        GuidedSituation.MONEY_REQUEST -> {
            if (a2 == 0) {
                return ScamCheckResult(
                    level = CheckLevel.HIGH_RISK,
                    headline = if (vi) "Đã chuyển tiền hoặc cung cấp OTP — xử lý ngay" else "Money sent or OTP shared — act now",
                    advice = if (vi) "Thời gian rất quan trọng. Hãy mở hướng dẫn xử lý sự cố để gọi tổng đài ngân hàng khóa tài khoản và giữ bằng chứng."
                    else "Act right away: open incident guidance to call your bank hotline and keep evidence.",
                    reasons = listOf(if (vi) "Đã phát sinh giao dịch hoặc lộ mã xác nhận OTP" else "Transfer completed or OTP exposed"),
                    extractedUrls = emptyList(),
                    sourceTag = sourceTag,
                    urgentIncident = true,
                )
            }
            val reasons = buildList {
                if (a0 == 0) add(if (vi) "Chuyển tiền cho người quen qua tin nhắn gấp" else "Sending money to an acquaintance from an urgent message")
                else if (a0 == 1) add(if (vi) "Đóng phí xác minh, nhận thưởng, hoặc lệnh công an" else "Paying verification fee, prize fee, or alleged authority fine")
                if (a1 == 0) add(if (vi) "Thúc giục chuyển ngay trong vài phút nếu không sẽ mất quyền lợi" else "Pressures you to transfer within minutes")
            }.take(3)
            ScamCheckResult(
                level = if (a1 == 0 || a0 == 1) CheckLevel.HIGH_RISK else CheckLevel.NEEDS_VERIFICATION,
                headline = if (a1 == 0 || a0 == 1) {
                    if (vi) "Dừng giao dịch — có dấu hiệu lừa đảo tài chính" else "Stop transfer — financial scam risk"
                } else {
                    if (vi) "Cần xác minh kỹ trước khi chuyển tiền" else "Verify carefully before transferring"
                },
                advice = if (vi) "Đừng chuyển tiền khi đang bị thúc giục. Hãy gọi số đã lưu để hỏi người thân hoặc gửi tóm tắt nhờ con cháu xem giúp."
                else "Never transfer under pressure. Call a saved family contact or send a summary for review.",
                reasons = reasons,
                extractedUrls = emptyList(),
                sourceTag = sourceTag,
            )
        }

        GuidedSituation.APP_INSTALL -> {
            if (a1 == 0) {
                return ScamCheckResult(
                    level = CheckLevel.HIGH_RISK,
                    headline = if (vi) "Đã cài ứng dụng ngoài CH Play — cần xử lý ngay" else "Sideloaded app installed — act now",
                    advice = if (vi) "Ứng dụng tải từ file APK hoặc link lạ có thể xin quyền đọc màn hình và tin nhắn ngân hàng. Mở hướng dẫn xử lý sự cố ngay."
                    else "Apps installed outside Google Play can abuse accessibility or banking access. Open incident help now.",
                    reasons = buildList {
                        add(if (vi) "Ứng dụng được gửi từ đường dẫn hoặc file bên ngoài CH Play" else "App came from an external link or file")
                        add(if (vi) "Bạn đã hoàn tất cài đặt lên điện thoại" else "Installation already completed")
                        if (a2 == 0) add(if (vi) "Ứng dụng đã yêu cầu thêm quyền Trợ năng hoặc đọc màn hình" else "App requested extra Accessibility or screen permissions")
                    }.take(3),
                    extractedUrls = emptyList(),
                    sourceTag = sourceTag,
                    urgentIncident = true,
                )
            }
            val externalSource = a0 == 0 || a0 == 1
            val asksExtraPerm = a2 == 0
            ScamCheckResult(
                level = if (externalSource || asksExtraPerm) CheckLevel.HIGH_RISK else CheckLevel.NEEDS_VERIFICATION,
                headline = if (vi) "Tuyệt đối không cài ứng dụng từ link hoặc file lạ" else "Never install apps from external links or files",
                advice = if (vi) "Các app giả mạo dịch vụ công hay ngân hàng thường dụ tải file APK để chiếm quyền điều khiển máy. Hãy xóa file tải về và gọi hỏi người thân."
                else "Fake government or banking apps use APK files to take over devices. Delete any downloaded file and ask family.",
                reasons = buildList {
                    if (a0 == 0) add(if (vi) "Đường dẫn tải trực tiếp hoặc file .apk qua Zalo/SMS" else "Direct download or .apk file shared via chat")
                    if (a0 == 1) add(if (vi) "Người lạ gọi hướng dẫn tải app ngoài CH Play" else "Stranger instructed installing an outside app")
                    if (asksExtraPerm) add(if (vi) "Yêu cầu bật quyền Trợ năng / Cài đặt ứng dụng không rõ nguồn gốc" else "Asks for Accessibility or Unknown Sources permission")
                }.ifEmpty {
                    listOf(if (vi) "Chỉ nên cài ứng dụng chính thức từ CH Play" else "Only install official apps from Google Play")
                }.take(3),
                extractedUrls = emptyList(),
                sourceTag = sourceTag,
            )
        }
    }
}
