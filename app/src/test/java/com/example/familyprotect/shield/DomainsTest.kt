package com.example.familyprotect.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainsTest {
    @Test
    fun normalizes() = assertEquals("vneid-gov.com", Domains.normalize("WWW.VNeID-gov.com."))

    @Test
    fun fromUrl() {
        assertEquals("vneid-gov.com", Domains.fromUrl("https://www.vneid-gov.com/login?x=1"))
        assertEquals("bit.ly", Domains.fromUrl("bit.ly/abc"))
        assertNull(Domains.fromUrl("không phải link"))
    }

    @Test
    fun matchesParentNotSuffix() {
        val set = setOf("vneid-gov.com")
        assertTrue(Domains.matches("login.vneid-gov.com", set))
        assertTrue(Domains.matches("VNEID-GOV.COM", set))
        assertFalse(Domains.matches("notvneid-gov.com", set))
    }

    @Test
    fun extractsUrlsFromMessage() {
        assertEquals(
            listOf("https://vneid-gov.com", "bit.ly/3abc"),
            Domains.extractUrls("Ban bi phat nguoi, nop tai https://vneid-gov.com. Chi tiet: bit.ly/3abc!"),
        )
    }

    @Test
    fun extractsBareDomainWithKnownTld() {
        assertEquals(
            listOf("vneid-gov.com"),
            Domains.extractUrls("Truy cap vneid-gov.com ngay"),
        )
    }

    @Test
    fun punycode() {
        assertTrue(Domains.isPunycode("xn--vneid-9ya.com"))
        assertTrue(Domains.isPunycode("login.XN--VNEID-9YA.com."))
        assertFalse(Domains.isPunycode("vneid.gov.vn"))
    }
}
