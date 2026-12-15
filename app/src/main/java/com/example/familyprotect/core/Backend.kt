package com.example.familyprotect.core

import com.example.familyprotect.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.util.concurrent.TimeUnit

@Serializable
data class UrlVerdict(
    val finalUrl: String,
    val domain: String,
    val blocked: Boolean,
    val reason: String? = null,
    val redirectHops: Int = 0,
    val checkedSources: List<String> = emptyList(),
    val signals: List<String> = emptyList(),
    val riskLevel: String = "no_known_sign",
    val analysisStatus: String = "complete",
    val checksPerformed: List<String> = emptyList(),
    val checksUnavailable: List<String> = emptyList(),
    val redirectStatus: String = "ok",
    val evidence: List<String> = emptyList(),
    val analysisSource: String = "online",
    @kotlinx.serialization.Transient val onlineChecked: Boolean = true,
)

@Serializable
data class SupporterLinkDto(
    val linkId: String,
    val chatId: Long,
    val childName: String,
    val status: String = "ACTIVE",
    val createdAt: Long? = null,
    val channel: String = "TELEGRAM",
    val supporterDeviceId: String? = null,
)

@Serializable
data class SupporterParentLinkDto(
    val linkId: String,
    val parentDeviceId: String,
    val parentName: String = "",
    val status: String = "ACTIVE",
    val createdAt: Long? = null,
)

@Serializable
data class SupporterInboxItemDto(
    val id: String,
    val parentDeviceId: String,
    val parentName: String = "",
    val situation: String,
    val reasons: List<String> = emptyList(),
    val status: String,
    val createdAt: Long,
    val expiresAt: Long,
    val requestKind: String = CollaborativeVerification.KIND_ALERT_SUMMARY,
    val verificationDimensions: List<String> = emptyList(),
    val supporterResponseCode: String? = null,
    val supporterRespondedAt: Long? = null,
    val supporterNote: String? = null,
)

@Serializable
data class PairStatus(
    val paired: Boolean,
    val childName: String? = null,
    val pendingConfirm: Boolean = false,
    val pendingSupporterName: String? = null,
    val pendingChatId: Long? = null,
    val expiresAt: Long? = null,
    val activeLinks: List<SupporterLinkDto> = emptyList(),
)

@Serializable
data class DeviceAuthResp(
    val accessToken: String,
    val tokenType: String = "Bearer",
    val deviceId: String,
    val expiresAt: Long,
    val tokenVersion: Int,
)

@Serializable
data class AuthSessionResp(
    val deviceId: String,
    val userId: String? = null,
    val tokenVersion: Int,
    val issuedAt: Long,
    val expiresAt: Long,
)

@Serializable
data class SupportRequestDto(
    val id: String,
    val idempotencyKey: String,
    val recipientName: String? = null,
    val recipientLinkId: String? = null,
    val situation: String,
    val reasons: List<String> = emptyList(),
    val status: String,
    val createdAt: Long,
    val expiresAt: Long,
    val sentAt: Long? = null,
    val acknowledgedAt: Long? = null,
    val acknowledgedByName: String? = null,
    val lastAttemptId: String? = null,
    val providerMessageId: String? = null,
    val attemptCount: Int = 0,
    val lastError: String? = null,
    val deliveryExpiresAt: Long? = null,
    val requestKind: String = CollaborativeVerification.KIND_ALERT_SUMMARY,
    val verificationDimensions: List<String> = emptyList(),
    val supporterResponseCode: String? = null,
    val supporterRespondedAt: Long? = null,
    val supporterNote: String? = null,
    val fallbackLinkId: String? = null,
    val escalatedFromRequestId: String? = null,
)

@Serializable
data class ConsentDto(
    val consentVersion: Long,
    val shareAlertsEnabled: Boolean,
    val shareHelpRequestsEnabled: Boolean,
    val accepted: Boolean = true,
)

@Serializable
data class BlocklistDelta(
    val version: Int,
    val add: List<String>,
    val remove: List<String>,
)

@Serializable
data class AiVerificationBriefResp(
    val status: String,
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
    val fallbackReason: String? = null,
)

object Backend {
    @Volatile
    var baseUrl: String = BuildConfig.BACKEND_URL

