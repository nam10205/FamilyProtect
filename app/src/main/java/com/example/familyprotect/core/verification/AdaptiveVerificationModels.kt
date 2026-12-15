package com.example.familyprotect.core.verification

import kotlinx.serialization.Serializable

@Serializable
enum class VerificationScenario {
    FAMILY_IMPERSONATION,
    AUTHORITY_PRESSURE,
    BANK_BIOMETRIC_OR_CREDENTIAL,
    MONEY_OR_VIETQR,
    EXTERNAL_APP_INSTALL,
    GENERAL_SUSPICIOUS,
}

@Serializable
enum class VerificationDimension {
    IDENTITY,
    INTENT,
    RECIPIENT,
    OFFICIAL_CHANNEL,
    CROSS_VERIFICATION,
}

@Serializable
enum class EvidenceStatus {
    UNVERIFIED,
    USER_REPORTED_CONTACTED,
    INDEPENDENTLY_CONFIRMED,
    CONTRADICTED,
    UNREACHABLE,
}

@Serializable
enum class VerificationCaseState {
    OPEN,
    DIRECT_CHECK,
    CROSS_VERIFY,
    RESOLVED_LIKELY_SCAM,
    RESOLVED_USER_CONFIRMED_STOP,
    RESOLVED_USER_PROCEEDING_AFTER_CHECK,
    UNRESOLVED_HOLD_ACTION,
    INCIDENT_ESCALATED,
}

@Serializable
data class VerificationCheckItem(
    val dimension: VerificationDimension,
    val titleVi: String,
    val titleEn: String,
    val guidanceVi: String,
    val guidanceEn: String,
    val required: Boolean = true,
    val status: EvidenceStatus = EvidenceStatus.UNVERIFIED,
    val note: String = "",
    val updatedAt: Long? = null,
)

@Serializable
enum class VerificationSource {
    MANUAL,
    TEXT_CHECK,
    OCR_SCREENSHOT,
    QR_VIETQR,
    URL_CHECK,
    PHONE_CHECK,
    VOICE_INPUT,
    CALL_ALERT,
    BANK_SESSION_ALERT,
    APK_ALERT,
}

@Serializable
data class AiVerificationBrief(
    val provider: String = "gemini",
    val model: String = "",
    val scenario: String = "GENERAL_SUSPICIOUS",
    val claimedIdentity: String = "",
    val claimedRelation: String = "",
    val requestedAction: String = "",
    val amountHint: String? = null,
    val asksThirdPartyRecipient: Boolean = false,
    val manipulationTactics: List<String> = emptyList(),
    val visualForgeryCues: List<String> = emptyList(),
    val plainSummaryForSenior: String = "",
    val suggestedCallScript: String = "",
    val supporterBrief: String = "",
    val latencyMs: Int = 0,
)

@Serializable
data class VerificationCase(
    val caseId: String,
    val scenario: VerificationScenario,
    val summary: String,
    val claimedIdentity: String = "",
    val requestedAmountHint: String? = null,
    val asksThirdPartyRecipient: Boolean = false,
    val state: VerificationCaseState = VerificationCaseState.OPEN,
    val checks: List<VerificationCheckItem>,
    val recommendedDirectoryIds: List<String> = emptyList(),
    val dialInitiatedCount: Int = 0,
    val fallbackRecommended: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val source: VerificationSource = VerificationSource.MANUAL,
    val matchedContactId: String? = null,
    val linkedSupportRequestIds: List<String> = emptyList(),
    val lastRecommendedAction: String? = null,
    val lastSupporterName: String? = null,
    val lastSupporterResponseCode: String? = null,
    val lastSupporterNote: String? = null,
    val aiBrief: AiVerificationBrief? = null,
)
