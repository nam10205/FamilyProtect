package com.example.familyprotect.core.risk

import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.BlocklistDelta
import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.Risk
import com.example.familyprotect.ui.CheckLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QrPayloadAnalyzerTest {

    private val blocklist = object : Blocklist {
        override val version: Int = 1
        override fun isBlocked(domain: String) = domain == "evil-scam.vn"
        override fun isPhoneBlocked(phone: String) = phone == "0899123456"
        override fun apply(delta: BlocklistDelta) = Unit
        override fun check(text: String): Risk = Risk(0, emptyList(), emptyList())
    }

    private val contacts = listOf(FamilyContact("Minh", "0912345678", "Con trai"))

    @Test
    fun detectsVietQrTransferWithAmountAndNoteAndFlagsCautionOrHighRisk() {
        val vietQr = "00020101021238540010A00000072701240006970436011010123456780208QRIBFTTA530370454065000005802VN62200816Nop phi xac minh6304ABCD"
        val analysis = QrPayloadAnalyzer.analyze(vietQr, blocklist, contacts, vi = true)

        assertEquals(QrPayloadType.VIETQR_PAYMENT, analysis.type)
        assertEquals("500000", analysis.paymentAmount)
        assertEquals("Nop phi xac minh", analysis.paymentNote)
        assertTrue(
            "Expected NEEDS_VERIFICATION or HIGH_RISK for transfer QR with 'Nop phi xac minh', got ${analysis.result.level}",
            analysis.result.level == CheckLevel.NEEDS_VERIFICATION || analysis.result.level == CheckLevel.HIGH_RISK,
        )
        assertTrue(analysis.result.reasons.any { "VietQR" in it || "500000" in it })
    }

    @Test
    fun detectsPhishingUrlInsideQrCode() {
        val analysis = QrPayloadAnalyzer.analyze("https://vcb-xacthuc.xyz/login", blocklist, contacts, vi = true)

        assertEquals(QrPayloadType.URL, analysis.type)
        assertEquals(CheckLevel.HIGH_RISK, analysis.result.level)
        assertEquals("https://vcb-xacthuc.xyz/login", analysis.normalizedTarget)
    }

    @Test
    fun detectsBlockedPhoneInTelAndRiskySmsQr() {
        val telAnalysis = QrPayloadAnalyzer.analyze("tel:+84899123456", blocklist, contacts, vi = true)
        assertEquals(QrPayloadType.PHONE, telAnalysis.type)
        assertEquals(CheckLevel.HIGH_RISK, telAnalysis.result.level)

        val smsAnalysis = QrPayloadAnalyzer.analyze(
            "SMSTO:0909111222:Chuyen khoan gap vao stk 123456789 tai https://vcb-fake.xyz",
            blocklist,
            contacts,
            vi = true,
        )
        assertEquals(QrPayloadType.SMS, smsAnalysis.type)
        assertEquals(CheckLevel.HIGH_RISK, smsAnalysis.result.level)
    }

    @Test
    fun detectsWifiQrAsVerificationNeededInsteadOfSafe() {
        val wifi = QrPayloadAnalyzer.analyze("WIFI:T:WPA;S:FreeBankWifi;P:12345678;;", blocklist, contacts, vi = true)
        assertEquals(QrPayloadType.WIFI, wifi.type)
        assertEquals("FreeBankWifi", wifi.normalizedTarget)
        assertEquals(CheckLevel.NEEDS_VERIFICATION, wifi.result.level)
    }

    @Test
    fun rejectsBlankQrWithInsufficientInfo() {
        val empty = QrPayloadAnalyzer.analyze("   ", blocklist, contacts, vi = true)
        assertEquals(QrPayloadType.EMPTY, empty.type)
        assertEquals(CheckLevel.INSUFFICIENT_INFO, empty.result.level)
    }
}
