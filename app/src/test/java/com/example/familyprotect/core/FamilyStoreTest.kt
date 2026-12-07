package com.example.familyprotect.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FamilyStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun whitelistMatchesAnyFormat() {
        var now = 0L
        FamilyStore.init(tmp.newFile("f.json"), clock = { now })
        FamilyStore.setContacts(listOf(FamilyContact("Lan", "+84 912 345 678", "Con gái")))
        assertTrue(FamilyStore.isWhitelisted("0912345678"))
    }

    @Test
    fun tempBlockExpiresAfter24h() {
        var now = 0L
        FamilyStore.init(tmp.newFile("f.json"), clock = { now })
        FamilyStore.blockFor24h("0911222333")
        assertTrue(FamilyStore.isTempBlocked("0911222333"))
        now = 24 * 3600 * 1000L + 1
        assertFalse(FamilyStore.isTempBlocked("0911222333"))
    }

    @Test
    fun survivesCorruptFile() {
        val f = tmp.newFile("f.json").apply { writeText("{not json") }
        FamilyStore.init(f)
        assertEquals(emptyList<FamilyContact>(), FamilyStore.contacts.value)
        assertEquals(300, FamilyStore.comboMinSeconds)
        assertTrue(FamilyStore.deviceId.isNotEmpty())
    }

    @Test
    fun persistsAcrossInit() {
        val f = tmp.newFile("f.json")
        FamilyStore.init(f)
        FamilyStore.setContacts(listOf(FamilyContact("Lan", "0912345678", "Con gái")))
        val id = FamilyStore.deviceId
        FamilyStore.init(f)
        assertEquals("Lan", FamilyStore.contacts.value.single().name)
        assertEquals(id, FamilyStore.deviceId)
    }

    @Test
    fun pairedFlowTracksInitAndSetter() {
        val f = tmp.newFile("f.json")
        FamilyStore.init(f)
        assertFalse(FamilyStore.pairedFlow.value)

        FamilyStore.paired = true
        assertTrue(FamilyStore.pairedFlow.value)

        FamilyStore.init(f)
        assertTrue(FamilyStore.pairedFlow.value)

        FamilyStore.paired = false
        assertFalse(FamilyStore.pairedFlow.value)
    }
}
