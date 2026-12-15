package com.example.familyprotect.core

import android.content.Context
import com.example.familyprotect.core.verification.VerificationCaseStore

/**
 * Coordinates Support Request lifecycle across `SupportRequestStore`, `SupportOutbox`,
 * `Backend` API, `PrivacyPolicyEngine`, and `SupportRequestWorker`.
 */
object SupportRequestRepository {
    private const val DEFAULT_TTL_SECONDS = 600

    private val DEFAULT_CREATE_REMOTE: suspend (String, String?, String, List<String>, Int) -> SupportRequestDto? =
        { _, _, _, _, _ -> null }

    suspend fun submit(
        context: Context?,
        recipientName: String,
        recipientRelation: String,
        situation: String,
        reasons: List<String>,
        ttlSeconds: Int = DEFAULT_TTL_SECONDS,
        nowMs: Long = System.currentTimeMillis(),
        recipientLinkId: String? = null,
        createRemote: suspend (
            idempotencyKey: String,
            recipientName: String?,
            situation: String,
            reasons: List<String>,
            ttlSeconds: Int,
        ) -> SupportRequestDto? = DEFAULT_CREATE_REMOTE,
        createRemoteLinked: (suspend (
            idempotencyKey: String,
            recipientName: String?,
            recipientLinkId: String?,
            situation: String,
            reasons: List<String>,
            ttlSeconds: Int,
        ) -> SupportRequestDto?)? = null,
        scheduleWorker: (Long) -> Unit = { delay ->
            context?.let { SupportRequestWorker.schedule(it, delay) }
        },
        requestKind: String = CollaborativeVerification.KIND_ALERT_SUMMARY,
        verificationDimensions: List<String> = emptyList(),
        fallbackLinkId: String? = null,
        escalatedFromRequestId: String? = null,
        caseId: String? = null,
    ): SupportRequest {
        val (cleanSituation, cleanReasons) = PrivacyPolicyEngine.sanitizeSupportPayload(situation, reasons)
        val cleanRecipientName = recipientName.trim()
        val resolvedLinkId = recipientLinkId?.trim()?.ifBlank { null }
            ?: FamilyStore.activeLinks.firstOrNull {
                it.childName.equals(cleanRecipientName, ignoreCase = true)
            }?.linkId
            ?: FamilyStore.activeLinks.singleOrNull()?.linkId
        val cleanFallbackLinkId = fallbackLinkId?.trim()?.ifBlank { null }?.takeIf { it != resolvedLinkId }
        val cleanDims = CollaborativeVerification.sanitizeDimensions(verificationDimensions)
        val cleanCaseId = caseId?.trim()?.ifBlank { null }

        if (!PrivacyPolicyEngine.canSendSupportRequest(
                paired = FamilyStore.paired,
                shareHelpRequestsEnabled = FamilyStore.shareHelpRequestsEnabled,
                pendingServerRevoke = FamilyStore.pendingServerRevoke,
                consentSyncPending = FamilyStore.consentSyncPending,
            )
        ) {
            return SupportRequestStore.createAndSend(
                recipientName = cleanRecipientName,
                recipientRelation = recipientRelation,
                situation = cleanSituation,
                reasons = cleanReasons,
                initialStatus = RequestStatus.FAILED,
                recipientLinkId = resolvedLinkId,
                requestKind = requestKind,
                verificationDimensions = cleanDims,
                fallbackLinkId = cleanFallbackLinkId,
                escalatedFromRequestId = escalatedFromRequestId,
                caseId = cleanCaseId,
            )
        }

        // Strict multi-supporter recipient check when activeLinks has 2+ entries and preview didn't pick one
        if (FamilyStore.activeLinks.size > 1 && resolvedLinkId == null) {
            return SupportRequestStore.createAndSend(
                recipientName = cleanRecipientName,
                recipientRelation = recipientRelation,
                situation = cleanSituation,
                reasons = cleanReasons,
                initialStatus = RequestStatus.FAILED,
                requestKind = requestKind,
                verificationDimensions = cleanDims,
                escalatedFromRequestId = escalatedFromRequestId,
                caseId = cleanCaseId,
            )
        }

        val expiresAt = nowMs + ttlSeconds * 1000L
        val local = SupportRequestStore.createAndSend(
            recipientName = cleanRecipientName,
            recipientRelation = recipientRelation,
            situation = cleanSituation,
            reasons = cleanReasons,
            initialStatus = RequestStatus.QUEUED,
            expiresAt = expiresAt,
            recipientLinkId = resolvedLinkId,
            requestKind = requestKind,
            verificationDimensions = cleanDims,
            fallbackLinkId = cleanFallbackLinkId,
            escalatedFromRequestId = escalatedFromRequestId,
            caseId = cleanCaseId,
        )
        cleanCaseId?.let { VerificationCaseStore.linkSupportRequest(it, local.id) }

        val remote = runCatching {
            when {
                createRemoteLinked != null -> createRemoteLinked(
                    local.idempotencyKey,
                    cleanRecipientName.ifBlank { null },
                    resolvedLinkId,
                    cleanSituation,
                    cleanReasons,
                    ttlSeconds,
                )
                createRemote !== DEFAULT_CREATE_REMOTE -> createRemote(
                    local.idempotencyKey,
                    cleanRecipientName.ifBlank { null },
                    cleanSituation,
                    cleanReasons,
                    ttlSeconds,
                )
                else -> Backend.createSupportRequest(
                    idempotencyKey = local.idempotencyKey,
                    recipientName = cleanRecipientName.ifBlank { null },
                    situation = cleanSituation,
                    reasons = cleanReasons,
                    ttlSeconds = ttlSeconds,
                    recipientLinkId = resolvedLinkId,
                    requestKind = requestKind,
                    verificationDimensions = cleanDims,
                    fallbackLinkId = cleanFallbackLinkId,
                    escalatedFromRequestId = escalatedFromRequestId,
                )
            }
        }.getOrNull()

        if (remote != null) {
            SupportRequestStore.applyServerDto(remote)
            cleanCaseId?.let { VerificationCaseStore.linkSupportRequest(it, remote.id) }
            val remoteStatus = runCatching { RequestStatus.valueOf(remote.status.trim().uppercase()) }.getOrNull()
            if (remoteStatus == RequestStatus.RETRYABLE_FAILED) {
                val backoff = SupportOutbox.computeBackoffMs(1)
                SupportOutbox.enqueue(
                    OutboxEntry(
                        requestId = remote.id,
                        idempotencyKey = local.idempotencyKey,
                        recipientName = cleanRecipientName,
                        recipientRelation = recipientRelation.trim(),
                        situation = cleanSituation,
                        reasons = cleanReasons,
                        createdAt = local.createdAt,
                        expiresAt = remote.expiresAt,
                        attemptCount = maxOf(1, remote.attemptCount),
                        nextRetryAt = nowMs + backoff,
                        recipientLinkId = resolvedLinkId,
                        serverRequestId = remote.id,
                        requestKind = requestKind,
                        verificationDimensions = cleanDims,
                        fallbackLinkId = cleanFallbackLinkId,
                        escalatedFromRequestId = escalatedFromRequestId,
                        caseId = cleanCaseId,
                    ),
                )
                scheduleWorker(backoff)
            } else {
                SupportOutbox.removeByIdempotencyKey(local.idempotencyKey)
            }
            return SupportRequestStore.requests.value.firstOrNull {
                it.id == remote.id || it.idempotencyKey == local.idempotencyKey
            } ?: local
        }

        // Transient failure -> persist idempotency key + target link in outbox for WorkManager backoff retry
        val backoff = SupportOutbox.computeBackoffMs(1)
        SupportOutbox.enqueue(
            OutboxEntry(
                requestId = local.id,
                idempotencyKey = local.idempotencyKey,
                recipientName = cleanRecipientName,
                recipientRelation = recipientRelation.trim(),
                situation = cleanSituation,
                reasons = cleanReasons,
                createdAt = local.createdAt,
                expiresAt = local.expiresAt,
                attemptCount = 1,
                nextRetryAt = nowMs + backoff,
                recipientLinkId = resolvedLinkId,
                requestKind = requestKind,
                verificationDimensions = cleanDims,
                fallbackLinkId = cleanFallbackLinkId,
                escalatedFromRequestId = escalatedFromRequestId,
                caseId = cleanCaseId,
            ),
        )
        SupportRequestStore.recordAttempt(local.id, RequestStatus.QUEUED, attemptCount = 1, errorReason = "QUEUED_RETRY")
        scheduleWorker(backoff)
        return SupportRequestStore.requests.value.firstOrNull { it.id == local.id } ?: local
    }

