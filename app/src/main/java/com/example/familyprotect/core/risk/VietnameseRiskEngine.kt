package com.example.familyprotect.core.risk

import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.Phones
import com.example.familyprotect.shield.Domains
import com.example.familyprotect.ui.AnalysisStatus
import com.example.familyprotect.ui.CheckLevel
import com.example.familyprotect.ui.ScamCheckResult
import com.example.familyprotect.ui.checkErrorResult
import com.example.familyprotect.ui.scamReasonLabel
import java.text.Normalizer

enum class RiskCategory {
    IDENTITY,
    URGENCY,
    TRANSFER,
    CREDENTIAL,
    APP_INSTALLATION,
    CHANNEL_SWITCHING,
    SECRECY,
    AUTHORITY_PRESSURE,
    URL,
}

data class RiskSignal(
    val category: RiskCategory,
    val weight: Int,
    val reasonVi: String,
    val reasonEn: String,
    val evidence: String = "",
)

/**
 * 8-stage Vietnamese Anti-Scam Risk Engine:
 * 1. Input validation & truncation honesty
 * 2. Vietnamese diacritic folding & abbreviation expansion
 * 3. Sentence/clause context & artifact (URL/phone) extraction
 * 4. Clause-level negation & educational-advisory scope detection
 * 5. Multi-category signal extraction (including APK install & biometric lures)
 * 6. Cross-category signal interaction & hard-negative guard
 * 7. Severity decision
 * 8. Grounded explanation (max 3 reasons, never equating empty match to guaranteed safety)
 */
object VietnameseRiskEngine {
    const val MAX_EVALUATE_CHARS = 4_000

    private val PHONE_CANDIDATE_REGEX = Regex("""(\+?84|0)[\d\s.\-]{8,12}""")
    private val CLAUSE_SPLIT_REGEX = Regex("""[.!?\n;]+""")
    private val SUB_CLAUSE_SPLIT_REGEX = Regex("""[,:]""")
    private val SUSPICIOUS_TLDS = setOf("xyz", "top", "vip", "click", "club", "tk", "pw", "icu", "buzz", "site", "online")
    private val URL_SHORTENERS = setOf("bit.ly", "tinyurl.com", "t.co", "rb.gy", "is.gd", "goo.gl", "cutt.ly", "shorturl.at")
    private val OFFICIAL_SAFE_DOMAINS = setOf(
        "vietcombank.com.vn", "bidv.com.vn", "techcombank.com", "agribank.com.vn",
        "mbbank.com.vn", "sacombank.com.vn", "dichvucong.gov.vn", "gdt.gov.vn",
        "evn.com.vn", "vneid.gov.vn", "bocongan.gov.vn",
    )
    private val LOOKALIKE_BRAND_WORDS = listOf(
        "vcb", "vietcombank", "bidv", "techcombank", "agribank",
        "mbbank", "sacombank", "dichvucong", "vneid", "thuethunhap", "evn", "congan",
    )

    private val NEGATION_WINDOW_REGEX = Regex(
        """\b(tuyet doi khong|khong bao gio|khong duoc|khong can|khong nen|khong phai|khong yeu cau|khong hoi|dung_dont|tranh|cam|chua|khong)\b""",
    )
    private val SENTENCE_NEGATIVE_LEAD_REGEX = Regex(
        """^(tuyet doi khong|khong bao gio|khong duoc|dung_dont|khong nen|khuyen cao.*khong|canh bao.*khong)\b""",
    )
    private val CONCESSION_HYPOTHETICAL_PREFIX_REGEX = Regex(
        """^(du |cho du |ke ca |ngay ca khi ).*(xung|gia danh|noi la|bao la)""",
    )
    private val ADVISORY_MARKERS = listOf(
        "canh bao lua dao",
        "phong chong lua dao",
        "khuyen cao khach hang",
        "khong bao gio yeu cau",
        "khong bao gio goi dien",
        "thu doan gia danh",
        "tranh bi lua",
        "tuyet doi khong chuyen",
        "tuyet doi khong doc",
        "tuyet doi khong cung cap",
        "tuyet doi khong cai",
        "me nho canh giac",
        "bo nho canh giac",
        "bo me nho canh giac",
    )
    private val IN_PERSON_SAFE_CUES = listOf(
        "o quay", "tai quay", "ra quay", "den ngan hang", "ra ngan hang",
        "tai chi nhanh", "xong roi", "da lam xong", "ve nha roi",
    )

