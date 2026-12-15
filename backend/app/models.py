from enum import Enum

from pydantic import BaseModel, ConfigDict, Field


class EventType(str, Enum):
    CALL_BLOCKED = "CALL_BLOCKED"
    CALL_SOS = "CALL_SOS"
    CALL_BURST = "CALL_BURST"
    COMBO_RISK = "COMBO_RISK"
    LINK_BLOCKED = "LINK_BLOCKED"
    MSG_SCAM = "MSG_SCAM"
    APK_RISK = "APK_RISK"
    A11Y_ENABLED = "A11Y_ENABLED"
    HEARTBEAT_LOST = "HEARTBEAT_LOST"
    MONEY_LOST = "MONEY_LOST"
    PROTECTION_OFF = "PROTECTION_OFF"
    TEST = "TEST"


class Severity(str, Enum):
    INFO = "INFO"
    WARN = "WARN"
    DANGER = "DANGER"


class Event(BaseModel):
    model_config = ConfigDict(extra="ignore")

    id: str
    time: int
    type: EventType
    severity: Severity
    title: str
    detail: str = ""
    phone: str | None = None
    url: str | None = None
    pkg: str | None = None


class PairReq(BaseModel):
    code: str = Field(pattern=r"^\d{6}$")
    ownerName: str | None = Field(default=None, max_length=64)


class SupporterLinkDto(BaseModel):
    linkId: str
    chatId: int
    childName: str
    status: str = "ACTIVE"
    createdAt: int | None = None
    channel: str = "TELEGRAM"
    supporterDeviceId: str | None = None


class SupporterPairClaimReq(BaseModel):
    code: str = Field(pattern=r"^\d{6}$")
    supporterName: str = Field(min_length=1, max_length=64)


class SupporterParentLinkDto(BaseModel):
    linkId: str
    parentDeviceId: str
    parentName: str = ""
    status: str = "ACTIVE"
    createdAt: int | None = None


class SupporterInboxItemDto(BaseModel):
    id: str
    parentDeviceId: str
    parentName: str = ""
    situation: str
    reasons: list[str] = Field(default_factory=list)
    status: str
    createdAt: int
    expiresAt: int
    requestKind: str = "ALERT_SUMMARY"
    verificationDimensions: list[str] = Field(default_factory=list)
    supporterResponseCode: str | None = None
    supporterRespondedAt: int | None = None
    supporterNote: str | None = None


class PairStatus(BaseModel):
    paired: bool
    childName: str | None = None
    pendingConfirm: bool = False
    pendingSupporterName: str | None = None
    pendingChatId: int | None = None
    expiresAt: int | None = None
    activeLinks: list[SupporterLinkDto] = Field(default_factory=list)


class DeviceAuthReq(BaseModel):
    deviceSecret: str = Field(min_length=16, max_length=256)
    userId: str | None = Field(default=None, max_length=128)


class DeviceAuthResp(BaseModel):
    accessToken: str
    tokenType: str = "Bearer"
    deviceId: str
    expiresAt: int
    tokenVersion: int


class AuthSessionResp(BaseModel):
    deviceId: str
    userId: str | None = None
    tokenVersion: int
    issuedAt: int
    expiresAt: int


class PairConfirmReq(BaseModel):
    chatId: int | None = None


class CheckUrlReq(BaseModel):
    url: str


class UrlVerdict(BaseModel):
    finalUrl: str
    domain: str
    blocked: bool
    reason: str | None = None
    redirectHops: int = 0
    checkedSources: list[str] = Field(default_factory=lambda: ["redirect_expansion", "server_blocklist"])
    signals: list[str] = Field(default_factory=list)
    riskLevel: str = "no_known_sign"
    analysisStatus: str = "complete"
    checksPerformed: list[str] = Field(default_factory=lambda: ["redirect_expansion", "server_blocklist"])
    checksUnavailable: list[str] = Field(default_factory=list)
    redirectStatus: str = "ok"
    evidence: list[str] = Field(default_factory=list)
    analysisSource: str = "online"


class BlocklistDelta(BaseModel):
    version: int
    add: list[str]
    remove: list[str]


class WeeklyReport(BaseModel):
    linksBlocked: int
    callsFiltered: int
    messagesFlagged: int
    sos: int


class ConsentReq(BaseModel):
    shareAlertsEnabled: bool = True
    shareHelpRequestsEnabled: bool = True
    consentVersion: int | None = Field(default=None, ge=0)


class ConsentDto(BaseModel):
    consentVersion: int
    shareAlertsEnabled: bool
    shareHelpRequestsEnabled: bool
    accepted: bool = True


class RevokeResp(BaseModel):
    ok: bool = True
    revoked: int = 0


