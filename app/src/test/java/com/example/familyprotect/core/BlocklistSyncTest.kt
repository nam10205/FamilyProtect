package com.example.familyprotect.core

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlocklistSyncTest {

    @Test
    fun shouldApplyDeltaReturnsTrueOnlyWhenVersionIsNewer() {
        assertTrue(shouldApplyBlocklistDelta(0, BlocklistDelta(version = 1, add = listOf("evil.com"), remove = emptyList())))
        assertTrue(shouldApplyBlocklistDelta(2, BlocklistDelta(version = 3, add = emptyList(), remove = emptyList())))
        assertFalse(shouldApplyBlocklistDelta(2, BlocklistDelta(version = 2, add = listOf("evil.com"), remove = emptyList())))
        assertFalse(shouldApplyBlocklistDelta(5, BlocklistDelta(version = 3, add = listOf("evil.com"), remove = emptyList())))
    }

    @Test
    fun syncBlocklistAppliesNewerDeltaAndTracksSinceVersion() = runTest {
        val blocklist = RecordingBlocklist(initialVersion = 1)
        var requestedSince: Int? = null

        val applied = syncBlocklist(blocklist) { since ->
            requestedSince = since
            BlocklistDelta(version = 3, add = listOf("phish.vn"), remove = listOf("old.vn"))
        }

        assertTrue(applied)
        assertEquals(1, requestedSince)
        assertEquals(1, blocklist.appliedDeltas.size)
        assertEquals(3, blocklist.version)
    }

    @Test
    fun syncBlocklistSkipsSameOrOlderDelta() = runTest {
        val blocklist = RecordingBlocklist(initialVersion = 4)

        val sameApplied = syncBlocklist(blocklist) { since ->
            BlocklistDelta(version = since, add = listOf("ignored.vn"), remove = emptyList())
        }
        val olderApplied = syncBlocklist(blocklist) {
            BlocklistDelta(version = 2, add = listOf("older.vn"), remove = emptyList())
        }

        assertFalse(sameApplied)
        assertFalse(olderApplied)
        assertTrue(blocklist.appliedDeltas.isEmpty())
        assertEquals(4, blocklist.version)
    }

    private class RecordingBlocklist(initialVersion: Int) : Blocklist {
        override var version: Int = initialVersion
            private set

        val appliedDeltas = mutableListOf<BlocklistDelta>()

        override fun isBlocked(domain: String): Boolean = false

        override fun isPhoneBlocked(phone: String): Boolean = false

        override fun apply(delta: BlocklistDelta) {
            appliedDeltas += delta
            version = delta.version
        }

        override fun check(text: String): Risk = Risk(0, emptyList(), emptyList())
    }
}
