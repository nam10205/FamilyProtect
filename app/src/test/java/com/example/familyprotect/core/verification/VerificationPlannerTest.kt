package com.example.familyprotect.core.verification

import com.example.familyprotect.core.FamilyContact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VerificationPlannerTest {

    @Test
    fun uc2Step1SelectsCallSavedContactOverSecretClueAndCrossVerify() {
        val vc = AdaptiveVerificationEngine.createCase(
            rawInput = "Mẹ ơi con đổi số mới đây, chuyển 15 triệu vào tài khoản bạn",
            claimedPersonName = "Minh",
            nowMs = 1000L,
            caseId = "uc2-step1",
        )
        val plan = VerificationPlanner.planNext(
            vc,
            PlannerContext(
                hasSavedContact = true,
                hasAlternativeContact = true,
                hasActiveSupporter = true,
                hasSecretClue = true,
            ),
        )
        assertEquals(PlannedActionType.CALL_SAVED_CONTACT, plan.primaryAction)
        assertEquals(VerificationDimension.IDENTITY, plan.targetDimension)
        assertEquals(1, plan.stepNumber)
        assertTrue(plan.rankedCandidates.first().action == PlannedActionType.CALL_SAVED_CONTACT)
        // Guardrail: secret clue never outranks required verification steps
        val secretScore = plan.rankedCandidates.first { it.action == PlannedActionType.REVIEW_SECRET_CLUE }.utility
        val callScore = plan.rankedCandidates.first { it.action == PlannedActionType.CALL_SAVED_CONTACT }.utility
        assertTrue(callScore > secretScore)
    }

    @Test
    fun uc2AdvancesFromIdentityToIntentThenRecipient() {
        var vc = AdaptiveVerificationEngine.createCase(
            rawInput = "Con đổi số nhờ chuyển 5 triệu",
            claimedPersonName = "Minh",
            nowMs = 1000L,
            caseId = "uc2-step2",
        )
        vc = AdaptiveVerificationEngine.updateDimension(
            vc,
            VerificationDimension.IDENTITY,
            EvidenceStatus.INDEPENDENTLY_CONFIRMED,
            nowMs = 2000L,
        )
        val step2 = VerificationPlanner.planNext(vc, PlannerContext(hasSavedContact = true, hasSecretClue = true))
        assertEquals(PlannedActionType.CONFIRM_INTENT_AND_RECIPIENT, step2.primaryAction)
        assertEquals(VerificationDimension.INTENT, step2.targetDimension)
        assertEquals(2, step2.stepNumber)

        vc = AdaptiveVerificationEngine.updateDimension(
            vc,
            VerificationDimension.INTENT,
            EvidenceStatus.INDEPENDENTLY_CONFIRMED,
            nowMs = 3000L,
        )
        val step3 = VerificationPlanner.planNext(vc, PlannerContext(hasSavedContact = true))
        assertEquals(PlannedActionType.CONFIRM_INTENT_AND_RECIPIENT, step3.primaryAction)
        assertEquals(VerificationDimension.RECIPIENT, step3.targetDimension)
    }

    @Test
    fun uc2PivotsToCrossVerifyWhenUnreachable() {
        var vc = AdaptiveVerificationEngine.createCase(
            rawInput = "Mẹ ơi con mất máy cần gấp 10 triệu",
            nowMs = 1000L,
            caseId = "uc2-unreachable",
        )
        vc = AdaptiveVerificationEngine.updateDimension(
            vc,
            VerificationDimension.IDENTITY,
            EvidenceStatus.UNREACHABLE,
            nowMs = 2000L,
        )
        val plan = VerificationPlanner.planNext(
            vc,
            PlannerContext(hasSavedContact = true, hasAlternativeContact = true, hasActiveSupporter = true),
        )
        assertEquals(PlannedActionType.CROSS_VERIFY_FAMILY, plan.primaryAction)
        assertEquals(VerificationDimension.CROSS_VERIFICATION, plan.targetDimension)
    }

    @Test
    fun contradictedImmediatelyRoutesToLikelyScamConclusion() {
        var vc = AdaptiveVerificationEngine.createCase(
            rawInput = "Mẹ ơi con đổi số mới, chuyển tiền giúp con",
            nowMs = 1000L,
            caseId = "uc2-scam",
        )
        vc = AdaptiveVerificationEngine.updateDimension(
            vc,
            VerificationDimension.IDENTITY,
            EvidenceStatus.CONTRADICTED,
            nowMs = 2000L,
        )
        val plan = VerificationPlanner.planNext(vc)
        assertEquals(PlannedActionType.CONCLUDE_LIKELY_SCAM, plan.primaryAction)
    }

    @Test
    fun bankAuthorityAndApkScenariosSelectCheckOfficialChannelFirst() {
        val scenarios = listOf(
            VerificationScenario.BANK_BIOMETRIC_OR_CREDENTIAL,
            VerificationScenario.AUTHORITY_PRESSURE,
            VerificationScenario.EXTERNAL_APP_INSTALL,
        )
        scenarios.forEach { sc ->
            val vc = AdaptiveVerificationEngine.createCase(
                scenarioOverride = sc,
                nowMs = 1000L,
                caseId = "sc-${sc.name}",
            )
            val plan = VerificationPlanner.planNext(
                vc,
                PlannerContext(hasOfficialDirectoryMatch = true, hasSecretClue = true),
            )
            assertEquals("Expected official channel first for $sc", PlannedActionType.CHECK_OFFICIAL_CHANNEL, plan.primaryAction)
            assertEquals(VerificationDimension.OFFICIAL_CHANNEL, plan.targetDimension)
        }
    }

    @Test
    fun moneyOrVietQrStartsDirectlyAtIntentAndRecipient() {
        val vc = AdaptiveVerificationEngine.createCase(
            scenarioOverride = VerificationScenario.MONEY_OR_VIETQR,
            rawInput = "Quét mã VietQR chuyển 2 triệu",
            nowMs = 1000L,
            caseId = "qr-case",
        )
        val plan = VerificationPlanner.planNext(vc, PlannerContext(hasSecretClue = true))
        assertEquals(PlannedActionType.CONFIRM_INTENT_AND_RECIPIENT, plan.primaryAction)
        assertEquals(VerificationDimension.INTENT, plan.targetDimension)
    }

    @Test
    fun matchContactForCaseFindsMatchingRelativeOrReturnsNull() {
        val contacts = listOf(
            FamilyContact(name = "Nguyễn Minh", phone = "0912345678", relation = "Con trai", id = "c-minh"),
            FamilyContact(name = "Lan", phone = "0987654321", relation = "Con gái", id = "c-lan"),
        )
        val matchedByName = VerificationPlanner.matchContactForCase(
            "Me oi con Minh moi doi so, chuyen 15 trieu giup con",
            contacts,
        )
        assertNotNull(matchedByName)
        assertEquals("c-minh", matchedByName?.id)

        val matchedByRelation = VerificationPlanner.matchContactForCase(
            "Con gái vừa nhắn tin nhờ đóng tiền",
            contacts,
        )
        assertNotNull(matchedByRelation)
        assertEquals("c-lan", matchedByRelation?.id)

        val noMatch = VerificationPlanner.matchContactForCase(
            "Ngân hàng thông báo cập nhật sinh trắc học",
            contacts,
        )
        assertNull(noMatch)
    }

    @Test
    fun secretClueNeverOutranksRequiredVerificationActions() {
        val vc = AdaptiveVerificationEngine.createCase(
            scenarioOverride = VerificationScenario.FAMILY_IMPERSONATION,
            nowMs = 1000L,
            caseId = "guardrail-secret",
        )
        val plan = VerificationPlanner.planNext(
            vc,
            PlannerContext(hasSavedContact = false, hasSecretClue = true, hasActiveSupporter = false),
        )
        assertTrue(plan.primaryAction != PlannedActionType.REVIEW_SECRET_CLUE)
    }
}
