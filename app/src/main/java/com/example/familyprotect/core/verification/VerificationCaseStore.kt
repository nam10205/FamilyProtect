package com.example.familyprotect.core.verification

import android.content.Context
import com.example.familyprotect.core.PrivacyPolicyEngine
import com.example.familyprotect.core.SupportRequest
import com.example.familyprotect.core.SupportRequestStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Persists [VerificationCase] records locally on-device while respecting user history preferences.
 */
object VerificationCaseStore {
    private const val MAX_CASES = 30

    @Serializable
    private data class StoreData(
        val cases: List<VerificationCase> = emptyList(),
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private var file: File? = null
    private var historyEnabledProvider: () -> Boolean = { SupportRequestStore.historyEnabledFlow.value }
    private var data: StoreData = StoreData()

    private val _cases = MutableStateFlow<List<VerificationCase>>(emptyList())
    val casesFlow: StateFlow<List<VerificationCase>> = _cases.asStateFlow()

    fun init(context: Context) {
        init(File(context.filesDir, "verification_cases.json"))
    }

    internal fun init(
        file: File,
        historyEnabled: () -> Boolean = { SupportRequestStore.historyEnabledFlow.value },
    ) {
        synchronized(lock) {
            this.file = file
            this.historyEnabledProvider = historyEnabled
            val parsed = readFromFile(file)
            data = parsed ?: StoreData()
            _cases.value = data.cases
            if (parsed == null) save()
        }
    }

    fun findById(caseId: String): VerificationCase? =
        synchronized(lock) { data.cases.firstOrNull { it.caseId == caseId } }

    fun latestCase(): VerificationCase? =
        synchronized(lock) { data.cases.firstOrNull() }

    fun upsert(item: VerificationCase) {
        synchronized(lock) {
            val next = if (PrivacyPolicyEngine.canStoreHistory(historyEnabledProvider())) {
                (listOf(item) + data.cases.filterNot { it.caseId == item.caseId }).take(MAX_CASES)
            } else {
                listOf(item)
            }
            data = data.copy(cases = next)
            _cases.value = next
            save()
        }
    }

    fun clearAll() {
        synchronized(lock) {
            data = StoreData()
            _cases.value = emptyList()
            save()
        }
    }

    fun linkSupportRequest(caseId: String, requestId: String) {
        if (caseId.isBlank() || requestId.isBlank()) return
        synchronized(lock) {
            val target = data.cases.firstOrNull { it.caseId == caseId } ?: return
            if (requestId in target.linkedSupportRequestIds) return
            val updated = target.copy(
                linkedSupportRequestIds = (target.linkedSupportRequestIds + requestId).distinct(),
                updatedAt = System.currentTimeMillis(),
            )
            val next = (listOf(updated) + data.cases.filterNot { it.caseId == updated.caseId }).take(MAX_CASES)
            data = data.copy(cases = next)
            _cases.value = next
            save()
        }
    }

    fun applySupporterFeedback(request: SupportRequest) {
        val code = request.supporterResponseCode ?: return
        synchronized(lock) {
            val target = data.cases.firstOrNull { c ->
                (!request.caseId.isNullOrBlank() && c.caseId == request.caseId) ||
                    request.id in c.linkedSupportRequestIds ||
                    (!request.escalatedFromRequestId.isNullOrBlank() && request.escalatedFromRequestId in c.linkedSupportRequestIds)
            } ?: return
            val linkedIds = (target.linkedSupportRequestIds + request.id).distinct()
            val updated = AdaptiveVerificationEngine.applySupporterResponse(
                current = target.copy(linkedSupportRequestIds = linkedIds),
                responseCode = code,
                supporterName = request.acknowledgedByName ?: request.recipientName,
                note = request.supporterNote,
                nowMs = request.supporterRespondedAt ?: System.currentTimeMillis(),
            )
            val next = (listOf(updated) + data.cases.filterNot { it.caseId == updated.caseId }).take(MAX_CASES)
            data = data.copy(cases = next)
            _cases.value = next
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
