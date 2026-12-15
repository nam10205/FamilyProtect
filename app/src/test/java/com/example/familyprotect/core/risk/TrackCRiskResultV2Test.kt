package com.example.familyprotect.core.risk

import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.BlocklistDelta
import com.example.familyprotect.core.Risk
import com.example.familyprotect.core.UrlVerdict
import com.example.familyprotect.ui.AnalysisStatus
import com.example.familyprotect.ui.CheckLevel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackCRiskResultV2Test {

    private val emptyBlocklist = object : Blocklist {
        override val version: Int = 1
        override fun isBlocked(domain: String) = false
        override fun isPhoneBlocked(phone: String) = false
        override fun apply(delta: BlocklistDelta) = Unit
        override fun check(text: String): Risk = Risk(0, emptyList(), emptyList())
    }

    @Test
    fun timeoutOnShortlinkMarksPartialAndNeverClaimsRedirectChecked() = runTest {
        val res = UrlReputationChecker.evaluateUrl(
            rawInput = "https://bit.ly/slow-redirect",
            blocklist = emptyBlocklist,
            vi = true,
            remoteLookup = {
                UrlVerdict(
                    finalUrl = "https://bit.ly/slow-redirect",
                    domain = "bit.ly",
                    blocked = false,
                    redirectHops = 0,
                    checkedSources = listOf("server_blocklist", "domain_heuristics"),
                    signals = listOf("unexpanded_shortlink"),
                    riskLevel = "needs_verification",
                    analysisStatus = "partial",
                    checksPerformed = listOf("server_blocklist", "domain_heuristics"),
                    checksUnavailable = listOf("redirect_expansion_timeout"),
                    redirectStatus = "timeout",
                    evidence = listOf("redirect_expansion_timed_out"),
                    onlineChecked = true,
                )
            },
        )
        assertEquals(AnalysisStatus.PARTIAL, res.analysisStatus)
        assertEquals(CheckLevel.NEEDS_VERIFICATION, res.level)
        assertFalse("redirect_expansion" in res.checksPerformed)
        assertTrue("redirect_expansion_timeout" in res.checksUnavailable)
    }

    @Test
    fun qrUrlCompositionPreservesHybridMetadataAndPartialStatus() = runTest {
        val rep = UrlReputationChecker.evaluateUrl(
            rawInput = "https://bit.ly/qr-test",
            blocklist = emptyBlocklist,
            vi = true,
            remoteLookup = {
                UrlVerdict(
                    finalUrl = "https://dichvucong.gov.vn/portal",
                    domain = "dichvucong.gov.vn",
                    blocked = false,
                    redirectHops = 1,
                    checkedSources = listOf("redirect_expansion", "server_blocklist"),
                    signals = listOf("redirected_domain"),
                    riskLevel = "needs_verification",
                    analysisStatus = "complete",
                    checksPerformed = listOf("redirect_expansion", "server_blocklist"),
                    checksUnavailable = emptyList(),
                    redirectStatus = "ok",
                    evidence = listOf("redirect:bit.ly->dichvucong.gov.vn"),
                    onlineChecked = true,
                )
            },
        )
        val composed = QrPayloadAnalyzer.composeQrUrlResult(rep, vi = true)
        assertEquals("qr_hybrid", composed.analysisSource)
        assertEquals(AnalysisStatus.COMPLETE, composed.analysisStatus)
        assertTrue("qr_decode" in composed.checksPerformed)
        assertTrue("redirect_expansion" in composed.checksPerformed)
        assertTrue(composed.sourceTag.startsWith("Mã QR · "))
    }

    @Test
    fun neutralUnknownUrlOnlyPromptsVerificationInsteadOfSafeVerdict() {
        val res = VietnameseRiskEngine.evaluate("https://unfamiliar-shop.example/promo", emptyBlocklist, vi = true)
        assertEquals(CheckLevel.NEEDS_VERIFICATION, res.level)
        assertEquals(AnalysisStatus.PARTIAL, res.analysisStatus)
        assertTrue("online_url_reputation" in res.checksUnavailable)
        assertTrue("message_context" in res.checksUnavailable)
    }
}
