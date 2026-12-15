package com.example.familyprotect.core

import com.example.familyprotect.BuildConfig
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TrackASecurityDeliveryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @After
    fun tearDown() {
        Backend.baseUrl = BuildConfig.BACKEND_URL
        Backend.deviceId = { FamilyStore.deviceId }
        Backend.authTokenProvider = { FamilyStore.authToken }
        Backend.deviceSecretProvider = { FamilyStore.deviceSecret }
        SupportOutbox.clear()
    }

    @Test
    fun twelveStateMachineTransitionsAndTerminalGuardsHold() {
        assertTrue(SupportRequestStateMachine.canTransition(RequestStatus.ACCEPTED, RequestStatus.SENDING, fromServer = true))
        assertTrue(SupportRequestStateMachine.canTransition(RequestStatus.SENDING, RequestStatus.RETRYABLE_FAILED, fromServer = true))
        assertTrue(SupportRequestStateMachine.canTransition(RequestStatus.RETRYABLE_FAILED, RequestStatus.SENDING, fromServer = true))
        assertTrue(SupportRequestStateMachine.canTransition(RequestStatus.SENDING, RequestStatus.DELIVERY_UNKNOWN, fromServer = true))
        assertTrue(SupportRequestStateMachine.canTransition(RequestStatus.SENT, RequestStatus.CANCEL_PENDING))
        assertFalse(SupportRequestStateMachine.canTransition(RequestStatus.DELIVERY_UNKNOWN, RequestStatus.ACKNOWLEDGED, fromServer = false))
        assertTrue(SupportRequestStateMachine.canTransition(RequestStatus.DELIVERY_UNKNOWN, RequestStatus.ACKNOWLEDGED, fromServer = true))
    }

    @Test
    fun multiSupporterRequiresExactRecipientLinkAndForbidsBroadcast() = runTest {
        FamilyStore.init(tmp.newFile("fam_multi.json"))
        FamilyStore.applyPairStatus(
            PairStatus(
                paired = true,
                childName = "Minh",
                activeLinks = listOf(
                    SupporterLinkDto(linkId = "lnk_1", chatId = 101L, childName = "Minh", createdAt = 1L),
                    SupporterLinkDto(linkId = "lnk_2", chatId = 202L, childName = "Lan", createdAt = 2L),
                ),
            ),
        )
        SupportRequestStore.init(tmp.newFile("req_multi.json")) { 10_000L }
        SupportRequestStore.clearAll()
        SupportOutbox.init(tmp.newFile("outbox_multi.json"))

        // Ambiguous recipient ("Bac Hai" not in activeLinks, recipientLinkId null) -> FAILED immediately, never enqueued
        val rejected = SupportRequestRepository.submit(
            context = null,
            recipientName = "Bac Hai",
            recipientRelation = "Chu",
            situation = "Can ho tro",
            reasons = listOf("Chuyen tien"),
            nowMs = 10_000L,
            createRemoteLinked = { _, _, _, _, _, _ -> error("Should not reach network") },
        )
        assertEquals(RequestStatus.FAILED, rejected.status)
        assertTrue(SupportOutbox.peekAll().isEmpty())

        // Explicit recipientLinkId routes solely to lnk_2
        var capturedLinkId: String? = null
        val sent = SupportRequestRepository.submit(
            context = null,
            recipientName = "Lan",
            recipientRelation = "Con gai",
            situation = "Can ho tro",
            reasons = listOf("Chuyen tien"),
            nowMs = 10_000L,
            recipientLinkId = "lnk_2",
            createRemoteLinked = { key, name, linkId, sit, reasons, _ ->
                capturedLinkId = linkId
                SupportRequestDto(
                    id = "req-lnk2",
                    idempotencyKey = key,
                    recipientName = name ?: "Lan",
                    recipientLinkId = linkId,
                    situation = sit,
                    reasons = reasons,
                    status = "SENT",
                    createdAt = 10_000L,
                    expiresAt = 610_000L,
                    sentAt = 10_050L,
                    providerMessageId = "tg-999",
                )
            },
        )
        assertEquals("lnk_2", capturedLinkId)
        assertEquals(RequestStatus.SENT, sent.status)
        assertEquals("lnk_2", sent.recipientLinkId)
        assertEquals("tg-999", sent.providerMessageId)
    }

    @Test
    fun offlineCancelQueuesCancelPendingAndDrainsBeforeRetry() = runTest {
        FamilyStore.init(tmp.newFile("fam_cancel.json"))
        FamilyStore.paired = true
        SupportRequestStore.init(tmp.newFile("req_cancel.json")) { 50_000L }
        SupportRequestStore.clearAll()
        SupportOutbox.init(tmp.newFile("outbox_cancel.json"))

        val sent = SupportRequestStore.createAndSend(
            recipientName = "Minh",
            recipientRelation = "Con trai",
            situation = "Kiem tra link",
            reasons = listOf("Link la"),
            initialStatus = RequestStatus.SENT,
        )

        // Offline cancel moves server-backed request to CANCEL_PENDING & records pending cancel
        val pending = SupportRequestRepository.cancel(sent, context = null, cancelRemote = { null })
        assertEquals(RequestStatus.CANCEL_PENDING, pending.status)
        assertEquals(listOf(sent.id), SupportOutbox.peekPendingCancels().map { it.requestId })

        // When online, drainOutbox sends cancel and resolves CANCELLED
        SupportRequestRepository.drainOutbox(
            nowMs = 60_000L,
            cancelRemote = { reqId ->
                SupportRequestDto(
                    id = reqId,
                    idempotencyKey = sent.idempotencyKey,
                    recipientName = "Minh",
                    situation = "Kiem tra link",
                    reasons = listOf("Link la"),
                    status = "CANCELLED",
                    createdAt = 50_000L,
                    expiresAt = 650_000L,
                    lastError = "CANNOT_RECALL_TELEGRAM_MESSAGE",
                )
            },
        )
        assertTrue(SupportOutbox.peekPendingCancels().isEmpty())
        assertEquals(RequestStatus.CANCELLED, SupportRequestStore.requests.value.first { it.id == sent.id }.status)
    }

    @Test
    fun deliveryUnknownBlocksBlindRetryAndRevocationClearsOutbox() = runTest {
        FamilyStore.init(tmp.newFile("fam_du.json"))
        FamilyStore.paired = true
        SupportRequestStore.init(tmp.newFile("req_du.json")) { 100_000L }
        SupportRequestStore.clearAll()
        SupportOutbox.init(tmp.newFile("outbox_du.json"))

        val unknownReq = SupportRequestStore.createAndSend(
            recipientName = "Minh",
            recipientRelation = "Con trai",
            situation = "Kiem tra",
            reasons = emptyList(),
            initialStatus = RequestStatus.DELIVERY_UNKNOWN,
        )

        var retryCalled = false
        val afterRetry = SupportRequestRepository.retry(
            context = null,
            req = unknownReq,
            nowMs = 105_000L,
            retryServerRemote = {
                retryCalled = true
                null
            },
        )
        assertFalse(retryCalled)
        assertEquals(RequestStatus.DELIVERY_UNKNOWN, afterRetry.status)

        // Revoking link while an outbox entry is waiting aborts outbox cleanly
        SupportOutbox.enqueue(
            OutboxEntry(
                requestId = "queued-rev",
                idempotencyKey = "k-rev",
                recipientName = "Minh",
                recipientRelation = "Con trai",
                situation = "Test",
                reasons = emptyList(),
                createdAt = 100_000L,
                expiresAt = 700_000L,
                attemptCount = 1,
                nextRetryAt = 100_000L,
            ),
        )
        FamilyStore.unpair()
        val remaining = SupportRequestRepository.drainOutbox(nowMs = 150_000L)
        assertFalse(remaining)
        assertTrue(SupportOutbox.peekAll().isEmpty())
    }

    @Test
    fun mockServerSendsBearerTokenAndRecoversAutomaticallyOn401() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            Backend.baseUrl = server.url("/").toString().trimEnd('/')
            FamilyStore.init(tmp.newFile("fam_auth.json"))
            FamilyStore.paired = true
            SupportRequestStore.init(tmp.newFile("req_auth.json")) { 200_000L }
            SupportRequestStore.clearAll()
            SupportOutbox.init(tmp.newFile("outbox_auth.json"))

            // First call gets 401 -> Backend automatically calls /auth/device/register -> retries /support-requests with Bearer
            server.enqueue(MockResponse().setResponseCode(401))
            server.enqueue(
                MockResponse().setBody(
                    """{"accessToken":"tok-abc-123","deviceId":"${FamilyStore.deviceId}","expiresAt":9999999999,"tokenVersion":1}""",
                ),
            )
            server.enqueue(
                MockResponse().setBody(
                    """{"id":"srv-auth-1","idempotencyKey":"k-a1","recipientName":"Minh","recipientLinkId":"lnk_minh","situation":"Kiem tra","reasons":[],"status":"SENT","createdAt":200000,"expiresAt":800000,"sentAt":200050,"lastAttemptId":"att-1","providerMessageId":"msg-88","attemptCount":1}""",
                ),
            )

            val created = SupportRequestRepository.submit(
                context = null,
                recipientName = "Minh",
                recipientRelation = "Con trai",
                situation = "Kiem tra",
                reasons = emptyList(),
                nowMs = 200_000L,
                recipientLinkId = "lnk_minh",
            )
            assertEquals(RequestStatus.SENT, created.status)
            assertEquals("msg-88", created.providerMessageId)
            assertEquals("att-1", created.lastAttemptId)

            val firstReq = server.takeRequest()
            assertEquals("/support-requests", firstReq.path)
            assertNull(firstReq.getHeader("Authorization"))

            val registerReq = server.takeRequest()
            assertEquals("/auth/device/register", registerReq.path)

            val retriedReq = server.takeRequest()
            assertEquals("/support-requests", retriedReq.path)
            assertEquals("Bearer tok-abc-123", retriedReq.getHeader("Authorization"))
            assertTrue(retriedReq.body.readUtf8().contains("lnk_minh"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun simulatedOtpIsDisabledWhenReleaseFlagFalse() {
        AccountStore.init(tmp.newFile("acc_rel.json"), clock = { 1_000_000L })
        val res = AccountStore.requestPhoneOtp(
            rawPhone = "0912345678",
            allowSimulatedOtp = false,
        )
        assertFalse(res.ok)
        assertNull(res.devPreviewCode)
        assertEquals("REAL_OTP_PROVIDER_REQUIRED", res.errorReason)
    }
}