    suspend fun escalateToFallback(
        context: Context?,
        original: SupportRequest,
        fallbackLink: SupporterLinkDto,
        ttlSeconds: Int = DEFAULT_TTL_SECONDS,
        nowMs: Long = System.currentTimeMillis(),
        escalateRemote: (suspend (
            originalRequestId: String,
            idempotencyKey: String,
            fallbackLinkId: String,
            fallbackRecipientName: String?,
            ttlSeconds: Int,
        ) -> SupportRequestDto?)? = null,
        scheduleWorker: (Long) -> Unit = { delay ->
            context?.let { SupportRequestWorker.schedule(it, delay) }
        },
    ): SupportRequest {
        val (cleanSituation, cleanReasons) = PrivacyPolicyEngine.sanitizeSupportPayload(original.situation, original.reasons)
        val cleanDims = CollaborativeVerification.sanitizeDimensions(
            original.verificationDimensions + "CROSS_VERIFICATION",
        )
        val fbName = fallbackLink.childName.trim().ifBlank { "Người hỗ trợ dự phòng" }
        val parentCaseId = original.caseId?.trim()?.ifBlank { null }

        if (fallbackLink.linkId == original.recipientLinkId || fallbackLink.status != "ACTIVE") {
            return SupportRequestStore.createAndSend(
                recipientName = fbName,
                recipientRelation = "",
                situation = cleanSituation,
                reasons = cleanReasons,
                initialStatus = RequestStatus.FAILED,
                recipientLinkId = fallbackLink.linkId,
                requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                verificationDimensions = cleanDims,
                escalatedFromRequestId = original.id,
                caseId = parentCaseId,
            )
        }
        if (!PrivacyPolicyEngine.canSendSupportRequest(
                paired = FamilyStore.paired,
                shareHelpRequestsEnabled = FamilyStore.shareHelpRequestsEnabled,
                pendingServerRevoke = FamilyStore.pendingServerRevoke,
                consentSyncPending = FamilyStore.consentSyncPending,
            )
        ) {
            return SupportRequestStore.createAndSend(
                recipientName = fbName,
                recipientRelation = "",
                situation = cleanSituation,
                reasons = cleanReasons,
                initialStatus = RequestStatus.FAILED,
                recipientLinkId = fallbackLink.linkId,
                requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                verificationDimensions = cleanDims,
                escalatedFromRequestId = original.id,
                caseId = parentCaseId,
            )
        }

        val expiresAt = nowMs + ttlSeconds * 1000L
        val local = SupportRequestStore.createAndSend(
            recipientName = fbName,
            recipientRelation = "",
            situation = cleanSituation,
            reasons = cleanReasons,
            initialStatus = RequestStatus.QUEUED,
            expiresAt = expiresAt,
            recipientLinkId = fallbackLink.linkId,
            requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
            verificationDimensions = cleanDims,
            escalatedFromRequestId = original.id,
            caseId = parentCaseId,
        )
        parentCaseId?.let { VerificationCaseStore.linkSupportRequest(it, local.id) }

        val remote = runCatching {
            if (escalateRemote != null) {
                escalateRemote(
                    original.id,
                    local.idempotencyKey,
                    fallbackLink.linkId,
                    fbName,
                    ttlSeconds,
                )
            } else {
                Backend.escalateSupportRequest(
                    requestId = original.id,
                    idempotencyKey = local.idempotencyKey,
                    fallbackLinkId = fallbackLink.linkId,
                    fallbackRecipientName = fbName,
                    ttlSeconds = ttlSeconds,
                )
            }
        }.getOrNull()

        if (remote != null) {
            SupportRequestStore.applyServerDto(remote)
            parentCaseId?.let { VerificationCaseStore.linkSupportRequest(it, remote.id) }
            val remoteStatus = runCatching { RequestStatus.valueOf(remote.status.trim().uppercase()) }.getOrNull()
            if (remoteStatus == RequestStatus.RETRYABLE_FAILED) {
                val backoff = SupportOutbox.computeBackoffMs(1)
                SupportOutbox.enqueue(
                    OutboxEntry(
                        requestId = remote.id,
                        idempotencyKey = local.idempotencyKey,
                        recipientName = fbName,
                        recipientRelation = "",
                        situation = cleanSituation,
                        reasons = cleanReasons,
                        createdAt = local.createdAt,
                        expiresAt = remote.expiresAt,
                        attemptCount = maxOf(1, remote.attemptCount),
                        nextRetryAt = nowMs + backoff,
                        recipientLinkId = fallbackLink.linkId,
                        serverRequestId = remote.id,
                        requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                        verificationDimensions = cleanDims,
                        escalatedFromRequestId = original.id,
                        caseId = parentCaseId,
                    ),
                )
                scheduleWorker(backoff)
            } else {
                SupportOutbox.removeByIdempotencyKey(local.idempotencyKey)
            }
            return SupportRequestStore.requests.value.firstOrNull {
                it.id == remote.id || it.idempotencyKey == local.idempotencyKey
            } ?: local
        }

        val backoff = SupportOutbox.computeBackoffMs(1)
        SupportOutbox.enqueue(
            OutboxEntry(
                requestId = local.id,
                idempotencyKey = local.idempotencyKey,
                recipientName = fbName,
                recipientRelation = "",
                situation = cleanSituation,
                reasons = cleanReasons,
                createdAt = local.createdAt,
                expiresAt = local.expiresAt,
                attemptCount = 1,
                nextRetryAt = nowMs + backoff,
                recipientLinkId = fallbackLink.linkId,
                requestKind = CollaborativeVerification.KIND_CROSS_VERIFICATION,
                verificationDimensions = cleanDims,
                escalatedFromRequestId = original.id,
                caseId = parentCaseId,
            ),
        )
        SupportRequestStore.recordAttempt(local.id, RequestStatus.QUEUED, attemptCount = 1, errorReason = "QUEUED_RETRY")
        scheduleWorker(backoff)
        return SupportRequestStore.requests.value.firstOrNull { it.id == local.id } ?: local
    }

