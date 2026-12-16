package com.example.familyprotect.ui.screens

import com.example.familyprotect.shield.QrLevel
import com.example.familyprotect.shield.QrVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QrScreensTest {
    @Test
    fun zaloLoginWarnsAgainstScanningWithZalo() {
        val (titleVi, bodyVi) = qrResultCopy(QrVerdict.ZaloLogin("https://id.zalo.me/x"), vi = true)
        assertEquals("Đừng quét mã này bằng Zalo", titleVi)
        assertTrue(bodyVi.contains("đăng nhập Zalo"))

        val (titleEn, bodyEn) = qrResultCopy(QrVerdict.ZaloLogin("https://id.zalo.me/x"), vi = false)
        assertEquals("Don't scan this with Zalo", titleEn)
        assertTrue(bodyEn.contains("Zalo login"))
    }

    @Test
    fun zaloGroupExplainsInviteRisk() {
        val (titleVi, bodyVi) = qrResultCopy(QrVerdict.ZaloGroup("https://zalo.me/g/abc"), vi = true)
        assertEquals("Mã mời vào nhóm Zalo", titleVi)
        assertTrue(bodyVi.contains("nhóm"))

        val (titleEn, bodyEn) = qrResultCopy(QrVerdict.ZaloGroup("https://zalo.me/g/abc"), vi = false)
        assertEquals("Zalo group invite", titleEn)
        assertTrue(bodyEn.contains("group"))
    }

    @Test
    fun neutralLinkNeverClaimsSafe() {
        val neutralLink = QrVerdict.Link(
            url = "https://example.vn/page",
            domain = "example.vn",
            level = QrLevel.NEUTRAL,
            reasons = emptyList(),
        )
        listOf(true, false).forEach { vi ->
            val (title, body) = qrResultCopy(neutralLink, vi = vi)
            val combined = "$title $body".lowercase()
            assertFalse(combined.contains("an toàn"))
            assertFalse(combined.contains("safe"))
            assertTrue(body.contains("example.vn"))
        }
    }

    @Test
    fun dangerLinkShowsScamTitleDomainAndReasons() {
        val dangerLink = QrVerdict.Link(
            url = "https://vneid-gov.com/x",
            domain = "vneid-gov.com",
            level = QrLevel.DANGER,
            reasons = listOf("trang nằm trong danh sách lừa đảo"),
        )
        val (titleVi, bodyVi) = qrResultCopy(dangerLink, vi = true)
        assertEquals("Trang lừa đảo", titleVi)
        assertTrue(bodyVi.contains("vneid-gov.com"))
        assertTrue(bodyVi.contains("danh sách lừa đảo"))

        val (titleEn, bodyEn) = qrResultCopy(dangerLink, vi = false)
        assertEquals("Scam site", titleEn)
        assertTrue(bodyEn.contains("vneid-gov.com"))
    }

    @Test
    fun neutralTransferIncludesAmountWhenPresent() {
        val transfer = QrVerdict.Transfer(
            bin = "970436",
            bank = "Vietcombank",
            account = "0123456789",
            amount = "500000",
            level = QrLevel.NEUTRAL,
            reasons = emptyList(),
        )
        val (titleVi, bodyVi) = qrResultCopy(transfer, vi = true)
        assertEquals("Mã chuyển khoản", titleVi)
        assertTrue(bodyVi.contains("Vietcombank"))
        assertTrue(bodyVi.contains("0123456789"))
        assertTrue(bodyVi.contains("500000"))
        assertFalse("$titleVi $bodyVi".lowercase().contains("an toàn"))

        val (titleEn, bodyEn) = qrResultCopy(transfer, vi = false)
        assertEquals("Bank transfer code", titleEn)
        assertTrue(bodyEn.contains("Vietcombank"))
        assertTrue(bodyEn.contains("0123456789"))
        assertTrue(bodyEn.contains("500000"))
        assertFalse("$titleEn $bodyEn".lowercase().contains("safe"))
    }

    @Test
    fun warnAndDangerTransferTellUserNotToSendMoney() {
        val broken = QrVerdict.Transfer(
            bin = "970436",
            bank = "Vietcombank",
            account = "0123456789",
            amount = null,
            level = QrLevel.WARN,
            reasons = listOf("mã bị sửa hoặc hỏng"),
        )
        val (titleVi, bodyVi) = qrResultCopy(broken, vi = true)
        assertEquals("Đừng chuyển tiền", titleVi)
        assertTrue(bodyVi.contains("mã bị sửa hoặc hỏng"))

        val scamAccount = QrVerdict.Transfer(
            bin = "970436",
            bank = "Vietcombank",
            account = "999",
            amount = null,
            level = QrLevel.DANGER,
            reasons = listOf("tài khoản đã bị báo lừa đảo"),
        )
        val (titleEn, bodyEn) = qrResultCopy(scamAccount, vi = false)
        assertEquals("Don't send money", titleEn)
        assertTrue(bodyEn.contains("tài khoản đã bị báo lừa đảo"))
    }

    @Test
    fun plainTextTruncatesTo200Chars() {
        val longText = "a".repeat(250)
        val (titleVi, bodyVi) = qrResultCopy(QrVerdict.Text(longText), vi = true)
        assertEquals("Mã này chỉ chứa chữ", titleVi)
        assertEquals(200, bodyVi.length)

        val (titleEn, _) = qrResultCopy(QrVerdict.Text("hello"), vi = false)
        assertEquals("This code only has text", titleEn)
    }
}
