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

    private val _events = MutableStateFlow<List<Event>>(emptyList())
    val events: StateFlow<List<Event>> = _events.asStateFlow()

    fun init(context: Context) {
        val ctx = context.applicationContext ?: context
        AlertSender.init(ctx)
        init(File(ctx.filesDir, EVENTS_FILE)) { AlertSender.send(it) }
    }

    internal fun init(file: File, sender: (Event) -> Unit = { AlertSender.send(it) }) {
        synchronized(lock) {
            this.file = file
            this.sendAction = sender
            this._events.value = readEventsFile(file).take(MAX_EVENTS)
            this.initialized = true
        }
    }

    internal fun reset() {
        synchronized(lock) {
            file = null
            initialized = false
            sendAction = { AlertSender.send(it) }
            _events.value = emptyList()
        }
    }

    fun report(event: Event) {
        val sender: (Event) -> Unit
        synchronized(lock) {
            val target = file
            if (!initialized || target == null) {
                logCoreWarn(TAG, "EventBus.report called before EventBus.init; ignoring event ${event.id}")
                return
            }
            val updated = (listOf(event) + _events.value).take(MAX_EVENTS)
            _events.value = updated
            writeEventsFile(target, updated)
            sender = sendAction
        }
        sender(event)
    }
}
