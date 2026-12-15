package com.example.familyprotect.core.risk

import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.shield.Domains
import com.example.familyprotect.ui.CheckLevel
import com.example.familyprotect.ui.ScamCheckResult
import com.example.familyprotect.ui.checkPhoneNumber
import com.example.familyprotect.ui.checkUrlSafety

enum class QrPayloadType {
    VIETQR_PAYMENT,
    URL,
    PHONE,
    SMS,
    WIFI,
    TEXT,
    EMPTY,
}

data class QrAnalysis(
    val type: QrPayloadType,
    val normalizedTarget: String,
    val result: ScamCheckResult,
    val paymentAmount: String? = null,
    val paymentNote: String? = null,
)

/**
 * Pure-Kotlin QR payload classifier & safety analyzer.
 * Supports EMVCo/VietQR transfers, URLs, tel:, SMSTO:/sms:, WIFI:, and free-form text,
 * reusing [VietnameseRiskEngine], [checkUrlSafety], and [checkPhoneNumber].
 */
object QrPayloadAnalyzer {

    fun analyze(
        rawPayload: String,
        blocklist: Blocklist,
        savedContacts: List<FamilyContact>,
        vi: Boolean,
    ): QrAnalysis {
        val trimmed = rawPayload.trim()
        if (trimmed.isEmpty()) {
            return QrAnalysis(
                type = QrPayloadType.EMPTY,
                normalizedTarget = "",
                result = ScamCheckResult(
                    level = CheckLevel.INSUFFICIENT_INFO,
                    headline = if (vi) "Mã QR chưa có nội dung hợp lệ" else "Empty or unreadable QR payload",
                    advice = if (vi) "Hãy quét lại mã QR rõ nét hơn hoặc chọn ảnh chụp mã QR khác." else "Scan the QR code again or pick a clearer image.",
                    reasons = emptyList(),
                    extractedUrls = emptyList(),
                    sourceTag = sourceLabel(vi, "Trống"),
                ),
            )
        }

        // 1. EMVCo / VietQR bank transfer payload ("000201...")
        if (trimmed.startsWith("000201")) {
            return analyzeVietQr(trimmed, blocklist, vi)
        }

        // 2. Telephone URI
        if (trimmed.startsWith("tel:", ignoreCase = true)) {
            val number = trimmed.substringAfter(':').trim()
            val phoneRes = checkPhoneNumber(number, blocklist, savedContacts, vi).copy(
                sourceTag = sourceLabel(vi, if (vi) "Số điện thoại" else "Phone"),
            )
            return QrAnalysis(QrPayloadType.PHONE, number, phoneRes)
        }

        // 3. SMS URI ("SMSTO:0909...:message" or "sms:0909...?body=...")
        if (trimmed.startsWith("smsto:", ignoreCase = true) || trimmed.startsWith("sms:", ignoreCase = true)) {
            val rest = trimmed.substringAfter(':')
            val number = rest.substringBefore(':').substringBefore('?').trim()
            val message = when {
                ':' in rest -> rest.substringAfter(':').trim()
                "body=" in rest.lowercase() -> rest.substringAfter("body=", "").trim()
                else -> ""
            }
            val phoneRes = checkPhoneNumber(number, blocklist, savedContacts, vi)
            val bodyRes = if (message.isNotBlank()) VietnameseRiskEngine.evaluate(message, blocklist, vi) else null
            val mergedLevel = higherLevel(phoneRes.level, bodyRes?.level ?: CheckLevel.NO_KNOWN_SIGN)
            val mergedReasons = (bodyRes?.reasons.orEmpty() + phoneRes.reasons).distinct().take(3)
            val advice = when {
                bodyRes != null && mergedLevel == CheckLevel.HIGH_RISK -> bodyRes.advice
                else -> if (vi) {
                    "Mã QR này mở sẵn tin nhắn gửi tới $number. Không gửi tin nhắn kích hoạt dịch vụ lạ hoặc chuyển tiền nếu chưa xác nhận."
                } else {
                    "This QR drafts an SMS to $number. Never send unsolicited activation or transfer messages."
                }
            }
            return QrAnalysis(
                type = QrPayloadType.SMS,
                normalizedTarget = number,
                result = ScamCheckResult(
                    level = mergedLevel,
                    headline = if (mergedLevel == CheckLevel.HIGH_RISK && bodyRes != null) {
                        bodyRes.headline
                    } else if (vi) {
                        "Mã QR soạn sẵn tin nhắn SMS"
                    } else {
                        "QR drafts an SMS message"
                    },
                    advice = advice,
                    reasons = mergedReasons.ifEmpty {
                        listOf(if (vi) "Số nhận tin nhắn: $number" else "Recipient number: $number")
                    },
                    extractedUrls = bodyRes?.extractedUrls.orEmpty(),
                    sourceTag = sourceLabel(vi, "SMS"),
                ),
            )
        }

        // 4. Wi-Fi QR ("WIFI:T:WPA;S:Name;P:Pass;;")
        if (trimmed.startsWith("WIFI:", ignoreCase = true)) {
            val ssid = Regex("""(?:^|;)S:([^;]*)""").find(trimmed)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val targetName = ssid.ifBlank { if (vi) "(Không rõ tên Wi-Fi)" else "(Unnamed Wi-Fi)" }
            return QrAnalysis(
                type = QrPayloadType.WIFI,
                normalizedTarget = targetName,
                result = ScamCheckResult(
                    level = CheckLevel.NEEDS_VERIFICATION,
                    headline = if (vi) "Mã QR kết nối Wi-Fi: $targetName" else "Wi-Fi QR: $targetName",
                    advice = if (vi) {
                        "Chỉ kết nối khi đây là Wi-Fi chính thức của gia đình hoặc cửa hàng bạn đang ngồi. Tránh đăng nhập ngân hàng trên Wi-Fi lạ ngoài đường."
                    } else {
                        "Only join if this belongs to a trusted home or venue. Avoid sensitive banking on unfamiliar public Wi-Fi."
                    },
                    reasons = listOf(
                        if (vi) "Tên mạng Wi-Fi trong mã QR: $targetName" else "Network SSID in QR: $targetName",
                    ),
                    extractedUrls = emptyList(),
                    sourceTag = sourceLabel(vi, "Wi-Fi"),
                ),
            )
        }

        // 5. Direct URL or domain-only link inside QR
        val singleToken = !trimmed.contains(' ') && !trimmed.contains('\n')
        val directDomain = if (singleToken) runCatching { Domains.fromUrl(trimmed) }.getOrNull() else null
        if (directDomain != null || trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            val urlRes = checkUrlSafety(trimmed, blocklist, vi).copy(
                sourceTag = sourceLabel(vi, if (vi) "Đường dẫn" else "URL"),
            )
            val resolvedUrl = urlRes.extractedUrls.firstOrNull() ?: trimmed
            return QrAnalysis(QrPayloadType.URL, resolvedUrl, urlRes)
        }

        // 6. General text payload (may also contain embedded URLs / scams)
        val textRes = VietnameseRiskEngine.evaluate(trimmed, blocklist, vi).copy(
            sourceTag = sourceLabel(vi, if (vi) "Nội dung chữ" else "Text"),
        )
        return QrAnalysis(QrPayloadType.TEXT, trimmed, textRes)
    }

