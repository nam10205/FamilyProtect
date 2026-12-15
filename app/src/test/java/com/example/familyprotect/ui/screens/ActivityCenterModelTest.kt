package com.example.familyprotect.ui.screens

import com.example.familyprotect.core.ActivityKind
import com.example.familyprotect.core.ActivityRecord
import com.example.familyprotect.core.Event
import com.example.familyprotect.core.EventType
import com.example.familyprotect.core.RequestStatus
import com.example.familyprotect.core.Severity
import com.example.familyprotect.core.SupportRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class ActivityCenterModelTest {
    private val tz = TimeZone.getTimeZone("Asia/Ho_Chi_Minh")

    @Test
    fun groupsOnlyExplicitIncidentGroupIdAndSeparatesUnrelatedEvents() {
        val activities = listOf(
            ActivityRecord(
                id = "a1",
                time = 1_000L,
                kind = ActivityKind.MANUAL_CHECK,
                title = "Nghi ngờ giả danh người thân",
                statusLabel = "Phát hiện yêu cầu chuyển tiền gấp",
                riskHigh = true,
                reasons = listOf("Yêu cầu chuyển tiền gấp"),
                incidentGroupId = "inc-1",
                needsAttention = false,
            ),
            ActivityRecord(
                id = "a2",
                time = 2_000L,
                kind = ActivityKind.FAMILY_VERIFY,
                title = "Đã mở trình quay số gọi Minh",
                statusLabel = "Xác minh số đã lưu",
                incidentGroupId = "inc-1",
            ),
            ActivityRecord(
                id = "a3",
                time = 3_000L,
                kind = ActivityKind.MANUAL_CHECK,
                title = "Kiểm tra đường dẫn lạ",
                statusLabel = "Kiểm tra đường dẫn",
                riskHigh = false,
                incidentGroupId = null,
            ),
        )
        val events = listOf(
            Event(
                id = "e1",
                time = 4_000L,
                type = EventType.LINK_BLOCKED,
                severity = Severity.DANGER,
                title = "Chặn trang giả mạo",
                detail = "bad.xyz",
            ),
        )
        val timeline = buildSafetyTimeline(events, emptyList(), activities, vi = true)
        assertEquals(3, timeline.size)
        val incItem = timeline.first { it.id == "inc-inc-1" }
        assertEquals(2, incItem.steps.size)
        assertTrue(timeline.any { it.id == "act-a3" })
        assertTrue(timeline.any { it.id == "ev-e1" })
    }

    @Test
    fun attentionItemsIncludeFailedExpiredAndUnresolvedRisksWithoutOverEscalatingSentRequests() {
        val sentNormal = SupportRequest("r1", 10L, "Minh", "Con trai", "Hỏi kiểm tra", listOf("Lý do"), RequestStatus.SENT)
        val failedReq = SupportRequest("r2", 20L, "Minh", "Con trai", "Hỏi khẩn", listOf("Lý do"), RequestStatus.FAILED)
        val expiredReq = SupportRequest("r3", 30L, "Lan", "Con gái", "Hỏi lại", listOf("Lý do"), RequestStatus.EXPIRED)
        val ackedReq = SupportRequest("r4", 40L, "Minh", "Con trai", "Đã xem", listOf("Lý do"), RequestStatus.ACKNOWLEDGED)

        val timeline = buildSafetyTimeline(
            events = listOf(
                Event("e1", 50L, EventType.COMBO_RISK, Severity.DANGER, "Mở ngân hàng khi nghe số lạ", ""),
                Event("e2", 60L, EventType.LINK_BLOCKED, Severity.WARN, "Chặn link", "bad.xyz"),
            ),
            requests = listOf(sentNormal, failedReq, expiredReq, ackedReq),
            activities = emptyList(),
            vi = true,
        )

        val attention = extractAttentionItems(timeline)
        val ids = attention.map { it.id }.toSet()
        assertTrue("req-r2" in ids)
        assertTrue("req-r3" in ids)
        assertTrue("ev-e1" in ids)
        assertTrue("req-r1" !in ids)
        assertTrue("req-r4" !in ids)
        assertTrue("ev-e2" !in ids)
    }

    @Test
    fun computePeriodSummaryAggregatesRealCategoryCounts() {
        val weekStart = 1_000_000L
        val items = listOf(
            SafetyTimelineItem("1", weekStart + 1_000L, SafetyCategory.MANUAL_CHECK, "Check 1", "OK", false, false, false),
            SafetyTimelineItem("2", weekStart + 2_000L, SafetyCategory.SCAM_ALERT, "Alert 1", "High", true, false, true),
            SafetyTimelineItem("3", weekStart + 3_000L, SafetyCategory.PROTECTION_ACTION, "Block 1", "Blocked", false, true, false),
            SafetyTimelineItem(
                id = "4",
                time = weekStart + 4_000L,
                category = SafetyCategory.SUPPORT_REQUEST,
                title = "Ask Minh",
                statusText = "Acked",
                isUrgent = false,
                isPositive = true,
                needsAttention = false,
                supportRequest = SupportRequest("r1", weekStart + 4_000L, "Minh", "Con trai", "Sit", emptyList(), RequestStatus.ACKNOWLEDGED),
            ),
        )
        val summary = computePeriodSummary(items, sinceMillis = weekStart, weekStartMillis = weekStart, tz = tz)
        assertEquals(1, summary.checks)
        assertEquals(1, summary.alerts)
        assertEquals(1, summary.protectionActions)
        assertEquals(1, summary.supportRequests)
        assertEquals(1, summary.familyReplies)
        assertEquals(4, summary.dayCounts[0])
    }

    @Test
    fun computePeriodSummaryCountsEmbeddedIncidentSupportRequests() {
        val weekStart = 1_000_000L
        val items = listOf(
            SafetyTimelineItem(
                id = "inc-1",
                time = weekStart + 2_000L,
                category = SafetyCategory.SCAM_ALERT,
                title = "Impersonation incident",
                statusText = "Acked",
                isUrgent = false,
                isPositive = true,
                needsAttention = false,
                supportRequest = SupportRequest("r1", weekStart + 2_000L, "Minh", "Con trai", "Sit", emptyList(), RequestStatus.ACKNOWLEDGED),
            ),
        )
        val summary = computePeriodSummary(items, sinceMillis = weekStart, weekStartMillis = weekStart, tz = tz)
        assertEquals(1, summary.alerts)
        assertEquals(1, summary.supportRequests)
        assertEquals(1, summary.familyReplies)
    }
}
