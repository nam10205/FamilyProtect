package com.example.familyprotect.core.verification

import com.example.familyprotect.core.FamilyStore
import com.example.familyprotect.core.LocalSecretVault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class Phase1AdaptiveVerificationTest {

    @Test
    fun classifyScenarioCoversCoreVietnameseThreats() {
        assertEquals(
            VerificationScenario.FAMILY_IMPERSONATION,
            AdaptiveVerificationEngine.classifyScenario("Mẹ ơi con đổi số mới đây, gửi gấp 5 triệu vào tài khoản bạn"),
        )
        assertEquals(
            VerificationScenario.MONEY_OR_VIETQR,
            AdaptiveVerificationEngine.classifyScenario("Quét mã VietQR để chuyển tiền lệ phí nhận quà"),
        )
        assertEquals(
            VerificationScenario.BANK_BIOMETRIC_OR_CREDENTIAL,
            AdaptiveVerificationEngine.classifyScenario("Ngân hàng Vietcombank thông báo tạm khóa, bấm link để cập nhật sinh trắc học"),
        )
        assertEquals(
            VerificationScenario.AUTHORITY_PRESSURE,
            AdaptiveVerificationEngine.classifyScenario("Công an gửi lệnh triệu tập, yêu cầu chuyển tiền vào tài khoản tạm giữ"),
        )
        assertEquals(
            VerificationScenario.EXTERNAL_APP_INSTALL,
            AdaptiveVerificationEngine.classifyScenario("Tải file dichvucong.apk ngoài CH Play để nâng mức VNeID"),
        )
    }

    @Test
    fun dialDoesNotConfirmIdentityIntentOrRecipient() {
        var vc = AdaptiveVerificationEngine.createCase(
            rawInput = "Con đổi số mới, chuyển 3 triệu vào stk bạn con nhé",
            claimedPersonName = "Minh",
            nowMs = 1000L,
            caseId = "case-1",
        )
        assertEquals(VerificationScenario.FAMILY_IMPERSONATION, vc.scenario)
        assertTrue(vc.asksThirdPartyRecipient)
        assertEquals("3 trieu", vc.requestedAmountHint)

        // Opening ACTION_DIAL moves state to DIRECT_CHECK and only marks IDENTITY as USER_REPORTED_CONTACTED
        vc = AdaptiveVerificationEngine.recordDialInitiated(vc, nowMs = 2000L)
        assertEquals(VerificationCaseState.DIRECT_CHECK, vc.state)
        assertEquals(1, vc.dialInitiatedCount)
        assertEquals(3, AdaptiveVerificationEngine.unverifiedRequiredDimensions(vc).size)

        // Confirming caller identity still keeps INTENT and RECIPIENT unverified
        vc = AdaptiveVerificationEngine.updateDimension(
            current = vc,
            dimension = VerificationDimension.IDENTITY,
            status = EvidenceStatus.INDEPENDENTLY_CONFIRMED,
            nowMs = 3000L,
        )
        val remaining = AdaptiveVerificationEngine.unverifiedRequiredDimensions(vc).map { it.dimension }.toSet()
        assertEquals(setOf(VerificationDimension.INTENT, VerificationDimension.RECIPIENT), remaining)

        // Attempting to proceed while required checks are unverified puts case in UNRESOLVED_HOLD_ACTION
        val held = AdaptiveVerificationEngine.markUserDecision(vc, stoppedFollowingRequest = false, nowMs = 4000L)
        assertEquals(VerificationCaseState.UNRESOLVED_HOLD_ACTION, held.state)
    }

    @Test
    fun unreachableMovesToCrossVerifyAndContradictedMovesToLikelyScam() {
        val base = AdaptiveVerificationEngine.createCase(
            rawInput = "Mẹ ơi con mất máy đang nhờ bạn nhận giúp 2 triệu",
            nowMs = 1000L,
            caseId = "case-2",
        )
        val unreachable = AdaptiveVerificationEngine.updateDimension(
            current = base,
            dimension = VerificationDimension.IDENTITY,
            status = EvidenceStatus.UNREACHABLE,
            nowMs = 2000L,
        )
        assertEquals(VerificationCaseState.CROSS_VERIFY, unreachable.state)
        assertTrue(unreachable.fallbackRecommended)

        val contradicted = AdaptiveVerificationEngine.updateDimension(
            current = unreachable,
            dimension = VerificationDimension.INTENT,
            status = EvidenceStatus.CONTRADICTED,
            note = "Con nói đang ở nhà, không nhờ chuyển tiền",
            nowMs = 3000L,
        )
        assertEquals(VerificationCaseState.RESOLVED_LIKELY_SCAM, contradicted.state)

        // Even if user does not pick stop, CONTRADICTED locks resolution as RESOLVED_LIKELY_SCAM
        val afterDecision = AdaptiveVerificationEngine.markUserDecision(contradicted, stoppedFollowingRequest = false, nowMs = 4000L)
        assertEquals(VerificationCaseState.RESOLVED_LIKELY_SCAM, afterDecision.state)
    }

    @Test
    fun completingAllRequiredChecksAllowsProceedingOrExplicitStop() {
        var vc = AdaptiveVerificationEngine.createCase(
            rawInput = "Chuyển tiền VietQR 500k tiền ăn",
            nowMs = 1000L,
            caseId = "case-3",
        )
        vc = AdaptiveVerificationEngine.updateDimension(vc, VerificationDimension.INTENT, EvidenceStatus.INDEPENDENTLY_CONFIRMED, nowMs = 2000L)
        vc = AdaptiveVerificationEngine.updateDimension(vc, VerificationDimension.RECIPIENT, EvidenceStatus.INDEPENDENTLY_CONFIRMED, nowMs = 3000L)
        assertTrue(AdaptiveVerificationEngine.unverifiedRequiredDimensions(vc).isEmpty())

        val stopped = AdaptiveVerificationEngine.markUserDecision(vc, stoppedFollowingRequest = true, nowMs = 4000L)
        assertEquals(VerificationCaseState.RESOLVED_USER_CONFIRMED_STOP, stopped.state)

        val proceeded = AdaptiveVerificationEngine.markUserDecision(vc, stoppedFollowingRequest = false, nowMs = 5000L)
        assertEquals(VerificationCaseState.RESOLVED_USER_PROCEEDING_AFTER_CHECK, proceeded.state)
    }

    @Test
    fun trustedDirectoryUsesStrictDomainMatchingAndVerifiedCitations() {
        assertTrue(TrustedDirectory.isOfficialVerifiedDomain("vneid.gov.vn"))
        assertTrue(TrustedDirectory.isOfficialVerifiedDomain("www.vneid.gov.vn"))
        assertTrue(TrustedDirectory.isOfficialVerifiedDomain("portal.vietcombank.com.vn"))

        // Reject lookalike / attacker subdomains
        assertFalse(TrustedDirectory.isOfficialVerifiedDomain("vneid.gov.vn.scam.com"))
        assertFalse(TrustedDirectory.isOfficialVerifiedDomain("fake-vietcombank.com.vn"))
        assertFalse(TrustedDirectory.isOfficialVerifiedDomain("vietcombank-login.com"))
        assertFalse(TrustedDirectory.isOfficialVerifiedDomain(""))

        val authorityMatches = TrustedDirectory.matchRelevantEntries("cong an yeu cau vneid", VerificationScenario.AUTHORITY_PRESSURE)
        assertTrue(authorityMatches.any { it.id == "auth_113" })
        assertTrue(authorityMatches.all { it.sourceUrl.startsWith("https://") && it.lastVerifiedIsoDate.isNotBlank() })
    }

    @Test
    fun familyStoreEncryptsSecretQuestionOnDiskAndMigratesLegacyPlaintext() {
        val dir = Files.createTempDirectory("fp-secret-test").toFile()
        try {
            val storeFile = File(dir, "family.json")
            FamilyStore.init(storeFile) { 10_000L }

            val secretPrompt = "Con mèo đầu tiên của bà tên gì?"
            FamilyStore.secretQuestion = secretPrompt

            assertEquals(secretPrompt, FamilyStore.secretQuestion)
            assertEquals(secretPrompt, FamilyStore.secretQuestionFlow.value)

            val rawJson = storeFile.readText()
            assertFalse("Plaintext secret question must never appear in family.json", rawJson.contains(secretPrompt))
            assertTrue(rawJson.contains("\"secretQuestion\":\"\""))
            assertTrue(rawJson.contains("\"secretQuestionEncrypted\":\""))

            // Reloading from disk must still decrypt cleanly
            FamilyStore.init(storeFile) { 20_000L }
            assertEquals(secretPrompt, FamilyStore.secretQuestion)

            // Simulate legacy plaintext migration
            val legacyFile = File(dir, "legacy_family.json")
            legacyFile.writeText("""{"deviceId":"dev-1","deviceSecret":"salt-hex-123","secretQuestion":"Câu bí mật cũ"}""")
            FamilyStore.init(legacyFile) { 30_000L }

            assertEquals("Câu bí mật cũ", FamilyStore.secretQuestion)
            val migratedJson = legacyFile.readText()
            assertFalse(migratedJson.contains("Câu bí mật cũ"))
            assertTrue(LocalSecretVault.isEncryptedEnvelope(migratedJson.substringAfter("\"secretQuestionEncrypted\":\"").substringBefore("\"")))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun verificationCaseStoreRespectsHistorySetting() {
        val dir = Files.createTempDirectory("fp-case-store").toFile()
        try {
            val file = File(dir, "verification_cases.json")
            var historyEnabled = false
            VerificationCaseStore.init(file) { historyEnabled }

            val c1 = AdaptiveVerificationEngine.createCase("Mẹ ơi chuyển tiền", caseId = "c1", nowMs = 100L)
            val c2 = AdaptiveVerificationEngine.createCase("Công an triệu tập", caseId = "c2", nowMs = 200L)
            VerificationCaseStore.upsert(c1)
            VerificationCaseStore.upsert(c2)

            // When history storage is off, only active working item is retained (never accumulating timeline history)
            assertEquals(1, VerificationCaseStore.casesFlow.value.size)
            assertEquals("c2", VerificationCaseStore.latestCase()?.caseId)

            historyEnabled = true
            VerificationCaseStore.upsert(c1)
            assertEquals(2, VerificationCaseStore.casesFlow.value.size)
            assertNotNull(VerificationCaseStore.findById("c1"))

            VerificationCaseStore.clearAll()
            assertTrue(VerificationCaseStore.casesFlow.value.isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }
}
