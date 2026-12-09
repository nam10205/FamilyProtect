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
    fun detectsZaloIncomingCall() {
        assertTrue(NotifScanner.isZaloCall("call", "Minh", ""))
        assertTrue(NotifScanner.isZaloCall(null, "Nguyễn Văn A", "Cuộc gọi video đến"))
        assertFalse(NotifScanner.isZaloCall("msg", "Minh", "Chiều nay về nhé"))
    }

    @Test
    fun mapsAppNamesCorrectly() {
        assertEquals("Zalo", NotifScanner.appDisplayName("com.zing.zalo"))
        assertEquals("Messenger", NotifScanner.appDisplayName("com.facebook.orca"))
        assertEquals("Tin nhắn", NotifScanner.appDisplayName("com.google.android.apps.messaging"))
    }
}
