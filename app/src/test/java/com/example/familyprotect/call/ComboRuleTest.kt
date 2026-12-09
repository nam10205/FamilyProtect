package com.example.familyprotect.call

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ComboRuleTest {
    private val call = CallState(active = true, phone = "0911222333", startedAt = 0, unknown = true)

    @Test
    fun longUnknownCallWithBankAppTriggers() {
        val r = ComboRule { 300 }
        assertEquals("Agribank", r.check(call, setOf("com.vnpay.Agribank3g"), now = 301_000))
    }

    @Test
    fun tooShortDoesNotTrigger() {
        assertNull(ComboRule { 300 }.check(call, setOf("com.anydesk.anydeskandroid"), now = 299_000))
    }

    @Test
    fun knownCallerDoesNotTrigger() {
        assertNull(ComboRule { 300 }.check(call.copy(unknown = false), setOf("com.VCB"), now = 400_000))
    }

    @Test
    fun inactiveCallDoesNotTrigger() {
        assertNull(ComboRule { 300 }.check(call.copy(active = false), setOf("com.VCB"), now = 400_000))
    }

    @Test
    fun harmlessAppsDoNotTrigger() {
        assertNull(ComboRule { 300 }.check(call, setOf("com.zing.zalo", "com.android.chrome"), now = 400_000))
    }

    @Test
    fun demoThresholdIsRespected() {
        assertEquals("AnyDesk", ComboRule { 30 }.check(call, setOf("com.anydesk.anydeskandroid"), now = 31_000))
    }

    @Test
    fun reportsOncePerCall() {
        val r = ComboRule { 30 }
        assertNotNull(r.check(call, setOf("com.VCB"), now = 31_000))
        assertNull(r.check(call, setOf("com.VCB"), now = 36_000))
    }

    @Test
    fun triggersAgainForNewCall() {
        val r = ComboRule { 30 }
        assertEquals("Vietcombank", r.check(call, setOf("com.VCB"), now = 31_000))
        val secondCall = call.copy(startedAt = 100_000)
        assertEquals("BIDV", r.check(secondCall, setOf("com.vnpay.bidv"), now = 131_000))
    }

    @Test
    fun disabledBankGuardDoesNotTrigger() {
        val r = ComboRule(isEnabled = { false }) { 300 }
        assertNull(r.check(call, setOf("com.vnpay.Agribank3g"), now = 400_000))
    }
}
