package com.example.familyprotect.ui

import com.example.familyprotect.core.Blocklist
import com.example.familyprotect.core.BlocklistDelta
import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.Risk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScamCheckerTest {
    private val fakeBlocklist = object : Blocklist {
        override val version: Int = 1
        override fun isBlocked(domain: String) = domain == "evil-scam.vn"
        override fun isPhoneBlocked(phone: String) = phone == "0899123456"
        override fun apply(delta: BlocklistDelta) = Unit
        override fun check(text: String): Risk = if ("evil-scam.vn" in text) {
            Risk(score = 100, matched = listOf("blocklisted"), urls = listOf("https://evil-scam.vn"))
        } else {
            Risk(0, emptyList(), emptyList())
        }
    }

    @Test
    fun flagsFamilyImpersonationWithClearHeadlineAndMaxThreeReasons() {
        val result = checkSuspiciousContent(
            input = "Mẹ ơi con đây, máy con bị rơi mất rồi nên dùng số mới 0909111222. Mẹ chuyển tiền gấp 15 triệu cho con nhé.",
            blocklist = fakeBlocklist,
            vi = true,
        )
        assertEquals(CheckLevel.HIGH_RISK, result.level)
        assertEquals("Có dấu hiệu giả danh người thân", result.headline)
        assertTrue(result.reasons.size in 1..3)
    }

    @Test
    fun flagsFakeBankXyzLink() {
        val result = checkSuspiciousContent(
            input = "VCB thông báo tài khoản tạm khóa. Truy cập vcb-xacthuc-24h.xyz để mở lại ngay.",
            blocklist = fakeBlocklist,
            vi = true,
        )
        assertEquals(CheckLevel.HIGH_RISK, result.level)
        assertTrue(result.reasons.isNotEmpty() && result.reasons.size <= 3)
    }

    @Test
    fun returnsNeedsVerificationForSingleModerateCue() {
        val result = checkSuspiciousContent(
            input = "Con vừa đổi số mới này nha, chiều rảnh nói chuyện.",
            blocklist = fakeBlocklist,
            vi = true,
        )
        assertEquals(CheckLevel.NEEDS_VERIFICATION, result.level)
        assertEquals("Cần xác minh thêm", result.headline)
        assertTrue(result.reasons.size == 1)
    }

    @Test
    fun returnsInsufficientInfoWhenInputTooShort() {
        val result = checkSuspiciousContent(
            input = "alo",
            blocklist = fakeBlocklist,
            vi = true,
        )
        assertEquals(CheckLevel.INSUFFICIENT_INFO, result.level)
        assertEquals("Chưa đủ thông tin để đánh giá", result.headline)
    }

    @Test
    fun returnsNoKnownSignHonestlyWithoutOverclaimingSafety() {
        val result = checkSuspiciousContent(
            input = "Mẹ ơi chiều nay 6 giờ con ghé qua ăn cơm cùng bố mẹ nhé.",
            blocklist = fakeBlocklist,
            vi = true,
        )
        assertEquals(CheckLevel.NO_KNOWN_SIGN, result.level)
        assertEquals("Chưa phát hiện dấu hiệu đã biết", result.headline)
        assertTrue(result.advice.contains("không đồng nghĩa", ignoreCase = true))
    }

    @Test
    fun returnsErrorWhenBlocklistThrowsInsteadOfFallingBackToSafe() {
        val throwingBlocklist = object : Blocklist {
            override val version = 1
            override fun isBlocked(domain: String) = false
            override fun isPhoneBlocked(phone: String) = false
            override fun apply(delta: BlocklistDelta) = Unit
            override fun check(text: String): Risk = throw IllegalStateException("disk error")
        }
        val result = checkSuspiciousContent("VCB thông báo kiểm tra tài khoản", throwingBlocklist, vi = true)
        assertEquals(CheckLevel.ERROR, result.level)
        assertEquals("Không kiểm tra được do lỗi", result.headline)
    }

    @Test
    fun checkPhoneNumberCoversBlocklistSavedContactAndUnknownHonestly() {
        val saved = listOf(FamilyContact("Minh", "0912 345 678", "Con trai"))

        val shortRes = checkPhoneNumber("0912", fakeBlocklist, saved, vi = true)
        assertEquals(CheckLevel.INSUFFICIENT_INFO, shortRes.level)

        val blockedRes = checkPhoneNumber("0899 123 456", fakeBlocklist, saved, vi = true)
        assertEquals(CheckLevel.HIGH_RISK, blockedRes.level)

        val savedRes = checkPhoneNumber("0912345678", fakeBlocklist, saved, vi = true)
        assertEquals(CheckLevel.NO_KNOWN_SIGN, savedRes.level)
        assertTrue(savedRes.headline.contains("Minh"))

        val unknownRes = checkPhoneNumber("0909 555 888", fakeBlocklist, saved, vi = true)
        assertEquals(CheckLevel.NO_KNOWN_SIGN, unknownRes.level)
        assertTrue(unknownRes.advice.contains("không đồng nghĩa", ignoreCase = true))
    }

    @Test
    fun checkUrlSafetyFlagsLookalikeDomainsShortenersAndInvalidInputs() {
        val badUrl = checkUrlSafety("https://vcb-xacthuc-24h.xyz", fakeBlocklist, vi = true)
        assertEquals(CheckLevel.HIGH_RISK, badUrl.level)
        assertEquals(listOf("https://vcb-xacthuc-24h.xyz"), badUrl.extractedUrls)

        val shortener = checkUrlSafety("https://bit.ly/3abc99", fakeBlocklist, vi = true)
        assertEquals(CheckLevel.NEEDS_VERIFICATION, shortener.level)

        val official = checkUrlSafety("https://dichvucong.gov.vn", fakeBlocklist, vi = true)
        assertEquals(CheckLevel.NO_KNOWN_SIGN, official.level)

        val invalid = checkUrlSafety("khong phai link", fakeBlocklist, vi = true)
        assertEquals(CheckLevel.INSUFFICIENT_INFO, invalid.level)
    }

    @Test
    fun guidedAssessmentEvaluatesZeroTypingSituationsAndUrgency() {
        val scamCall = assessGuidedSituation(GuidedSituation.SUSPICIOUS_CALL, listOf(0, 0, 1), vi = true)
        assertEquals(CheckLevel.HIGH_RISK, scamCall.level)
        assertFalse(scamCall.urgentIncident)

        val urgentMoney = assessGuidedSituation(GuidedSituation.MONEY_REQUEST, listOf(1, 0, 0), vi = true)
        assertEquals(CheckLevel.HIGH_RISK, urgentMoney.level)
        assertTrue(urgentMoney.urgentIncident)

        val urgentApk = assessGuidedSituation(GuidedSituation.APP_INSTALL, listOf(0, 0, 0), vi = true)
        assertEquals(CheckLevel.HIGH_RISK, urgentApk.level)
        assertTrue(urgentApk.urgentIncident)
    }
}
