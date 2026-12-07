package com.example.familyprotect.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HeartbeatLoopTest {

    @Test
    fun heartbeatStartsWhenPairedTransitionsTrueAndStopsWhenFalse() = runTest {
        val paired = MutableStateFlow(false)
        var calls = 0
        val job = launch {
            runHeartbeatLoopWhenPaired(
                pairedFlow = paired,
                intervalMs = 60_000L,
                sendHeartbeat = {
                    calls++
                    true
                },
            )
        }

        runCurrent()
        advanceTimeBy(180_000L)
        assertEquals(0, calls)

        paired.value = true
        runCurrent()
        assertEquals(1, calls)

        advanceTimeBy(60_000L)
        runCurrent()
        assertEquals(2, calls)

        advanceTimeBy(60_000L)
        runCurrent()
        assertEquals(3, calls)

        paired.value = false
        runCurrent()
        advanceTimeBy(180_000L)
        assertEquals(3, calls)

        job.cancel()
    }
}
