package com.example.familyprotect.core

import com.example.familyprotect.ui.screens.SafetyCategory
import com.example.familyprotect.ui.screens.SafetyTimelineItem
import com.example.familyprotect.ui.screens.SelectiveExportOptions
import com.example.familyprotect.ui.screens.buildSelectiveExportText
import com.example.familyprotect.ui.screens.computeFourWeekBuckets
import com.example.familyprotect.ui.screens.computePeriodSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.TimeZone

class Phase5MaturityTest {

    @Test
    fun selectiveExportIncludesOnlyChosenSectionsAndRedactsSensitiveTokens() {
        val now = 20_000_000L
        val weekStart = now - 3L * 86_400_000L
        val items = listOf(
            SafetyTimelineItem(
                id = "a1",
                time = now - 10_000L,
                category = SafetyCategory.SCAM_ALERT,
                title = "Chặn https://evil-phish.xyz/steal?token=secret và OTP 456789",
                statusText = "Rủi ro cao",
                isUrgent = true,
                isPositive = false,
                needsAttention = true,
            ),
            SafetyTimelineItem(
                id = "c1",
                time = now - 5_000L,
                category = SafetyCategory.MANUAL_CHECK,
                title = "Kiểm tra tin nhắn của bạn",
                statusText = "Chưa có dấu hiệu",
                isUrgent = false,
                isPositive = false,
                needsAttention = false,
            ),
            SafetyTimelineItem(
                id = "s1",
                time = now - 2_000L,
                category = SafetyCategory.SUPPORT_REQUEST,
                title = "Nhờ Minh xem chuyển STK 0123456789012",
                statusText = "Đã gửi",
                isUrgent = false,
                isPositive = false,
                needsAttention = false,
                supportRequest = SupportRequest(
                    id = "r1",
                    createdAt = now - 2_000L,
                    recipientName = "Minh",
                    recipientRelation = "Con trai",
                    situation = "Hỏi chuyển tiền tới STK 0123456789012",
                    reasons = emptyList(),
                    status = RequestStatus.SENT,
                ),
            ),
        )
        val summary = computePeriodSummary(items, sinceMillis = weekStart, weekStartMillis = weekStart, tz = TimeZone.getTimeZone("Asia/Ho_Chi_Minh"))

        // Export ONLY Alerts, omitting Summary, SupportRequests, and ManualChecks
        val exported = buildSelectiveExportText(
            summary = summary,
            items = items,
            sinceMillis = weekStart,
            use30Days = false,
            options = SelectiveExportOptions(
                includeSummary = false,
                includeAlerts = true,
                includeSupportRequests = false,
                includeManualChecks = false,
            ),
            vi = true,
        )

        assertTrue("[Cảnh báo & bảo vệ]" in exported)
        assertTrue("evil-phish.xyz" in exported)
        assertFalse("token=secret" in exported)
        assertFalse("456789" in exported)
        assertFalse("[Kiểm tra & xác minh]" in exported)
        assertFalse("[Yêu cầu nhờ người thân]" in exported)
        assertFalse("Lượt kiểm tra thủ công" in exported)
    }

    @Test
    fun computeFourWeekBucketsMaps30DayEventsIntoCorrectWeeks() {
        val now = 100L * 86_400_000L
        val items = listOf(
            SafetyTimelineItem("w0", now - 25L * 86_400_000L, SafetyCategory.MANUAL_CHECK, "T1", "OK", false, false, false),
            SafetyTimelineItem("w2", now - 10L * 86_400_000L, SafetyCategory.SCAM_ALERT, "T2", "High", true, false, true),
            SafetyTimelineItem("w3", now - 2L * 86_400_000L, SafetyCategory.MANUAL_CHECK, "T3", "OK", false, false, false),
            SafetyTimelineItem("w3b", now - 1L * 86_400_000L, SafetyCategory.SUPPORT_REQUEST, "T4", "Sent", false, false, false),
            SafetyTimelineItem("old", now - 40L * 86_400_000L, SafetyCategory.MANUAL_CHECK, "Old", "OK", false, false, false),
        )
        assertEquals(listOf(1, 0, 1, 2), computeFourWeekBuckets(items, now))
    }

    @Test
    fun supportOutboxFlowTracksPendingRetriesSeparatelyAndClearsCleanly() {
        val outboxFile = File.createTempFile("outbox_p5_", ".json").apply { deleteOnExit() }
        SupportOutbox.init(outboxFile)
        assertEquals(0, SupportOutbox.entriesFlow.value.size)

        SupportOutbox.enqueue(
            OutboxEntry(
                requestId = "req-p5",
                idempotencyKey = "idem-p5",
                recipientName = "Minh",
                recipientRelation = "Con trai",
                situation = "Hỏi xác minh",
                reasons = listOf("Chuyển tiền gấp"),
                createdAt = 1_000L,
                expiresAt = 99_000L,
            ),
        )
        assertEquals(1, SupportOutbox.entriesFlow.value.size)

        SupportOutbox.clear()
        assertEquals(0, SupportOutbox.entriesFlow.value.size)
    }

    @Test
    fun deviceSafetyCheckupCountsVerifiedSignalsWithoutFakePercentages() {
        val allGood = DeviceSafetyReport(
            screenLockEnabled = true,
            notificationsEnabled = true,
            usbDebuggingEnabled = false,
            playStoreInstalled = true,
            chromeInstalled = true,
            trustedContactsCount = 2,
            playProtectCheckedDate = "12/12",
            chromeSafeCheckedDate = null,
            unknownSourcesCheckedDate = null,
        )
        assertEquals(4 to 4, DeviceSafetyCheckup.summarizeCheckup(allGood))

        val needsAttention = allGood.copy(
            screenLockEnabled = false,
            usbDebuggingEnabled = true,
            trustedContactsCount = 0,
        )
        assertEquals(1 to 4, DeviceSafetyCheckup.summarizeCheckup(needsAttention))
    }

    @Test
    fun reminderCadenceFromDaysMapsSupportedSchedulesSafely() {
        assertEquals(ReminderCadence.OFF, ReminderCadence.fromDays(0L))
        assertEquals(ReminderCadence.EVERY_14_DAYS, ReminderCadence.fromDays(14L))
        assertEquals(ReminderCadence.EVERY_30_DAYS, ReminderCadence.fromDays(30L))
        assertEquals(ReminderCadence.OFF, ReminderCadence.fromDays(999L))
    }
}
