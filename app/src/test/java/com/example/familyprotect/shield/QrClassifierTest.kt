package com.example.familyprotect.shield

import com.example.familyprotect.core.UrlVerdict
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class QrClassifierTest {
    private fun assetFile(path: String): File {
        val candidates = listOf(
            File("src/main/assets/$path"),
            File("app/src/main/assets/$path"),
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $path in ${File(".").absolutePath}")
    }

    private val banks: Map<String, String> by lazy {
        QrClassifier.parseBanks(assetFile("shield/vn_banks.json").readText())
    }

    private val blocklist: BlocklistImpl by lazy {
        val rules = RuleEngine(assetFile("shield/rules_vn.json").readText())
        BlocklistImpl(
            domains = sequenceOf("vneid-gov.com"),
            phones = emptySequence(),
            rules = rules,
        )
    }

    private suspend fun classify(
        raw: String,
        bad: Set<String> = emptySet(),
        checkUrl: suspend (String) -> UrlVerdict = { url ->
            UrlVerdict(finalUrl = url, domain = Domains.fromUrl(url).orEmpty(), blocked = false)
        },
    ): QrVerdict = QrClassifier.classify(
        raw = raw,
        blocklist = blocklist,
        checkUrl = checkUrl,
        banks = banks,
        badAccounts = bad,
    )

    private fun vietQr(bin: String, acc: String, amount: String? = null): String {
        val inner = "00${"%02d".format(bin.length)}$bin" + "01${"%02d".format(acc.length)}$acc"
        val t38 = "0010A000000727" + "01${"%02d".format(inner.length)}$inner" + "0208QRIBFTTA"
        val amtTag = amount?.let { "54${"%02d".format(it.length)}$it" }.orEmpty()
        val body = "000201010211" + "38${"%02d".format(t38.length)}$t38" + "5303704" + amtTag + "5802VN" + "6304"
        return body + "%04X".format(EmvQr.crc16(body))
    }

    @Test
    fun transfer_parsed() = runTest {
        val v = classify(vietQr("970436", "0123456789", amount = "500000")) as QrVerdict.Transfer
        assertEquals("970436", v.bin)
        assertEquals("Vietcombank", v.bank)
        assertEquals("0123456789", v.account)
        assertEquals("500000", v.amount)
        assertEquals(QrLevel.NEUTRAL, v.level)
    }

    @Test
    fun transfer_unknown_bin_keeps_null_bank() = runTest {
        val v = classify(vietQr("999999", "12345")) as QrVerdict.Transfer
        assertEquals("999999", v.bin)
        assertNull(v.bank)
        assertEquals("12345", v.account)
        assertEquals(QrLevel.NEUTRAL, v.level)
    }

    @Test
    fun transfer_bad_crc() = runTest {
        val s = vietQr("970436", "0123456789")
        val broken = s.dropLast(4) + "0000"
        val v = classify(broken)
        assertEquals(QrLevel.WARN, v.level)
        assertTrue(v is QrVerdict.Transfer)
        assertTrue(v.reasons.isNotEmpty())
    }

    @Test
    fun transfer_bad_account() = runTest {
        val v = classify(vietQr("970436", "999"), bad = setOf("970436:999"))
        assertEquals(QrLevel.DANGER, v.level)
        assertTrue(v is QrVerdict.Transfer)
        assertTrue(v.reasons.isNotEmpty())
    }

    @Test
    fun truncated_tlv_no_crash() = runTest {
        val v = classify("00020101021238999")
        assertEquals(QrLevel.WARN, v.level)
        assertTrue(v is QrVerdict.Transfer)
    }

    @Test
    fun zalo_login() = runTest {
        val v = classify("https://id.zalo.me/account?continue=x")
        assertTrue(v is QrVerdict.ZaloLogin)
        assertEquals(QrLevel.DANGER, v.level)
    }

    @Test
    fun zalo_group() = runTest {
        val v = classify("https://zalo.me/g/abcdef")
        assertTrue(v is QrVerdict.ZaloGroup)
        assertEquals(QrLevel.WARN, v.level)
    }

    @Test
    fun zalo_domains_and_lookalike_domain() = runTest {
        assertTrue(classify("https://zaloapp.com/qr/login") is QrVerdict.ZaloLogin)
        assertTrue(classify("https://chat.zalo.vn/g/12345") is QrVerdict.ZaloGroup)
        val lookalike = classify("https://fake-zalo.me/g/12345")
        assertTrue(lookalike is QrVerdict.Link)
        assertEquals(QrLevel.NEUTRAL, lookalike.level)
    }

    @Test
    fun blocked_link() = runTest {
        val v = classify("https://vneid-gov.com/x")
        assertEquals(QrLevel.DANGER, v.level)
        assertTrue(v is QrVerdict.Link)
    }

    @Test
    fun checkUrl_blocked_flags_danger_and_error_falls_back_safe() = runTest {
        val flagged = classify(
            raw = "https://safe-looking.com/x",
            checkUrl = { url -> UrlVerdict(finalUrl = url, domain = "safe-looking.com", blocked = true, reason = "scam") },
        )
        assertEquals(QrLevel.DANGER, flagged.level)

        val failedCheck = classify(
            raw = "https://example.org/hello",
            checkUrl = { throw RuntimeException("network down") },
        )
        assertTrue(failedCheck is QrVerdict.Link)
        assertEquals(QrLevel.NEUTRAL, failedCheck.level)
    }

    @Test
    fun heuristic_score_above_threshold_flags_danger() = runTest {
        val v = classify("https://vneid-login.com/app.apk") as QrVerdict.Link
        assertEquals(QrLevel.DANGER, v.level)
        assertTrue(v.reasons.isNotEmpty())
    }

    @Test
    fun plain_text() = runTest {
        val v = classify("WIFI:S:Nha;T:WPA;P:123;;")
        assertTrue(v is QrVerdict.Text)
        assertEquals(QrLevel.NEUTRAL, v.level)
    }

    @Test
    fun parseAccounts_ignores_comments_and_blank_lines() {
        val parsed = QrClassifier.parseAccounts("# comment\n\n 970436:999 \n970418:111\n")
        assertEquals(setOf("970436:999", "970418:111"), parsed)
    }
}
