package com.example.familyprotect.shield

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DnsPacketTest {
    // Câu hỏi DNS cho "vneid-gov.com", loại A, ID 0x1234
    private val query = byteArrayOf(0x12, 0x34, 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0) +
        byteArrayOf(9) + "vneid-gov".toByteArray() + byteArrayOf(3) + "com".toByteArray() + byteArrayOf(0, 0, 1, 0, 1)

    @Test
    fun readsQuestion() {
        assertEquals("vneid-gov.com", DnsPacket.questionName(query))
        assertEquals(1, DnsPacket.questionType(query))
    }

    @Test
    fun blockedResponseAnswersZeroAddress() {
        val r = DnsPacket.blockedResponse(query)
        assertEquals(0x12, r[0].toInt())
        assertEquals(0x34, r[1].toInt())
        assertEquals(1, r[7].toInt()) // ANCOUNT = 1
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), r.copyOfRange(r.size - 4, r.size))
    }

    @Test
    fun blockedResponseForAaaaHasZeroAnswers() {
        val aaaaQuery = query.copyOf().also { it[it.size - 3] = 28 }
        val r = DnsPacket.blockedResponse(aaaaQuery)
        assertEquals(0x12, r[0].toInt())
        assertEquals(0x34, r[1].toInt())
        assertEquals(0, r[7].toInt()) // ANCOUNT = 0
    }

    @Test
    fun ipUdpRoundTrip() {
        val pkt = DnsPacket.buildIpv4Udp(
            byteArrayOf(10, 111, 222.toByte(), 1),
            byteArrayOf(10, 111, 222.toByte(), 2),
            40000,
            53,
            query,
        )
        val u = DnsPacket.parseIpv4Udp(pkt, pkt.size)!!
        assertEquals(53, u.dstPort)
        assertEquals(40000, u.srcPort)
        assertArrayEquals(query, u.payload)
    }

    @Test
    fun garbageReturnsNull() {
        assertNull(DnsPacket.parseIpv4Udp(byteArrayOf(1, 2, 3), 3))
        assertNull(DnsPacket.questionName(byteArrayOf(0x12, 0x34)))
        assertNull(DnsPacket.questionType(byteArrayOf(0x12, 0x34)))
    }
}
