package com.example.familyprotect.core

import android.content.Context
import com.example.familyprotect.core.verification.VerificationCaseStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encodeToString
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

object RequestStatusSerializer : KSerializer<RequestStatus> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("RequestStatus", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: RequestStatus) {
        encoder.encodeString(value.name)
    }

    override fun deserialize(decoder: Decoder): RequestStatus {
        return when (val raw = decoder.decodeString().trim().uppercase()) {
            "PENDING", "QUEUED" -> RequestStatus.QUEUED
            "SENT_UNCONFIRMED", "SENT" -> RequestStatus.SENT
            "DRAFT" -> RequestStatus.DRAFT
            "ACCEPTED" -> RequestStatus.ACCEPTED
            "SENDING" -> RequestStatus.SENDING
            "RETRYABLE_FAILED" -> RequestStatus.RETRYABLE_FAILED
            "DELIVERY_UNKNOWN" -> RequestStatus.DELIVERY_UNKNOWN
            "CANCEL_PENDING" -> RequestStatus.CANCEL_PENDING
            "ACKNOWLEDGED" -> RequestStatus.ACKNOWLEDGED
            "FAILED" -> RequestStatus.FAILED
            "EXPIRED" -> RequestStatus.EXPIRED
            "CANCELLED" -> RequestStatus.CANCELLED
            else -> RequestStatus.QUEUED
        }
    }
}

@Serializable(with = RequestStatusSerializer::class)
enum class RequestStatus {
    DRAFT,
    QUEUED,
    ACCEPTED,
    SENDING,
    SENT,
    ACKNOWLEDGED,
    RETRYABLE_FAILED,
    DELIVERY_UNKNOWN,
    FAILED,
    CANCEL_PENDING,
    EXPIRED,
    CANCELLED,
}

@Serializable
enum class ActivityKind {
    MANUAL_CHECK,
    FAMILY_VERIFY,
    PROTECTION_SETTING,
}

@Serializable
data class ActivityRecord(
    val id: String,
    val time: Long,
    val kind: ActivityKind,
    val title: String,
    val statusLabel: String,
    val riskHigh: Boolean = false,
    val reasons: List<String> = emptyList(),
    val incidentGroupId: String? = null,
    val needsAttention: Boolean = false,
)

object CollaborativeVerification {
    const val KIND_ALERT_SUMMARY = "ALERT_SUMMARY"
    const val KIND_CROSS_VERIFICATION = "CROSS_VERIFICATION"

    const val RESP_HOLD_CALLING_NOW = "HOLD_CALLING_NOW"
    const val RESP_CONFIRMED_FAKE = "CONFIRMED_FAKE"
    const val RESP_COULD_NOT_VERIFY_WAIT = "COULD_NOT_VERIFY_WAIT"
    const val RESP_CALL_OFFICIAL_CHANNEL = "CALL_OFFICIAL_CHANNEL"

    const val DEFAULT_ESCALATION_WAIT_MS = 180_000L

    private val ALLOWED_DIMENSIONS = setOf(
        "IDENTITY",
        "INTENT",
        "RECIPIENT",
        "OFFICIAL_CHANNEL",
        "CROSS_VERIFICATION",
    )

    private val ALLOWED_RESPONSE_CODES = setOf(
        RESP_HOLD_CALLING_NOW,
        RESP_CONFIRMED_FAKE,
        RESP_COULD_NOT_VERIFY_WAIT,
        RESP_CALL_OFFICIAL_CHANNEL,
    )

    fun sanitizeDimensions(dims: List<String>): List<String> =
        dims.map { it.trim().uppercase() }
            .filter { it in ALLOWED_DIMENSIONS }
            .distinct()
            .take(5)

    fun isAllowedResponseCode(code: String?): Boolean =
        code != null && code.trim().uppercase() in ALLOWED_RESPONSE_CODES

    fun normalizeResponseCode(code: String?): String? {
        val norm = code?.trim()?.uppercase() ?: return null
        return if (norm in ALLOWED_RESPONSE_CODES) norm else null
    }

    fun canEscalateToFallback(
        req: SupportRequest,
        activeLinks: List<SupporterLinkDto>,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val hasAlternative = activeLinks.any {
            it.status == "ACTIVE" && it.linkId != req.recipientLinkId
        }
        if (!hasAlternative) return false
        if (req.supporterResponseCode == RESP_CONFIRMED_FAKE) return false
        if (req.supporterResponseCode == RESP_COULD_NOT_VERIFY_WAIT) return true
        if (req.status in setOf(
                RequestStatus.FAILED,
                RequestStatus.RETRYABLE_FAILED,
                RequestStatus.DELIVERY_UNKNOWN,
                RequestStatus.EXPIRED,
            )
        ) {
            return true
        }
        if (req.status == RequestStatus.SENT && req.supporterResponseCode == null) {
            val waitedMs = (nowMs - (req.sentAt ?: req.createdAt)).coerceAtLeast(0L)
            return waitedMs >= 0L
        }
        return false
    }
}