class SupportRequestStatus(str, Enum):
    DRAFT = "DRAFT"
    QUEUED = "QUEUED"
    ACCEPTED = "ACCEPTED"
    SENDING = "SENDING"
    SENT = "SENT"
    ACKNOWLEDGED = "ACKNOWLEDGED"
    RETRYABLE_FAILED = "RETRYABLE_FAILED"
    DELIVERY_UNKNOWN = "DELIVERY_UNKNOWN"
    FAILED = "FAILED"
    CANCEL_PENDING = "CANCEL_PENDING"
    CANCELLED = "CANCELLED"
    EXPIRED = "EXPIRED"


class SupportRequestKind(str, Enum):
    ALERT_SUMMARY = "ALERT_SUMMARY"
    CROSS_VERIFICATION = "CROSS_VERIFICATION"


class SupporterResponseCode(str, Enum):
    HOLD_CALLING_NOW = "HOLD_CALLING_NOW"
    CONFIRMED_FAKE = "CONFIRMED_FAKE"
    COULD_NOT_VERIFY_WAIT = "COULD_NOT_VERIFY_WAIT"
    CALL_OFFICIAL_CHANNEL = "CALL_OFFICIAL_CHANNEL"


class CreateSupportRequestReq(BaseModel):
    idempotencyKey: str = Field(min_length=4, max_length=128)
    recipientName: str | None = None
    recipientLinkId: str | None = None
    situation: str = Field(min_length=1, max_length=240)
    reasons: list[str] = Field(default_factory=list, max_length=5)
    ttlSeconds: int = Field(default=600, ge=60, le=86400)
    consentVersion: int | None = Field(default=None, ge=0)
    requestKind: SupportRequestKind = SupportRequestKind.ALERT_SUMMARY
    verificationDimensions: list[str] = Field(default_factory=list, max_length=5)
    fallbackLinkId: str | None = None
    escalatedFromRequestId: str | None = None


class SupporterRespondReq(BaseModel):
    responseCode: SupporterResponseCode
    note: str | None = Field(default=None, max_length=140)


class EscalateSupportRequestReq(BaseModel):
    idempotencyKey: str = Field(min_length=4, max_length=128)
    fallbackLinkId: str = Field(min_length=1, max_length=128)
    fallbackRecipientName: str | None = None
    ttlSeconds: int = Field(default=600, ge=60, le=86400)
    consentVersion: int | None = Field(default=None, ge=0)


class SupportRequestDto(BaseModel):
    id: str
    idempotencyKey: str
    recipientName: str | None = None
    recipientLinkId: str | None = None
    situation: str
    reasons: list[str] = Field(default_factory=list)
    status: SupportRequestStatus
    createdAt: int
    expiresAt: int
    sentAt: int | None = None
    acknowledgedAt: int | None = None
    acknowledgedByName: str | None = None
    lastAttemptId: str | None = None
    providerMessageId: str | None = None
    attemptCount: int = 0
    lastError: str | None = None
    deliveryExpiresAt: int | None = None
    requestKind: SupportRequestKind = SupportRequestKind.ALERT_SUMMARY
    verificationDimensions: list[str] = Field(default_factory=list)
    supporterResponseCode: SupporterResponseCode | None = None
    supporterRespondedAt: int | None = None
    supporterNote: str | None = None
    fallbackLinkId: str | None = None
    escalatedFromRequestId: str | None = None


class SupporterRespondReq(BaseModel):
    responseCode: SupporterResponseCode
    note: str | None = Field(default=None, max_length=140)


class AiVerificationStatus(str, Enum):
    AI_ENHANCED = "AI_ENHANCED"
    FALLBACK_LOCAL = "FALLBACK_LOCAL"
    UNAVAILABLE = "UNAVAILABLE"


class AiTextAnalysisReq(BaseModel):
    text: str = Field(min_length=1, max_length=2500)
    familyHints: list[str] = Field(default_factory=list, max_length=10)
    language: str = Field(default="vi", max_length=8)


class AiScreenshotAnalysisReq(BaseModel):
    imageBase64: str = Field(min_length=16, max_length=3_500_000)
    mimeType: str = Field(default="image/jpeg", max_length=40)
    ocrFallbackText: str = Field(default="", max_length=2500)
    familyHints: list[str] = Field(default_factory=list, max_length=10)
    language: str = Field(default="vi", max_length=8)


class AiVerificationBriefDto(BaseModel):
    status: AiVerificationStatus
    provider: str = "gemini"
    model: str = ""
    scenario: str = "GENERAL_SUSPICIOUS"
    claimedIdentity: str = ""
    claimedRelation: str = ""
    requestedAction: str = ""
    amountHint: str | None = None
    asksThirdPartyRecipient: bool = False
    manipulationTactics: list[str] = Field(default_factory=list)
    visualForgeryCues: list[str] = Field(default_factory=list)
    plainSummaryForSenior: str = ""
    suggestedCallScript: str = ""
    supporterBrief: str = ""
    latencyMs: int = 0
    fallbackReason: str | None = None
