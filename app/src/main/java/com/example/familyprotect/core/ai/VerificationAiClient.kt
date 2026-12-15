package com.example.familyprotect.core.ai

import android.graphics.Bitmap
import android.util.Base64
import com.example.familyprotect.core.AccountStore
import com.example.familyprotect.core.AiVerificationBriefResp
import com.example.familyprotect.core.Backend
import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.PrivacyPolicyEngine
import com.example.familyprotect.core.verification.AiVerificationBrief
import com.example.familyprotect.core.verification.VerificationCase
import com.example.familyprotect.core.verification.VerificationScenario
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * Privacy-preserving client wrapper around Backend AI Gateway.
 * Always scrubs OTP/STK/URL tokens locally, never transmits phone numbers or local secret clues,
 * and returns null gracefully on offline / disabled / error conditions so local verification runs uninterrupted.
 */
object VerificationAiClient {
    private const val MAX_TEXT_CHARS = 1_500
    private const val MAX_IMAGE_DIM_PX = 1_024
    private const val JPEG_QUALITY = 75

    fun sanitizeTextForAi(raw: String): String =
        PrivacyPolicyEngine.redactSensitiveText(raw, maxLen = MAX_TEXT_CHARS)

    /**
     * Extracts ONLY names and relations (never phone numbers or secret clues)
     * so AI can disambiguate claimed family identities without exposing contact numbers.
     */
    fun buildSafeFamilyHints(contacts: List<FamilyContact>): List<String> = contacts
        .flatMap { c ->
            listOf(c.name, c.relation)
        }
        .map { token ->
            token.replace(Regex("""\d+"""), "")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .take(30)
        }
        .filter { it.length >= 2 }
        .distinctBy { it.lowercase() }
        .take(8)

