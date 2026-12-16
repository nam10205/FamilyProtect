package com.example.familyprotect.call

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class StrangerCallsTest {
    @Before
    fun r() = StrangerCalls.reset()

    @Test
    fun end_other_channel_keeps() {
        StrangerCalls.start(StrangerCall(CallChannel.ZALO, "A", null, 1))
        StrangerCalls.end(CallChannel.PHONE)
        assertNotNull(StrangerCalls.current.value)
    }

    @Test
    fun end_same_channel_clears() {
        StrangerCalls.start(StrangerCall(CallChannel.PHONE, null, "0901", 1))
        StrangerCalls.end(CallChannel.PHONE)
        assertNull(StrangerCalls.current.value)
    }

    @Test
    fun start_overwrites_existing_call() {
        StrangerCalls.start(StrangerCall(CallChannel.PHONE, null, "0901", 10))
        StrangerCalls.start(StrangerCall(CallChannel.ZALO, "Lan", null, 20))
        val current = StrangerCalls.current.value
        assertEquals(CallChannel.ZALO, current?.channel)
        assertEquals("Lan", current?.label)
        assertEquals(20L, current?.startedAt)
    }

    @Test
    fun end_when_empty_is_noop() {
        StrangerCalls.end(CallChannel.PHONE)
        StrangerCalls.end(CallChannel.ZALO)
        assertNull(StrangerCalls.current.value)
    }
}
