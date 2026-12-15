package com.example.familyprotect.ui.screens

import com.example.familyprotect.core.FamilyContact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FamilyHubModelTest {
    private val minh = FamilyContact("Minh", "0912345678", "Con trai")
    private val lan = FamilyContact("Lan", "0987654321", "Con gái")

    @Test
    fun deduplicatesSupporterMatchingSavedContactByNameOrPhone() {
        val unified = resolveUnifiedMembers(
            contacts = listOf(minh, lan),
            paired = true,
            pairCode = null,
            childName = "Minh",
            linkedContactPhone = "",
            connectionRevoked = false,
        )
        assertEquals(2, unified.size)
        assertEquals("Minh", unified[0].name)
        assertTrue(unified[0].isPriority)
        assertEquals(MemberLinkStatus.LINKED, unified[0].linkStatus)
        assertEquals("Lan", unified[1].name)
        assertEquals(MemberLinkStatus.TRUSTED_PHONE_ONLY, unified[1].linkStatus)

        val matchedByPhone = resolveUnifiedMembers(
            contacts = listOf(minh, lan),
            paired = true,
            pairCode = null,
            childName = "Con Út",
            linkedContactPhone = "+84 987 654 321",
            connectionRevoked = false,
        )
        assertEquals(2, matchedByPhone.size)
        assertEquals(MemberLinkStatus.TRUSTED_PHONE_ONLY, matchedByPhone[0].linkStatus)
        assertEquals(MemberLinkStatus.LINKED, matchedByPhone[1].linkStatus)
    }

    @Test
    fun appendsSupporterOnceWhenNotInPhoneList() {
        val unified = resolveUnifiedMembers(
            contacts = listOf(lan),
            paired = true,
            pairCode = null,
            childName = "Hùng",
            linkedContactPhone = "",
            connectionRevoked = false,
        )
        assertEquals(2, unified.size)
        assertEquals("Lan", unified[0].name)
        assertEquals("Hùng", unified[1].name)
        assertEquals(null, unified[1].contactIndex)
        assertEquals(MemberLinkStatus.LINKED, unified[1].linkStatus)
    }

    @Test
    fun reflectsPendingAndEmptyStatesAccurately() {
        val empty = resolveUnifiedMembers(
            contacts = emptyList(),
            paired = false,
            pairCode = null,
            childName = "",
            linkedContactPhone = "",
            connectionRevoked = false,
        )
        assertTrue(empty.isEmpty())

        val pending = resolveUnifiedMembers(
            contacts = listOf(minh),
            paired = false,
            pairCode = "654321",
            childName = "",
            linkedContactPhone = "",
            connectionRevoked = false,
        )
        assertEquals(1, pending.size)
        assertEquals(MemberLinkStatus.PENDING, pending[0].linkStatus)
    }
}
