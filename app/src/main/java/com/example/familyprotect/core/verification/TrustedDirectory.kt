package com.example.familyprotect.core.verification

enum class DirectoryCategory {
    BANK,
    PUBLIC_SERVICE,
    AUTHORITY,
    TELECOM,
}

data class TrustedDirectoryEntry(
    val id: String,
    val category: DirectoryCategory,
    val displayName: String,
    val officialHotline: String,
    val officialDomains: List<String>,
    val officialAndroidPackages: List<String>,
    val verificationRuleVi: String,
    val verificationRuleEn: String,
    val sourceUrl: String,
    val lastVerifiedIsoDate: String,
    val keywords: List<String>,
) {
    val dialUri: String
        get() = "tel:${officialHotline.filter { it.isDigit() }}"
}

/**
 * Curated Vietnam Trusted Verification Directory with public citations and review dates.
 * Used to guide users to independent official channels instead of phishing links or unknown callers.
 * Never infers "official" status from lookalike substrings.
 */
object TrustedDirectory {
    const val LAST_CURATED_DATE = "2026-12-12"

    val entries: List<TrustedDirectoryEntry> = listOf(
        TrustedDirectoryEntry(
            id = "auth_113",
            category = DirectoryCategory.AUTHORITY,
            displayName = "Cảnh sát Phản ứng nhanh / Công an (113)",
            officialHotline = "113",
            officialDomains = listOf("bocongan.gov.vn"),
            officialAndroidPackages = emptyList(),
            verificationRuleVi = "Công an KHÔNG bao giờ làm việc qua Zalo/Telegram, KHÔNG gửi lệnh bắt online và KHÔNG yêu cầu chuyển tiền xác minh.",
            verificationRuleEn = "Police never summon via Zalo/Telegram or demand money transfers to prove innocence.",
            sourceUrl = "https://bocongan.gov.vn",
            lastVerifiedIsoDate = LAST_CURATED_DATE,
            keywords = listOf("cong an", "canh sat", "dieu tra", "vien kiem sat", "toa an", "trieu tap", "lenh bat"),
        ),
        TrustedDirectoryEntry(
            id = "gov_vneid",
            category = DirectoryCategory.PUBLIC_SERVICE,
            displayName = "Định danh điện tử VNeID",
            officialHotline = "1900 0368",
            officialDomains = listOf("vneid.gov.vn", "bocongan.gov.vn"),
            officialAndroidPackages = listOf("com.vnid"),
            verificationRuleVi = "Chỉ cài đặt hoặc cập nhật VNeID từ Google Play (CH Play); tuyệt đối không tải file .apk từ đường dẫn tin nhắn.",
            verificationRuleEn = "Only install or update VNeID from Google Play; never sideload .apk files from links.",
            sourceUrl = "https://vneid.gov.vn",
            lastVerifiedIsoDate = LAST_CURATED_DATE,
            keywords = listOf("vneid", "dinh danh", "muc 2", "cccd gan chip"),
        ),
        TrustedDirectoryEntry(
            id = "gov_dvcqg",
            category = DirectoryCategory.PUBLIC_SERVICE,
            displayName = "Cổng Dịch vụ công Quốc gia",
            officialHotline = "1800 1096",
            officialDomains = listOf("dichvucong.gov.vn"),
            officialAndroidPackages = emptyList(),
            verificationRuleVi = "Trang chính thức luôn kết thúc bằng .gov.vn; không có cán bộ gửi link lạ bắt đóng phí hồ sơ.",
            verificationRuleEn = "Official portal domains end in .gov.vn; officials never send unsolicited payment links.",
            sourceUrl = "https://dichvucong.gov.vn",
            lastVerifiedIsoDate = LAST_CURATED_DATE,
            keywords = listOf("dich vu cong", "dvc", "thu tuc hanh chinh"),
        ),
        TrustedDirectoryEntry(
            id = "gov_gdt",
            category = DirectoryCategory.PUBLIC_SERVICE,
            displayName = "Tổng cục Thuế",
            officialHotline = "024 3971 9472",
            officialDomains = listOf("gdt.gov.vn", "thuedientu.gdt.gov.vn"),
            officialAndroidPackages = listOf("vn.gov.gdt.etaxmobile"),
            verificationRuleVi = "Hoàn thuế và tra cứu thuế chỉ thực hiện trên eTax Mobile (CH Play) hoặc tên miền gdt.gov.vn.",
            verificationRuleEn = "Tax refunds happen only on eTax Mobile (Google Play) or gdt.gov.vn.",
            sourceUrl = "https://gdt.gov.vn",
            lastVerifiedIsoDate = LAST_CURATED_DATE,
            keywords = listOf("thue", "hoan thue", "etax", "cuc thue"),
        ),
        TrustedDirectoryEntry(
            id = "gov_bhxh",
            category = DirectoryCategory.PUBLIC_SERVICE,
            displayName = "Bảo hiểm Xã hội Việt Nam (VssID)",
            officialHotline = "1900 9068",
            officialDomains = listOf("baohiemxahoi.gov.vn"),
            officialAndroidPackages = listOf("com.bhxhapp"),
            verificationRuleVi = "BHXH không yêu cầu cài ứng dụng ngoài CH Play hay chuyển tiền để đồng bộ thẻ BHYT.",
            verificationRuleEn = "Social Insurance never asks you to sideload APKs or pay to sync health cards.",
            sourceUrl = "https://baohiemxahoi.gov.vn",
            lastVerifiedIsoDate = LAST_CURATED_DATE,
            keywords = listOf("bhxh", "bhyt", "bao hiem", "vssid"),
        ),
        TrustedDirectoryEntry(
            id = "util_evn",
            category = DirectoryCategory.PUBLIC_SERVICE,
            displayName = "Điện lực Việt Nam (EVN CSKH)",
            officialHotline = "1900 6769",
            officialDomains = listOf("evn.com.vn"),
            officialAndroidPackages = emptyList(),
            verificationRuleVi = "EVN không gọi cắt điện trong 2 giờ bắt chuyển khoản vào tài khoản cá nhân hoặc kết bạn Zalo.",
            verificationRuleEn = "EVN never demands immediate personal transfers via Zalo under 2-hour cutoff threats.",
            sourceUrl = "https://evn.com.vn",
            lastVerifiedIsoDate = LAST_CURATED_DATE,
            keywords = listOf("dien luc", "evn", "cat dien", "tien dien"),
        ),
        TrustedDirectoryEntry(
            id = "bank_vcb",
            category = DirectoryCategory.BANK,
            displayName = "Vietcombank",
            officialHotline = "1900 54 54 13",
            officialDomains = listOf("vietcombank.com.vn"),
            officialAndroidPackages = listOf("com.VCB"),
            verificationRuleVi = "Cập nhật sinh trắc học chỉ làm trực tiếp trong app VCB Digibank hoặc tại quầy giao dịch.",
            verificationRuleEn = "Biometric updates only happen inside official VCB Digibank or at bank branches.",
            sourceUrl = "https://vietcombank.com.vn",
            lastVerifiedIsoDate = LAST_CURATED_DATE,
            keywords = listOf("vietcombank", "vcb"),
        ),
        TrustedDirectoryEntry(
            id = "bank_bidv",
            category = DirectoryCategory.BANK,
            displayName = "BIDV",
            officialHotline = "1900 9247",
            officialDomains = listOf("bidv.com.vn"),
            officialAndroidPackages = listOf("com.vnpay.bidv"),
            verificationRuleVi = "BIDV không gửi đường dẫn SMS yêu cầu nhập mật khẩu, OTP hoặc tải file cài đặt.",
            verificationRuleEn = "BIDV never sends SMS links asking for passwords, OTPs, or APK downloads.",
            sourceUrl = "https://bidv.com.vn",
            lastVerifiedIsoDate = LAST_CURATED_DATE,
            keywords = listOf("bidv"),
        ),
        TrustedDirectoryEntry(
            id = "bank_agribank",
            category = DirectoryCategory.BANK,
            displayName = "Agribank",
            officialHotline = "1900 558 818",
            officialDomains = listOf("agribank.com.vn"),
            officialAndroidPackages = listOf("com.vnpay.Agribank3g"),
            verificationRuleVi = "Mọi xác thực CCCD và sinh trắc học chỉ thực hiện trong Agribank Plus hoặc tại quầy.",
            verificationRuleEn = "ID and biometric verification happens solely inside Agribank Plus or branches.",
            sourceUrl = "https://agribank.com.vn",
            lastVerifiedIsoDate = LAST_CURATED_DATE,
            keywords = listOf("agribank"),
        ),
        TrustedDirectoryEntry(
            id = "bank_vietin",
            category = DirectoryCategory.BANK,
            displayName = "VietinBank",
            officialHotline = "1900 558 868",
            officialDomains = listOf("vietinbank.vn"),
            officialAndroidPackages = listOf("com.vietinbank.ipay"),
            verificationRuleVi = "Không đọc OTP và không đăng nhập đường dẫn ngoài ứng dụng VietinBank iPay chính thức.",
            verificationRuleEn = "Never share OTPs or log in via external links outside official VietinBank iPay.",
            sourceUrl = "https://vietinbank.vn",
            lastVerifiedIsoDate = LAST_CURATED_DATE,
            keywords = listOf("vietinbank", "ipay"),
        ),
        TrustedDirectoryEntry(
            id = "bank_tcb",
            category = DirectoryCategory.BANK,
            displayName = "Techcombank",
            officialHotline = "1800 588 822",
            officialDomains = listOf("techcombank.com"),
            officialAndroidPackages = listOf("vn.com.techcombank.bb.app"),
            verificationRuleVi = "Không bao giờ cung cấp mật khẩu, mã mở khóa hay OTP qua điện thoại.",
            verificationRuleEn = "Never disclose passwords, unlock PINs, or OTPs over phone calls.",
            sourceUrl = "https://techcombank.com",
            lastVerifiedIsoDate = LAST_CURATED_DATE,
            keywords = listOf("techcombank", "tcb"),
        ),
        TrustedDirectoryEntry(
            id = "bank_mb",
            category = DirectoryCategory.BANK,
            displayName = "MB Bank",
            officialHotline = "1900 545 426",
            officialDomains = listOf("mbbank.com.vn"),
            officialAndroidPackages = listOf("com.mbmobile"),
            verificationRuleVi = "Kiểm tra trực tiếp thông báo bên trong ứng dụng MB Bank; không mở link lạ từ SMS/Zalo.",
            verificationRuleEn = "Check notifications directly inside the MB Bank app rather than SMS/Zalo links.",
            sourceUrl = "https://mbbank.com.vn",
            lastVerifiedIsoDate = LAST_CURATED_DATE,
            keywords = listOf("mbbank", "mb bank", "mb "),
        ),
        TrustedDirectoryEntry(
            id = "bank_acb",
            category = DirectoryCategory.BANK,
            displayName = "ACB",
            officialHotline = "1900 545 486",
            officialDomains = listOf("acb.com.vn"),
            officialAndroidPackages = listOf("mobile.acb.com.vn"),
            verificationRuleVi = "Chỉ xác thực sinh trắc học trên app ACB ONE hoặc tại chi nhánh ACB.",
            verificationRuleEn = "Complete biometric verification strictly in ACB ONE app or an ACB branch.",
            sourceUrl = "https://acb.com.vn",
            lastVerifiedIsoDate = LAST_CURATED_DATE,
            keywords = listOf("acb"),
        ),
        TrustedDirectoryEntry(
            id = "bank_sacom",
            category = DirectoryCategory.BANK,
            displayName = "Sacombank",
            officialHotline = "1800 5858 88",
            officialDomains = listOf("sacombank.com.vn"),
            officialAndroidPackages = listOf("com.sacombank.ewallet"),
            verificationRuleVi = "Sacombank không gọi điện yêu cầu mở link cập nhật tài khoản.",
            verificationRuleEn = "Sacombank does not call asking you to open account-update links.",
            sourceUrl = "https://sacombank.com.vn",
            lastVerifiedIsoDate = LAST_CURATED_DATE,
            keywords = listOf("sacombank"),
        ),
        TrustedDirectoryEntry(
            id = "telco_viettel",
            category = DirectoryCategory.TELECOM,
            displayName = "Viettel Telecom",
            officialHotline = "1800 8098",
            officialDomains = listOf("viettel.vn", "vietteltelecom.vn"),
            officialAndroidPackages = listOf("com.vttm.vietteldiscovery"),
            verificationRuleVi = "Tổng đài chính thức không yêu cầu đọc mã OTP hay chuyển tiền giữ số SIM.",
            verificationRuleEn = "Official telecom support never asks for OTPs or transfers to keep a SIM active.",
            sourceUrl = "https://vietteltelecom.vn",
            lastVerifiedIsoDate = LAST_CURATED_DATE,
            keywords = listOf("viettel", "khoa sim"),
        ),
    )

