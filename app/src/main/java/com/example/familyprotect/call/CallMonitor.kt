package com.example.familyprotect.call

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object CallMonitor {
    @Volatile
    var lastIncoming: String? = null

    private val _state = MutableStateFlow<CallState?>(null)
    val state: StateFlow<CallState?> = _state.asStateFlow()

    fun start(ctx: Context) {
        // Implemented in Task 5.
    }

    fun appsSince(start: Long): Set<String> = emptySet()
}