    private fun analyzeVietQr(raw: String, blocklist: Blocklist, vi: Boolean): QrAnalysis {
        val tlv = parseEmvTlv(raw)
        val hasNapasAid = tlv["38"]?.contains("A000000727", ignoreCase = true) == true ||
            raw.contains("A000000727", ignoreCase = true)
        val amountRaw = tlv["54"]?.trim()?.takeIf { it.isNotEmpty() }
        val additionalSub = tlv["62"]?.let { parseEmvTlv(it) }.orEmpty()
        val purposeNote = (additionalSub["08"] ?: additionalSub["07"] ?: additionalSub["05"])?.trim()?.takeIf { it.isNotEmpty() }
        val merchantName = tlv["59"]?.trim()?.takeIf { it.isNotEmpty() }

        val noteEval = purposeNote?.let { VietnameseRiskEngine.evaluate(it, blocklist, vi) }
        val reasons = buildList {
            if (hasNapasAid) {
                add(if (vi) "Đây là mã QR chuyển tiền ngân hàng (VietQR / NAPAS)" else "This is a VietQR / NAPAS bank transfer QR code")
            } else {
                add(if (vi) "Mã QR định dạng thanh toán chuyển khoản (EMVCo)" else "EMVCo payment transfer QR payload")
            }
            if (amountRaw != null) {
                add(if (vi) "Số tiền ghi sẵn: $amountRaw VNĐ" else "Pre-filled amount: $amountRaw VND")
            }
            if (merchantName != null) {
                add(if (vi) "Tên hiển thị trên mã QR: $merchantName" else "Display name in QR: $merchantName")
            }
            if (noteEval != null && noteEval.reasons.isNotEmpty()) {
                addAll(noteEval.reasons)
            } else if (purposeNote != null) {
                add(if (vi) "Nội dung chuyển khoản: \"$purposeNote\"" else "Transfer note: \"$purposeNote\"")
            }
        }.distinct().take(3)

        val level = if (noteEval?.level == CheckLevel.HIGH_RISK) {
            CheckLevel.HIGH_RISK
        } else {
            CheckLevel.NEEDS_VERIFICATION
        }

        val headline = when {
            level == CheckLevel.HIGH_RISK -> if (vi) "Mã QR chuyển tiền có dấu hiệu đáng ngờ" else "Suspicious payment QR detected"
            amountRaw != null -> if (vi) "Mã QR yêu cầu chuyển tiền ($amountRaw VNĐ)" else "Payment QR requesting $amountRaw VND"
            else -> if (vi) "Mã QR chuyển khoản ngân hàng (VietQR)" else "Bank transfer QR code (VietQR)"
        }

        val advice = if (vi) {
            "Không quét và chuyển tiền theo mã QR gửi qua tin nhắn lạ hoặc cuộc gọi thúc giục. Luôn đối chiếu đúng tên chủ tài khoản trong app ngân hàng và gọi xác minh người thân trước."
        } else {
            "Never pay QR codes sent in urgent unsolicited chats or calls. Verify the beneficiary name inside your bank app and call a trusted relative first."
        }

        return QrAnalysis(
            type = QrPayloadType.VIETQR_PAYMENT,
            normalizedTarget = merchantName ?: amountRaw ?: "VietQR",
            result = ScamCheckResult(
                level = level,
                headline = headline,
                advice = advice,
                reasons = reasons,
                extractedUrls = noteEval?.extractedUrls.orEmpty(),
                sourceTag = sourceLabel(vi, "VietQR"),
            ),
            paymentAmount = amountRaw,
            paymentNote = purposeNote,
        )
    }

