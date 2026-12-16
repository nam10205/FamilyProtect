package com.example.familyprotect.call

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class CallChannel { PHONE, ZALO }

data class StrangerCall(
    val channel: CallChannel,
    val label: String?,
    val phone: String?,
    val startedAt: Long,
)

/**
 * Shared state for an active call with an unknown caller across phone and Zalo channels.
 */
object StrangerCalls {
    private val lock = Any()
    private val _current = MutableStateFlow<StrangerCall?>(null)
    val current: StateFlow<StrangerCall?> = _current.asStateFlow()

    /** Records an active stranger call, replacing any previous tracked call. */
    fun start(call: StrangerCall) {
        synchronized(lock) {
            _current.value = call
        }
    }

    /** Clears the active call only if it belongs to [channel]. */
    fun end(channel: CallChannel) {
        synchronized(lock) {
            if (_current.value?.channel == channel) {
                _current.value = null
            }
        }
    }

    internal fun reset() {
        synchronized(lock) {
            _current.value = null
        }
    }
}
