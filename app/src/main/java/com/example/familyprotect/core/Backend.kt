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
)

@Serializable
data class PairStatus(
    val paired: Boolean,
    val childName: String? = null,
)

@Serializable
data class BlocklistDelta(
    val version: Int,
    val add: List<String>,
    val remove: List<String>,
)

object Backend {
    @Volatile
    var baseUrl: String = BuildConfig.BACKEND_URL

    @Volatile
    var deviceId: () -> String = { FamilyStore.deviceId }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    @Serializable
    private data class PairRequest(val code: String)

    @Serializable
    private data class CheckUrlRequest(val url: String)

    @Serializable
    private data class OkResponse(val ok: Boolean = false)

    suspend fun pair(code: String): Boolean =
        postOk("/pair", json.encodeToString(PairRequest(code)))

    suspend fun sendEvent(e: Event): Boolean =
        postOk("/events", json.encodeToString(e))

    suspend fun checkUrl(url: String): UrlVerdict =
        safeExecute(UrlVerdict(finalUrl = url, domain = domainOf(url), blocked = false)) {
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

    suspend fun blocklist(since: Int): BlocklistDelta =
        safeExecute(BlocklistDelta(version = since, add = emptyList(), remove = emptyList())) {
            val body = getJson("/blocklist?since=$since")
            json.decodeFromString<BlocklistDelta>(body)
        }

    private suspend fun postOk(path: String, jsonBody: String): Boolean =
        safeExecute(false) {
            val body = postJson(path, jsonBody)
            json.decodeFromString<OkResponse>(body).ok
        }

    private fun postJson(path: String, jsonBody: String): String {
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}$path")
            .header("X-Device-Id", deviceId())
            .post(jsonBody.toRequestBody(jsonMediaType))
            .build()
        return executeBody(req)
    }

    private fun getJson(path: String): String {
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}$path")
            .header("X-Device-Id", deviceId())
            .get()
            .build()
        return executeBody(req)
    }

    private fun executeBody(request: Request): String {
        client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            return response.body?.string() ?: error("Empty response body")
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
