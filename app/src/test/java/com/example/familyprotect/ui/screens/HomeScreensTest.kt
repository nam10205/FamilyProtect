package com.example.familyprotect.ui.screens

import com.example.familyprotect.core.CollaborativeVerification
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.RequestStatus
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.SupportRequest
import com.example.familyprotect.core.verification.AdaptiveVerificationEngine
import com.example.familyprotect.core.verification.VerificationScenario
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

    @Test
    fun resolveHomeUiModeReflectsStateDrivenPriority() {
        val now = 1_700_000_000_000L
        assertEquals(
            HomeUiMode.CALM_PROTECTED,
            resolveHomeUiMode(activeRiskSessionHigh = false, openCase = null, activeRequest = null, nowMs = now),
        )

        val openCase = AdaptiveVerificationEngine.createCase(
            rawInput = "Nhắn số mới nhờ chuyển 15 triệu",
            scenarioOverride = VerificationScenario.FAMILY_IMPERSONATION,
            nowMs = now,
        )
        assertEquals(
            HomeUiMode.INTERVENTION_NEEDED,
            resolveHomeUiMode(activeRiskSessionHigh = false, openCase = openCase, activeRequest = null, nowMs = now),
        )

        val pendingReq = SupportRequest(
            id = "req-1",
            createdAt = now - 60_000L,
            recipientName = "Minh",
            recipientRelation = "Con trai",
            situation = "Giả danh người thân",
            reasons = listOf("Số mới"),
            status = RequestStatus.SENT,
        )
        assertEquals(
            HomeUiMode.WAITING_FOR_SUPPORTER,
            resolveHomeUiMode(activeRiskSessionHigh = false, openCase = openCase, activeRequest = pendingReq, nowMs = now),
        )

        val repliedReq = pendingReq.copy(
            status = RequestStatus.ACKNOWLEDGED,
            supporterResponseCode = CollaborativeVerification.RESP_CONFIRMED_FAKE,
            supporterRespondedAt = now - 5_000L,
        )
        assertEquals(
            HomeUiMode.SUPPORTER_RESPONDED,
            resolveHomeUiMode(activeRiskSessionHigh = false, openCase = openCase, activeRequest = repliedReq, nowMs = now),
        )

        assertEquals(
            HomeUiMode.INTERVENTION_NEEDED,
            resolveHomeUiMode(activeRiskSessionHigh = true, openCase = openCase, activeRequest = repliedReq, nowMs = now),
        )
    }

    @Test
    fun buildConciseHandoffSummaryDeduplicatesAndKeepsShort() {
        val summary = buildConciseHandoffSummary(
            ownerName = "Mẹ Hoa",
            situation = "Nhận yêu cầu chuyển 15 triệu từ số mới.",
            reasons = listOf("Nhận yêu cầu chuyển 15 triệu", "Chưa gọi lại được Minh"),
            vi = true,
        )
        assertEquals("Mẹ Hoa: Nhận yêu cầu chuyển 15 triệu từ số mới. Chưa gọi lại được Minh.", summary)
    }
}
