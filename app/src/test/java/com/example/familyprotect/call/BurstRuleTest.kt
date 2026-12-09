package com.example.familyprotect.call

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BurstRuleTest {
    @Test
    fun thirdCallWithinTenMinutesTriggers() {
        val r = BurstRule()
        assertFalse(r.onIncoming("0911222333", 0))
        assertFalse(r.onIncoming("+84 911 222 333", 60_000))
        assertTrue(r.onIncoming("0911222333", 9 * 60_000))
    }

    @Test
    fun callsSpreadOverMoreThanTenMinutesDoNotTrigger() {
        val r = BurstRule()
        r.onIncoming("0911222333", 0)
        r.onIncoming("0911222333", 6 * 60_000)
        assertFalse(r.onIncoming("0911222333", 11 * 60_000))
    }

    @Test
    fun triggersOncePerBurst() {
        val r = BurstRule()
        repeat(3) { r.onIncoming("0911222333", it * 1000L) }
        assertFalse(r.onIncoming("0911222333", 4000))
    }

    @Test
    fun triggersAgainAfterWindowPasses() {
        val r = BurstRule()
        assertFalse(r.onIncoming("0911222333", 0))
        assertFalse(r.onIncoming("0911222333", 1000))
        assertTrue(r.onIncoming("0911222333", 2000))

        val later = 10 * 60_000L + 3000L
        assertFalse(r.onIncoming("0911222333", later))
        assertFalse(r.onIncoming("0911222333", later + 1000))
        assertTrue(r.onIncoming("0911222333", later + 2000))
    }

    @Test
    fun hiddenNumberNeverTriggers() {
        val r = BurstRule()
        repeat(5) { assertFalse(r.onIncoming(null, it * 1000L)) }
        repeat(5) { assertFalse(r.onIncoming("", it * 1000L)) }
    }

    @Test
    fun differentNumbersCountSeparately() {
        val r = BurstRule()
        r.onIncoming("0911222333", 0)
        r.onIncoming("0911222444", 1)
        r.onIncoming("0911222555", 2)
        assertFalse(r.onIncoming("0911222666", 3))
    }
}