    fun findById(id: String): TrustedDirectoryEntry? =
        entries.firstOrNull { it.id == id }

    /** Strict exact or subdomain match against curated official domains (never substring matching). */
    fun isOfficialVerifiedDomain(domain: String?): Boolean {
        val clean = domain?.trim()?.lowercase()?.removePrefix("www.")?.trimEnd('.') ?: return false
        if (clean.isEmpty()) return false
        return entries.any { entry ->
            entry.officialDomains.any { off -> clean == off || clean.endsWith(".$off") }
        }
    }

    fun matchRelevantEntries(
        foldedText: String,
        scenario: VerificationScenario,
        limit: Int = 3,
    ): List<TrustedDirectoryEntry> {
        val explicitHits = entries.filter { e ->
            e.keywords.any { kw -> kw in foldedText } ||
                e.officialDomains.any { dom -> dom in foldedText }
        }
        val defaults = when (scenario) {
            VerificationScenario.BANK_BIOMETRIC_OR_CREDENTIAL ->
                listOfNotNull(findById("bank_vcb"), findById("bank_bidv"), findById("bank_agribank"))
            VerificationScenario.AUTHORITY_PRESSURE ->
                listOfNotNull(findById("auth_113"), findById("gov_dvcqg"), findById("gov_gdt"))
            VerificationScenario.EXTERNAL_APP_INSTALL ->
                listOfNotNull(findById("gov_vneid"), findById("gov_bhxh"), findById("bank_vcb"))
            VerificationScenario.MONEY_OR_VIETQR ->
                listOfNotNull(findById("bank_vcb"), findById("bank_mb"), findById("auth_113"))
            VerificationScenario.FAMILY_IMPERSONATION -> emptyList()
            VerificationScenario.GENERAL_SUSPICIOUS ->
                listOfNotNull(findById("auth_113"), findById("gov_dvcqg"))
        }
        return (explicitHits + defaults).distinctBy { it.id }.take(limit)
    }
}