    private val ABBREV_MAP: List<Pair<Regex, String>> = listOf(
        Regex("""(?<![a-z0-9])ck(?![a-z0-9])""") to "chuyen khoan",
        Regex("""(?<![a-z0-9])stk(?![a-z0-9])""") to "so tai khoan",
        Regex("""(?<![a-z0-9])sdt(?![a-z0-9])""") to "so dien thoai",
        Regex("""(?<![a-z0-9])(ko|k)(?![a-z0-9])""") to "khong",
        Regex("""(?<![a-z0-9])dc(?![a-z0-9])""") to "duoc",
        Regex("""(?<![a-z0-9])dvc(?![a-z0-9])""") to "dich vu cong",
        Regex("""(?<![a-z0-9])cty(?![a-z0-9])""") to "cong ty",
        Regex("""(?<![a-z0-9])tt(?![a-z0-9])""") to "thanh toan",
        Regex("""(?<![a-z0-9])mk(?![a-z0-9])""") to "mat khau",
    )

    private val ACCENTED_DONT_REGEX = Regex("""\b[đĐ][ừỪ]ng\b""")
    private val UNACCENTED_DONT_TRIGGER_REGEX = Regex("""\bdung (?=goi|chuyen|gui|doc|cai|bam|nhan|tin|noi|de|lam|mo)\b""")