@Serializable
data class SupportRequest(
    val id: String,
    val createdAt: Long,
    val recipientName: String,
    val recipientRelation: String,
    val situation: String,
    val reasons: List<String>,
    val status: RequestStatus,
    val acknowledgedAt: Long? = null,
    val idempotencyKey: String = id,
    val expiresAt: Long = createdAt + SupportRequestStore.DEFAULT_TTL_MS,
    val sentAt: Long? = null,
    val acknowledgedByName: String? = null,
    val attemptCount: Int = 0,
    val lastError: String? = null,
    val recipientLinkId: String? = null,
    val lastAttemptId: String? = null,
    val providerMessageId: String? = null,
    val deliveryExpiresAt: Long? = null,
    val requestKind: String = CollaborativeVerification.KIND_ALERT_SUMMARY,
    val verificationDimensions: List<String> = emptyList(),
    val supporterResponseCode: String? = null,
    val supporterRespondedAt: Long? = null,
    val supporterNote: String? = null,
    val fallbackLinkId: String? = null,
    val escalatedFromRequestId: String? = null,
    val caseId: String? = null,
)

/**
 * Local store for family help requests and the user's history-saving toggle.
 * Only minimal situation + up to 3 short reasons are kept — never raw messages, OTPs, full URLs, or bank numbers.
 */
object SupportRequestStore {
    const val DEFAULT_TTL_MS = 600_000L

