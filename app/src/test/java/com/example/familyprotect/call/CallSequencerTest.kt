package com.example.familyprotect.call

import com.example.familyprotect.core.FamilyContact
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CallSequencerTest {
    private val lan = FamilyContact("Lan", "0912345678", "Con gái")
    private val minh = FamilyContact("Minh", "0987654321", "Con trai")

    @Test
    fun callsSecondWhenFirstEndsWithin20s() = runTest {
        val dialed = mutableListOf<String>()
        CallSequencer(this, dialed::add, callEnded = { true }).start(listOf(lan, minh))
        advanceTimeBy(20_001)
        assertEquals(listOf("0912345678", "0987654321"), dialed)
    }

    @Test
    fun staysOnFirstWhenCallStillGoing() = runTest {
        val dialed = mutableListOf<String>()
        CallSequencer(this, dialed::add, callEnded = { false }).start(listOf(lan, minh))
        advanceTimeBy(60_000)
        assertEquals(listOf("0912345678"), dialed)
    }

    @Test
    fun singleContactIsCalledOnce() = runTest {
        val dialed = mutableListOf<String>()
        CallSequencer(this, dialed::add, callEnded = { true }).start(listOf(lan))
        advanceTimeBy(60_000)
        assertEquals(listOf("0912345678"), dialed)
    }

    @Test
    fun emptyContactsDialsNobody() = runTest {
        val dialed = mutableListOf<String>()
        CallSequencer(this, dialed::add, callEnded = { true }).start(emptyList())
        advanceTimeBy(60_000)
        assertEquals(emptyList<String>(), dialed)
    }

    @Test
    fun cancelStopsDialingSecondContact() = runTest {
        val dialed = mutableListOf<String>()
        val sequencer = CallSequencer(this, dialed::add, callEnded = { true })
        sequencer.start(listOf(lan, minh))
        advanceTimeBy(5_000)
        sequencer.cancel()
        advanceTimeBy(30_000)
        assertEquals(listOf("0912345678"), dialed)
    }
}