    /** Stage 2: Preserve đừng/dùng distinction, NFD accent folding & abbreviation normalization. */
    fun normalizeVietnamese(raw: String): String {
        val protectedDont = ACCENTED_DONT_REGEX.replace(raw, " dung_dont ")
        val decomposed = Normalizer.normalize(protectedDont, Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        for (c in decomposed) {
            if (Character.getType(c) == Character.NON_SPACING_MARK.toInt()) continue
            sb.append(if (c == 'đ' || c == 'Đ') 'd' else c.lowercaseChar())
        }
        var folded = sb.toString().replace(Regex("""\s+"""), " ").trim()
        // For unaccented Vietnamese text, treat "dung" only as "đừng" when preceding an action verb (not "dùng số mới")
        folded = UNACCENTED_DONT_TRIGGER_REGEX.replace(folded, "dung_dont ")
        for ((pattern, repl) in ABBREV_MAP) {
            folded = pattern.replace(folded, repl)
        }
        return folded
    }

    /** Stage 4: Check whether [term] occurs affirmatively (accounting for sentence & clause negation scope). */
    internal fun containsAffirmatively(clauses: List<String>, terms: List<String>): String? {
        var sentenceUnderNegation = false
        for (clause in clauses) {
            if (SENTENCE_NEGATIVE_LEAD_REGEX.containsMatchIn(clause)) {
                sentenceUnderNegation = true
            } else if (CONCESSION_HYPOTHETICAL_PREFIX_REGEX.containsMatchIn(clause) && sentenceUnderNegation) {
                // e.g. "Không bao giờ cài app ... dù người gọi có xưng công an"
                continue
            } else if (!clause.startsWith("hay ") && !clause.startsWith("hoac ") && !clause.startsWith("va ")) {
                // Only clear sentence negation on an independent new clause (conjunctions extend prior negative scope)
                if (!NEGATION_WINDOW_REGEX.containsMatchIn(clause)) {
                    sentenceUnderNegation = false
                }
            }

            if (sentenceUnderNegation && !clause.startsWith("tuyet doi khong de lo") && !clause.startsWith("dung_dont noi")) {
                continue
            }

            for (term in terms) {
                var idx = clause.indexOf(term)
                while (idx >= 0) {
                    val windowStart = (idx - 48).coerceAtLeast(0)
                    val prefix = clause.substring(windowStart, idx)
                    if (!NEGATION_WINDOW_REGEX.containsMatchIn(prefix)) {
                        return term
                    }
                    idx = clause.indexOf(term, idx + term.length)
                }
            }
        }
        return null
    }

    private fun extractClauses(folded: String): List<String> =
        CLAUSE_SPLIT_REGEX.split(folded)
            .flatMap { SUB_CLAUSE_SPLIT_REGEX.split(it) }
            .flatMap { Regex("""\b(nhung |du |cho du |ke ca |ngay ca khi )""").findAll(it).let { matches ->
                val list = matches.toList()
                if (list.isEmpty()) listOf(it)
                else {
                    val out = mutableListOf<String>()
                    var start = 0
                    for (m in list) {
                        if (m.range.first > start) out += it.substring(start, m.range.first)
                        start = m.range.first
                    }
                    out += it.substring(start)
                    out
                }
            } }
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun evaluate(
        input: String,
        blocklist: Blocklist,
        vi: Boolean,
    ): ScamCheckResult {
        // Stage 1: Input validation & truncation honesty
        val trimmed = input.trim()
        val wasOversized = trimmed.length > MAX_EVALUATE_CHARS
        val clippedSuffix = trimmed.endsWith("...") || trimmed.endsWith("…")
        val inspectedText = if (wasOversized) trimmed.take(MAX_EVALUATE_CHARS) else trimmed

        val truncationNotice = when {
            wasOversized -> if (vi) {
                "Văn bản dài (${trimmed.length} ký tự) — chỉ mới kiểm tra ${MAX_EVALUATE_CHARS} ký tự đầu. Hãy kiểm tra phần còn lại nếu cần."
            } else {
                "Long text (${trimmed.length} chars) — only the first $MAX_EVALUATE_CHARS characters were checked."
            }
            clippedSuffix -> if (vi) {
                "Nội dung có dấu hiệu bị cắt bớt ở cuối (...). Hãy dán đầy đủ đoạn tin nhắn để không bỏ sót đường dẫn hoặc yêu cầu chuyển tiền."
            } else {
                "Input appears clipped at the end (...). Paste the complete message to avoid missing links or demands."
            }
            else -> null
        }

        val extractedEarly = runCatching { Domains.extractUrls(inspectedText) }
            .getOrElse { return checkErrorResult(vi) }
        val hasPhoneCandidate = PHONE_CANDIDATE_REGEX.containsMatchIn(inspectedText)

        if (inspectedText.isEmpty() || (inspectedText.length < 8 && extractedEarly.isEmpty() && !hasPhoneCandidate)) {
            return ScamCheckResult(
                level = CheckLevel.INSUFFICIENT_INFO,
                headline = if (vi) "Chưa đủ thông tin để đánh giá" else "Not enough information to assess",
                advice = if (vi) {
                    "Nội dung còn quá ngắn. Hãy dán đầy đủ đoạn tin nhắn hoặc yêu cầu nhận được để kiểm tra chính xác hơn."
                } else {
                    "This text is too short. Paste the full message or request for a clearer check."
                },
                reasons = emptyList(),
                extractedUrls = extractedEarly,
                isTruncated = wasOversized,
                truncationNotice = truncationNotice,
            )
        }

        // Blocklist check (errors must return CheckLevel.ERROR, never silently claim NO_KNOWN_SIGN)
        val blockRisk = runCatching { blocklist.check(inspectedText) }
            .getOrElse { return checkErrorResult(vi) }
        val urls = (blockRisk.urls + extractedEarly).distinct()
        val phoneHits = runCatching {
            PHONE_CANDIDATE_REGEX.findAll(inspectedText)
                .map { Phones.normalize(it.value) }
                .filter { it.length >= 9 && blocklist.isPhoneBlocked(it) }
                .toList()
        }.getOrElse { return checkErrorResult(vi) }

        // Stage 2 & 3: Normalization & Clause extraction
        val folded = normalizeVietnamese(inspectedText)
        val clauses = extractClauses(folded)
        val isAdvisoryFrame = ADVISORY_MARKERS.any { it in folded }
        val hasInPersonSafeCue = IN_PERSON_SAFE_CUES.any { it in folded }

        // Stage 4 & 5: Negation-aware Signal Extraction across 9 Taxonomy Categories
        val signals = mutableListOf<RiskSignal>()
        var blockScore = 0
        blockRisk.matched.forEach { code ->
            blockScore += 45
            signals += RiskSignal(
                category = RiskCategory.URL,
                weight = 85,
                reasonVi = scamReasonLabel(code, true),
                reasonEn = scamReasonLabel(code, false),
                evidence = code,
            )
        }
        if (phoneHits.isNotEmpty()) {
            blockScore += 70
            val p = phoneHits.first()
            signals += RiskSignal(
                category = RiskCategory.IDENTITY,
                weight = 80,
                reasonVi = "Số $p nằm trong danh sách báo cáo lừa đảo",
                reasonEn = "Number $p is in the local scam report list",
                evidence = p,
            )
        }

        // URL signals
        val domains = urls.mapNotNull { Domains.fromUrl(it) }
        val hasSuspiciousTld = domains.any { d -> d.substringAfterLast('.') in SUSPICIOUS_TLDS }
        val hasPunycode = domains.any { Domains.isPunycode(it) }
        val hasShortener = domains.any { d -> URL_SHORTENERS.any { d == it || d.endsWith(".$it") } }
        val hasLookalikeDomain = domains.any { d ->
            val official = OFFICIAL_SAFE_DOMAINS.any { d == it || d.endsWith(".$it") }
            !official && LOOKALIKE_BRAND_WORDS.any { it in d }
        }
        val hasDirectApkUrl = urls.any { ".apk" in it.substringBefore('?').lowercase() }

        if (hasDirectApkUrl) {
            signals += RiskSignal(
                category = RiskCategory.APP_INSTALLATION,
                weight = 78,
                reasonVi = "Đường dẫn trỏ trực tiếp tới tệp cài đặt APK ngoài kho chính thức",
                reasonEn = "URL links directly to a sideloaded APK installer",
                evidence = urls.first(),
            )
        }
        if (hasLookalikeDomain || hasPunycode) {
            signals += RiskSignal(
                category = RiskCategory.URL,
                weight = 65,
                reasonVi = "Đường dẫn giả mạo tên ngân hàng hoặc cơ quan dịch vụ công",
                reasonEn = "Link impersonates a bank or public service domain",
                evidence = domains.firstOrNull().orEmpty(),
            )
        } else if (hasSuspiciousTld) {
            signals += RiskSignal(
                category = RiskCategory.URL,
                weight = 52,
                reasonVi = "Đường dẫn dùng đuôi tên miền lạ, thường gặp trong trang giả mạo",
                reasonEn = "Link uses an unusual domain ending often seen in phishing",
                evidence = domains.firstOrNull().orEmpty(),
            )
        } else if (hasShortener) {
            signals += RiskSignal(
                category = RiskCategory.URL,
                weight = 32,
                reasonVi = "Đường dẫn rút gọn che giấu địa chỉ trang web thật",
                reasonEn = "Shortened link hides the true destination",
                evidence = domains.firstOrNull().orEmpty(),
            )
        }

        // Affirmative linguistic cues (negation-filtered!)
        val familyCue = containsAffirmatively(
            clauses,
            listOf("con day", "bo oi", "me oi", "bac oi", "anh day", "chi day", "chau day", "nguoi nha"),
        )
        val authorityCue = containsAffirmatively(
            clauses,
            listOf(
                "cong an", "can bo dieu tra", "vien kiem sat", "vien kiem soat",
                "toa an", "bo cong an", "chi cuc thue", "co quan thue", "trieu tap", "lenh bat",
                "dieu tra", "vi pham phap luat",
            ),
        )
        val transferCue = containsAffirmatively(
            clauses,
            listOf(
                "chuyen tien gap", "chuyen khoan gap", "chuyen gap", "chuyen gium", "chuyen ho",
                "chuyen truoc", "chuyen tam", "dong tien", "dong bao lanh", "le phi ho so",
                "muon tien gap", "cho vay gap", "chuyen tien", "chuyen khoan",
                "tai khoan tam giu", "tai khoan an toan", "nop phat", "rua tien", "chung minh tai chinh",
            ),
        )
        val channelCue = containsAffirmatively(
            clauses,
            listOf(
                "so moi", "doi so", "mat may", "so nay nhe", "khong nghe duoc dien thoai",
                "ket ban so nay", "bi mat may", "ket ban zalo", "ket ban telegram",
                "telegram rieng", "zalo rieng", "dung_dont goi so cu", "nhan tin rieng",
                "viec nhe luong cao",
            ),
        )
        val secrecyCue = containsAffirmatively(
            clauses,
            listOf(
                "giu bi mat", "dung_dont noi voi", "khong duoc bao", "khong noi gia dinh",
                "chi minh biet", "bi mat gia dinh", "de lo ra ngoai", "tuyet doi khong de lo",
            ),
        )
        val urgencyCue = containsAffirmatively(
            clauses,
            listOf(
                "gap", "ngay lap tuc", "tam khoa", "khoa tai khoan", "bi khoa",
                "dinh chi", "trong 2 gio", "het han", "khan cap", "sau 24h",
            ),
        )
        val otpOrPassCue = containsAffirmatively(
            clauses,
            listOf("ma otp", "doc otp", "gui otp", "nhap otp", "mat khau", "ma pin", "so the", "cvv", "mo khoa tai khoan"),
        )
        val biometricCue = containsAffirmatively(
            clauses,
            listOf("sinh trac hoc", "cap nhat sinh trac", "xac thuc sinh trac", "xac thuc khuon mat", "dong bo sinh trac", "han muc chuyen khoan"),
        )
        val appInstallCue = containsAffirmatively(
            clauses,
            listOf(
                "cai app", "cai dat app", "cai ung dung", "cai dat ung dung",
                "tai app", "tai ung dung", "tai phan mem", "cai phan mem",
                ".apk", "file apk", "tep apk", "cap quyen tro nang", "bat tro nang",
                "chia se man hinh", "tich hop dich vu cong", "cai vneid", "tai vneid",
            ),
        )
        val bankContext = containsAffirmatively(
            clauses,
            listOf("ngan hang", "tai khoan", "vcb", "vietcombank", "bidv", "vietinbank", "techcombank", "agribank", "mbbank", "mb bank", "sacombank"),
        )
        val govContext = containsAffirmatively(
            clauses,
            listOf("dich vu cong", "vneid", "cccd", "dinh danh dien tu"),
        )

        // Emit grounded signal candidates (only affirmative cues)
        if (authorityCue != null) {
            signals += RiskSignal(
                category = RiskCategory.AUTHORITY_PRESSURE,
                weight = 35,
                reasonVi = "Tự xưng cơ quan chức năng hoặc gây áp lực điều tra",
                reasonEn = "Claims to be police/officials or pressures with legal action",
                evidence = authorityCue,
            )
        }
        if (appInstallCue != null) {
            signals += RiskSignal(
                category = RiskCategory.APP_INSTALLATION,
                weight = if (urls.isNotEmpty() || govContext != null || authorityCue != null) 70 else 45,
                reasonVi = if (urls.isNotEmpty()) {
                    "Thúc giục tải hoặc cài ứng dụng ngoài qua đường dẫn"
                } else {
                    "Yêu cầu cài ứng dụng lạ hoặc cấp quyền điều khiển từ xa"
                },
                reasonEn = if (urls.isNotEmpty()) {
                    "Urges downloading or installing an app via an external link"
                } else {
                    "Requests installing an unofficial app or granting remote access"
                },
                evidence = appInstallCue,
            )
        }
        if (biometricCue != null) {
            val riskyContext = urls.isNotEmpty() || urgencyCue != null || transferCue != null || appInstallCue != null
            if (!hasInPersonSafeCue || riskyContext) {
                signals += RiskSignal(
                    category = RiskCategory.CREDENTIAL,
                    weight = if (riskyContext) 62 else 18,
                    reasonVi = if (urls.isNotEmpty()) {
                        "Yêu cầu cập nhật sinh trắc học hoặc khóa hạn mức kèm đường dẫn lạ"
                    } else {
                        "Nhắc tới cập nhật sinh trắc học — cần đối chiếu đúng ứng dụng ngân hàng chính thức"
                    },
                    reasonEn = "Requests biometric update or limit verification outside official bank branches",
                    evidence = biometricCue,
                )
            }
        }
        if (otpOrPassCue != null) {
            signals += RiskSignal(
                category = RiskCategory.CREDENTIAL,
                weight = if (urls.isNotEmpty() || urgencyCue != null) 60 else 42,
                reasonVi = "Hỏi hoặc yêu cầu cung cấp mã OTP, mật khẩu hay mở khóa tài khoản",
                reasonEn = "Requests OTP, passwords, or account unlock details",
                evidence = otpOrPassCue,
            )
        }
        if (transferCue != null) {
            val pureInnocentChuyen = transferCue == "chuyen tien" &&
                urgencyCue == null &&
                familyCue == null &&
                authorityCue == null &&
                channelCue == null &&
                urls.isEmpty() &&
                appInstallCue == null
            signals += RiskSignal(
                category = RiskCategory.TRANSFER,
                weight = when {
                    pureInnocentChuyen -> 15
                    urgencyCue != null || familyCue != null || authorityCue != null -> 58
                    else -> 38
                },
                reasonVi = "Yêu cầu chuyển tiền hoặc nộp vào tài khoản xác minh",
                reasonEn = "Requests transferring money or paying into a verification account",
                evidence = transferCue,
            )
        }
        if (channelCue != null) {
            val isSocialChannel = "telegram" in channelCue || "zalo" in channelCue || "rieng" in channelCue || "viec nhe" in channelCue
            signals += RiskSignal(
                category = RiskCategory.CHANNEL_SWITCHING,
                weight = if (familyCue != null || transferCue != null) 52 else 30,
                reasonVi = if (isSocialChannel) {
                    "Kéo sang kênh nhắn tin riêng (Zalo/Telegram) hoặc lời mời nhận hoa hồng"
                } else {
                    "Đề nghị đổi sang số mới hoặc tránh liên hệ qua số cũ"
                },
                reasonEn = if (isSocialChannel) {
                    "Moves conversation to private Zalo/Telegram channel or commission lure"
                } else {
                    "Asks to switch to a new number or avoid the saved phone number"
                },
                evidence = channelCue,
            )
        }
        if (secrecyCue != null) {
            signals += RiskSignal(
                category = RiskCategory.SECRECY,
                weight = 40,
                reasonVi = "Yêu cầu giữ bí mật, không báo cho gia đình",
                reasonEn = "Tells you to keep the request secret from family",
                evidence = secrecyCue,
            )
        }
        if (urgencyCue != null && (transferCue != null || bankContext != null || appInstallCue != null || authorityCue != null || biometricCue != null)) {
            signals += RiskSignal(
                category = RiskCategory.URGENCY,
                weight = 28,
                reasonVi = "Thúc giục xử lý gấp hoặc đe dọa tạm khóa tài khoản",
                reasonEn = "Applies urgent time pressure or threatens account suspension",
                evidence = urgencyCue,
            )
        }
        if (familyCue != null && (transferCue != null || channelCue != null || secrecyCue != null)) {
            signals += RiskSignal(
                category = RiskCategory.IDENTITY,
                weight = 36,
                reasonVi = "Tự xưng là người thân trong tình huống tiền bạc hoặc đổi số",
                reasonEn = "Claims to be a relative while asking for money or switching numbers",
                evidence = familyCue,
            )
        }

        // Stage 6: Signal interaction & hard-negative guard
        var totalScore = blockScore + signals.sumOf { it.weight }
        val cats = signals.map { it.category }.toSet()

        if (RiskCategory.IDENTITY in cats && (RiskCategory.TRANSFER in cats || RiskCategory.CHANNEL_SWITCHING in cats)) {
            totalScore += 25
        }
        if (RiskCategory.AUTHORITY_PRESSURE in cats && (RiskCategory.TRANSFER in cats || RiskCategory.APP_INSTALLATION in cats || RiskCategory.CREDENTIAL in cats || RiskCategory.SECRECY in cats)) {
            totalScore += 30
        }
        if (RiskCategory.APP_INSTALLATION in cats && (urls.isNotEmpty() || govContext != null || bankContext != null)) {
            totalScore += 25
        }
        if (RiskCategory.CREDENTIAL in cats && (urls.isNotEmpty() || RiskCategory.URGENCY in cats)) {
            totalScore += 25
        }

        // Guard against educational anti-scam advisories that carry no concrete link, APK, phone CTA, or account-number demand
        val hasConcreteBait = urls.isNotEmpty() || hasDirectApkUrl || phoneHits.isNotEmpty() || "so tai khoan" in folded
        if (isAdvisoryFrame && !hasConcreteBait) {
            totalScore = (totalScore / 4).coerceAtMost(12)
            signals.clear()
        }

        // Clipped short snippet with no actionable clue -> honest insufficient info rather than NO_KNOWN_SIGN
        if (clippedSuffix && signals.isEmpty() && urls.isEmpty() && phoneHits.isEmpty() && trimmed.length < 30) {
            return ScamCheckResult(
                level = CheckLevel.INSUFFICIENT_INFO,
                headline = if (vi) "Nội dung bị cắt ngắn, chưa đủ dữ liệu" else "Clipped snippet — insufficient context",
                advice = if (vi) {
                    "Đoạn tin nhắn bị cắt bởi dấu (...) và chưa có đường dẫn hay số tài khoản rõ ràng. Hãy dán đầy đủ nội dung trước khi kết luận."
                } else {
                    "Message appears cut off (...) without enough context. Paste the complete text before deciding."
                },
                reasons = emptyList(),
                extractedUrls = urls,
                isTruncated = wasOversized,
                truncationNotice = truncationNotice,
                analysisStatus = AnalysisStatus.PARTIAL,
                checksPerformed = listOf("local_text_rules"),
                checksUnavailable = listOf("full_text_truncated"),
                analysisSource = "local",
            )
        }

        // Pure neutral-URL-only message with zero surrounding text & non-official domain -> prompt verification honestly
        val strippedNonUrl = Regex("""https?://[^\s]+""", RegexOption.IGNORE_CASE)
            .replace(inspectedText, "")
            .trim()
        val onlyNeutralUnknownUrl = urls.isNotEmpty() &&
            strippedNonUrl.length < 4 &&
            blockScore == 0 &&
            signals.isEmpty() &&
            !domains.all { d -> OFFICIAL_SAFE_DOMAINS.any { d == it || d.endsWith(".$it") } } &&
            urls.all { !Domains.isPunycode(Domains.fromUrl(it) ?: "") }

        val partialUnavailable = buildList {
            if (wasOversized || clippedSuffix) add("full_text_truncated")
            if (onlyNeutralUnknownUrl) {
                add("message_context")
                add("online_url_reputation")
            }
        }
        val evalAnalysisStatus = if (partialUnavailable.isNotEmpty()) AnalysisStatus.PARTIAL else AnalysisStatus.COMPLETE
        val evalChecksPerformed = listOf("local_text_rules", "local_blocklist")
        val evalEvidence = signals.mapNotNull { it.evidence.takeIf(String::isNotBlank) }.distinct().take(5)

        if (onlyNeutralUnknownUrl) {
            return ScamCheckResult(
                level = CheckLevel.NEEDS_VERIFICATION,
                headline = if (vi) "Chỉ có đường dẫn đơn lẻ — cần kiểm chứng" else "Link-only input — verify before opening",
                advice = if (vi) {
                    "Bạn chỉ dán đường dẫn mà chưa có nội dung tin nhắn đi kèm và chưa kiểm tra chuyển hướng trực tuyến. Không mở nếu chưa rõ người gửi."
                } else {
                    "Only a link was provided with no message context and no online redirect verification. Do not open unless trusted."
                },
                reasons = listOf(
                    if (vi) "Thiếu ngữ cảnh tin nhắn và chưa kiểm tra uy tín trực tuyến cho đường dẫn này"
                    else "Lacks surrounding message context and online reputation verification",
                ),
                extractedUrls = urls,
                isTruncated = wasOversized,
                truncationNotice = truncationNotice,
                analysisStatus = AnalysisStatus.PARTIAL,
                checksPerformed = evalChecksPerformed,
                checksUnavailable = partialUnavailable,
                evidence = urls.take(3),
                analysisSource = "local",
            )
        }

        // Stage 7: Severity Decision
        val level = when {
            totalScore >= 60 || blockScore >= 60 || hasDirectApkUrl || (appInstallCue != null && urls.isNotEmpty()) -> CheckLevel.HIGH_RISK
            totalScore >= 25 || signals.any { it.weight >= 30 } -> CheckLevel.NEEDS_VERIFICATION
            else -> CheckLevel.NO_KNOWN_SIGN
        }

        // Stage 8: Grounded Explanation (max 3 reasons, distinct, highest priority first)
        val topReasons = signals
            .sortedByDescending { it.weight }
            .map { if (vi) it.reasonVi else it.reasonEn }
            .distinct()
            .take(3)

        val isFamilyImpersonation = familyCue != null && (transferCue != null || channelCue != null || secrecyCue != null)
        val isAppInstallScam = appInstallCue != null && (urls.isNotEmpty() || authorityCue != null || govContext != null)
        val isBiometricPhishing = biometricCue != null && (urls.isNotEmpty() || urgencyCue != null || hasSuspiciousTld || hasLookalikeDomain)

        return when (level) {
            CheckLevel.HIGH_RISK -> {
                val headline = when {
                    isFamilyImpersonation -> if (vi) "Có dấu hiệu giả danh người thân" else "Possible family impersonation"
                    isAppInstallScam -> if (vi) "Nguy cơ lừa đảo cài ứng dụng lạ" else "Suspicious app installation lure"
                    isBiometricPhishing -> if (vi) "Có dấu hiệu giả mạo cập nhật sinh trắc học" else "Possible biometric update phishing"
                    authorityCue != null -> if (vi) "Có dấu hiệu giả danh cơ quan chức năng" else "Possible authority impersonation"
                    bankContext != null && urls.isNotEmpty() -> if (vi) "Có dấu hiệu giả mạo ngân hàng" else "Possible bank phishing"
                    else -> if (vi) "Có dấu hiệu rủi ro" else "High scam risk signals"
                }
                ScamCheckResult(
                    level = CheckLevel.HIGH_RISK,
                    headline = headline,
                    advice = if (vi) {
                        "Không bấm đường dẫn, không cài ứng dụng ngoài CH Play, không gửi OTP và không chuyển tiền. Hãy gọi lại số đã lưu của người thân."
                    } else {
                        "Do not tap links, install external apps, share OTPs, or send money. Call a saved trusted relative first."
                    },
                    reasons = topReasons,
                    extractedUrls = urls,
                    isTruncated = wasOversized,
                    truncationNotice = truncationNotice,
                    analysisStatus = evalAnalysisStatus,
                    checksPerformed = evalChecksPerformed,
                    checksUnavailable = partialUnavailable,
                    evidence = evalEvidence,
                    analysisSource = "local",
                )
            }
            CheckLevel.NEEDS_VERIFICATION -> ScamCheckResult(
                level = CheckLevel.NEEDS_VERIFICATION,
                headline = if (vi) "Cần xác minh thêm" else "Needs verification",
                advice = if (vi) {
                    "Có chi tiết cần kiểm tra lại trước khi trả lời hay làm theo. Hãy gọi qua số đã lưu của người thân."
                } else {
                    "Some details need confirmation before replying. Call your saved family contact first."
                },
                reasons = topReasons,
                extractedUrls = urls,
                isTruncated = wasOversized,
                truncationNotice = truncationNotice,
                analysisStatus = evalAnalysisStatus,
                checksPerformed = evalChecksPerformed,
                checksUnavailable = partialUnavailable,
                evidence = evalEvidence,
                analysisSource = "local",
            )
            CheckLevel.NO_KNOWN_SIGN -> ScamCheckResult(
                level = CheckLevel.NO_KNOWN_SIGN,
                headline = if (vi) "Chưa phát hiện dấu hiệu đã biết" else "No known scam signs found",
                advice = if (vi) {
                    "Nội dung chưa khớp các dấu hiệu rủi ro đã biết. Điều này không đồng nghĩa chắc chắn an toàn — nếu có yêu cầu chuyển tiền, cài app hoặc OTP, vẫn nên gọi số đã lưu để hỏi lại."
                } else {
                    "No known scam signals matched. This does not guarantee safety — always confirm with a saved contact before sending money, installing apps, or sharing OTP."
                },
                reasons = emptyList(),
                extractedUrls = urls,
                isTruncated = wasOversized,
                truncationNotice = truncationNotice,
                analysisStatus = evalAnalysisStatus,
                checksPerformed = evalChecksPerformed,
                checksUnavailable = partialUnavailable,
                evidence = evalEvidence,
                analysisSource = "local",
            )
            CheckLevel.INSUFFICIENT_INFO, CheckLevel.ERROR -> checkErrorResult(vi)
        }
    }
}
