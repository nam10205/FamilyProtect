package com.example.familyprotect.call

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CallTimerTest {
    @Before
    fun resetBefore() = StrangerCalls.reset()

    @After
    fun resetAfter() = StrangerCalls.reset()
    @Test
    fun hidden_before_10_min() {
        assertNull(CallTimer.bubbleText(599_999, true))
    }

    @Test
    fun shows_minutes() {
        assertEquals("10 phút", CallTimer.bubbleText(600_000, true))
        assertEquals("65 min", CallTimer.bubbleText(65 * 60_000L + 59_000, false))
    }

    @Test
    fun hide_for_bank() {
        assertTrue(CallTimer.shouldHide("com.VCB"))
        assertFalse(CallTimer.shouldHide("com.zing.zalo"))
        assertFalse(CallTimer.shouldHide(null))
    }

    @Test
    fun hidden_when_elapsed_negative_or_zero() {
        assertNull(CallTimer.bubbleText(0L, true))
        assertNull(CallTimer.bubbleText(-5_000L, false))
    }

    @Test
    fun shows_minutes_in_both_languages() {
        assertEquals("10 min", CallTimer.bubbleText(600_000L, false))
        assertEquals("15 phút", CallTimer.bubbleText(15 * 60_000L + 30_000L, true))
    }

    @Test
    fun hide_for_all_known_banks_only() {
        RiskyApps.banks.keys.forEach { pkg ->
            assertTrue("Expected $pkg to hide bubble", CallTimer.shouldHide(pkg))
        }
        RiskyApps.remote.keys.forEach { pkg ->
            assertFalse("Expected $pkg not to hide bubble", CallTimer.shouldHide(pkg))
        }
        assertFalse(CallTimer.shouldHide(""))
    }

    @Test
    fun zalo_bubble_shows_at_10_minutes_and_hides_on_end() = runTest {
        var shown = 0
        var hidden = 0
        val job = CallModule.observeZaloCalls(
            scope = this,
            canDrawOverlays = { true },
            showBubble = { shown++ },
            hideBubble = { hidden++ },
            now = { testScheduler.currentTime },
        )
        runCurrent()

        StrangerCalls.start(StrangerCall(CallChannel.ZALO, "Lan", null, startedAt = 0L))
        advanceTimeBy(CallTimer.SHOW_AFTER_MS - 1L)
        runCurrent()
        assertEquals(0, shown)

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(1, shown)

        StrangerCalls.end(CallChannel.ZALO)
        runCurrent()
        assertEquals(1, hidden)

        job.cancel()
    }

    @Test
    fun zalo_bubble_does_not_show_if_ended_early_or_without_overlay_permission() = runTest {
        var shown = 0
        var overlayAllowed = false
        val job = CallModule.observeZaloCalls(
            scope = this,
            canDrawOverlays = { overlayAllowed },
            showBubble = { shown++ },
            hideBubble = {},
            now = { testScheduler.currentTime },
        )
        runCurrent()

        StrangerCalls.start(StrangerCall(CallChannel.ZALO, "Lan", null, startedAt = 0L))
        advanceTimeBy(300_000L)
        StrangerCalls.end(CallChannel.ZALO)
        advanceTimeBy(400_000L)
        runCurrent()
        assertEquals(0, shown)

        // With overlay permission denied, reaching 10 minutes does nothing and does not crash.
        StrangerCalls.start(StrangerCall(CallChannel.ZALO, "Lan", null, startedAt = testScheduler.currentTime))
        advanceTimeBy(CallTimer.SHOW_AFTER_MS)
        runCurrent()
        assertEquals(0, shown)

        job.cancel()
    }
}
