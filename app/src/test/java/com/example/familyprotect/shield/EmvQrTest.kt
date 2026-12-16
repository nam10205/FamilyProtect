package com.example.familyprotect.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmvQrTest {
    private fun validSample(): String {
        val body = "00020101021153037045802VN6304"
        return body + "%04X".format(EmvQr.crc16(body))
    }

    @Test
    fun crc_known_vector() {
        assertEquals(0x29B1, EmvQr.crc16("123456789"))
    }

    @Test
    fun parse_reads_valid_tlv_tags() {
        val parsed = EmvQr.parse(validSample())
        assertNotNull(parsed)
        assertEquals("01", parsed!!["00"])
        assertEquals("11", parsed["01"])
        assertEquals("704", parsed["53"])
        assertEquals("VN", parsed["58"])
        assertEquals(4, parsed["63"]?.length)
    }

    @Test
    fun parse_returns_null_on_truncated_or_bad_length() {
        assertNull(EmvQr.parse("00020101021238999"))
        assertNull(EmvQr.parse("000"))
        assertNull(EmvQr.parse("AA0201"))
        assertNull(EmvQr.parse("00XX01"))
    }

    @Test
    fun crcOk_accepts_valid_and_lowercase_hex_and_rejects_tampered() {
        val valid = validSample()
        assertTrue(EmvQr.crcOk(valid))
        assertTrue(EmvQr.crcOk(valid.dropLast(4) + valid.takeLast(4).lowercase()))
        assertFalse(EmvQr.crcOk(valid.dropLast(4) + "0000"))
        assertFalse(EmvQr.crcOk("000201010211"))
        assertFalse(EmvQr.crcOk("6304"))
        assertFalse(EmvQr.crcOk(valid.dropLast(4) + "+001"))
    }
}
