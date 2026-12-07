package com.example.familyprotect.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PhonesTest {
    @Test
    fun normalizesVietnameseFormats() {
        assertEquals("0912345678", Phones.normalize("+84 912-345-678"))
        assertEquals("0912345678", Phones.normalize("84912345678"))
        assertEquals("0912345678", Phones.normalize("0912.345.678"))
        assertEquals("113", Phones.normalize("113"))
    }
}
