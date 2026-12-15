package com.example.familyprotect.call

import com.example.familyprotect.core.FamilyContact
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Calls family contacts in order.
 *
 * Level 1 limitation: without an InCallService, we cannot directly observe whether a relative
 * answered the phone. Convention: after [waitMs], if the call to the first contact has already
 * ended ([callEnded] returns `true`: busy, rejected, or unreachable), dial the next contact; if
 * the call is still ongoing, treat it as connected and stop.
 */
class CallSequencer(
    private val scope: CoroutineScope,
    private val dial: (String) -> Unit,
    private val callEnded: () -> Boolean,
    private val waitMs: Long = 20_000L,
) {
    private var activeJob: Job? = null

    fun start(contacts: List<FamilyContact>) {
        activeJob?.cancel()
        if (contacts.isEmpty()) return

        activeJob = scope.launch {
            dial(contacts.first().phone)
            for (next in contacts.drop(1)) {
                delay(waitMs)
                if (!callEnded()) return@launch
                dial(next.phone)
            }
        }
    }

    fun cancel() {
        activeJob?.cancel()
        activeJob = null
    }
}