    suspend fun retry(
        context: Context?,
        req: SupportRequest,
        nowMs: Long = System.currentTimeMillis(),
        retryServerRemote: suspend (String) -> SupportRequestDto? = Backend::retrySupportRequest,
        createRemote: suspend (
            idempotencyKey: String,
            recipientName: String?,
            situation: String,
            reasons: List<String>,
            ttlSeconds: Int,
        ) -> SupportRequestDto? = DEFAULT_CREATE_REMOTE,
    ): SupportRequest {
        if (req.status == RequestStatus.DELIVERY_UNKNOWN || SupportRequestStateMachine.isTerminal(req.status)) {
            return req
        }
        if (nowMs > req.expiresAt) {
            SupportRequestStore.markExpired(req.id)
            SupportOutbox.removeByIdempotencyKey(req.idempotencyKey)
            return SupportRequestStore.requests.value.firstOrNull { it.id == req.id }
                ?: req.copy(status = RequestStatus.EXPIRED)
        }
        if (!PrivacyPolicyEngine.canSendSupportRequest(
                paired = FamilyStore.paired,
                shareHelpRequestsEnabled = FamilyStore.shareHelpRequestsEnabled,
                pendingServerRevoke = FamilyStore.pendingServerRevoke,
                consentSyncPending = FamilyStore.consentSyncPending,
            )
        ) {
            SupportRequestStore.recordAttempt(req.id, RequestStatus.FAILED, req.attemptCount + 1, "SHARING_DISABLED")
            return SupportRequestStore.requests.value.firstOrNull { it.id == req.id }
                ?: req.copy(status = RequestStatus.FAILED)
        }

        val (cleanSituation, cleanReasons) = PrivacyPolicyEngine.sanitizeSupportPayload(req.situation, req.reasons)
        val remainingTtlSec = ((req.expiresAt - nowMs) / 1000L).coerceIn(60L, 86_400L).toInt()
        val remote = runCatching {
            if (req.status == RequestStatus.RETRYABLE_FAILED) {
                retryServerRemote(req.id)
            } else if (createRemote !== DEFAULT_CREATE_REMOTE) {
                createRemote(
                    req.idempotencyKey,
                    req.recipientName.trim().ifBlank { null },
                    cleanSituation,
                    cleanReasons,
                    remainingTtlSec,
                )
            } else {
                Backend.createSupportRequest(
                    idempotencyKey = req.idempotencyKey,
                    recipientName = req.recipientName.trim().ifBlank { null },
                    situation = cleanSituation,
                    reasons = cleanReasons,
                    ttlSeconds = remainingTtlSec,
                    recipientLinkId = req.recipientLinkId,
                    requestKind = req.requestKind,
                    verificationDimensions = req.verificationDimensions,
                    fallbackLinkId = req.fallbackLinkId,
                    escalatedFromRequestId = req.escalatedFromRequestId,
                )
            }
        }.getOrNull()

        if (remote != null) {
            SupportRequestStore.applyServerDto(remote)
            val remoteStatus = runCatching { RequestStatus.valueOf(remote.status.trim().uppercase()) }.getOrNull()
            if (remoteStatus != RequestStatus.RETRYABLE_FAILED) {
                SupportOutbox.removeByIdempotencyKey(req.idempotencyKey)
            }
            return SupportRequestStore.requests.value.firstOrNull {
                it.id == remote.id || it.idempotencyKey == req.idempotencyKey
            } ?: req
        }

        val nextAttempt = req.attemptCount + 1
        val nextStatus = if (nextAttempt >= SupportOutbox.MAX_ATTEMPTS) RequestStatus.FAILED else RequestStatus.QUEUED
        SupportRequestStore.recordAttempt(req.id, nextStatus, nextAttempt, "RETRY_FAILED")
        if (nextStatus == RequestStatus.QUEUED) {
            context?.let { SupportRequestWorker.schedule(it, SupportOutbox.computeBackoffMs(nextAttempt)) }
        } else {
            SupportOutbox.removeByIdempotencyKey(req.idempotencyKey)
        }
        return SupportRequestStore.requests.value.firstOrNull { it.id == req.id } ?: req.copy(status = nextStatus)
    }

