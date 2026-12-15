package com.example.familyprotect.core.ai

import com.example.familyprotect.core.AccountStore
import com.example.familyprotect.core.AiVerificationBriefResp
import com.example.familyprotect.core.FamilyContact
import com.example.familyprotect.core.verification.AdaptiveVerificationEngine
import com.example.familyprotect.core.verification.AiVerificationBrief
import com.example.familyprotect.core.verification.EvidenceStatus
import com.example.familyprotect.core.verification.VerificationCaseState
import com.example.familyprotect.core.verification.VerificationDimension
import com.example.familyprotect.core.verification.VerificationScenario
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class Phase3AiVerificationTest {

    @Test
    fun sanitizeTextAndFamilyHintsStripSensitiveTokensAndPhones() {
        val scrubbed = VerificationAiClient.sanitizeTextForAi(
            "Me chuyen vao 19034567890123 ma OTP 654321 tai https://fake.xyz/token=secret123",
        )
        assertFalse(scrubbed.contains("19034567890123"))
        assertFalse(scrubbed.contains("654321"))
        assertFalse(scrubbed.contains("token=secret123"))
        assertTrue(scrubbed.contains("[STK]"))
        assertTrue(scrubbed.contains("[OTP]"))

        val hints = VerificationAiClient.buildSafeFamilyHints(
            listOf(
                FamilyContact(name = "Minh 0912345678", phone = "0912345678", relation = "Con trai"),
                FamilyContact(name = "Lan", phone = "0987654321", relation = "Con gái"),
            ),
        )
        assertTrue(hints.all { h -> h.none { it.isDigit() } })
        assertTrue("Minh" in hints)
        assertTrue("Con trai" in hints)
    }

    @Test
    fun analyzeTextRespectsOptOutToggleAndFallbackStatus() {
        val contacts = listOf(FamilyContact(name = "Minh", phone = "0912345678", relation = "Con trai"))

        val disabledResult = runBlocking {
            VerificationAiClient.analyzeText(
                rawInput = "Me oi chuyen 10 trieu",
                contacts = contacts,
                aiEnabled = false,
                remoteCall = { _, _, _ -> error("Should not be called when disabled") },
            )
        }
        assertNull(disabledResult)

        val fallbackResult = runBlocking {
            VerificationAiClient.analyzeText(
                rawInput = "Me oi chuyen 10 trieu",
                contacts = contacts,
                aiEnabled = true,
                remoteCall = { _, _, _ ->
                    AiVerificationBriefResp(status = "FALLBACK_LOCAL", fallbackReason = "AI_NOT_CONFIGURED")
                },
            )
        }
        assertNull(fallbackResult)

        val enhanced = runBlocking {
            VerificationAiClient.analyzeText(
                rawInput = "Me oi con Minh doi so chuyen 10 trieu",
                contacts = contacts,
                aiEnabled = true,
                remoteCall = { _, _, _ ->
                    AiVerificationBriefResp(
                        status = "AI_ENHANCED",
                        scenario = "FAMILY_IMPERSONATION",
                        claimedIdentity = "Minh",
                        amountHint = "10 triệu",
                        asksThirdPartyRecipient = true,
                        plainSummaryForSenior = "Nghi giả danh Minh.",
                        suggestedCallScript = "Con có đổi số nhờ mẹ chuyển 10 triệu không?",
                    )
                },
            )
        }
        assertNotNull(enhanced)
        assertEquals("Minh", enhanced?.claimedIdentity)
        assertEquals("10 triệu", enhanced?.amountHint)
    }

    @Test
    fun applyAiBriefEnrichesOpenCaseAndNeverDowngradesConfirmedScam() {
        val contacts = listOf(
            FamilyContact(name = "Minh", phone = "0912345678", relation = "Con trai", id = "id-minh"),
            FamilyContact(name = "Lan", phone = "0987654321", relation = "Con gái", id = "id-lan"),
        )
        val openGeneric = AdaptiveVerificationEngine.createCase(
            rawInput = "Chú cần cháu gửi gấp sang tài khoản khác",
            scenarioOverride = VerificationScenario.GENERAL_SUSPICIOUS,
            nowMs = 1000L,
            caseId = "ai-case-1",
        )
        val brief = AiVerificationBrief(
            scenario = "FAMILY_IMPERSONATION",
            claimedIdentity = "Minh",
            claimedRelation = "Con trai",
            amountHint = "15 triệu",
            asksThirdPartyRecipient = true,
            plainSummaryForSenior = "Có dấu hiệu giả danh Minh hỏi chuyển tiền.",
            suggestedCallScript = "Con có nhờ mẹ chuyển 15 triệu không?",
        )

        val enriched = AdaptiveVerificationEngine.applyAiBrief(openGeneric, brief, contacts, nowMs = 2000L)
        assertEquals(VerificationScenario.FAMILY_IMPERSONATION, enriched.scenario)
        assertEquals("id-minh", enriched.matchedContactId)
        assertEquals("15 triệu", enriched.requestedAmountHint)
        assertTrue(enriched.asksThirdPartyRecipient)
        assertNotNull(enriched.aiBrief)

        // Guardrail: already contradicted scam case must stay RESOLVED_LIKELY_SCAM
        val scamCase = AdaptiveVerificationEngine.updateDimension(
            enriched,
            VerificationDimension.IDENTITY,
            EvidenceStatus.CONTRADICTED,
            nowMs = 3000L,
        )
        assertEquals(VerificationCaseState.RESOLVED_LIKELY_SCAM, scamCase.state)
        val afterSecondBrief = AdaptiveVerificationEngine.applyAiBrief(
            scamCase,
            brief.copy(scenario = "MONEY_OR_VIETQR"),
            contacts,
            nowMs = 4000L,
        )
        assertEquals(VerificationCaseState.RESOLVED_LIKELY_SCAM, afterSecondBrief.state)
        assertEquals(VerificationScenario.FAMILY_IMPERSONATION, afterSecondBrief.scenario)
    }

    @Test
    fun accountStorePersistsAiAssistOptInToggle() {
        val dir = Files.createTempDirectory("fp-ai-toggle").toFile()
        try {
            val file = File(dir, "account.json")
            AccountStore.init(file)
            assertFalse(AccountStore.aiAssistEnabledFlow.value)

            AccountStore.setAiAssistEnabled(true)
            assertTrue(AccountStore.aiAssistEnabledFlow.value)

            AccountStore.init(file)
            assertTrue(AccountStore.aiAssistEnabledFlow.value)

            AccountStore.setAiAssistEnabled(false)
            assertFalse(AccountStore.aiAssistEnabledFlow.value)

            AccountStore.init(file)
            assertFalse(AccountStore.aiAssistEnabledFlow.value)
        } finally {
            dir.deleteRecursively()
        }
    }
}