    @Volatile
    var deviceId: () -> String = { FamilyStore.deviceId }

    @Volatile
    var authTokenProvider: () -> String = { FamilyStore.authToken }

    @Volatile
    var deviceSecretProvider: () -> String = { FamilyStore.deviceSecret }

    @Serializable
    private data class DeviceAuthReq(
        val deviceSecret: String,
        val userId: String? = null,
    )

    suspend fun registerDeviceAuth(userId: String? = null): DeviceAuthResp? =
        safeExecute(null) {
            val secret = deviceSecretProvider().trim()
            if (secret.length < 16) return@safeExecute null
            val body = postJsonUnauthenticated(
                "/auth/device/register",
                json.encodeToString(DeviceAuthReq(deviceSecret = secret, userId = userId)),
            )
            val resp = json.decodeFromString<DeviceAuthResp>(body)
            FamilyStore.updateAuthSession(resp.accessToken, resp.expiresAt)
            resp
        }

    suspend fun ensureDeviceAuth(): Boolean {
        val nowSec = System.currentTimeMillis() / 1000L
        val curToken = authTokenProvider()
        val exp = FamilyStore.authTokenExpiresAt
        if (curToken.isNotBlank() && exp > nowSec + 60L) return true
        return registerDeviceAuth() != null
    }

    suspend fun verifyAuthSession(): AuthSessionResp? = safeExecute(null) {
        val body = getJson("/auth/session")
        json.decodeFromString<AuthSessionResp>(body)
    }

