package com.example.familyprotect.core

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SupportRequestStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun storesMinimalSupportSummaryWithMaxThreeReasonsAndServerAck() {
        var now = 1_000_000L
        val file = tmp.newFile("support_requests.json")
        SupportRequestStore.init(file) { now }
        SupportRequestStore.setHistoryEnabled(true)
        SupportRequestStore.clearAll()

        val created = SupportRequestStore.createAndSend(
            recipientName = "Minh",
            recipientRelation = "Con trai",
            situation = "Có dấu hiệu giả danh người thân",
            reasons = listOf("Lý do 1", "Lý do 2", "Lý do 3", "Lý do 4 bị cắt"),
            initialStatus = RequestStatus.SENT,
        )

        assertEquals(RequestStatus.SENT, created.status)
        assertEquals(3, created.reasons.size)
        assertEquals(1, SupportRequestStore.requests.value.size)

        // State machine rejects non-server acknowledgment
        assertFalse(SupportRequestStateMachine.canTransition(RequestStatus.SENT, RequestStatus.ACKNOWLEDGED, fromServer = false))
        assertTrue(SupportRequestStateMachine.canTransition(RequestStatus.SENT, RequestStatus.ACKNOWLEDGED, fromServer = true))

        now = 1_050_000L
        SupportRequestStore.applyServerAck(created.id, byName = "Minh", ackTime = now)
        val acked = SupportRequestStore.requests.value.first()
        assertEquals(RequestStatus.ACKNOWLEDGED, acked.status)
        assertNotNull(acked.acknowledgedAt)
        assertEquals(1_050_000L, acked.acknowledgedAt)
        assertEquals("Minh", acked.acknowledgedByName)

        // Reload from disk verifies persistence
        SupportRequestStore.init(file) { now }
        assertEquals(RequestStatus.ACKNOWLEDGED, SupportRequestStore.requests.value.first().status)
    }

    @Test
    fun migratesLegacyPendingAndSentUnconfirmedStatusesSafely() {
        val json = Json { ignoreUnknownKeys = true }
        val legacyJson = """
            [
              {"id":"a","createdAt":100,"recipientName":"Minh","recipientRelation":"Con","situation":"S1","reasons":[],"status":"PENDING"},
              {"id":"b","createdAt":200,"recipientName":"Lan","recipientRelation":"Con","situation":"S2","reasons":[],"status":"SENT_UNCONFIRMED"}
            ]
        """.trimIndent()
        val parsed = json.decodeFromString<List<SupportRequest>>(legacyJson)
        assertEquals(RequestStatus.QUEUED, parsed[0].status)
        assertEquals(RequestStatus.SENT, parsed[1].status)
        assertEquals("a", parsed[0].idempotencyKey)
    }

    @Test
    fun respectsHistoryOptOutAndRetry() {
        val file = tmp.newFile("support_requests_optout.json")
        SupportRequestStore.init(file) { 2_000_000L }
        SupportRequestStore.clearAll()
        SupportRequestStore.setHistoryEnabled(false)

        val first = SupportRequestStore.createAndSend("Minh", "Con trai", "Tình huống A", listOf("Lý do A"), RequestStatus.FAILED)
        val second = SupportRequestStore.createAndSend("Lan", "Con gái", "Tình huống B", listOf("Lý do B"), RequestStatus.QUEUED)

        assertEquals(1, SupportRequestStore.requests.value.size)
        assertEquals(second.id, SupportRequestStore.requests.value.first().id)

        SupportRequestStore.retry(second.id, RequestStatus.SENT)
        assertEquals(RequestStatus.SENT, SupportRequestStore.requests.value.first().status)
        assertTrue(first.id != second.id)
    }

    @Test
    fun recordsActivitiesRespectingHistoryToggleAndClearAll() {
        val file = tmp.newFile("support_activities.json")
        SupportRequestStore.init(file) { 3_000_000L }
        SupportRequestStore.clearAll()
        SupportRequestStore.setHistoryEnabled(true)

        val saved = SupportRequestStore.recordActivity(
            kind = ActivityKind.MANUAL_CHECK,
            title = "Có dấu hiệu giả mạo ngân hàng",
            statusLabel = "Kiểm tra đường dẫn",
            riskHigh = true,
            reasons = listOf("Đuôi tên miền lạ", "Nhắc tới OTP", "Thúc giục", "Lý do 4 cắt bỏ"),
            needsAttention = true,
        )
        assertNotNull(saved)
        assertEquals(1, SupportRequestStore.activities.value.size)
        assertEquals(3, SupportRequestStore.activities.value.first().reasons.size)

        SupportRequestStore.resolveAttention(saved!!.id)
        assertEquals(false, SupportRequestStore.activities.value.first().needsAttention)

        SupportRequestStore.setHistoryEnabled(false)
        val skipped = SupportRequestStore.recordActivity(
            kind = ActivityKind.FAMILY_VERIFY,
            title = "Xác minh qua số đã lưu: Minh",
            statusLabel = "Đã mở trình quay số",
        )
        assertNull(skipped)
        assertEquals(1, SupportRequestStore.activities.value.size)

        SupportRequestStore.clearAll()
        assertTrue(SupportRequestStore.activities.value.isEmpty())
        assertTrue(SupportRequestStore.requests.value.isEmpty())
    }
}
