package com.example.familyprotect.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

object EventBus {
    private const val TAG = "EventBus"
    private const val EVENTS_FILE = "events.json"
    private const val MAX_EVENTS = 500

    private val lock = Any()
    private var file: File? = null
    private var initialized = false
    private var sendAction: (Event) -> Unit = { AlertSender.send(it) }
    private var storePredicate: () -> Boolean = { true }

    private val _events = MutableStateFlow<List<Event>>(emptyList())
    val events: StateFlow<List<Event>> = _events.asStateFlow()

    fun init(context: Context) {
        val ctx = context.applicationContext ?: context
        AlertSender.init(ctx)
        init(
            file = File(ctx.filesDir, EVENTS_FILE),
            sender = { AlertSender.send(it) },
            shouldStore = { SupportRequestStore.historyEnabledFlow.value },
        )
    }

    internal fun init(
        file: File,
        sender: (Event) -> Unit = { AlertSender.send(it) },
    ) {
        init(file = file, shouldStore = { true }, sender = sender)
    }

    internal fun init(
        file: File,
        shouldStore: () -> Boolean,
        sender: (Event) -> Unit,
    ) {
        synchronized(lock) {
            this.file = file
            this.sendAction = sender
            this.storePredicate = shouldStore
            this._events.value = readEventsFile(file).take(MAX_EVENTS)
            this.initialized = true
        }
    }

    internal fun reset() {
        synchronized(lock) {
            file = null
            initialized = false
            sendAction = { AlertSender.send(it) }
            storePredicate = { true }
            _events.value = emptyList()
        }
    }

    fun recordLocalOnly(event: Event) {
        report(event, shareRemotely = false)
    }

    fun report(event: Event, shareRemotely: Boolean = true) {
        val safeEvent = PrivacyPolicyEngine.sanitizeEventForLocal(event)
        val sender: (Event) -> Unit
        synchronized(lock) {
            val target = file
            if (!initialized || target == null) {
                logCoreWarn(TAG, "EventBus.report called before EventBus.init; ignoring event ${safeEvent.id}")
                return
            }
            if (PrivacyPolicyEngine.canStoreHistory(storePredicate())) {
                val updated = (listOf(safeEvent) + _events.value).take(MAX_EVENTS)
                _events.value = updated
                writeEventsFile(target, updated)
            }
            sender = sendAction
        }
        if (shareRemotely) {
            sender(safeEvent)
        }
    }

    fun clearAll() {
        synchronized(lock) {
            val target = file
            _events.value = emptyList()
            if (initialized && target != null) {
                writeEventsFile(target, emptyList())
            }
        }
        AlertSender.clearQueue()
    }
}
