package com.example.familyprotect.ui.screens

import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.Severity
import com.example.familyprotect.ui.TileTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class HomeScreensTest {
    @Test
    fun protectionStatusIsGreenOnlyWhenAllFlagsOn() {
        val allOn = protectionStatus(callFilter = true, webBlock = true, bankGuard = true, apkCheck = true)
        assertTrue(allOn.allOn)
        assertEquals("Đang được bảo vệ", allOn.titleVi)
        assertEquals("Protection is on", allOn.titleEn)
        assertEquals(TileTone.Ok, allOn.tone)

        listOf(
            protectionStatus(callFilter = false, webBlock = true, bankGuard = true, apkCheck = true),
            protectionStatus(callFilter = true, webBlock = false, bankGuard = true, apkCheck = true),
            protectionStatus(callFilter = true, webBlock = true, bankGuard = false, apkCheck = true),
            protectionStatus(callFilter = true, webBlock = true, bankGuard = true, apkCheck = false),
        ).forEach { partial ->
            assertFalse(partial.allOn)
            assertEquals("Đang tắt một phần bảo vệ", partial.titleVi)
            assertEquals("Protection partially off", partial.titleEn)
            assertEquals(TileTone.Warn, partial.tone)
        }
    }

    @Test
    fun weeklySummaryHandlesZeroAndCombinations() {
        assertEquals(
            "Chưa có cảnh báo nào trong tuần này.",
            weeklySummary(weekTotal = 0, sosCount = 0, moneyLostCount = 0, vi = true),
        )
        assertEquals(
            "No alerts recorded this week.",
            weeklySummary(weekTotal = 0, sosCount = 0, moneyLostCount = 0, vi = false),
        )
        assertEquals(
            "Chưa có cuộc gọi khẩn cấp. Chưa có lần nào báo lỡ chuyển tiền.",
            weeklySummary(weekTotal = 4, sosCount = 0, moneyLostCount = 0, vi = true),
        )
        assertEquals(
            "2 lần gọi người thân khẩn cấp. Chưa có lần nào báo lỡ chuyển tiền.",
            weeklySummary(weekTotal = 5, sosCount = 2, moneyLostCount = 0, vi = true),
        )
        assertEquals(
            "Chưa có cuộc gọi khẩn cấp. 1 lần báo lỡ chuyển tiền.",
            weeklySummary(weekTotal = 1, sosCount = 0, moneyLostCount = 1, vi = true),
        )
        assertEquals(
            "1 lần gọi người thân khẩn cấp. 2 lần báo lỡ chuyển tiền.",
            weeklySummary(weekTotal = 3, sosCount = 1, moneyLostCount = 2, vi = true),
        )
        assertEquals(
            "1 emergency call to family. 2 scam transfers reported.",
            weeklySummary(weekTotal = 3, sosCount = 1, moneyLostCount = 2, vi = false),
        )
    }

    @Test
    fun formatLatestAlertHandlesEmptyAndTimestamp() {
        assertEquals("Chưa có cảnh báo nào", formatLatestAlert(null, vi = true))
        assertEquals("No alerts yet", formatLatestAlert(null, vi = false))

        val tz = TimeZone.getTimeZone("Asia/Ho_Chi_Minh")
        val time = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 9, 15, 53, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        assertEquals("Cảnh báo gần nhất: 15:53, Thứ Tư 09/12", formatLatestAlert(time, vi = true, tz = tz))
        assertEquals("Latest alert: 15:53, Wed 09/12", formatLatestAlert(time, vi = false, tz = tz))
    }

    @Test
    fun ownerAvatarInitialUsesLastWordFirstLetter() {
        assertNull(ownerAvatarInitial(""))
        assertNull(ownerAvatarInitial("   "))
        assertEquals("H", ownerAvatarInitial("Nguyễn Thị Hoa"))
        assertEquals("A", ownerAvatarInitial("  an  "))
        assertEquals("Đ", ownerAvatarInitial("Trần Đức"))
    }

    @Test
    fun protectionOffEventUsesWarnSeverityAndPrefixedTitle() {
        val ev = protectionOffEvent("Lọc cuộc gọi lạ")
        assertEquals(EventType.PROTECTION_OFF, ev.type)
        assertEquals(Severity.WARN, ev.severity)
        assertEquals("Bố/mẹ đã tắt: Lọc cuộc gọi lạ", ev.title)
        assertEquals("", ev.detail)
    }
}
