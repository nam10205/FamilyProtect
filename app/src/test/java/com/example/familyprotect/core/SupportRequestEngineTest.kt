package com.example.familyprotect.core

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SupportRequestEngineTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @After
    fun tearDown() {
        Backend.deviceId = { FamilyStore.deviceId }
        SupportOutbox.clear()
    }

    @Test
    fun stateMachinePreventsLocalAckAndLocksTerminalStates() {
        assertFalse(SupportRequestStateMachine.isConfirmedViewed(RequestStatus.SENT))
        assertTrue(SupportRequestStateMachine.isConfirmedViewed(RequestStatus.ACKNOWLEDGED))

        assertFalse(SupportRequestStateMachine.canTransition(RequestStatus.SENT, RequestStatus.ACKNOWLEDGED, fromServer = false))
        assertTrue(SupportRequestStateMachine.canTransition(RequestStatus.SENT, RequestStatus.ACKNOWLEDGED, fromServer = true))

        for (terminal in listOf(RequestStatus.ACKNOWLEDGED, RequestStatus.EXPIRED, RequestStatus.CANCELLED)) {
            assertTrue(SupportRequestStateMachine.isTerminal(terminal))
            assertFalse(SupportRequestStateMachine.canTransition(terminal, RequestStatus.QUEUED, fromServer = true))
            assertFalse(SupportRequestStateMachine.canTransition(terminal, RequestStatus.SENT, fromServer = true))
        }
    }

    @Test
    fun outboxBackoffScheduleAndOfflineRetryWithIdempotencyWorkCleanly() = runTest {
        assertEquals(30_000L, SupportOutbox.computeBackoffMs(1))
        assertEquals(120_000L, SupportOutbox.computeBackoffMs(2))
        assertEquals(300_000L, SupportOutbox.computeBackoffMs(3))
        assertEquals(600_000L, SupportOutbox.computeBackoffMs(4))
        assertEquals(600_000L, SupportOutbox.computeBackoffMs(5))

        FamilyStore.init(tmp.newFile("fam.json"))
        FamilyStore.paired = true
        SupportRequestStore.init(tmp.newFile("req.json")) { 1_000_000L }
        SupportRequestStore.clearAll()
        SupportOutbox.init(tmp.newFile("outbox.json"))

        var scheduledDelay: Long? = null
        // 1. Offline submit -> QUEUED and persisted in Outbox
        val queued = SupportRequestRepository.submit(
            context = null,
            recipientName = "Minh",
            recipientRelation = "Con trai",
            situation = "Nghi giả danh OTP 123456",
            reasons = listOf("Đòi chuyển khoản"),
            nowMs = 1_000_000L,
            createRemote = { _, _, _, _, _ -> null },
            scheduleWorker = { scheduledDelay = it },
        )
        assertEquals(RequestStatus.QUEUED, queued.status)
        assertEquals(30_000L, scheduledDelay)
        assertEquals(1, SupportOutbox.peekAll().size)
        val idemKey = queued.idempotencyKey

        // 2. Drain outbox before nextRetryAt skips retry & returns true (work remains)
        assertTrue(SupportRequestRepository.drainOutbox(nowMs = 1_010_000L) { _, _, _, _, _ -> null })

        // 3. Drain outbox after backoff succeeds with SAME idempotencyKey and clears outbox
        var seenIdemKey: String? = null
        val doneRemaining = SupportRequestRepository.drainOutbox(nowMs = 1_035_000L) { key, name, sit, reasons, _ ->
            seenIdemKey = key
            SupportRequestDto(
                id = "srv-req-1",
                idempotencyKey = key,
                recipientName = name,
                situation = sit,
                reasons = reasons,
                status = "SENT",
                createdAt = 1_000_000L,
                expiresAt = 2_800_000L,
                sentAt = 1_035_000L,
            )
        }
        assertFalse(doneRemaining)
        assertEquals(idemKey, seenIdemKey)
        assertEquals(0, SupportOutbox.peekAll().size)
        val stored = SupportRequestStore.requests.value.first()
        assertEquals("srv-req-1", stored.id)
        assertEquals(RequestStatus.SENT, stored.status)
    }

    @Test
    fun repositorySyncAndCancelAndConfirmPairWorkWithBackendApi() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            Backend.baseUrl = server.url("/").toString().trimEnd('/')
            Backend.deviceId = { "dev-eng" }

            FamilyStore.init(tmp.newFile("fam2.json"))
            FamilyStore.paired = true
            SupportRequestStore.init(tmp.newFile("req2.json")) { 2_000_000L }
            SupportRequestStore.clearAll()
            SupportOutbox.init(tmp.newFile("outbox2.json"))

            // 1. Pair confirmation API
            server.enqueue(MockResponse().setBody("""{"paired":true,"childName":"Minh","pendingConfirm":false}"""))
            val confirmed = Backend.confirmPair(999L)
            assertTrue(confirmed.paired)
            assertEquals("Minh", confirmed.childName)
            assertEquals("/pair/confirm", server.takeRequest().path)

            // 2. Create Support Request API -> SENT
            server.enqueue(
                MockResponse().setBody(
                    """{"id":"srv-2","idempotencyKey":"k-fixed","recipientName":"Minh","situation":"Hỏi kiểm tra","reasons":["Lý do 1"],"status":"SENT","createdAt":2000000,"expiresAt":3800000,"sentAt":2000100}""",
                ),
            )
            val created = SupportRequestRepository.submit(
                context = null,
                recipientName = "Minh",
                recipientRelation = "Con trai",
                situation = "Hỏi kiểm tra",
                reasons = listOf("Lý do 1"),
                nowMs = 2_000_000L,
            )
            assertEquals(RequestStatus.SENT, created.status)
            assertEquals("srv-2", created.id)
            assertEquals("/support-requests", server.takeRequest().path)

            // 3. Sync from server brings back ACKNOWLEDGED from Telegram callback
            server.enqueue(
                MockResponse().setBody(
                    """[{"id":"srv-2","idempotencyKey":"k-fixed","recipientName":"Minh","situation":"Hỏi kiểm tra","reasons":["Lý do 1"],"status":"ACKNOWLEDGED","createdAt":2000000,"expiresAt":3800000,"sentAt":2000100,"acknowledgedAt":2050000,"acknowledgedByName":"Minh"}]""",
                ),
            )
            assertTrue(SupportRequestRepository.syncFromBackend())
            val acked = SupportRequestStore.requests.value.first { it.id == "srv-2" }
            assertEquals(RequestStatus.ACKNOWLEDGED, acked.status)
            assertNotNull(acked.acknowledgedAt)
            assertEquals("Minh", acked.acknowledgedByName)
            assertEquals("/support-requests", server.takeRequest().path)

            // 4. Reject pair API
            server.enqueue(MockResponse().setBody("""{"ok":true,"rejected":1}"""))
            assertTrue(Backend.rejectPair(888L))
            assertEquals("/pair/reject", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }
}
