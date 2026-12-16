package com.example.familyprotect.shield

import com.example.familyprotect.core.UrlVerdict
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NotifScannerTest {
    private val rules = RuleEngine(File("src/main/assets/shield/rules_vn.json").readText())
    private val blocklist = BlocklistImpl(
        domains = sequenceOf("vneid-gov.com"),
        phones = emptySequence(),
        rules = rules,
    )

    @Test
    fun expandsShortUrlAndScoresBlockedVerdict() = runTest {
        val risk = NotifScanner.evaluateMessage(
            text = "Xem tai bit.ly/3abc",
            blocklist = blocklist,
            expandShortUrl = {
                UrlVerdict(
                    finalUrl = "https://scam-short.top/login",
                    domain = "scam-short.top",
                    blocked = true,
                    reason = "demo",
                )
            },
        )
        assertTrue(risk.score >= 100)
        assertTrue("blocklisted" in risk.matched)
        assertTrue("https://scam-short.top/login" in risk.urls)
    }

    @Test
    fun ignoresChatMessageMentioningCallWithoutOngoingOrFullScreen() {
        assertFalse(
            NotifScanner.isZaloCall(
                category = "msg",
                title = "Minh",
                text = "Mai có cuộc gọi họp nhé",
                ongoing = false,
                hasFullScreen = false,
            ),
        )
        assertFalse(
            NotifScanner.isZaloCall(
                category = null,
                title = "Nguyễn Văn A",
                text = "Cuộc gọi video đến",
                ongoing = false,
                hasFullScreen = false,
            ),
        )
    }

    @Test
    fun ignoresMissedZaloCallsEvenWithCallCategory() {
        assertFalse(
            NotifScanner.isZaloCall(
                category = "call",
                title = "Minh",
                text = "Cuộc gọi nhỡ",
                ongoing = false,
                hasFullScreen = false,
            ),
        )
        assertFalse(
            NotifScanner.isZaloCall(
                category = "call",
                title = "Minh",
                text = "Cuoc goi nho",
                ongoing = true,
                hasFullScreen = true,
            ),
        )
        assertFalse(
            NotifScanner.isZaloCall(
                category = "call",
                title = "Minh",
                text = "Missed voice call",
                ongoing = false,
                hasFullScreen = false,
            ),
        )
    }

    @Test
    fun detectsZaloIncomingCallByCategoryOrOngoingFlags() {
        assertTrue(
            NotifScanner.isZaloCall(
                category = "call",
                title = "Minh",
                text = "Cuộc gọi thoại đến",
                ongoing = false,
                hasFullScreen = false,
            ),
        )
        assertTrue(
            NotifScanner.isZaloCall(
                category = null,
                title = "Nguyễn Văn A",
                text = "Đang gọi video",
                ongoing = true,
                hasFullScreen = false,
            ),
        )
        assertTrue(
            NotifScanner.isZaloCall(
                category = null,
                title = "Nguyễn Văn A",
                text = "Cuộc gọi video đến",
                ongoing = false,
                hasFullScreen = true,
            ),
        )
    }

    @Test
    fun mapsAppNamesCorrectly() {
        assertEquals("Zalo", NotifScanner.appDisplayName("com.zing.zalo"))
        assertEquals("Messenger", NotifScanner.appDisplayName("com.facebook.orca"))
        assertEquals("Tin nhắn", NotifScanner.appDisplayName("com.google.android.apps.messaging"))
    }

    @Test
    fun disabledWebBlockSkipsMessageEvaluationAndDnsBlock() = runTest {
        val risk = NotifScanner.evaluateMessage(
            text = "Xem tai https://vneid-gov.com/xac-thuc",
            blocklist = blocklist,
            expandShortUrl = { error("should not expand") },
            enabled = false,
        )
        assertEquals(0, risk.score)
        assertTrue(risk.matched.isEmpty())
        assertTrue(risk.urls.isEmpty())

        assertTrue(DnsVpnService.shouldBlockDomain("vneid-gov.com", webBlockEnabled = true) { true })
        assertFalse(DnsVpnService.shouldBlockDomain("vneid-gov.com", webBlockEnabled = false) { true })
    }

    @Test
    fun resolvesStartedAtTimestampWithinValidRange() {
        val now = 1_000_000L
        assertEquals(900_000L, NotifScanner.resolveStartedAt(900_000L, now))
        assertEquals(now, NotifScanner.resolveStartedAt(now, now))
        assertEquals(now, NotifScanner.resolveStartedAt(0L, now))
        assertEquals(now, NotifScanner.resolveStartedAt(-5L, now))
        assertEquals(now, NotifScanner.resolveStartedAt(now + 1000L, now))
    }

    @Test
    fun detectsQrScanPromptsWithAccentFolding() {
        assertTrue(NotifScanner.hasQrScanPrompt("Bà quét mã này để nhận quà nhé"))
        assertTrue(NotifScanner.hasQrScanPrompt("Quét QR xác thực tài khoản"))
        assertTrue(NotifScanner.hasQrScanPrompt("Please scan QR code now"))
        assertFalse(NotifScanner.hasQrScanPrompt("Chiều nay con về ăn cơm"))
        assertFalse(NotifScanner.hasQrScanPrompt(""))
    }
}
