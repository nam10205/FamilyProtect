package com.example.familyprotect.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class OutboxEntry(
    val requestId: String,
    val idempotencyKey: String,
    val recipientName: String,
    val recipientRelation: String,
    val situation: String,
    val reasons: List<String>,
    val createdAt: Long,
    val expiresAt: Long,
    val attemptCount: Int = 0,
    val nextRetryAt: Long = 0L,
    val recipientLinkId: String? = null,
    val serverRequestId: String? = null,
    val requestKind: String = CollaborativeVerification.KIND_ALERT_SUMMARY,
    val verificationDimensions: List<String> = emptyList(),
    val fallbackLinkId: String? = null,
    val escalatedFromRequestId: String? = null,
    val caseId: String? = null,
)

@Serializable
data class PendingCancelEntry(
    val requestId: String,
    val createdAt: Long,
    val attemptCount: Int = 0,
)

/**
 * Persistent retry outbox stored separately from user-visible activity history (`support_outbox.json`).
 * Enables deterministic offline queueing, exponential backoff, expiry, and cancellation.
 */
object SupportOutbox {
    const val OUTBOX_FILE = "support_outbox.json"
    const val MAX_ATTEMPTS = 5

    private val BACKOFF_MS = longArrayOf(30_000L, 120_000L, 300_000L, 600_000L)

    fun computeBackoffMs(attemptCount: Int): Long {
        if (attemptCount <= 0) return BACKOFF_MS[0]
        val idx = (attemptCount - 1).coerceIn(0, BACKOFF_MS.lastIndex)
        return BACKOFF_MS[idx]
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private var file: File? = null
    private var cancelFile: File? = null
    private var entries: List<OutboxEntry> = emptyList()
    private var cancelEntries: List<PendingCancelEntry> = emptyList()
    private val _entries = MutableStateFlow<List<OutboxEntry>>(emptyList())
    val entriesFlow: StateFlow<List<OutboxEntry>> = _entries.asStateFlow()

    fun init(context: Context) {
        val ctx = context.applicationContext ?: context
        init(File(ctx.filesDir, OUTBOX_FILE))
    }

    internal fun init(file: File) {
        synchronized(lock) {
            this.file = file
            this.cancelFile = File(file.parentFile, "support_cancels.json")
            entries = readFile(file)
            cancelEntries = readCancelFile(cancelFile)
            _entries.value = entries
        }
    }

    fun enqueue(entry: OutboxEntry) {
        synchronized(lock) {
            val filtered = entries.filterNot {
                it.requestId == entry.requestId || it.idempotencyKey == entry.idempotencyKey
            }
            entries = (listOf(entry) + filtered).take(50)
            _entries.value = entries
            save()
        }
    }

    fun peekAll(): List<OutboxEntry> = synchronized(lock) { entries }

    fun markAttemptFailed(idempotencyKey: String, nowMs: Long): OutboxEntry? {
        synchronized(lock) {
            var updatedEntry: OutboxEntry? = null
            entries = entries.map { e ->
                if (e.idempotencyKey == idempotencyKey) {
                    val nextAttempt = e.attemptCount + 1
                    val next = e.copy(
                        attemptCount = nextAttempt,
                        nextRetryAt = nowMs + computeBackoffMs(nextAttempt),
                    )
                    updatedEntry = next
                    next
                } else {
                    e
                }
            }
            _entries.value = entries
            save()
            return updatedEntry
        }
    }

    fun removeByIdempotencyKey(idempotencyKey: String) {
        synchronized(lock) {
            val next = entries.filterNot { it.idempotencyKey == idempotencyKey }
            if (next.size != entries.size) {
                entries = next
                _entries.value = entries
                save()
            }
        }
    }

    fun removeByRequestId(requestId: String) {
        synchronized(lock) {
            val next = entries.filterNot { it.requestId == requestId }
            if (next.size != entries.size) {
                entries = next
                _entries.value = entries
                save()
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            entries = emptyList()
            cancelEntries = emptyList()
            _entries.value = emptyList()
            save()
            saveCancels()
        }
    }

    fun enqueueCancel(requestId: String, nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val filtered = cancelEntries.filterNot { it.requestId == requestId }
            cancelEntries = (listOf(PendingCancelEntry(requestId, nowMs)) + filtered).take(50)
            saveCancels()
        }
    }

    fun peekPendingCancels(): List<PendingCancelEntry> = synchronized(lock) { cancelEntries }

    fun removeCancel(requestId: String) {
        synchronized(lock) {
            val next = cancelEntries.filterNot { it.requestId == requestId }
            if (next.size != cancelEntries.size) {
                cancelEntries = next
                saveCancels()
            }
        }
    }

    private fun readFile(target: File): List<OutboxEntry> {
        if (!target.exists() || target.length() == 0L) return emptyList()
        return runCatching {
            json.decodeFromString<List<OutboxEntry>>(target.readText())
        }.getOrDefault(emptyList())
    }

    private fun readCancelFile(target: File?): List<PendingCancelEntry> {
        if (target == null || !target.exists() || target.length() == 0L) return emptyList()
        return runCatching {
            json.decodeFromString<List<PendingCancelEntry>>(target.readText())
        }.getOrDefault(emptyList())
    }

    private fun save() {
        val target = file ?: return
        runCatching {
            target.parentFile?.mkdirs()
            val encoded = json.encodeToString(entries)
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(encoded)
            if (!tmp.renameTo(target)) {
                target.writeText(encoded)
                tmp.delete()
            }
        }
    }

    private fun saveCancels() {
        val target = cancelFile ?: return
        runCatching {
            target.parentFile?.mkdirs()
            val encoded = json.encodeToString(cancelEntries)
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(encoded)
            if (!tmp.renameTo(target)) {
                target.writeText(encoded)
                tmp.delete()
            }
        }
    }
}
