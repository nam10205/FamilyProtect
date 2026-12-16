package com.example.familyprotect.ui

import com.example.familyprotect.core.Event
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.Severity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class StatsTest {
    private fun e(type: EventType, time: Long = 100L) = Event(
        id = "id-$type-$time",
        time = time,
        type = type,
        severity = Severity.WARN,
        title = type.name,
    )

    @Test
    fun countsByType() {
        val ev = listOf(
            e(EventType.LINK_BLOCKED),
            e(EventType.LINK_BLOCKED),
            e(EventType.CALL_BLOCKED),
            e(EventType.CALL_SOS),
            e(EventType.CALL_BURST),
            e(EventType.COMBO_RISK),
            e(EventType.APK_RISK),
            e(EventType.MSG_SCAM),
            e(EventType.PROTECTION_OFF),
            e(EventType.TEST),
        )
        assertEquals(
            Stats(linksBlocked = 2, callsFiltered = 4, harmfulApps = 1, messagesFlagged = 1),
            statsOf(ev, since = 0),
        )
    }

    @Test
    fun ignoresEventsBeforeSince() {
        assertEquals(0, statsOf(listOf(e(EventType.LINK_BLOCKED, time = 5)), since = 10).linksBlocked)
        assertEquals(1, statsOf(listOf(e(EventType.LINK_BLOCKED, time = 10)), since = 10).linksBlocked)
    }

    @Test
    fun perDayPlacesMondayAndSundayAndIgnoresOutOfWeek() {
        val tz = TimeZone.getDefault()
        val monday = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 7, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val mondayMorning = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 7, 8, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val wednesdayNoon = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 9, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val sundayLateNight = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 13, 23, 59, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis

        val beforeWeek = monday - 1L
        val afterWeek = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 14, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val events = listOf(
            e(EventType.LINK_BLOCKED, beforeWeek),
            e(EventType.LINK_BLOCKED, monday),
            e(EventType.CALL_BLOCKED, mondayMorning),
            e(EventType.MSG_SCAM, wednesdayNoon),
            e(EventType.APK_RISK, sundayLateNight),
            e(EventType.CALL_SOS, afterWeek),
        )

        assertEquals(listOf(2, 0, 1, 0, 0, 0, 1), perDay(events, monday))
    }

    @Test
    fun startOfTodayAndStartOfWeekUseDefaultTimezone() {
        val tz = TimeZone.getDefault()
        // Wednesday 2026-12-09 15:45:12
        val wednesday = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 9, 15, 45, 12)
            set(Calendar.MILLISECOND, 500)
        }.timeInMillis
        val expectedToday = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 9, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val expectedMonday = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 7, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        assertEquals(expectedToday, startOfToday(wednesday, tz))
        assertEquals(expectedMonday, startOfWeek(wednesday, tz))
        assertEquals(2, dayIndexInWeek(wednesday, tz))

        // Sunday 2026-12-13 22:00:00 should still belong to the week starting 2026-12-07
        val sunday = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 13, 22, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals(expectedMonday, startOfWeek(sunday, tz))
        assertEquals(6, dayIndexInWeek(sunday, tz))
    }

    @Test
    fun weekChartRequiresAtLeastTwoActiveDays() {
        assertFalse(shouldShowWeekChart(listOf(0, 0, 0, 0, 0, 0, 0)))
        assertFalse(shouldShowWeekChart(listOf(5, 0, 0, 0, 0, 0, 0)))
        assertFalse(shouldShowWeekChart(listOf(0, 0, 3, 0, 0, 0, 0)))
        assertTrue(shouldShowWeekChart(listOf(1, 0, 1, 0, 0, 0, 0)))
        assertTrue(shouldShowWeekChart(listOf(3, 5, 4, 9, 3, 7)))
    }

    @Test
    fun countsQrRiskAndFakeFriendInStatsAndFormatsDisplay() {
        val qr = Event(
            id = "qr-1",
            time = 100L,
            type = EventType.QR_RISK,
            severity = Severity.DANGER,
            title = "Trang lừa đảo",
        )
        val fakeFriend = Event(
            id = "ff-1",
            time = 100L,
            type = EventType.FAKE_FRIEND,
            severity = Severity.WARN,
            title = "Lời mời kết bạn Zalo trùng tên Minh",
        )
        val stats = statsOf(listOf(qr, fakeFriend), since = 0)
        assertEquals(1, stats.linksBlocked)
        assertEquals(1, stats.messagesFlagged)

        assertEquals("Mã QR nguy hiểm" to "Trang lừa đảo", eventDisplay(qr, vi = true))
        assertEquals("Dangerous QR code" to "Trang lừa đảo", eventDisplay(qr, vi = false))
        assertEquals(
            "Zalo giả người thân" to "Lời mời kết bạn Zalo trùng tên Minh",
            eventDisplay(fakeFriend, vi = true),
        )
        assertEquals(
            "Fake relative on Zalo" to "Lời mời kết bạn Zalo trùng tên Minh",
            eventDisplay(fakeFriend, vi = false),
        )
    }
}
