package com.example.familyprotect.core

import com.example.familyprotect.ui.screens.buildSafetyTimeline
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class Phase2CollaborativeVerificationTest {

    private fun setupStores(dir: File, clockMs: Long = 10_000L): Pair<SupporterLinkDto, SupporterLinkDto> {
        FamilyStore.init(File(dir, "family.json")) { clockMs }
        SupportOutbox.init(File(dir, "outbox.json"))
        SupportRequestStore.init(File(dir, "support.json")) { clockMs }

        val linkMinh = SupporterLinkDto(linkId = "lnk_minh", chatId = 77001L, childName = "Minh", status = "ACTIVE")
        val linkLan = SupporterLinkDto(linkId = "lnk_lan", chatId = 77002L, childName = "Lan", status = "ACTIVE")
        FamilyStore.applyPairStatus(
            PairStatus(
                paired = true,
                childName = "Minh",
                activeLinks = listOf(linkMinh, linkLan),
            ),
        )
        FamilyStore.shareHelpRequestsEnabled = true
        return linkMinh to linkLan
    }

    @Test
    fun storeAppliesStructuredSupporterResponsesAndRejectsDisallowedCodes() {
        val dir = Files.createTempDirectory("fp-p2-store").toFile()
        try {
            val (linkMinh, linkLan) = setupStores(dir, 50_000L)
            val created = SupportRequestStore.createAndSend(
                recipientName = "Minh",
                recipientRelation = "Con trai",
                situation = "Nghi gia danh nguoi than",
                reasons = listOf("Doi chuyen khoan gap"),
                initialStatus = RequestStatus.SENT,
                idempotencyKey = "idem-p2-1",
                recipientLinkId = linkMinh.linkId,
                requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                verificationDimensions = listOf("IDENTITY", "RECIPIENT"),
                fallbackLinkId = linkLan.linkId,
            )

            // First server ack (no response code yet)
            SupportRequestStore.applyServerDto(
                SupportRequestDto(
                    id = "srv-p2-1",
                    idempotencyKey = "idem-p2-1",
                    recipientName = "Minh",
                    recipientLinkId = linkMinh.linkId,
                    situation = "Nghi gia danh nguoi than",
                    reasons = listOf("Doi chuyen khoan gap"),
                    status = "ACKNOWLEDGED",
                    createdAt = 50_000L,
                    expiresAt = 650_000L,
                    acknowledgedAt = 60_000L,
                    acknowledgedByName = "Minh",
                    requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                    verificationDimensions = listOf("IDENTITY", "RECIPIENT"),
                    fallbackLinkId = linkLan.linkId,
                ),
            )
            var current = SupportRequestStore.requests.value.first { it.id == "srv-p2-1" }
            assertEquals(RequestStatus.ACKNOWLEDGED, current.status)
            assertNull(current.supporterResponseCode)

            // Disallowed payment-approval string must be ignored
            SupportRequestStore.applyServerDto(
                SupportRequestDto(
                    id = "srv-p2-1",
                    idempotencyKey = "idem-p2-1",
                    recipientName = "Minh",
                    recipientLinkId = linkMinh.linkId,
                    situation = "Nghi gia danh nguoi than",
                    reasons = listOf("Doi chuyen khoan gap"),
                    status = "ACKNOWLEDGED",
                    createdAt = 50_000L,
                    expiresAt = 650_000L,
                    acknowledgedAt = 60_000L,
                    acknowledgedByName = "Minh",
                    supporterResponseCode = "SAFE_TO_PAY",
                ),
            )
            current = SupportRequestStore.requests.value.first { it.id == "srv-p2-1" }
            assertNull(current.supporterResponseCode)

            // Valid structured response updates even when already ACKNOWLEDGED -> ACKNOWLEDGED
            SupportRequestStore.applyServerDto(
                SupportRequestDto(
                    id = "srv-p2-1",
                    idempotencyKey = "idem-p2-1",
                    recipientName = "Minh",
                    recipientLinkId = linkMinh.linkId,
                    situation = "Nghi gia danh nguoi than",
                    reasons = listOf("Doi chuyen khoan gap"),
                    status = "ACKNOWLEDGED",
                    createdAt = 50_000L,
                    expiresAt = 650_000L,
                    acknowledgedAt = 60_000L,
                    acknowledgedByName = "Minh",
                    supporterResponseCode = CollaborativeVerification.RESP_CONFIRMED_FAKE,
                    supporterRespondedAt = 75_000L,
                    supporterNote = "Da hoi chéo, khong co vu nay",
                ),
            )
            current = SupportRequestStore.requests.value.first { it.id == "srv-p2-1" }
            assertEquals(CollaborativeVerification.RESP_CONFIRMED_FAKE, current.supporterResponseCode)
            assertEquals(75_000L, current.supporterRespondedAt)
            assertEquals(created.fallbackLinkId, current.fallbackLinkId)
            assertFalse(
                "CONFIRMED_FAKE should stop fallback escalation recommendation",
                CollaborativeVerification.canEscalateToFallback(current, listOf(linkMinh, linkLan)),
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun repositoryEscalateToFallbackEnforcesSingleBackupAndQueuesOffline() = runBlocking {
        val dir = Files.createTempDirectory("fp-p2-esc").toFile()
        try {
            val (linkMinh, linkLan) = setupStores(dir, 100_000L)
            val original = SupportRequestRepository.submit(
                context = null,
                recipientName = "Minh",
                recipientRelation = "Con trai",
                situation = "Can kiem chung chuyen tien",
                reasons = listOf("Chua ro nguoi nhan"),
                nowMs = 100_000L,
                recipientLinkId = linkMinh.linkId,
                createRemoteLinked = { idem, name, linkId, sit, reasons, _ ->
                    SupportRequestDto(
                        id = "orig-1",
                        idempotencyKey = idem,
                        recipientName = name,
                        recipientLinkId = linkId,
                        situation = sit,
                        reasons = reasons,
                        status = "ACKNOWLEDGED",
                        createdAt = 100_000L,
                        expiresAt = 700_000L,
                        acknowledgedAt = 120_000L,
                        acknowledgedByName = "Minh",
                        requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                        verificationDimensions = listOf("IDENTITY", "RECIPIENT"),
                        supporterResponseCode = CollaborativeVerification.RESP_COULD_NOT_VERIFY_WAIT,
                        supporterRespondedAt = 120_000L,
                        fallbackLinkId = linkLan.linkId,
                    )
                },
                requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                verificationDimensions = listOf("IDENTITY", "RECIPIENT"),
                fallbackLinkId = linkLan.linkId,
            )

            assertTrue(CollaborativeVerification.canEscalateToFallback(original, listOf(linkMinh, linkLan)))

            // Reject escalating to same primary link
            val sameRejected = SupportRequestRepository.escalateToFallback(
                context = null,
                original = original,
                fallbackLink = linkMinh,
                nowMs = 130_000L,
            )
            assertEquals(RequestStatus.FAILED, sameRejected.status)

            // Valid escalation to strictly 1 backup supporter (Lan)
            var calledLinkId: String? = null
            val escalated = SupportRequestRepository.escalateToFallback(
                context = null,
                original = original,
                fallbackLink = linkLan,
                nowMs = 140_000L,
                escalateRemote = { origId, idem, fbLinkId, fbName, _ ->
                    calledLinkId = fbLinkId
                    SupportRequestDto(
                        id = "esc-2",
                        idempotencyKey = idem,
                        recipientName = fbName,
                        recipientLinkId = fbLinkId,
                        situation = original.situation,
                        reasons = original.reasons,
                        status = "SENT",
                        createdAt = 140_000L,
                        expiresAt = 740_000L,
                        sentAt = 141_000L,
                        requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                        verificationDimensions = listOf("IDENTITY", "RECIPIENT", "CROSS_VERIFICATION"),
                        escalatedFromRequestId = origId,
                    )
                },
            )
            assertEquals(linkLan.linkId, calledLinkId)
            assertEquals(RequestStatus.SENT, escalated.status)
            assertEquals(original.id, escalated.escalatedFromRequestId)
            assertTrue(SupportOutbox.peekAll().isEmpty())

            // Offline escalation falls back cleanly into SupportOutbox with escalatedFromRequestId
            val offlineEsc = SupportRequestRepository.escalateToFallback(
                context = null,
                original = original,
                fallbackLink = linkLan,
                nowMs = 150_000L,
                escalateRemote = { _, _, _, _, _ -> null },
                scheduleWorker = {},
            )
            assertEquals(RequestStatus.QUEUED, offlineEsc.status)
            assertEquals(1, SupportOutbox.peekAll().size)
            assertEquals(original.id, SupportOutbox.peekAll().first().escalatedFromRequestId)
            assertEquals(linkLan.linkId, SupportOutbox.peekAll().first().recipientLinkId)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun timelineSurfacesConfirmedFakeAsUrgentAttentionItem() {
        val fakeReq = SupportRequest(
            id = "req-fake",
            createdAt = 200_000L,
            recipientName = "Lan",
            recipientRelation = "Con gái",
            situation = "Nghi gia danh nguoi than",
            reasons = listOf("Doi chuyen khoan gap"),
            status = RequestStatus.ACKNOWLEDGED,
            acknowledgedAt = 210_000L,
            acknowledgedByName = "Lan",
            requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
            verificationDimensions = listOf("IDENTITY", "RECIPIENT"),
            supporterResponseCode = CollaborativeVerification.RESP_CONFIRMED_FAKE,
            supporterRespondedAt = 210_000L,
        )
        val timeline = buildSafetyTimeline(
            events = emptyList(),
            requests = listOf(fakeReq),
            activities = emptyList(),
            vi = true,
        )
        assertEquals(1, timeline.size)
        val item = timeline.first()
        assertTrue(item.isUrgent)
        assertFalse(item.isPositive)
        assertTrue(item.statusText.contains("GIẢ MẠO"))
        assertTrue(item.title.contains("Xác minh chéo"))
    }
}
