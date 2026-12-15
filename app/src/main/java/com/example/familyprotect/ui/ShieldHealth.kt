package com.example.familyprotect.ui

enum class ShieldStatus { ACTIVE, NEEDS_PERMISSION, OFF }

data class ShieldItem(
    val id: String,
    val titleVi: String,
    val titleEn: String,
    val techSubVi: String,
    val techSubEn: String,
    val status: ShieldStatus,
    val missingPerms: List<Perm>,
)

data class OverallShieldState(
    val activeCount: Int,
    val totalCount: Int,
    val notificationsOff: Boolean,
    val tone: TileTone,
    val titleVi: String,
    val titleEn: String,
    val detailVi: String,
    val detailEn: String,
)

fun evaluateShields(
    callFilter: Boolean,
    webBlock: Boolean,
    bankGuard: Boolean,
    apkCheck: Boolean,
    granted: Map<Perm, Boolean>,
): List<ShieldItem> {
    fun isGranted(p: Perm): Boolean = granted[p] == true

    val callMissing = listOf(Perm.CALL_SCREENING, Perm.PHONE).filterNot(::isGranted)
    val callStatus = when {
        !callFilter -> ShieldStatus.OFF
        callMissing.isEmpty() -> ShieldStatus.ACTIVE
        else -> ShieldStatus.NEEDS_PERMISSION
    }

    val hasVpn = isGranted(Perm.VPN)
    val hasNotif = isGranted(Perm.NOTIF_LISTENER)
    val webMissing = listOf(Perm.VPN, Perm.NOTIF_LISTENER).filterNot(::isGranted)
    val webStatus = when {
        !webBlock -> ShieldStatus.OFF
        hasVpn || hasNotif -> ShieldStatus.ACTIVE
        else -> ShieldStatus.NEEDS_PERMISSION
    }

    val bankMissing = listOf(Perm.USAGE, Perm.PHONE).filterNot(::isGranted)
    val bankStatus = when {
        !bankGuard -> ShieldStatus.OFF
        bankMissing.isEmpty() -> ShieldStatus.ACTIVE
        else -> ShieldStatus.NEEDS_PERMISSION
    }

    val apkStatus = if (apkCheck) ShieldStatus.ACTIVE else ShieldStatus.OFF

    return listOf(
        ShieldItem(
            id = "call",
            titleVi = "Lọc cuộc gọi lạ",
            titleEn = "Call screening",
            techSubVi = "Chặn số xấu & nút SOS",
            techSubEn = "Block scams & SOS button",
            status = callStatus,
            missingPerms = callMissing,
        ),
        ShieldItem(
            id = "web",
            titleVi = "Chặn web & SMS",
            titleEn = "Web & SMS shield",
            techSubVi = if (webStatus == ShieldStatus.ACTIVE && !hasVpn) "Đang quét tin (thiếu VPN)"
            else if (webStatus == ShieldStatus.ACTIVE && !hasNotif) "Đang chặn web (thiếu quét tin)"
            else "Lọc link lừa đảo 24/7",
            techSubEn = if (webStatus == ShieldStatus.ACTIVE && !hasVpn) "Scanning SMS (VPN off)"
            else if (webStatus == ShieldStatus.ACTIVE && !hasNotif) "DNS filter on (SMS off)"
            else "DNS & message scam filter",
            status = webStatus,
            missingPerms = if (webStatus == ShieldStatus.NEEDS_PERMISSION) webMissing else emptyList(),
        ),
        ShieldItem(
            id = "bank",
            titleVi = "Bảo vệ ngân hàng",
            titleEn = "Banking guard",
            techSubVi = "Chỉ chạy khi gọi số lạ",
            techSubEn = "Runs only on unknown calls",
            status = bankStatus,
            missingPerms = bankMissing,
        ),
        ShieldItem(
            id = "apk",
            titleVi = "Quét ứng dụng lạ",
            titleEn = "Risky app check",
            techSubVi = "Cảnh báo cài ngoài CH Play",
            techSubEn = "Warns on sideloaded APKs",
            status = apkStatus,
            missingPerms = emptyList(),
        ),
    )
}

