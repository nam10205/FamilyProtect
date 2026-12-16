package com.example.familyprotect.shield

/**
 * Parses EMVCo TLV QR payloads (used by VietQR) and validates CRC-16/CCITT-FALSE checksums.
 */
object EmvQr {
    private const val CRC_TAG_HEADER = "6304"

    /** Parses top-level 2-digit TLV tags from [payload], or returns null if malformed or truncated. */
    fun parse(payload: String): Map<String, String>? {
        val result = LinkedHashMap<String, String>()
        var i = 0
        while (i < payload.length) {
            if (i + 4 > payload.length) return null
            val tag = payload.substring(i, i + 2)
            val lenStr = payload.substring(i + 2, i + 4)
            if (!tag.all(::isAsciiDigit) || !lenStr.all(::isAsciiDigit)) return null
            val length = lenStr.toInt()
            val valueStart = i + 4
            val valueEnd = valueStart + length
            if (valueEnd > payload.length) return null
            result[tag] = payload.substring(valueStart, valueEnd)
            i = valueEnd
        }
        return result
    }

    /** Computes CRC-16/CCITT-FALSE (polynomial 0x1021, initial value 0xFFFF) over UTF-8 bytes of [data]. */
    fun crc16(data: String): Int {
        var crc = 0xFFFF
        for (byte in data.toByteArray(Charsets.UTF_8)) {
            crc = crc xor ((byte.toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if ((crc and 0x8000) != 0) {
                    (crc shl 1) xor 0x1021
                } else {
                    crc shl 1
                }
                crc = crc and 0xFFFF
            }
        }
        return crc and 0xFFFF
    }

    /** Returns true if [payload] ends with tag `63` of length 4 whose hex CRC matches [crc16] of the prefix. */
    fun crcOk(payload: String): Boolean {
        if (payload.length < 8) return false
        val tagStart = payload.length - 8
        val crcStart = payload.length - 4
        if (!payload.regionMatches(tagStart, CRC_TAG_HEADER, 0, 4)) return false
        val expectedHex = payload.substring(crcStart)
        if (!expectedHex.all(::isHexDigit)) return false
        val expected = expectedHex.toInt(16)
        return crc16(payload.substring(0, crcStart)) == expected
    }

    private fun isAsciiDigit(ch: Char): Boolean = ch in '0'..'9'

    private fun isHexDigit(ch: Char): Boolean =
        ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F'
}
