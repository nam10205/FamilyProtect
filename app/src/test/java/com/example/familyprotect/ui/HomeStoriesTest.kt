package com.example.familyprotect.ui

import com.example.familyprotect.core.Event
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.Severity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class HomeStoriesTest {
    private val tz: TimeZone = TimeZone.getTimeZone("Asia/Ho_Chi_Minh")

    private fun ts(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(tz).apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    // Wednesday 2026-12-09 16:00 (week starts Monday 2026-12-07)
    private val now = ts(2026, Calendar.DECEMBER, 9, 16, 0)

    private fun ev(
        type: EventType,
        time: Long,
        severity: Severity = Severity.WARN,
        title: String = type.name,
        detail: String = "",
        phone: String? = null,
        url: String? = null,
        pkg: String? = null,
    ) = Event(
        id = "id-$type-$time",
        time = time,
        type = type,
        severity = severity,
        title = title,
        detail = detail,
        phone = phone,
        url = url,
        pkg = pkg,
    )

    @Test
    fun homeStoriesMapsEachTypeAndFormatsTimePhoneAndTarget() {
        val mondayTime = ts(2026, Calendar.DECEMBER, 7, 10, 15)
        val yesterdayTime = ts(2026, Calendar.DECEMBER, 8, 14, 20)
        val todayTime = ts(2026, Calendar.DECEMBER, 9, 15, 53)

        val linkStories = homeStories(
            listOf(
                ev(
                    EventType.LINK_BLOCKED,
                    todayTime,
                    url = "https://www.nhanthuong-vietcombank.click/login",
                ),
            ),
            now = now,
            vi = true,
            tz = tz,
        )
        assertEquals(
            listOf(
                LinkStory(
                    domain = "nhanthuong-vietcombank.click",
                    timePhrase = "15:53 hôm nay",
                    target = Screen.Link to mapOf("domain" to "nhanthuong-vietcombank.click"),
                ),
            ),
            linkStories,
        )

        val callEvents = listOf(
            ev(EventType.CALL_BLOCKED, todayTime, phone = "02439991234"),
            ev(EventType.CALL_SOS, yesterdayTime, phone = "+842834567890"),
            ev(EventType.CALL_BURST, mondayTime, phone = "0912345678"),
            ev(EventType.COMBO_RISK, todayTime - 60_000L, phone = "02834567890"),
        )
        val callStories = homeStories(callEvents, now = now, vi = true, tz = tz)
        assertEquals(3, callStories.size)
        assertEquals(
            CallStory(
                phone = "0243 999 1234",
                chip = "Đã chặn",
                timePhrase = "15:53 hôm nay",
                target = null,
            ),
            callStories[0],
        )
        assertEquals(
            CallStory(
                phone = "0283 456 7890",
                chip = "Mở ngân hàng",
                timePhrase = "15:52 hôm nay",
                target = Screen.DontPay to mapOf("phone" to "02834567890"),
            ),
            callStories[1],
        )
        assertEquals(
            CallStory(
                phone = "0283 456 7890",
                chip = "Đã ngắt",
                timePhrase = "14:20 hôm qua",
                target = Screen.DontPay to mapOf("phone" to "+842834567890"),
            ),
            callStories[2],
        )

        val burstAndApkAndOther = homeStories(
            listOf(
                ev(EventType.CALL_BURST, mondayTime, phone = "0912345678"),
                ev(
                    EventType.APK_RISK,
                    yesterdayTime,
                    title = "Ứng dụng nguy hiểm vừa được cài: VNeID Giả",
                    pkg = "com.fake.vneid",
                ),
                ev(
                    EventType.MSG_SCAM,
                    todayTime,
                    severity = Severity.DANGER,
                    title = "Tin nhắn lừa đảo trong Zalo",
                    url = "https://evil-bank.vn",
                ),
            ),
            now = now,
            vi = true,
            tz = tz,
        )
        assertEquals(
            OtherStory(
                title = "Tin nhắn lừa đảo",
                timePhrase = "15:53 hôm nay",
                type = EventType.MSG_SCAM,
                severity = Severity.DANGER,
                target = null,
            ),
            burstAndApkAndOther[0],
        )
        assertEquals(
            AppStory(
                name = "VNeID Giả",
                timePhrase = "14:20 hôm qua",
                target = Screen.Apk to mapOf("pkg" to "com.fake.vneid"),
            ),
            burstAndApkAndOther[1],
        )
        assertEquals(
            CallStory(
                phone = "0912 345 678",
                chip = "Gọi dồn dập",
                timePhrase = "10:15 Thứ Hai",
                target = null,
            ),
            burstAndApkAndOther[2],
        )
    }

    @Test
    fun homeStoriesOrdersNewestFirstCapsAtThreeAndIgnoresOtherWeeks() {
        val sundayLastWeek = ts(2026, Calendar.DECEMBER, 6, 23, 59)
        val mondayThisWeek = ts(2026, Calendar.DECEMBER, 7, 8, 0)
        val tuesdayThisWeek = ts(2026, Calendar.DECEMBER, 8, 9, 0)
        val wednesdayMorning = ts(2026, Calendar.DECEMBER, 9, 10, 0)
        val wednesdayAfternoon = ts(2026, Calendar.DECEMBER, 9, 15, 0)
        val nextMonday = ts(2026, Calendar.DECEMBER, 14, 0, 0)

        val events = listOf(
            ev(EventType.LINK_BLOCKED, mondayThisWeek, url = "mon.example"),
            ev(EventType.LINK_BLOCKED, sundayLastWeek, url = "lastweek.example"),
            ev(EventType.LINK_BLOCKED, wednesdayAfternoon, url = "wed-pm.example"),
            ev(EventType.LINK_BLOCKED, nextMonday, url = "nextweek.example"),
            ev(EventType.LINK_BLOCKED, wednesdayMorning, url = "wed-am.example"),
            ev(EventType.LINK_BLOCKED, tuesdayThisWeek, url = "tue.example"),
        )

        val stories = homeStories(events, now = now, vi = true, tz = tz)
        assertEquals(3, stories.size)
        assertEquals(
            listOf("wed-pm.example", "wed-am.example", "tue.example"),
            stories.map { (it as LinkStory).domain },
        )
    }

    @Test
    fun homeStoriesSkipsEventsThatAreNotBlocks() {
        val events = listOf(
            ev(EventType.MONEY_LOST, ts(2026, Calendar.DECEMBER, 9, 15, 0)),
            ev(EventType.PROTECTION_OFF, ts(2026, Calendar.DECEMBER, 9, 14, 0)),
            ev(EventType.HEARTBEAT_LOST, ts(2026, Calendar.DECEMBER, 9, 13, 0)),
            ev(EventType.TEST, ts(2026, Calendar.DECEMBER, 9, 12, 0)),
            ev(EventType.LINK_BLOCKED, ts(2026, Calendar.DECEMBER, 9, 11, 0), url = "https://scam.example/x"),
        )
        val stories = homeStories(events, now, vi = true, tz = tz)
        assertEquals(1, stories.size)
        assertTrue(stories[0] is LinkStory)
    }

    @Test
    fun eventTargetMapsFakeFriendToFakeFriendScreenWithContact() {
        val fakeEvent = ev(
            EventType.FAKE_FRIEND,
            now,
            severity = Severity.WARN,
            title = "Lời mời kết bạn Zalo trùng tên Minh",
            detail = "Có thể là tài khoản giả. Gọi số đã lưu để hỏi.",
        )
        assertEquals(
            Screen.FakeFriend to mapOf("contact" to "Minh"),
            eventTarget(fakeEvent),
        )
    }

    @Test
    fun weekSummaryOmitsZeroPartsAndReturnsNullWhenEmpty() {
        assertNull(weekSummary(Stats(0, 0, 0, 0), vi = true))
        assertNull(weekSummary(Stats(0, 0, 0, 0), vi = false))

        assertEquals(
            "3 trang lừa đảo, 10 cuộc gọi lạ, 1 ứng dụng nguy hiểm.",
            weekSummary(Stats(linksBlocked = 3, callsFiltered = 10, harmfulApps = 1, messagesFlagged = 0), vi = true),
        )
        assertEquals(
            "2 trang lừa đảo, 5 cuộc gọi lạ.",
            weekSummary(Stats(linksBlocked = 2, callsFiltered = 5, harmfulApps = 0, messagesFlagged = 0), vi = true),
        )
        assertEquals(
            "1 tin nhắn lừa đảo.",
            weekSummary(Stats(linksBlocked = 0, callsFiltered = 0, harmfulApps = 0, messagesFlagged = 1), vi = true),
        )
        assertEquals(
            "1 scam site, 2 unknown calls, 1 harmful app, 3 scam messages.",
            weekSummary(Stats(linksBlocked = 1, callsFiltered = 2, harmfulApps = 1, messagesFlagged = 3), vi = false),
        )
    }

    @Test
    fun eventDisplaySeparatesLinkTitleFromDomainAndFormatsSubjects() {
        val linkEvent = ev(
            EventType.LINK_BLOCKED,
            now,
            title = "Đã chặn trang lừa đảo nhanthuong-vietcombank.click",
            url = "https://www.nhanthuong-vietcombank.click/xac-thuc",
        )
        val (linkTitleVi, linkSubVi) = eventDisplay(linkEvent, vi = true)
        assertEquals("Đã chặn trang lừa đảo", linkTitleVi)
        assertTrue("nhanthuong-vietcombank.click" !in linkTitleVi)
        assertEquals("nhanthuong-vietcombank.click", linkSubVi)

        val (linkTitleEn, linkSubEn) = eventDisplay(linkEvent, vi = false)
        assertEquals("Blocked scam site", linkTitleEn)
        assertEquals("nhanthuong-vietcombank.click", linkSubEn)

        val callEvent = ev(EventType.CALL_BLOCKED, now, phone = "02439991234")
        assertEquals("Đã chặn cuộc gọi" to "0243 999 1234", eventDisplay(callEvent, vi = true))

        val apkEvent = ev(
            EventType.APK_RISK,
            now,
            title = "Ứng dụng nguy hiểm vừa được cài: VNeID Cập nhật",
            pkg = "com.fake.vneid",
        )
        assertEquals("Ứng dụng nguy hiểm" to "VNeID Cập nhật", eventDisplay(apkEvent, vi = true))

        val smsEvent = ev(
            EventType.MSG_SCAM,
            now,
            title = "Tin nhắn lừa đảo trong Zalo",
            url = "https://bit.ly/fake",
        )
        assertEquals("Tin nhắn lừa đảo" to "bit.ly", eventDisplay(smsEvent, vi = true))

        val protectionOffFromTitle = ev(
            EventType.PROTECTION_OFF,
            now,
            severity = Severity.WARN,
            title = "Bố/mẹ đã tắt: Lọc cuộc gọi lạ",
        )
        assertEquals(
            "Đã tắt một tính năng bảo vệ" to "Lọc cuộc gọi lạ",
            eventDisplay(protectionOffFromTitle, vi = true),
        )
        assertEquals(
            "Protection feature turned off" to "Lọc cuộc gọi lạ",
            eventDisplay(protectionOffFromTitle, vi = false),
        )

        val protectionOffWithDetail = ev(
            EventType.PROTECTION_OFF,
            now,
            severity = Severity.WARN,
            title = "Bố/mẹ đã tắt: Lọc cuộc gọi lạ",
            detail = "Chi tiết tùy chỉnh",
        )
        assertEquals(
            "Đã tắt một tính năng bảo vệ" to "Chi tiết tùy chỉnh",
            eventDisplay(protectionOffWithDetail, vi = true),
        )
    }

    @Test
    fun demoHomeStoriesMatchDemoSummary() {
        val stories = demoHomeStories(vi = true)
        assertEquals(3, stories.size)
        assertEquals(LinkStory("vneid-gov.com", "09:12 hôm nay", Screen.Link to emptyMap()), stories[0])
        assertEquals(CallStory("0283 456 7890", "Đã ngắt", "08:05 hôm nay", Screen.DontPay to emptyMap()), stories[1])
        assertEquals(AppStory("VNeID Cập nhật", "07:30 hôm nay", Screen.Apk to emptyMap()), stories[2])
    }

    @Test
    fun repeatedCallsFromSameNumberCollapseIntoOneCardWithCount() {
        val t1 = ts(2026, Calendar.DECEMBER, 9, 17, 7)
        val t2 = ts(2026, Calendar.DECEMBER, 9, 17, 2)
        val t3 = ts(2026, Calendar.DECEMBER, 9, 16, 24)
        val t4 = ts(2026, Calendar.DECEMBER, 8, 9, 0)
        val stories = homeStories(
            listOf(
                ev(EventType.CALL_SOS, t1),
                ev(EventType.CALL_SOS, t2),
                ev(EventType.LINK_BLOCKED, t3, url = "https://t1.vneid-gov.com"),
                ev(EventType.CALL_SOS, t4, phone = "0283 456 7890"),
            ),
            now = ts(2026, Calendar.DECEMBER, 9, 18, 0),
            vi = true,
            tz = tz,
        )
        assertEquals(3, stories.size)
        val hidden = stories[0] as CallStory
        assertEquals("Số ẩn", hidden.phone)
        assertEquals("17:07 hôm nay", hidden.timePhrase)
        assertEquals(2, hidden.count)
        assertTrue(stories[1] is LinkStory)
        assertEquals(1, (stories[2] as CallStory).count)
    }

    @Test
    fun statsTotalMatchesSumOfHomeTiles() {
        val s = Stats(linksBlocked = 4, callsFiltered = 12, harmfulApps = 1, messagesFlagged = 2)
        assertEquals(19, s.total)
        assertEquals(6, s.scamLinks)
        assertEquals(s.total, s.scamLinks + s.callsFiltered + s.harmfulApps)
    }
}