    suspend fun revokeDeviceTokens(): Boolean = safeExecute(false) {
        val body = postJson("/auth/device/sign-out", "{}")
        val ok = json.decodeFromString<OkResponse>(body).ok
        if (ok) FamilyStore.clearAuthToken()
        ok
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private val aiClient: OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    @Serializable
    private data class PairRequest(val code: String)

    @Serializable
    private data class PairRequestWithOwner(val code: String, val ownerName: String)

    @Serializable
    private data class SupporterPairClaimBody(val code: String, val supporterName: String)

    @Serializable
    private data class SupporterRespondBody(val responseCode: String, val note: String? = null)

    @Serializable
    private data class CheckUrlRequest(val url: String)

    @Serializable
    private data class OkResponse(val ok: Boolean = false)

    suspend fun pair(code: String): Boolean {
        val cleanOwner = runCatching { FamilyStore.ownerName.trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
        val payload = if (cleanOwner != null) {
            json.encodeToString(PairRequestWithOwner(code, cleanOwner))
        } else {
            json.encodeToString(PairRequest(code))
        }
        return postOk("/pair", payload)
    }

    suspend fun claimSupporterPairCode(
        code: String,
        supporterName: String,
    ): SupporterParentLinkDto? = safeExecute(null) {
        val body = postJson(
            "/supporter/pair/claim",
            json.encodeToString(SupporterPairClaimBody(code = code, supporterName = supporterName)),
        )
        json.decodeFromString<SupporterParentLinkDto>(body)
    }

    suspend fun listSupporterParents(): List<SupporterParentLinkDto>? = safeExecute(null) {
        val body = getJson("/supporter/parents")
        json.decodeFromString<List<SupporterParentLinkDto>>(body)
    }

    suspend fun listSupporterInbox(): List<SupporterInboxItemDto>? = safeExecute(null) {
        val body = getJson("/supporter/requests")
        json.decodeFromString<List<SupporterInboxItemDto>>(body)
    }

    suspend fun respondAsSupporter(
        requestId: String,
        responseCode: String,
        note: String? = null,
    ): SupportRequestDto? = safeExecute(null) {
        val body = postJson(
            "/supporter/requests/$requestId/respond",
            json.encodeToString(
                SupporterRespondBody(
                    responseCode = responseCode,
                    note = note?.trim()?.takeIf { it.isNotEmpty() },
                ),
            ),
        )
        json.decodeFromString<SupportRequestDto>(body)
    }

    suspend fun revokePair(): Boolean =
        postOk("/pair/revoke", "{}")

    @Serializable
    private data class ConsentRequest(
        val shareAlertsEnabled: Boolean,
        val shareHelpRequestsEnabled: Boolean,
        val consentVersion: Long? = null,
    )

    suspend fun updateConsent(
        shareAlerts: Boolean,
        shareHelpRequests: Boolean,
        consentVersion: Long? = FamilyStore.consentVersion,
    ): Boolean = postOk(
        "/consent",
        json.encodeToString(ConsentRequest(shareAlerts, shareHelpRequests, consentVersion)),
    )

    suspend fun syncConsent(
        shareAlerts: Boolean = FamilyStore.shareAlertsEnabled,
        shareHelpRequests: Boolean = FamilyStore.shareHelpRequestsEnabled,
        consentVersion: Long? = FamilyStore.consentVersion,
    ): ConsentDto? = safeExecute(null) {
        val body = putJson(
            "/privacy/consent",
            json.encodeToString(ConsentRequest(shareAlerts, shareHelpRequests, consentVersion)),
        )
        json.decodeFromString<ConsentDto>(body).also {
            FamilyStore.confirmConsentSynced(it)
        }
    }

    suspend fun deleteServerSupportHistory(): Boolean =
        safeExecute(false) {
            val body = deleteJson("/support-requests/history")
            json.decodeFromString<OkResponse>(body).ok
        }

    suspend fun sendEvent(e: Event): Boolean =
        postOk("/events", json.encodeToString(e))

    suspend fun checkUrl(url: String): UrlVerdict =
        safeExecute(
            UrlVerdict(
                finalUrl = url,
                domain = domainOf(url),
                blocked = false,
                onlineChecked = false,
            ),
        ) {
            val body = postJson("/check-url", json.encodeToString(CheckUrlRequest(url)))
            json.decodeFromString<UrlVerdict>(body)
        }

    suspend fun heartbeat(): Boolean =
        postOk("/heartbeat", "{}")

    suspend fun pairStatus(): PairStatus =
        safeExecute(PairStatus(paired = false)) {
            val body = getJson("/pair/status")
            json.decodeFromString<PairStatus>(body)
        }

    suspend fun listSupporterLinks(): List<SupporterLinkDto> =
        safeExecute(emptyList()) {
            val body = getJson("/pair/links")
            json.decodeFromString<List<SupporterLinkDto>>(body)
        }

    @Serializable
    private data class PairConfirmRequest(val chatId: Long? = null)

    suspend fun confirmPair(chatId: Long? = null): PairStatus =
        safeExecute(PairStatus(paired = false)) {
            val body = postJson("/pair/confirm", json.encodeToString(PairConfirmRequest(chatId)))
            json.decodeFromString<PairStatus>(body)
        }

    suspend fun rejectPair(chatId: Long? = null): Boolean =
        postOk("/pair/reject", json.encodeToString(PairConfirmRequest(chatId)))

    @Serializable
    private data class CreateSupportRequestBody(
        val idempotencyKey: String,
        val recipientName: String? = null,
        val recipientLinkId: String? = null,
        val situation: String,
        val reasons: List<String>,
        val ttlSeconds: Int = 600,
        val consentVersion: Long? = null,
        val requestKind: String = CollaborativeVerification.KIND_ALERT_SUMMARY,
        val verificationDimensions: List<String> = emptyList(),
        val fallbackLinkId: String? = null,
        val escalatedFromRequestId: String? = null,
    )

    @Serializable
    private data class EscalateSupportRequestBody(
        val idempotencyKey: String,
        val fallbackLinkId: String,
        val fallbackRecipientName: String? = null,
        val ttlSeconds: Int = 600,
        val consentVersion: Long? = null,
    )

    suspend fun createSupportRequest(
        idempotencyKey: String,
        recipientName: String?,
        situation: String,
        reasons: List<String>,
        ttlSeconds: Int = 600,
        recipientLinkId: String? = null,
        consentVersion: Long? = FamilyStore.consentVersion,
        requestKind: String = CollaborativeVerification.KIND_ALERT_SUMMARY,
        verificationDimensions: List<String> = emptyList(),
        fallbackLinkId: String? = null,
        escalatedFromRequestId: String? = null,
    ): SupportRequestDto? = safeExecute(null) {
        val body = postJson(
            "/support-requests",
            json.encodeToString(
                CreateSupportRequestBody(
                    idempotencyKey = idempotencyKey,
                    recipientName = recipientName,
                    recipientLinkId = recipientLinkId,
                    situation = situation,
                    reasons = reasons,
                    ttlSeconds = ttlSeconds,
                    consentVersion = consentVersion,
                    requestKind = requestKind,
                    verificationDimensions = verificationDimensions,
                    fallbackLinkId = fallbackLinkId,
                    escalatedFromRequestId = escalatedFromRequestId,
                ),
            ),
        )
        json.decodeFromString<SupportRequestDto>(body)
    }

    suspend fun escalateSupportRequest(
        requestId: String,
        idempotencyKey: String,
        fallbackLinkId: String,
        fallbackRecipientName: String? = null,
        ttlSeconds: Int = 600,
        consentVersion: Long? = FamilyStore.consentVersion,
    ): SupportRequestDto? = safeExecute(null) {
        val body = postJson(
            "/support-requests/$requestId/escalate",
            json.encodeToString(
                EscalateSupportRequestBody(
                    idempotencyKey = idempotencyKey,
                    fallbackLinkId = fallbackLinkId,
                    fallbackRecipientName = fallbackRecipientName,
                    ttlSeconds = ttlSeconds,
                    consentVersion = consentVersion,
                ),
            ),
        )
        json.decodeFromString<SupportRequestDto>(body)
    }

    suspend fun retrySupportRequest(requestId: String): SupportRequestDto? =
        safeExecute(null) {
            val body = postJson("/support-requests/$requestId/retry", "{}")
            json.decodeFromString<SupportRequestDto>(body)
        }

    suspend fun listSupportRequests(): List<SupportRequestDto>? =
        safeExecute(null) {
            val body = getJson("/support-requests")
            json.decodeFromString<List<SupportRequestDto>>(body)
        }

    suspend fun getSupportRequest(requestId: String): SupportRequestDto? =
        safeExecute(null) {
            val body = getJson("/support-requests/$requestId")
            json.decodeFromString<SupportRequestDto>(body)
        }

    suspend fun cancelSupportRequest(requestId: String): SupportRequestDto? =
        safeExecute(null) {
            val body = postJson("/support-requests/$requestId/cancel", "{}")
            json.decodeFromString<SupportRequestDto>(body)
        }

    suspend fun blocklist(since: Int): BlocklistDelta =
        safeExecute(BlocklistDelta(version = since, add = emptyList(), remove = emptyList())) {
            val body = getJson("/blocklist?since=$since")
            json.decodeFromString<BlocklistDelta>(body)
        }

    @Serializable
    private data class AiTextReqBody(
        val text: String,
        val familyHints: List<String> = emptyList(),
        val language: String = "vi",
    )

    @Serializable
    private data class AiScreenshotReqBody(
        val imageBase64: String,
        val mimeType: String = "image/jpeg",
        val ocrFallbackText: String = "",
        val familyHints: List<String> = emptyList(),
        val language: String = "vi",
    )

    suspend fun requestAiVerificationBrief(
        text: String,
        familyHints: List<String>,
        language: String = "vi",
    ): AiVerificationBriefResp? = safeExecute(null) {
        val body = postJson(
            path = "/ai/verification-brief",
            jsonBody = json.encodeToString(
                AiTextReqBody(text = text, familyHints = familyHints, language = language),
            ),
            httpClient = aiClient,
        )
        json.decodeFromString<AiVerificationBriefResp>(body)
    }

    suspend fun requestAiScreenshotAnalysis(
        imageBase64: String,
        mimeType: String = "image/jpeg",
        ocrFallbackText: String = "",
        familyHints: List<String> = emptyList(),
        language: String = "vi",
    ): AiVerificationBriefResp? = safeExecute(null) {
        val body = postJson(
            path = "/ai/analyze-screenshot",
            jsonBody = json.encodeToString(
                AiScreenshotReqBody(
                    imageBase64 = imageBase64,
                    mimeType = mimeType,
                    ocrFallbackText = ocrFallbackText,
                    familyHints = familyHints,
                    language = language,
                ),
            ),
            httpClient = aiClient,
        )
        json.decodeFromString<AiVerificationBriefResp>(body)
    }

    private suspend fun postOk(path: String, jsonBody: String): Boolean =
        safeExecute(false) {
            val body = postJson(path, jsonBody)
            json.decodeFromString<OkResponse>(body).ok
        }

    private fun postJson(path: String, jsonBody: String, httpClient: OkHttpClient = client): String =
        executeWithAuthRetry(httpClient) { token ->
            val builder = Request.Builder()
                .url("${baseUrl.trimEnd('/')}$path")
                .header("X-Device-Id", deviceId())
                .post(jsonBody.toRequestBody(jsonMediaType))
            token?.let { builder.header("Authorization", "Bearer $it") }
            builder.build()
        }

    private fun postJsonUnauthenticated(path: String, jsonBody: String): String {
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}$path")
            .header("X-Device-Id", deviceId())
            .post(jsonBody.toRequestBody(jsonMediaType))
            .build()
        return executeBody(req).second
    }

    private fun getJson(path: String): String =
        executeWithAuthRetry { token ->
            val builder = Request.Builder()
                .url("${baseUrl.trimEnd('/')}$path")
                .header("X-Device-Id", deviceId())
                .get()
            token?.let { builder.header("Authorization", "Bearer $it") }
            builder.build()
        }

    private fun putJson(path: String, jsonBody: String): String =
        executeWithAuthRetry { token ->
            val builder = Request.Builder()
                .url("${baseUrl.trimEnd('/')}$path")
                .header("X-Device-Id", deviceId())
                .put(jsonBody.toRequestBody(jsonMediaType))
            token?.let { builder.header("Authorization", "Bearer $it") }
            builder.build()
        }

    private fun deleteJson(path: String): String =
        executeWithAuthRetry { token ->
            val builder = Request.Builder()
                .url("${baseUrl.trimEnd('/')}$path")
                .header("X-Device-Id", deviceId())
                .delete()
            token?.let { builder.header("Authorization", "Bearer $it") }
            builder.build()
        }

    private fun executeWithAuthRetry(
        httpClient: OkHttpClient = client,
        buildRequest: (token: String?) -> Request,
    ): String {
        val initialToken = authTokenProvider().trim().takeIf { it.isNotEmpty() }
        val (code, body) = executeBody(buildRequest(initialToken), httpClient)
        if (code == 401) {
            FamilyStore.clearAuthToken()
            val refreshed = registerDeviceAuthSync()
            if (refreshed != null) {
                val (retryCode, retryBody) = executeBody(buildRequest(refreshed.accessToken), httpClient)
                check(retryCode in 200..299) { "HTTP $retryCode" }
                return retryBody
            }
            error("HTTP 401")
        }
        check(code in 200..299) { "HTTP $code" }
        return body
    }

    private fun registerDeviceAuthSync(): DeviceAuthResp? = runCatching {
        val secret = deviceSecretProvider().trim()
        if (secret.length < 16) return null
        val (_, body) = executeBody(
            Request.Builder()
                .url("${baseUrl.trimEnd('/')}/auth/device/register")
                .header("X-Device-Id", deviceId())
                .post(json.encodeToString(DeviceAuthReq(deviceSecret = secret, userId = null)).toRequestBody(jsonMediaType))
                .build(),
        )
        json.decodeFromString<DeviceAuthResp>(body).also {
            FamilyStore.updateAuthSession(it.accessToken, it.expiresAt)
        }
    }.getOrNull()

    private fun executeBody(request: Request, httpClient: OkHttpClient = client): Pair<Int, String> {
        httpClient.newCall(request).execute().use { response ->
            val code = response.code
            val bodyStr = response.body?.string().orEmpty()
            if (code == 401) {
                FamilyStore.clearAuthToken()
                return code to bodyStr
            }
            check(response.isSuccessful) { "HTTP $code" }
            check(bodyStr.isNotEmpty()) { "Empty response body" }
            return code to bodyStr
        }
    }

    private suspend inline fun <T> safeExecute(
        default: T,
        crossinline block: () -> T,
    ): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            logCoreWarn("Backend", "Request failed: ${t.javaClass.simpleName}: ${t.message}", t)
            default
        }
    }

    private fun domainOf(url: String): String = runCatching {
        val withScheme = if ("://" in url) url else "http://$url"
        URI(withScheme).host.orEmpty().lowercase().removePrefix("www.")
    }.getOrDefault("")
}
