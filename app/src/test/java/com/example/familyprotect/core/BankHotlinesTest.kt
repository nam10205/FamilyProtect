package com.example.familyprotect.core

import org.junit.Assert.assertEquals
import org.junit.Test

class BankHotlinesTest {
    @Test
    fun allSixBanksPresentWithSpaceStrippedDialUris() {
        assertEquals(6, BankHotlines.all.size)
        assertEquals(
            listOf(
                "Vietcombank" to "tel:1900545413",
                "Agribank" to "tel:1900558818",
                "BIDV" to "tel:19009247",
                "VietinBank" to "tel:1900558868",
                "Techcombank" to "tel:1800588822",
                "MB Bank" to "tel:1900545426",
            ),
            BankHotlines.all.map { it.name to it.dialUri },
        )
    }

    @Test
    fun policeDialUriIs113() {
        assertEquals("tel:113", BankHotlines.policeDialUri)
        assertEquals("tel:19001234", BankHotlines.dialUri("1900 12 34"))
    }
}