    suspend fun cancel(
        req: SupportRequest,
        context: Context? = null,
        cancelRemote: suspend (String) -> SupportRequestDto? = Backend::cancelSupportRequest,
    ): SupportRequest {
        SupportOutbox.removeByIdempotencyKey(req.idempotencyKey)
        val remote = runCatching { cancelRemote(req.id) }.getOrNull()
        if (remote != null) {
            SupportOutbox.removeCancel(req.id)
            SupportRequestStore.applyServerDto(remote)
            return SupportRequestStore.requests.value.firstOrNull { it.id == req.id }
                ?: req.copy(status = RequestStatus.CANCELLED)
        }
        // Request was only locally queued and never created on server -> cancel cleanly locally
        if (req.status == RequestStatus.QUEUED || req.status == RequestStatus.DRAFT) {
            SupportRequestStore.cancelLocal(req.id)
        } else {
            // Server already holds this request; offline cancel moves to CANCEL_PENDING & queues sync
            SupportRequestStore.recordAttempt(req.id, RequestStatus.CANCEL_PENDING, req.attemptCount, "OFFLINE_CANCEL_PENDING")
            SupportOutbox.enqueueCancel(req.id)
            context?.let { SupportRequestWorker.schedule(it, 15_000L) }
        }
        return SupportRequestStore.requests.value.firstOrNull { it.id == req.id }
            ?: req.copy(status = RequestStatus.CANCEL_PENDING)
    }

