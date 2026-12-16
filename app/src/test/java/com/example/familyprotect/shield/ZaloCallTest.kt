package com.example.familyprotect.shield

import org.junit.Assert.assertEquals
import org.junit.Test

class ZaloCallTest {
    @Test
    fun zalo_ringing() {
        assertEquals(
            ZaloCallPhase.RINGING,
            ZaloCall.phase("call", "Lan", "Cuộc gọi thoại đến", false, true, false),
        )
    }

    @Test
    fun zalo_active_chrono() {
        assertEquals(
            ZaloCallPhase.ACTIVE,
            ZaloCall.phase("call", "Lan", "Đang gọi", true, false, true),
        )
    }

    @Test
    fun zalo_active_ongoing_without_fullscreen() {
        assertEquals(
            ZaloCallPhase.ACTIVE,
            ZaloCall.phase("call", "Lan", "Đang gọi", true, false, false),
        )
    }

    @Test
    fun zalo_ringing_with_ongoing_and_fullscreen() {
        assertEquals(
            ZaloCallPhase.RINGING,
            ZaloCall.phase("call", "Lan", "Cuộc gọi thoại đến", true, true, false),
        )
    }

    @Test
    fun zalo_missed() {
        assertEquals(
            ZaloCallPhase.NONE,
            ZaloCall.phase("call", "Lan", "Cuộc gọi nhỡ", false, false, false),
        )
    }

    @Test
    fun zalo_missed_with_chronometer_still_none() {
        assertEquals(
            ZaloCallPhase.NONE,
            ZaloCall.phase("call", "Lan", "Missed voice call", true, false, true),
        )
    }

    @Test
    fun zalo_plain_message() {
        assertEquals(
            ZaloCallPhase.NONE,
            ZaloCall.phase("msg", "Lan", "Mẹ ăn cơm chưa", false, false, false),
        )
    }

    @Test
    fun zalo_unknown_empty_notification_ignored() {
        assertEquals(
            ZaloCallPhase.NONE,
            ZaloCall.phase(null, "", "", false, false, false),
        )
    }
}
