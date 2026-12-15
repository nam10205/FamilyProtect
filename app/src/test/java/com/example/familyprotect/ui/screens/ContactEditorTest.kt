package com.example.familyprotect.ui.screens

import com.example.familyprotect.core.FamilyContact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactEditorTest {
    private val lan = FamilyContact("Lan", "0912345678", "Con gái")
    private val minh = FamilyContact("Minh", "0987654321", "Con trai")
    private val hung = FamilyContact("Hùng", "0903111222", "Cháu")

    @Test
    fun validateRejectsEmptyOrBlankName() {
        assertEquals(ContactValidationError.EMPTY_NAME, validateContact("", "0912345678", emptyList()))
        assertEquals(ContactValidationError.EMPTY_NAME, validateContact("   ", "0912345678", emptyList()))
    }

    @Test
    fun validateRequiresAtLeastNineDigitsAfterNormalize() {
        assertFalse(hasMinimumPhoneDigits("0912 345 6"))
        assertFalse(hasMinimumPhoneDigits("+12345678")) // '+' plus 8 digits
        assertTrue(hasMinimumPhoneDigits("091234567")) // 9 digits
        assertTrue(hasMinimumPhoneDigits("+84 912-345-678")) // normalizes to 0912345678 (10 digits)
        assertEquals(ContactValidationError.PHONE_TOO_SHORT, validateContact("Lan", "0912 345", emptyList()))
        assertNull(validateContact("Lan", "+84 912.345.678", emptyList()))
    }

    @Test
    fun validateRejectsDuplicateNormalizedPhoneWhenAdding() {
        val existing = listOf(lan)
        assertTrue(isDuplicatePhone("+84 912 345 678", existing))
        assertTrue(isDuplicatePhone("84912345678", existing))
        assertEquals(
            ContactValidationError.DUPLICATE_PHONE,
            validateContact("Lan 2", "0912.345.678", existing),
        )
    }

    @Test
    fun validateAllowsSamePhoneWhenEditingSameContactButRejectsOtherContactsPhone() {
        val existing = listOf(lan, minh)
        assertNull(validateContact("Lan", "0912 345 678", existing, editingIndex = 0))
        assertEquals(
            ContactValidationError.DUPLICATE_PHONE,
            validateContact("Lan", "+84 987 654 321", existing, editingIndex = 0),
        )
    }

    @Test
    fun moveContactUpSwapsWithPreviousAndNoOpsAtZeroOrOutOfBounds() {
        val list = listOf(lan, minh, hung)
        assertEquals(listOf(lan, minh, hung), moveContactUp(list, 0))
        assertEquals(listOf(lan, minh, hung), moveContactUp(list, -1))
        assertEquals(listOf(lan, minh, hung), moveContactUp(list, 3))
        assertEquals(listOf(minh, lan, hung), moveContactUp(list, 1))
        assertEquals(listOf(lan, hung, minh), moveContactUp(list, 2))
    }

    @Test
    fun upsertAndRemoveUpdateListWithNormalizedPhone() {
        val added = upsertContact(emptyList(), FamilyContact(" Lan ", "0912 345 678", " Con gai "))
        assertEquals(1, added.size)
        val lanId = added.first().id
        assertTrue(lanId.isNotBlank())
        assertEquals(listOf(FamilyContact("Lan", "0912345678", "Con gai", id = lanId)), added)

        val edited = upsertContact(added, FamilyContact("Lan Moi", "+84 912-345-678", "Con"), editingIndex = 0)
        assertEquals(listOf(FamilyContact("Lan Moi", "0912345678", "Con", id = lanId)), edited)

        assertEquals(emptyList<FamilyContact>(), removeContactAt(edited, 0))
        assertEquals(edited, removeContactAt(edited, 5))
    }
}