    suspend fun syncFromBackend(
        fetchList: suspend () -> List<SupportRequestDto>? = Backend::listSupportRequests,
    ): Boolean {
        if (!FamilyStore.paired || FamilyStore.pendingServerRevoke) {
            SupportRequestStore.expireStale()
            return false
        }
        val list = runCatching { fetchList() }.getOrNull() ?: run {
            SupportRequestStore.expireStale()
            return false
        }
        list.forEach { dto ->
            SupportRequestStore.applyServerDto(dto)
            val status = runCatching { RequestStatus.valueOf(dto.status.trim().uppercase()) }.getOrNull()
            if (status != null &&
                (status == RequestStatus.SENT || status == RequestStatus.DELIVERY_UNKNOWN || SupportRequestStateMachine.isTerminal(status))
            ) {
                SupportOutbox.removeByIdempotencyKey(dto.idempotencyKey)
            }
        }
        SupportRequestStore.expireStale()
        return true
    }

    suspend fun deleteAllHistory(
        deleteOnServer: Boolean = false,
        deleteServerRemote: suspend () -> Boolean = Backend::deleteServerSupportHistory,
    ): Boolean {
        SupportRequestStore.clearLocalHistory()
        EventBus.clearAll()
        if (!deleteOnServer || !FamilyStore.paired) return true
        return runCatching { deleteServerRemote() }.getOrDefault(false)
    }

