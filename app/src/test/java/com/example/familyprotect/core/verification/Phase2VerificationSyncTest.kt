package com.example.familyprotect.core.verification

import com.example.familyprotect.core.CollaborativeVerification
import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.PairStatus
import com.example.familyprotect.core.RequestStatus
import com.example.familyprotect.core.SupportOutbox
import com.example.familyprotect.core.SupportRequestDto
import com.example.familyprotect.core.SupportRequestRepository
import com.example.familyprotect.core.SupportRequestStore
import com.example.familyprotect.core.SupporterLinkDto
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class Phase2VerificationSyncTest {

    private fun setupStores(dir: File, clockMs: Long = 10_000L): Pair<SupporterLinkDto, SupporterLinkDto> {
        FamilyStore.init(File(dir, "family.json")) { clockMs }
        SupportOutbox.init(File(dir, "outbox.json"))
        SupportRequestStore.init(File(dir, "support.json")) { clockMs }
        VerificationCaseStore.init(File(dir, "cases.json")) { true }

        val linkMinh = SupporterLinkDto(linkId = "lnk_minh", chatId = 88001L, childName = "Minh", status = "ACTIVE")
        val linkLan = SupporterLinkDto(linkId = "lnk_lan", chatId = 88002L, childName = "Lan", status = "ACTIVE")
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
    fun applySupporterResponseHandlesAllStructuredCodesAndRedactsNote() {
        val base = AdaptiveVerificationEngine.createCase(
            rawInput = "Mẹ ơi con đổi số mới nhờ chuyển 15 triệu",
            scenarioOverride = VerificationScenario.FAMILY_IMPERSONATION,
            nowMs = 1000L,
            caseId = "case-sync-1",
        )

        val fake = AdaptiveVerificationEngine.applySupporterResponse(
            current = base,
            responseCode = CollaborativeVerification.RESP_CONFIRMED_FAKE,
            supporterName = "Lan",
            note = "Minh không nhờ đâu, mã OTP 123456 tuyệt đối giữ kín",
            nowMs = 2000L,
        )
        assertEquals(VerificationCaseState.RESOLVED_LIKELY_SCAM, fake.state)
        assertEquals("Lan", fake.lastSupporterName)
        assertEquals(CollaborativeVerification.RESP_CONFIRMED_FAKE, fake.lastSupporterResponseCode)
        assertFalse(fake.lastSupporterNote.orEmpty().contains("123456"))
        assertEquals(
            EvidenceStatus.CONTRADICTED,
            fake.checks.first { it.dimension == VerificationDimension.CROSS_VERIFICATION }.status,
        )
        assertEquals(PlannedActionType.CONCLUDE_LIKELY_SCAM, VerificationPlanner.planNext(fake).primaryAction)

        val baseUnreachable = AdaptiveVerificationEngine.updateDimension(
            current = base,
            dimension = VerificationDimension.IDENTITY,
            status = EvidenceStatus.UNREACHABLE,
            nowMs = 2500L,
        )
        val wait = AdaptiveVerificationEngine.applySupporterResponse(
            current = baseUnreachable,
            responseCode = CollaborativeVerification.RESP_COULD_NOT_VERIFY_WAIT,
            supporterName = "Minh",
            nowMs = 3000L,
        )
        assertEquals(VerificationCaseState.CROSS_VERIFY, wait.state)
        assertTrue(wait.fallbackRecommended)
        assertEquals(PlannedActionType.CROSS_VERIFY_FAMILY, VerificationPlanner.planNext(wait).primaryAction)

        val hold = AdaptiveVerificationEngine.applySupporterResponse(
            current = base,
            responseCode = CollaborativeVerification.RESP_HOLD_CALLING_NOW,
            supporterName = "Minh",
            nowMs = 4000L,
        )
        assertEquals(VerificationCaseState.UNRESOLVED_HOLD_ACTION, hold.state)

        val bankCase = AdaptiveVerificationEngine.createCase(
            rawInput = "Vietcombank báo khóa sinh trắc học",
            scenarioOverride = VerificationScenario.BANK_BIOMETRIC_OR_CREDENTIAL,
            nowMs = 1000L,
            caseId = "case-bank-1",
        ).copy(recommendedDirectoryIds = emptyList())
        val official = AdaptiveVerificationEngine.applySupporterResponse(
            current = bankCase,
            responseCode = CollaborativeVerification.RESP_CALL_OFFICIAL_CHANNEL,
            supporterName = "Lan",
            nowMs = 5000L,
        )
        assertEquals(VerificationCaseState.DIRECT_CHECK, official.state)
        assertTrue(official.recommendedDirectoryIds.isNotEmpty())
        assertEquals("Lan", official.lastSupporterName)
    }

    @Test
    fun serverSyncFromTelegramUpdatesLinkedVerificationCaseAutomatically() {
        val dir = Files.createTempDirectory("fp-p2-sync").toFile()
        try {
            val (linkMinh, linkLan) = setupStores(dir, 20_000L)
            val vc = AdaptiveVerificationEngine.createCase(
                rawInput = "Mẹ ơi con đổi số mới nhờ chuyển 15 triệu",
                scenarioOverride = VerificationScenario.FAMILY_IMPERSONATION,
                nowMs = 20_000L,
                caseId = "case-e2e-1",
            )
            VerificationCaseStore.upsert(vc)

            val submitted = runBlocking {
                SupportRequestRepository.submit(
                    context = null,
                    recipientName = "Minh",
                    recipientRelation = "Con trai",
                    situation = "Nghi giả danh Minh hỏi chuyển tiền",
                    reasons = listOf("Đổi số mới", "Hối chuyển 15 triệu"),
                    recipientLinkId = linkMinh.linkId,
                    requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                    verificationDimensions = listOf("IDENTITY", "INTENT"),
                    fallbackLinkId = linkLan.linkId,
                    caseId = vc.caseId,
                    createRemoteLinked = { idem, name, linkId, sit, reasons, ttl ->
                        SupportRequestDto(
                            id = "srv-req-1",
                            idempotencyKey = idem,
                            recipientName = name,
                            recipientLinkId = linkId,
                            situation = sit,
                            reasons = reasons,
                            status = "SENT",
                            createdAt = 20_000L,
                            expiresAt = 20_000L + ttl * 1000L,
                            sentAt = 21_000L,
                            requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                            verificationDimensions = listOf("IDENTITY", "INTENT"),
                            fallbackLinkId = linkLan.linkId,
                        )
                    },
                )
            }
            assertEquals("case-e2e-1", submitted.caseId)

            // Supporter clicks CONFIRMED_FAKE on Telegram -> backend sync delivers dto
            SupportRequestStore.applyServerDto(
                SupportRequestDto(
                    id = "srv-req-1",
                    idempotencyKey = submitted.idempotencyKey,
                    recipientName = "Minh",
                    recipientLinkId = linkMinh.linkId,
                    situation = submitted.situation,
                    reasons = submitted.reasons,
                    status = "ACKNOWLEDGED",
                    createdAt = 20_000L,
                    expiresAt = submitted.expiresAt,
                    sentAt = 21_000L,
                    acknowledgedAt = 25_000L,
                    acknowledgedByName = "Minh",
                    supporterResponseCode = CollaborativeVerification.RESP_CONFIRMED_FAKE,
                    supporterRespondedAt = 25_000L,
                    supporterNote = "Con đang ở nhà, đây là lừa đảo",
                ),
            )

            val updatedCase = VerificationCaseStore.findById("case-e2e-1")
            assertNotNull(updatedCase)
            assertEquals(VerificationCaseState.RESOLVED_LIKELY_SCAM, updatedCase!!.state)
            assertEquals("Minh", updatedCase.lastSupporterName)
            assertEquals(CollaborativeVerification.RESP_CONFIRMED_FAKE, updatedCase.lastSupporterResponseCode)
            assertTrue("srv-req-1" in updatedCase.linkedSupportRequestIds)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun fallbackEscalationPropagatesCaseIdAndSyncsBackupSupporterResponse() {
        val dir = Files.createTempDirectory("fp-p2-fallback").toFile()
        try {
            val (linkMinh, linkLan) = setupStores(dir, 30_000L)
            val vc = AdaptiveVerificationEngine.createCase(
                rawInput = "Mẹ ơi con mất máy chuyển 8 triệu",
                scenarioOverride = VerificationScenario.FAMILY_IMPERSONATION,
                nowMs = 30_000L,
                caseId = "case-fb-1",
            )
            VerificationCaseStore.upsert(vc)

            val primaryReq = SupportRequestStore.createAndSend(
                recipientName = "Minh",
                recipientRelation = "Con trai",
                situation = "Nghi giả danh Minh",
                reasons = listOf("Không gọi được số cũ"),
                initialStatus = RequestStatus.SENT,
                idempotencyKey = "idem-primary",
                recipientLinkId = linkMinh.linkId,
                requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                fallbackLinkId = linkLan.linkId,
                caseId = vc.caseId,
            )
            VerificationCaseStore.linkSupportRequest(vc.caseId, primaryReq.id)

            val escalated = runBlocking {
                SupportRequestRepository.escalateToFallback(
                    context = null,
                    original = primaryReq,
                    fallbackLink = linkLan,
                    nowMs = 40_000L,
                    escalateRemote = { _, idem, fbId, fbName, ttl ->
                        SupportRequestDto(
                            id = "srv-fb-1",
                            idempotencyKey = idem,
                            recipientName = fbName,
                            recipientLinkId = fbId,
                            situation = primaryReq.situation,
                            reasons = primaryReq.reasons,
                            status = "SENT",
                            createdAt = 40_000L,
                            expiresAt = 40_000L + ttl * 1000L,
                            sentAt = 41_000L,
                            requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                            escalatedFromRequestId = primaryReq.id,
                        )
                    },
                )
            }
            assertEquals("case-fb-1", escalated.caseId)

            SupportRequestStore.applyServerDto(
                SupportRequestDto(
                    id = "srv-fb-1",
                    idempotencyKey = escalated.idempotencyKey,
                    recipientName = "Lan",
                    recipientLinkId = linkLan.linkId,
                    situation = escalated.situation,
                    reasons = escalated.reasons,
                    status = "ACKNOWLEDGED",
                    createdAt = 40_000L,
                    expiresAt = escalated.expiresAt,
                    sentAt = 41_000L,
                    acknowledgedAt = 45_000L,
                    acknowledgedByName = "Lan",
                    supporterResponseCode = CollaborativeVerification.RESP_CONFIRMED_FAKE,
                    supporterRespondedAt = 45_000L,
                    escalatedFromRequestId = primaryReq.id,
                ),
            )

            val updatedCase = VerificationCaseStore.findById("case-fb-1")!!
            assertEquals(VerificationCaseState.RESOLVED_LIKELY_SCAM, updatedCase.state)
            assertEquals("Lan", updatedCase.lastSupporterName)
            assertTrue("srv-fb-1" in updatedCase.linkedSupportRequestIds)
        } finally {
            dir.deleteRecursively()
        }
    }
}