    fun encodeBitmapForAi(bitmap: Bitmap): String? = runCatching {
        val maxSide = max(bitmap.width, bitmap.height)
        val scaled = if (maxSide > MAX_IMAGE_DIM_PX && maxSide > 0) {
            val scale = MAX_IMAGE_DIM_PX.toFloat() / maxSide.toFloat()
            val w = (bitmap.width * scale).toInt().coerceAtLeast(1)
            val h = (bitmap.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        if (scaled !== bitmap) scaled.recycle()
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()

    suspend fun analyzeText(
        rawInput: String,
        contacts: List<FamilyContact>,
        language: String = "vi",
        aiEnabled: Boolean = AccountStore.aiAssistEnabledFlow.value,
        remoteCall: suspend (text: String, hints: List<String>, lang: String) -> AiVerificationBriefResp? =
            Backend::requestAiVerificationBrief,
    ): AiVerificationBrief? {
        if (!aiEnabled) return null
        val redacted = sanitizeTextForAi(rawInput)
        if (redacted.isBlank()) return null
        val hints = buildSafeFamilyHints(contacts)
        val resp = runCatching { remoteCall(redacted, hints, language) }.getOrNull() ?: return null
        return mapIfEnhanced(resp)
    }

    suspend fun analyzeScreenshot(
        bitmap: Bitmap?,
        ocrText: String,
        contacts: List<FamilyContact>,
        language: String = "vi",
        aiEnabled: Boolean = AccountStore.aiAssistEnabledFlow.value,
        remoteCall: suspend (
            imageBase64: String,
            mimeType: String,
            ocrFallbackText: String,
            hints: List<String>,
            lang: String,
        ) -> AiVerificationBriefResp? = Backend::requestAiScreenshotAnalysis,
        textRemoteCall: suspend (text: String, hints: List<String>, lang: String) -> AiVerificationBriefResp? =
            Backend::requestAiVerificationBrief,
    ): AiVerificationBrief? {
        if (!aiEnabled) return null
        if (bitmap == null) {
            return analyzeText(
                rawInput = ocrText,
                contacts = contacts,
                language = language,
                aiEnabled = true,
                remoteCall = textRemoteCall,
            )
        }
        val b64 = encodeBitmapForAi(bitmap) ?: return analyzeText(
            rawInput = ocrText,
            contacts = contacts,
            language = language,
            aiEnabled = true,
            remoteCall = textRemoteCall,
        )
        val redactedOcr = sanitizeTextForAi(ocrText)
        val hints = buildSafeFamilyHints(contacts)
        val resp = runCatching {
            remoteCall(b64, "image/jpeg", redactedOcr, hints, language)
        }.getOrNull() ?: return null
        return mapIfEnhanced(resp)
    }

    internal fun mapIfEnhanced(resp: AiVerificationBriefResp): AiVerificationBrief? {
        if (!resp.status.equals("AI_ENHANCED", ignoreCase = true)) return null
        return AiVerificationBrief(
            provider = resp.provider,
            model = resp.model,
            scenario = resp.scenario,
            claimedIdentity = resp.claimedIdentity,
            claimedRelation = resp.claimedRelation,
            requestedAction = resp.requestedAction,
            amountHint = resp.amountHint,
            asksThirdPartyRecipient = resp.asksThirdPartyRecipient,
            manipulationTactics = resp.manipulationTactics,
            visualForgeryCues = resp.visualForgeryCues,
            plainSummaryForSenior = resp.plainSummaryForSenior,
            suggestedCallScript = resp.suggestedCallScript,
            supporterBrief = resp.supporterBrief,
            latencyMs = resp.latencyMs,
        )
    }

    /** Local preview brief shown ONLY in Demo Mode to showcase AI Verification Intelligence offline. */
    fun demoBriefForCase(vc: VerificationCase, vi: Boolean): AiVerificationBrief = when (vc.scenario) {
        VerificationScenario.FAMILY_IMPERSONATION -> AiVerificationBrief(
            provider = "gemini",
            model = "gemini-2.5-flash",
            scenario = vc.scenario.name,
            claimedIdentity = vc.claimedIdentity.ifBlank { "Minh" },
            claimedRelation = if (vi) "Con trai" else "Son",
            requestedAction = if (vi) "Nhờ chuyển tiền vào tài khoản khác" else "Transfer money to another account",
            amountHint = vc.requestedAmountHint ?: "15 triệu",
            asksThirdPartyRecipient = true,
            manipulationTactics = if (vi) {
                listOf("Tạo lý do đổi số / mất máy", "Thúc giục chuyển tiền gấp", "Nhờ chuyển qua tài khoản bên thứ ba")
            } else {
                listOf("New-number excuse", "Urgent transfer pressure", "Third-party beneficiary account")
            },
            plainSummaryForSenior = if (vi) {
                "Tin nhắn có dấu hiệu giả danh người thân báo đổi số để nhờ chuyển tiền gấp. Bác hãy gọi lại đúng số cũ đã lưu trước khi làm bất kỳ thao tác nào."
            } else {
                "This message looks like a relative impersonation asking for urgent money from a new number. Call their saved number first."
            },
            suggestedCallScript = if (vi) {
                "Con có vừa nhắn đổi số nhờ mẹ chuyển ${vc.requestedAmountHint ?: "15 triệu"} sang tài khoản khác không?"
            } else {
                "Did you just text from a new number asking me to send ${vc.requestedAmountHint ?: "money"} to another account?"
            },
            supporterBrief = if (vi) {
                "Nghi giả danh người thân nhắn số mới đòi chuyển tiền gấp — cần hỏi chéo xem đúng yêu cầu thật không."
            } else {
                "Suspected family impersonation from a new number asking for urgent money — please cross-check."
            },
        )

        VerificationScenario.AUTHORITY_PRESSURE,
        VerificationScenario.EXTERNAL_APP_INSTALL -> AiVerificationBrief(
            provider = "gemini",
            model = "gemini-2.5-flash",
            scenario = vc.scenario.name,
            requestedAction = if (vi) "Yêu cầu làm việc trực tuyến hoặc cài ứng dụng ngoài" else "Online investigation or sideloaded app request",
            manipulationTactics = if (vi) {
                listOf("Gây sợ hãi danh nghĩa cơ quan nhà nước", "Yêu cầu giữ bí mật hoặc cài app ngoài CH Play")
            } else {
                listOf("Authority intimidation", "Secrecy or sideloaded APK pressure")
            },
            visualForgeryCues = if (vi) listOf("Kiểu văn bản/thông báo thường bị chỉnh sửa dấu đỏ giả mạo") else listOf("Common spoofed official notice layout"),
            plainSummaryForSenior = if (vi) {
                "Công an, tòa án và cơ quan thuế không làm việc qua Zalo hay yêu cầu cài tệp .apk. Bác hãy giữ bình tĩnh và kiểm tra qua 113 hoặc con cháu."
            } else {
                "Authorities never summon or request app installs over chat. Stay calm and verify via 113 or family."
            },
            suggestedCallScript = if (vi) {
                "Bác vừa nhận được yêu cầu tự xưng cơ quan nhà nước bảo làm theo hướng dẫn trên điện thoại, con kiểm tra giúp bác nhé?"
            } else {
                "Someone claiming to be an official contacted me on my phone — can you help check if this is real?"
            },
            supporterBrief = if (vi) {
                "Bố/mẹ nhận yêu cầu tự xưng cơ quan nhà nước hoặc đòi cài app lạ — cần kiểm chứng giúp ngay."
            } else {
                "Parent received an authority impersonation or APK install request — please help verify."
            },
        )

        else -> AiVerificationBrief(
            provider = "gemini",
            model = "gemini-2.5-flash",
            scenario = vc.scenario.name,
            requestedAction = if (vi) "Yêu cầu xác thực / chuyển tiền" else "Verification or money transfer request",
            amountHint = vc.requestedAmountHint,
            asksThirdPartyRecipient = vc.asksThirdPartyRecipient,
            manipulationTactics = if (vi) {
                listOf("Thúc giục xử lý ngay", "Đưa đường dẫn hoặc tài khoản chưa kiểm chứng")
            } else {
                listOf("Urgency cue", "Unverified link or recipient")
            },
            plainSummaryForSenior = if (vi) {
                "Yêu cầu này cần được đối chiếu trực tiếp qua kênh chính thức hoặc hỏi lại người thân trước khi chuyển tiền."
            } else {
                "This request needs direct verification via an official channel or family before acting."
            },
            suggestedCallScript = if (vi) {
                "Yêu cầu này có đúng thật không, hay là tin nhắn giả mạo để lấy tiền / thông tin?"
            } else {
                "Is this request actually real, or is someone trying to spoof it?"
            },
            supporterBrief = if (vi) {
                "Cần người thân kiểm chứng giúp một yêu cầu nhạy cảm trước khi thực hiện."
            } else {
                "Need family help verifying a sensitive request before acting."
            },
        )
    }
}