    internal suspend fun drainOutbox(
        nowMs: Long = System.currentTimeMillis(),
        cancelRemote: suspend (String) -> SupportRequestDto? = Backend::cancelSupportRequest,
        retryRemote: suspend (String) -> SupportRequestDto? = Backend::retrySupportRequest,
        syncConsentRemote: suspend (Boolean, Boolean, Long) -> ConsentDto? = { sa, sh, cv ->
            Backend.syncConsent(sa, sh, cv)
        },
        createRemote: suspend (
            idempotencyKey: String,
            recipientName: String?,
            situation: String,
            reasons: List<String>,
            ttlSeconds: Int,
        ) -> SupportRequestDto? = DEFAULT_CREATE_REMOTE,
    ): Boolean {
        var hasRemaining = false

        // 0. If user changed consent while offline, sync authoritative consent version BEFORE sending anything
        if (FamilyStore.consentSyncPending) {
            val synced = runCatching {
                syncConsentRemote(
                    FamilyStore.shareAlertsEnabled,
                    FamilyStore.shareHelpRequestsEnabled,
                    FamilyStore.consentVersion,
                )
            }.getOrNull()
            if (synced == null) {
                return true
            }
            FamilyStore.confirmConsentSynced(synced)
        }

        // 1. Drain offline cancellations first so cancelled requests don't get resent
        for (pendingCancel in SupportOutbox.peekPendingCancels()) {
            val res = runCatching { cancelRemote(pendingCancel.requestId) }.getOrNull()
            if (res != null) {
                SupportOutbox.removeCancel(pendingCancel.requestId)
                SupportOutbox.removeByRequestId(pendingCancel.requestId)
                SupportRequestStore.applyServerDto(res)
            } else {
                hasRemaining = true
            }
        }

        val entries = SupportOutbox.peekAll()
        if (entries.isEmpty()) return hasRemaining

        if (!PrivacyPolicyEngine.canSendSupportRequest(
                paired = FamilyStore.paired,
                shareHelpRequestsEnabled = FamilyStore.shareHelpRequestsEnabled,
                pendingServerRevoke = FamilyStore.pendingServerRevoke,
                consentSyncPending = FamilyStore.consentSyncPending,
            )
        ) {
            entries.forEach { SupportRequestStore.recordAttempt(it.requestId, RequestStatus.FAILED, it.attemptCount, "CONSENT_REVOKED") }
            SupportOutbox.clear()
            return false
        }

        for (entry in entries) {
            if (nowMs > entry.expiresAt) {
                SupportRequestStore.markExpired(entry.requestId)
                SupportOutbox.removeByIdempotencyKey(entry.idempotencyKey)
                continue
            }
            if (entry.attemptCount >= SupportOutbox.MAX_ATTEMPTS) {
                SupportRequestStore.recordAttempt(entry.requestId, RequestStatus.FAILED, entry.attemptCount, "MAX_ATTEMPTS")
                SupportOutbox.removeByIdempotencyKey(entry.idempotencyKey)
                continue
            }
            if (nowMs < entry.nextRetryAt) {
                hasRemaining = true
                continue
            }
            val remainingTtl = ((entry.expiresAt - nowMs) / 1000L).coerceIn(60L, 86_400L).toInt()
            val remote = runCatching {
                when {
                    !entry.serverRequestId.isNullOrBlank() && createRemote === DEFAULT_CREATE_REMOTE -> {
                        retryRemote(entry.serverRequestId)
                    }
                    createRemote !== DEFAULT_CREATE_REMOTE -> createRemote(
                        entry.idempotencyKey,
                        entry.recipientName.ifBlank { null },
                        entry.situation,
                        entry.reasons,
                        remainingTtl,
                    )
                    else -> Backend.createSupportRequest(
                        idempotencyKey = entry.idempotencyKey,
                        recipientName = entry.recipientName.ifBlank { null },
                        situation = entry.situation,
                        reasons = entry.reasons,
                        ttlSeconds = remainingTtl,
                        recipientLinkId = entry.recipientLinkId,
                        requestKind = entry.requestKind,
                        verificationDimensions = entry.verificationDimensions,
                        fallbackLinkId = entry.fallbackLinkId,
                        escalatedFromRequestId = entry.escalatedFromRequestId,
                    )
                }
            }.getOrNull()

            if (remote != null) {
                SupportRequestStore.applyServerDto(remote)
                entry.caseId?.takeIf { it.isNotBlank() }?.let { VerificationCaseStore.linkSupportRequest(it, remote.id) }
                val remoteStatus = runCatching { RequestStatus.valueOf(remote.status.trim().uppercase()) }.getOrNull()
                if (remoteStatus == RequestStatus.RETRYABLE_FAILED) {
                    val updated = SupportOutbox.markAttemptFailed(entry.idempotencyKey, nowMs)
                    val attempts = updated?.attemptCount ?: (entry.attemptCount + 1)
                    if (attempts >= SupportOutbox.MAX_ATTEMPTS) {
                        SupportRequestStore.recordAttempt(entry.requestId, RequestStatus.FAILED, attempts, "MAX_ATTEMPTS")
                        SupportOutbox.removeByIdempotencyKey(entry.idempotencyKey)
                    } else {
                        hasRemaining = true
                    }
                } else {
                    // Including DELIVERY_UNKNOWN, SENT, FAILED, CANCELLED, ACKNOWLEDGED -> stop auto-retry
                    SupportOutbox.removeByIdempotencyKey(entry.idempotencyKey)
                }
            } else {
                val updated = SupportOutbox.markAttemptFailed(entry.idempotencyKey, nowMs)
                val attempts = updated?.attemptCount ?: (entry.attemptCount + 1)
                if (attempts >= SupportOutbox.MAX_ATTEMPTS) {
                    SupportRequestStore.recordAttempt(entry.requestId, RequestStatus.FAILED, attempts, "MAX_ATTEMPTS")
                    SupportOutbox.removeByIdempotencyKey(entry.idempotencyKey)
                } else {
                    SupportRequestStore.recordAttempt(entry.requestId, RequestStatus.QUEUED, attempts, "OFFLINE_RETRY")
                    hasRemaining = true
                }
            }
        }
        return hasRemaining
    }
}
