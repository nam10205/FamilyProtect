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

    @Test
    fun ownerNamePersistsAndTrims() {
        val f = tmp.newFile("f.json")
        FamilyStore.init(f)
        assertEquals("", FamilyStore.ownerName)
        assertEquals("", FamilyStore.ownerNameFlow.value)

        FamilyStore.ownerName = "  Nguyễn Văn An  "
        assertEquals("Nguyễn Văn An", FamilyStore.ownerName)
        assertEquals("Nguyễn Văn An", FamilyStore.ownerNameFlow.value)

        FamilyStore.init(f)
        assertEquals("Nguyễn Văn An", FamilyStore.ownerName)
        assertEquals("Nguyễn Văn An", FamilyStore.ownerNameFlow.value)
    }

    @Test
    fun loadsLegacyFileWithoutOwnerName() {
        val f = tmp.newFile("legacy.json").apply {
            writeText(
                """
                {
                  "contacts": [{"name": "Minh", "phone": "0912345678", "relation": "Con trai"}],
                  "tempBlocks": {},
                  "deviceId": "dev-legacy",
                  "pairCode": "123456",
                  "paired": true,
                  "comboMinSeconds": 180
                }
                """.trimIndent(),
            )
        }
        FamilyStore.init(f)
        assertEquals("dev-legacy", FamilyStore.deviceId)
        assertTrue(FamilyStore.paired)
        assertEquals(180, FamilyStore.comboMinSeconds)
        assertEquals("", FamilyStore.ownerName)
        assertEquals("", FamilyStore.ownerNameFlow.value)
        assertEquals("Minh", FamilyStore.contacts.value.single().name)
    }

    @Test
    fun secretQuestionChildNameAndUnpairPersist() {
        val f = tmp.newFile("extra.json")
        FamilyStore.init(f)
        FamilyStore.secretQuestion = "  Tên cún nhà mình?  "
        FamilyStore.childName = "  Lan  "
        FamilyStore.paired = true
        FamilyStore.pairCode = "123456"

        FamilyStore.init(f)
        assertEquals("Tên cún nhà mình?", FamilyStore.secretQuestion)
        assertEquals("Lan", FamilyStore.childName)
        assertTrue(FamilyStore.paired)

        FamilyStore.unpair()
        assertFalse(FamilyStore.paired)
        assertFalse(FamilyStore.pairedFlow.value)
        assertTrue(FamilyStore.connectionRevoked)
        assertTrue(FamilyStore.connectionRevokedFlow.value)
        assertEquals("", FamilyStore.childName)
        assertEquals("", FamilyStore.linkedContactPhone)
        assertEquals(null, FamilyStore.pairCode)
    }

    @Test
    fun linkedContactPhoneSharingPrefsAndRevokedResetPersist() {
        val f = tmp.newFile("hub.json")
        FamilyStore.init(f)
        FamilyStore.linkedContactPhone = "0912 345 678"
        FamilyStore.shareAlertsEnabled = false
        FamilyStore.shareHelpRequestsEnabled = false
        FamilyStore.paired = true
        assertFalse(FamilyStore.connectionRevoked)

        FamilyStore.init(f)
        assertEquals("0912345678", FamilyStore.linkedContactPhoneFlow.value)
        assertFalse(FamilyStore.shareAlertsEnabledFlow.value)
        assertFalse(FamilyStore.shareHelpRequestsEnabledFlow.value)

        FamilyStore.unpair()
        assertTrue(FamilyStore.connectionRevokedFlow.value)
        FamilyStore.paired = true
        assertFalse(FamilyStore.connectionRevokedFlow.value)
    }
}