fun overallShieldState(
    shields: List<ShieldItem>,
    notificationsEnabled: Boolean,
    vi: Boolean,
): OverallShieldState {
    val active = shields.count { it.status == ShieldStatus.ACTIVE }
    val total = shields.size
    val needsPerm = shields.filter { it.status == ShieldStatus.NEEDS_PERMISSION }
    val turnedOff = shields.filter { it.status == ShieldStatus.OFF }

    if (!notificationsEnabled) {
        return OverallShieldState(
            activeCount = active,
            totalCount = total,
            notificationsOff = true,
            tone = TileTone.Danger,
            titleVi = "Đang tắt thông báo cảnh báo",
            titleEn = "Alert notifications are off",
            detailVi = "Bố/mẹ sẽ không thấy cảnh báo hiện lên khi có nguy hiểm. Bấm để bật lại.",
            detailEn = "Alerts will not show up when scams happen. Tap to re-enable.",
        )
    }

    if (active == total) {
        return OverallShieldState(
            activeCount = active,
            totalCount = total,
            notificationsOff = false,
            tone = TileTone.Ok,
            titleVi = "Các lớp bảo vệ đều đang bật ($active/$total)",
            titleEn = "All protection layers active ($active/$total)",
            detailVi = "Đang kiểm tra cuộc gọi lạ, đường dẫn và thông báo rủi ro trên máy.",
            detailEn = "Checking unknown calls, links and risky notifications locally.",
        )
    }

    val missingTitles = needsPerm.joinToString(", ") { if (vi) it.titleVi else it.titleEn }
    val offTitles = turnedOff.joinToString(", ") { if (vi) it.titleVi else it.titleEn }
    val detailVi = buildString {
        if (needsPerm.isNotEmpty()) append("Cần cấp quyền: $missingTitles")
        if (turnedOff.isNotEmpty()) {
            if (isNotEmpty()) append(" · ")
            append("Đang tắt: $offTitles")
        }
    }.ifBlank { "Một số lá chắn chưa sẵn sàng." }

    val detailEn = buildString {
        if (needsPerm.isNotEmpty()) append("Needs permission: $missingTitles")
        if (turnedOff.isNotEmpty()) {
            if (isNotEmpty()) append(" · ")
            append("Turned off: $offTitles")
        }
    }.ifBlank { "Some shields are not ready." }

    return OverallShieldState(
        activeCount = active,
        totalCount = total,
        notificationsOff = false,
        tone = TileTone.Warn,
        titleVi = "Đang bảo vệ $active/$total lá chắn",
        titleEn = "$active/$total shields active",
        detailVi = detailVi,
        detailEn = detailEn,
    )
}

fun scamReasonLabel(code: String, vi: Boolean): String = when (code.trim()) {
    "kw_phat_nguoi" -> if (vi) "Nhắc tới phạt nguội giao thông" else "Mentions traffic fine scam"
    "kw_khoa_sim" -> if (vi) "Dọa khóa SIM / khóa thuê bao" else "Threatens SIM deactivation"
    "kw_chuan_hoa" -> if (vi) "Yêu cầu chuẩn hóa / cập nhật thông tin" else "Asks to update personal info"
    "kw_vneid" -> if (vi) "Giả danh kích hoạt VNeID mức 2" else "Impersonates VNeID verification"
    "kw_hoan_thue" -> if (vi) "Dụ hoàn thuế / nhận tiền" else "Fake tax refund lure"
    "kw_chuyen_tien" -> if (vi) "Thúc giục chuyển khoản hoặc gửi mã OTP" else "Urges money transfer or OTP"
    "apk_link" -> if (vi) "Chứa đường dẫn tải tệp cài đặt (.apk)" else "Contains APK install link"
    "fake_gov" -> if (vi) "Tên miền giả mạo cơ quan nhà nước / công an" else "Impersonates government domain"
    "punycode" -> if (vi) "Tên miền chứa ký tự giả mạo (Punycode)" else "Suspicious lookalike domain (Punycode)"
    "blocklisted" -> if (vi) "Đường dẫn nằm trong danh sách lừa đảo" else "URL is on scam blocklist"
    else -> code.trim()
}
