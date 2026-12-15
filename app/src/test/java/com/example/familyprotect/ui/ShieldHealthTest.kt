package com.example.familyprotect.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShieldHealthTest {
    @Test
    fun evaluateShieldsReportsNeedsPermissionWhenTogglesOnButPermsMissing() {
        val shields = evaluateShields(
            callFilter = true,
            webBlock = true,
            bankGuard = true,
            apkCheck = true,
            granted = emptyMap(),
        )
        assertEquals(4, shields.size)
        assertEquals(ShieldStatus.NEEDS_PERMISSION, shields[0].status)
        assertEquals(ShieldStatus.NEEDS_PERMISSION, shields[1].status)
        assertEquals(ShieldStatus.NEEDS_PERMISSION, shields[2].status)
        assertEquals(ShieldStatus.ACTIVE, shields[3].status)
    }

    @Test
    fun overallShieldStateFlagsDisabledNotificationsAsDanger() {
        val allPerms = Perm.entries.associateWith { true }
        val shields = evaluateShields(true, true, true, true, allPerms)

        val whenNotifsOff = overallShieldState(shields, notificationsEnabled = false, vi = true)
        assertTrue(whenNotifsOff.notificationsOff)
        assertEquals(TileTone.Danger, whenNotifsOff.tone)

        val whenAllGood = overallShieldState(shields, notificationsEnabled = true, vi = true)
        assertFalse(whenAllGood.notificationsOff)
        assertEquals(4, whenAllGood.activeCount)
        assertEquals(TileTone.Ok, whenAllGood.tone)
    }

    @Test
    fun scamReasonLabelMapsKnownCodesToHumanReadableText() {
        assertEquals("Nhắc tới phạt nguội giao thông", scamReasonLabel("kw_phat_nguoi", vi = true))
        assertEquals("Tên miền giả mạo cơ quan nhà nước / công an", scamReasonLabel("fake_gov", vi = true))
        assertEquals("custom_rule", scamReasonLabel("custom_rule", vi = true))
    }
}
