package com.example.familyprotect.core.risk

import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.BlocklistDelta
import com.example.familyprotect.core.Risk
import com.example.familyprotect.core.UrlVerdict
import com.example.familyprotect.ui.CheckLevel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlReputationCheckerTest {

    private val emptyBlocklist = object : Blocklist {
        override val version: Int = 1
        override fun isBlocked(domain: String) = false
        override fun isPhoneBlocked(phone: String) = false
        override fun apply(delta: BlocklistDelta) = Unit
        override fun check(text: String): Risk = Risk(0, emptyList(), emptyList())
    }

    @Test
    fun upgradesShortenedLinkWhenServerRedirectResolvesToApkPhishing() = runTest {
        val result = UrlReputationChecker.evaluateUrl(
            rawInput = "https://bit.ly/cap-nhat",
            blocklist = emptyBlocklist,
            vi = true,
            remoteLookup = {
                UrlVerdict(
                    finalUrl = "https://dvc-vn.top/app.apk",
                    domain = "dvc-vn.top",
                    blocked = false,
                    reason = "direct_apk_download",
                    redirectHops = 1,
                    checkedSources = listOf("redirect_expansion", "server_blocklist", "domain_heuristics"),
                    signals = listOf("direct_apk_download", "suspicious_tld", "redirected_domain"),
                    riskLevel = "high_risk",
                    onlineChecked = true,
                )
            },
        )

        assertEquals(CheckLevel.HIGH_RISK, result.level)
        assertEquals(listOf("https://dvc-vn.top/app.apk"), result.extractedUrls)
        assertTrue(result.sourceTag.contains("Máy chủ"))
        assertTrue(result.reasons.size in 1..3)
        assertTrue(result.reasons.any { "APK" in it || ".apk" in it })
    }

    @Test
    fun fallsBackHonestlyToLocalCheckWhenOffline() = runTest {
        val result = UrlReputationChecker.evaluateUrl(
            rawInput = "https://bit.ly/offline-test",
            blocklist = emptyBlocklist,
            vi = true,
            remoteLookup = {
                UrlVerdict(
                    finalUrl = "https://bit.ly/offline-test",
                    domain = "bit.ly",
                    blocked = false,
                    onlineChecked = false,
                )
            },
        )

        assertEquals(CheckLevel.NEEDS_VERIFICATION, result.level)
        assertTrue(result.sourceTag.contains("ngoại tuyến"))
    }

    @Test
    fun surfacesGoogleSafeBrowsingSourceOnlyWhenActuallyChecked() = runTest {
        val result = UrlReputationChecker.evaluateUrl(
            rawInput = "https://vcb-login.top",
            blocklist = emptyBlocklist,
            vi = true,
            remoteLookup = {
                UrlVerdict(
                    finalUrl = "https://vcb-login.top",
                    domain = "vcb-login.top",
                    blocked = true,
                    reason = "blocklist",
                    redirectHops = 0,
                    checkedSources = listOf("redirect_expansion", "server_blocklist", "google_safe_browsing"),
                    signals = listOf("google_safe_browsing_match"),
                    riskLevel = "high_risk",
                    onlineChecked = true,
                )
            },
        )

        assertEquals(CheckLevel.HIGH_RISK, result.level)
        assertTrue(result.sourceTag.contains("Safe Browsing"))
        assertTrue(result.reasons.any { "Safe Browsing" in it || "chặn" in it })
    }
}
