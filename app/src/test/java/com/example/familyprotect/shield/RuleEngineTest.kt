package com.example.familyprotect.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RuleEngineTest {
    private val engine = RuleEngine(File("src/main/assets/shield/rules_vn.json").readText())
    private val none: (String) -> Boolean = { false }

    @Test
    fun scamSmsCrossesThreshold() {
        val r = engine.score("Ban bi phat nguoi, nop tai https://vneid-gov.com", none)
        assertTrue(r.score >= 60)
        assertEquals(listOf("kw_phat_nguoi", "fake_gov"), r.matched)
    }

    @Test
    fun accentedTextMatchesToo() =
        assertTrue("kw_phat_nguoi" in engine.score("Bạn bị PHẠT NGUỘI", none).matched)

    @Test
    fun realGovSiteIsNotFake() {
        assertEquals(0, engine.score("Nộp hồ sơ tại https://dichvucong.gov.vn/p/home", none).score)
        assertEquals(0, engine.score("Xác thực tại https://vneid.gov.vn", none).score)
    }

    @Test
    fun normalMessageScoresZero() =
        assertEquals(0, engine.score("Mai về ăn cơm nhé, xem https://vnexpress.net", none).score)

    @Test
    fun apkLinkAloneIsEnough() =
        assertTrue(engine.score("Cai ung dung tai http://abc.xyz/vneid.apk", none).score >= 60)

    @Test
    fun blocklistedDomainScores100() =
        assertEquals(100, engine.score("https://xyz.top/a", { it == "xyz.top" }).score)

    @Test
    fun punycodeDomainMatches() =
        assertTrue("punycode" in engine.score("Xem tai https://xn--vneid-9ya.com", none).matched)
}