    @Serializable
    private data class StoreData(
        val historyEnabled: Boolean = true,
        val requests: List<SupportRequest> = emptyList(),
        val activities: List<ActivityRecord> = emptyList(),
        val localHistoryClearedAt: Long = 0L,
        val deletedLocalRequestIds: Set<String> = emptySet(),
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private var file: File? = null
    private var clock: () -> Long = System::currentTimeMillis
    private var data: StoreData = StoreData()

    private val _requests = MutableStateFlow<List<SupportRequest>>(emptyList())
    val requests: StateFlow<List<SupportRequest>> = _requests.asStateFlow()

    private val _historyEnabled = MutableStateFlow(true)
    val historyEnabledFlow: StateFlow<Boolean> = _historyEnabled.asStateFlow()

    private val _activities = MutableStateFlow<List<ActivityRecord>>(emptyList())
    val activities: StateFlow<List<ActivityRecord>> = _activities.asStateFlow()

    fun init(context: Context) {
        init(File(context.filesDir, "support_requests.json"))
    }

    fun init(file: File, clock: () -> Long = System::currentTimeMillis) {
        synchronized(lock) {
            this.file = file
            this.clock = clock
            val parsed = readFromFile(file)
            data = parsed ?: StoreData()
            _requests.value = data.requests
            _historyEnabled.value = data.historyEnabled
            _activities.value = data.activities
            if (parsed == null) save()
        }
    }

    fun setHistoryEnabled(enabled: Boolean) {
        synchronized(lock) {
            data = data.copy(historyEnabled = enabled)
            _historyEnabled.value = enabled
            save()
        }
    }

    fun createAndSend(
        recipientName: String,
        recipientRelation: String,
        situation: String,
        reasons: List<String>,
        initialStatus: RequestStatus,
        idempotencyKey: String? = null,
        expiresAt: Long? = null,
        recipientLinkId: String? = null,
        requestKind: String = CollaborativeVerification.KIND_ALERT_SUMMARY,
        verificationDimensions: List<String> = emptyList(),
        fallbackLinkId: String? = null,
        escalatedFromRequestId: String? = null,
        caseId: String? = null,
    ): SupportRequest {
        val now = clock()
        val reqId = UUID.randomUUID().toString()
        val cleanReasons = reasons
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(3)
        val cleanKind = if (requestKind == CollaborativeVerification.KIND_CROSS_VERIFICATION) {
            CollaborativeVerification.KIND_CROSS_VERIFICATION
        } else {
            CollaborativeVerification.KIND_ALERT_SUMMARY
        }
        val cleanDims = CollaborativeVerification.sanitizeDimensions(verificationDimensions)
        val created = SupportRequest(
            id = reqId,
            createdAt = now,
            recipientName = recipientName.trim(),
            recipientRelation = recipientRelation.trim(),
            situation = situation.trim(),
            reasons = cleanReasons,
            status = initialStatus,
            acknowledgedAt = null,
            idempotencyKey = idempotencyKey ?: reqId,
            expiresAt = expiresAt ?: (now + DEFAULT_TTL_MS),
            sentAt = if (initialStatus == RequestStatus.SENT) now else null,
            recipientLinkId = recipientLinkId?.trim()?.ifBlank { null },
            requestKind = cleanKind,
            verificationDimensions = cleanDims,
            fallbackLinkId = fallbackLinkId?.trim()?.ifBlank { null },
            escalatedFromRequestId = escalatedFromRequestId?.trim()?.ifBlank { null },
            caseId = caseId?.trim()?.ifBlank { null },
        )
        synchronized(lock) {
            val next = if (data.historyEnabled) {
                (listOf(created) + data.requests).take(50)
            } else {
                listOf(created)
            }
            data = data.copy(requests = next)
            _requests.value = next
            save()
        }
        return created
    }

    internal fun applyServerAck(id: String, byName: String? = null, ackTime: Long = clock()) {
        updateStatus(
            id = id,
            status = RequestStatus.ACKNOWLEDGED,
            fromServer = true,
            ackTime = ackTime,
            byName = byName,
        )
    }

    fun markExpired(id: String) {
        updateStatus(id, RequestStatus.EXPIRED, fromServer = false)
    }

    fun cancelLocal(id: String) {
        updateStatus(id, RequestStatus.CANCELLED, fromServer = false)
    }

    fun retry(id: String, nextStatus: RequestStatus = RequestStatus.QUEUED) {
        val safeNext = if (nextStatus == RequestStatus.ACKNOWLEDGED) RequestStatus.QUEUED else nextStatus
        updateStatus(id, safeNext, fromServer = false)
    }

    fun recordAttempt(id: String, nextStatus: RequestStatus, attemptCount: Int, errorReason: String? = null) {
        synchronized(lock) {
            val updated = data.requests.map { req ->
                if (req.id == id && SupportRequestStateMachine.canTransition(req.status, nextStatus, fromServer = false)) {
                    req.copy(
                        status = nextStatus,
                        attemptCount = attemptCount,
                        lastError = errorReason,
                    )
                } else {
                    req
                }
            }
            data = data.copy(requests = updated)
            _requests.value = updated
            save()
        }
    }

    fun expireStale(now: Long = clock()) {
        synchronized(lock) {
            var changed = false
            val updated = data.requests.map { req ->
                if (!SupportRequestStateMachine.isTerminal(req.status) && now > req.expiresAt) {
                    changed = true
                    req.copy(status = RequestStatus.EXPIRED)
                } else {
                    req
                }
            }
            if (changed) {
                data = data.copy(requests = updated)
                _requests.value = updated
                save()
            }
        }
    }

    fun applyServerDto(dto: SupportRequestDto) {
        val serverStatus = runCatching { RequestStatus.valueOf(dto.status.trim().uppercase()) }
            .getOrDefault(RequestStatus.SENT)
        val safeRespCode = CollaborativeVerification.normalizeResponseCode(dto.supporterResponseCode)
        val cleanDims = CollaborativeVerification.sanitizeDimensions(dto.verificationDimensions)
        val cleanKind = if (dto.requestKind == CollaborativeVerification.KIND_CROSS_VERIFICATION) {
            CollaborativeVerification.KIND_CROSS_VERIFICATION
        } else {
            CollaborativeVerification.KIND_ALERT_SUMMARY
        }
        var affectedRequest: SupportRequest? = null
        synchronized(lock) {
            if (dto.id in data.deletedLocalRequestIds ||
                (data.localHistoryClearedAt > 0L && dto.createdAt <= data.localHistoryClearedAt)
            ) {
                // Locally cleared history must never be silently resurrected by server sync
                return
            }
            var matched = false
            val updated = data.requests.map { req ->
                if (req.id == dto.id || req.idempotencyKey == dto.idempotencyKey) {
                    matched = true
                    val nextStatus = if (SupportRequestStateMachine.canTransition(req.status, serverStatus, fromServer = true)) {
                        serverStatus
                    } else {
                        req.status
                    }
                    val merged = req.copy(
                        id = dto.id,
                        status = nextStatus,
                        recipientName = dto.recipientName?.ifBlank { null } ?: req.recipientName,
                        recipientLinkId = dto.recipientLinkId ?: req.recipientLinkId,
                        sentAt = dto.sentAt ?: req.sentAt,
                        acknowledgedAt = dto.acknowledgedAt ?: req.acknowledgedAt,
                        acknowledgedByName = dto.acknowledgedByName ?: req.acknowledgedByName,
                        lastAttemptId = dto.lastAttemptId ?: req.lastAttemptId,
                        providerMessageId = dto.providerMessageId ?: req.providerMessageId,
                        attemptCount = maxOf(req.attemptCount, dto.attemptCount),
                        lastError = dto.lastError,
                        deliveryExpiresAt = dto.deliveryExpiresAt ?: req.deliveryExpiresAt,
                        expiresAt = dto.expiresAt,
                        requestKind = if (req.requestKind == CollaborativeVerification.KIND_CROSS_VERIFICATION) {
                            req.requestKind
                        } else {
                            cleanKind
                        },
                        verificationDimensions = cleanDims.ifEmpty { req.verificationDimensions },
                        supporterResponseCode = safeRespCode ?: req.supporterResponseCode,
                        supporterRespondedAt = dto.supporterRespondedAt ?: req.supporterRespondedAt,
                        supporterNote = dto.supporterNote?.trim()?.ifBlank { null } ?: req.supporterNote,
                        fallbackLinkId = dto.fallbackLinkId ?: req.fallbackLinkId,
                        escalatedFromRequestId = dto.escalatedFromRequestId ?: req.escalatedFromRequestId,
                        caseId = req.caseId,
                    )
                    affectedRequest = merged
                    merged
                } else {
                    req
                }
            }.let { list ->
                if (matched) {
                    list
                } else if (data.historyEnabled) {
                    val inserted = SupportRequest(
                        id = dto.id,
                        createdAt = dto.createdAt,
                        recipientName = dto.recipientName?.ifBlank { null } ?: "Người hỗ trợ",
                        recipientRelation = "",
                        situation = dto.situation,
                        reasons = dto.reasons.take(3),
                        status = serverStatus,
                        acknowledgedAt = dto.acknowledgedAt,
                        idempotencyKey = dto.idempotencyKey,
                        expiresAt = dto.expiresAt,
                        sentAt = dto.sentAt,
                        acknowledgedByName = dto.acknowledgedByName,
                        attemptCount = dto.attemptCount,
                        lastError = dto.lastError,
                        recipientLinkId = dto.recipientLinkId,
                        lastAttemptId = dto.lastAttemptId,
                        providerMessageId = dto.providerMessageId,
                        deliveryExpiresAt = dto.deliveryExpiresAt,
                        requestKind = cleanKind,
                        verificationDimensions = cleanDims,
                        supporterResponseCode = safeRespCode,
                        supporterRespondedAt = dto.supporterRespondedAt,
                        supporterNote = dto.supporterNote?.trim()?.ifBlank { null },
                        fallbackLinkId = dto.fallbackLinkId,
                        escalatedFromRequestId = dto.escalatedFromRequestId,
                    )
                    affectedRequest = inserted
                    (listOf(inserted) + list).take(50)
                } else {
                    list
                }
            }
            data = data.copy(requests = updated)
            _requests.value = updated
            save()
        }
        val feedbackTarget = affectedRequest
        if (feedbackTarget?.supporterResponseCode != null) {
            VerificationCaseStore.applySupporterFeedback(feedbackTarget)
        }
    }

    suspend fun sendWithBackend(
        recipientName: String,
        recipientRelation: String,
        situation: String,
        reasons: List<String>,
        sendCall: suspend (Event) -> Boolean = Backend::sendEvent,
    ): SupportRequest {
        val (cleanSituation, cleanReasons) = PrivacyPolicyEngine.sanitizeSupportPayload(situation, reasons)
        val req = createAndSend(
            recipientName = recipientName,
            recipientRelation = recipientRelation,
            situation = cleanSituation,
            reasons = cleanReasons,
            initialStatus = RequestStatus.QUEUED,
        )
        return dispatchAndUpdateStatus(req, sendCall)
    }

    suspend fun retryWithBackend(
        req: SupportRequest,
        sendCall: suspend (Event) -> Boolean = Backend::sendEvent,
    ): SupportRequest {
        updateStatus(req.id, RequestStatus.QUEUED, fromServer = false)
        return dispatchAndUpdateStatus(req, sendCall)
    }

    private suspend fun dispatchAndUpdateStatus(
        req: SupportRequest,
        sendCall: suspend (Event) -> Boolean,
    ): SupportRequest {
        if (!PrivacyPolicyEngine.canSendSupportRequest(
                paired = FamilyStore.paired,
                shareHelpRequestsEnabled = FamilyStore.shareHelpRequestsEnabled,
                pendingServerRevoke = FamilyStore.pendingServerRevoke,
            )
        ) {
            updateStatus(req.id, RequestStatus.FAILED, fromServer = false)
            return req.copy(status = RequestStatus.FAILED)
        }
        val (cleanSituation, cleanReasons) = PrivacyPolicyEngine.sanitizeSupportPayload(req.situation, req.reasons)
        val ev = Event(
            id = "req-${req.id}",
            time = req.createdAt,
            type = EventType.MSG_SCAM,
            severity = Severity.WARN,
            title = "Nhờ người thân xem: $cleanSituation".take(120),
            detail = cleanReasons.joinToString(" · ").take(160),
        )
        val delivered = runCatching { sendCall(ev) }.getOrDefault(false)
        val nextStatus = if (delivered) RequestStatus.SENT else RequestStatus.FAILED
        updateStatus(req.id, nextStatus, fromServer = false, sentTime = if (delivered) clock() else null)
        return req.copy(status = nextStatus)
    }

    /**
     * Clear ONLY local history (keeps tombstones so future [syncFromBackend] will NOT resurrect cleared rows).
     * Does NOT cancel requests already on the server unless user explicitly cancels or deletes server history.
     */
    fun clearLocalHistory() {
        val now = clock()
        synchronized(lock) {
            val tombstones = (data.deletedLocalRequestIds + data.requests.map { it.id })
                .toList()
                .takeLast(200)
                .toSet()
            val clearedAt = maxOf(data.localHistoryClearedAt, now)
            data = data.copy(
                requests = emptyList(),
                activities = emptyList(),
                localHistoryClearedAt = clearedAt,
                deletedLocalRequestIds = tombstones,
            )
            _requests.value = emptyList()
            _activities.value = emptyList()
            save()
        }
        SupportOutbox.clear()
    }

    /** Full store reset (account wipe / unit test teardown) clearing data and tombstones. */
    fun clearAll() {
        synchronized(lock) {
            data = data.copy(
                requests = emptyList(),
                activities = emptyList(),
                localHistoryClearedAt = 0L,
                deletedLocalRequestIds = emptySet(),
            )
            _requests.value = emptyList()
            _activities.value = emptyList()
            save()
        }
        SupportOutbox.clear()
    }

    fun recordActivity(
        kind: ActivityKind,
        title: String,
        statusLabel: String,
        riskHigh: Boolean = false,
        reasons: List<String> = emptyList(),
        incidentGroupId: String? = null,
        needsAttention: Boolean = false,
    ): ActivityRecord? {
        synchronized(lock) {
            if (!data.historyEnabled) return null
            val rec = ActivityRecord(
                id = UUID.randomUUID().toString(),
                time = clock(),
                kind = kind,
                title = title.trim(),
                statusLabel = statusLabel.trim(),
                riskHigh = riskHigh,
                reasons = reasons.map { it.trim() }.filter { it.isNotEmpty() }.take(3),
                incidentGroupId = incidentGroupId,
                needsAttention = needsAttention,
            )
            val next = (listOf(rec) + data.activities).take(80)
            data = data.copy(activities = next)
            _activities.value = next
            save()
            return rec
        }
    }

    fun resolveAttention(id: String) {
        synchronized(lock) {
            val updated = data.activities.map { rec ->
                if (rec.id == id) rec.copy(needsAttention = false) else rec
            }
            data = data.copy(activities = updated)
            _activities.value = updated
            save()
        }
    }

    private fun updateStatus(
        id: String,
        status: RequestStatus,
        fromServer: Boolean,
        ackTime: Long? = null,
        byName: String? = null,
        sentTime: Long? = null,
    ) {
        synchronized(lock) {
            val updated = data.requests.map { req ->
                if (req.id == id && SupportRequestStateMachine.canTransition(req.status, status, fromServer = fromServer)) {
                    req.copy(
                        status = status,
                        sentAt = sentTime ?: req.sentAt,
                        acknowledgedAt = ackTime ?: req.acknowledgedAt,
                        acknowledgedByName = byName ?: req.acknowledgedByName,
                    )
                } else {
                    req
                }
            }
            data = data.copy(requests = updated)
            _requests.value = updated
            save()
        }
    }

    private fun readFromFile(target: File): StoreData? {
        if (!target.exists() || target.length() == 0L) return null
        return runCatching {
            json.decodeFromString<StoreData>(target.readText())
        }.getOrNull()
    }

    private fun save() {
        val target = file ?: return
        runCatching {
            target.parentFile?.mkdirs()
            val encoded = json.encodeToString(data)
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(encoded)
            if (!tmp.renameTo(target)) {
                target.writeText(encoded)
                tmp.delete()
            }
        }
    }
}
