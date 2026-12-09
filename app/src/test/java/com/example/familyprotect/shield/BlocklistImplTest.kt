package com.example.familyprotect.shield

import com.example.familyprotect.core.BlocklistDelta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BlocklistImplTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun bl() = BlocklistImpl(
        sequenceOf("vneid-gov.com", "# chú thích", "", "Bad.Top"),
        sequenceOf("+84 911 222 333"),
        rules = null,
    )

    @Test
    fun blocksDomainsIgnoringCommentsAndCase() {
        assertTrue(bl().isBlocked("m.vneid-gov.com"))
        assertTrue(bl().isBlocked("bad.top"))
        assertFalse(bl().isBlocked("google.com"))
    }

    @Test
    fun blocksPhonesAfterNormalize() = assertTrue(bl().isPhoneBlocked("0911222333"))

    @Test
    fun appliesDelta() {
        val b = bl()
        b.apply(BlocklistDelta(version = 7, add = listOf("new-scam.xyz"), remove = listOf("vneid-gov.com")))
        assertEquals(7, b.version)
        assertTrue(b.isBlocked("new-scam.xyz"))
        assertFalse(b.isBlocked("vneid-gov.com"))
    }

    @Test
    fun olderDeltaIsIgnored() {
        val b = BlocklistImpl(emptySequence(), emptySequence(), null, initialVersion = 9)
        b.apply(BlocklistDelta(version = 3, add = listOf("x.com"), remove = emptyList()))
        assertEquals(9, b.version)
        assertFalse(b.isBlocked("x.com"))
    }

    @Test
    fun persistsAndReloadsDeltaFile() {
        val deltaFile = tmp.newFile("shield_delta.json").apply { delete() }
        val first = BlocklistImpl(sequenceOf("vneid-gov.com"), emptySequence(), null, deltaFile = deltaFile)
        first.apply(BlocklistDelta(version = 5, add = listOf("extra.top"), remove = listOf("vneid-gov.com")))

        val reloaded = BlocklistImpl(sequenceOf("vneid-gov.com"), emptySequence(), null, deltaFile = deltaFile)
        assertEquals(5, reloaded.version)
        assertTrue(reloaded.isBlocked("extra.top"))
        assertFalse(reloaded.isBlocked("vneid-gov.com"))
    }
}
