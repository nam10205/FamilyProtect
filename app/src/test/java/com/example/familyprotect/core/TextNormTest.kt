package com.example.familyprotect.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextNormTest {
    @Test
    fun fold_removes_marks() {
        assertEquals("nguyen van minh", TextNorm.fold("  Nguyễn  Văn-Minh "))
        assertEquals("dang", TextNorm.fold("Đặng"))
    }

    @Test
    fun similar_allows_one_typo_short() {
        assertTrue(TextNorm.similarName("Minh Anh", "Minh Ánh"))
        assertTrue(TextNorm.similarName("Nguyen Minh", "Nguyen Mnh"))
    }

    @Test
    fun similar_rejects_different() {
        assertFalse(TextNorm.similarName("Minh", "Linh Lan"))
        assertFalse(TextNorm.similarName("", ""))
    }

    @Test
    fun similar_two_typos_long() {
        assertTrue(TextNorm.similarName("Nguyễn Thị Hoa", "Nguyen Thi Hoaa"))
        assertTrue(TextNorm.similarName("Nguyễn Thị Lan", "Nguyen Thi Lanhh"))
    }

    @Test
    fun contains_name_whole_words() {
        assertTrue(TextNorm.containsName("Nguyễn Văn Minh", "minh"))
        assertFalse(TextNorm.containsName("Minhchau", "Minh"))
        assertFalse(TextNorm.containsName("An Binh", "An"))
    }
}