    internal fun parseEmvTlv(payload: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        var idx = 0
        while (idx + 4 <= payload.length) {
            val tag = payload.substring(idx, idx + 2)
            val lenStr = payload.substring(idx + 2, idx + 4)
            val len = lenStr.toIntOrNull() ?: break
            val start = idx + 4
            val end = start + len
            if (len < 0 || end > payload.length) break
            result[tag] = payload.substring(start, end)
            idx = end
        }
        return result
    }

    private fun higherLevel(a: CheckLevel, b: CheckLevel): CheckLevel = when {
        a == CheckLevel.HIGH_RISK || b == CheckLevel.HIGH_RISK -> CheckLevel.HIGH_RISK
        a == CheckLevel.NEEDS_VERIFICATION || b == CheckLevel.NEEDS_VERIFICATION -> CheckLevel.NEEDS_VERIFICATION
        a == CheckLevel.ERROR || b == CheckLevel.ERROR -> CheckLevel.ERROR
        else -> a
    }

    private fun sourceLabel(vi: Boolean, detail: String): String =
        if (vi) "Quét mã QR ($detail)" else "QR Check ($detail)"

    /**
     * Preserve full online/local/hybrid metadata, [AnalysisStatus], performed/unavailable checks,
     * and evidence when a QR payload resolves to a URL evaluated by [UrlReputationChecker].
     */
    fun composeQrUrlResult(
        rep: ScamCheckResult,
        vi: Boolean,
    ): ScamCheckResult {
        val qrPrefix = if (vi) "Mã QR" else "QR"
        val combinedTag = if (rep.sourceTag.isNotBlank()) "$qrPrefix · ${rep.sourceTag}" else sourceLabel(vi, "URL")
        val combinedSource = when (rep.analysisSource.lowercase()) {
            "hybrid" -> "qr_hybrid"
            "online" -> "qr_online"
            "local" -> "qr_local"
            else -> rep.analysisSource.ifBlank { "qr_local" }
        }
        return rep.copy(
            sourceTag = combinedTag,
            checksPerformed = (listOf("qr_decode") + rep.checksPerformed).distinct(),
            analysisSource = combinedSource,
        )
    }
}
