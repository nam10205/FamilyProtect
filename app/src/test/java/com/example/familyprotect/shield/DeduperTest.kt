package com.example.familyprotect.shield

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeduperTest {
    @Test
    fun suppressesRepeatsWithinWindow() {
        val d = Deduper()
        assertTrue(d.shouldReport("vneid-gov.com", 0))
        assertFalse(d.shouldReport("vneid-gov.com", 59_000))
        assertTrue(d.shouldReport("vneid-gov.com", 61_000))
        assertTrue(d.shouldReport("other.com", 1_000))
    }
}
