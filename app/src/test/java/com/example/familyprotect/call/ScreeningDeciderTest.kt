package com.example.familyprotect.call

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreeningDeciderTest {
    private fun d(
        white: Set<String> = emptySet(),
        black: Set<String> = emptySet(),
        temp: Set<String> = emptySet(),
    ) = ScreeningDecider({ it in white }, { it in black }, { it in temp })

    @Test
    fun familyIsAlwaysAllowed() =
        assertEquals(
            Decision.ALLOW,
            d(white = setOf("0912345678"), black = setOf("0912345678")).decide("+84912345678"),
        )

    @Test
    fun blacklistedIsRejected() =
        assertEquals(
            Decision.REJECT,
            d(black = setOf("0911222333")).decide("0911 222 333"),
        )

    @Test
    fun tempBlockedIsRejected() =
        assertEquals(
            Decision.REJECT,
            d(temp = setOf("0911222333")).decide("0911222333"),
        )

    @Test
    fun unknownGetsOverlay() =
        assertEquals(Decision.OVERLAY, d().decide("0911222333"))

    @Test
    fun hiddenNumberGetsOverlay() =
        assertEquals(Decision.OVERLAY, d().decide(null))

    @Test
    fun blankNumberGetsOverlay() =
        assertEquals(Decision.OVERLAY, d().decide("   "))

    @Test
    fun disabledCallFilterAllowsBlacklistedAndUnknown() {
        val disabled = ScreeningDecider(
            isWhitelisted = { false },
            isBlocked = { true },
            isTempBlocked = { true },
            isEnabled = { false },
        )
        assertEquals(Decision.ALLOW, disabled.decide("0911222333"))
        assertEquals(Decision.ALLOW, disabled.decide(null))
    }

    @Test
    fun callMonitorOverlayHonorsCallFilterFlag() {
        assertEquals(true, CallMonitor.shouldShowUnknownCallOverlay(unknown = true, callFilterEnabled = true))
        assertEquals(false, CallMonitor.shouldShowUnknownCallOverlay(unknown = true, callFilterEnabled = false))
        assertEquals(false, CallMonitor.shouldShowUnknownCallOverlay(unknown = false, callFilterEnabled = true))
    }
}
