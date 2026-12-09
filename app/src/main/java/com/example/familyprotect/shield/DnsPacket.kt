package com.example.familyprotect.shield

/**
 * Parsed IPv4 + UDP datagram extracted from the TUN interface.
 */
data class UdpPacket(
    val srcIp: ByteArray,
    val dstIp: ByteArray,
    val srcPort: Int,
    val dstPort: Int,
    val payload: ByteArray,
)

/**
 * Pure IPv4/UDP and DNS wire-format parser and builder. Malformed inputs return null instead of throwing.
 */
object DnsPacket {
    private const val IPV4_MIN_HEADER = 20
    private const val UDP_HEADER = 8
    private const val PROTO_UDP = 17
    private const val DNS_HEADER = 12
    private const val DNS_TYPE_A = 1

    fun parseIpv4Udp(packet: ByteArray, length: Int): UdpPacket? {
        if (length < IPV4_MIN_HEADER + UDP_HEADER || length > packet.size) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null

        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < IPV4_MIN_HEADER || ihl + UDP_HEADER > length) return null

        val totalLen = u16(packet, 2)
        if (totalLen < ihl + UDP_HEADER || totalLen > length) return null
        if ((packet[9].toInt() and 0xFF) != PROTO_UDP) return null

        val srcPort = u16(packet, ihl)
        val dstPort = u16(packet, ihl + 2)
        val udpLen = u16(packet, ihl + 4)
        if (udpLen < UDP_HEADER || ihl + udpLen > totalLen) return null

        return UdpPacket(
            srcIp = packet.copyOfRange(12, 16),
            dstIp = packet.copyOfRange(16, 20),
            srcPort = srcPort,
            dstPort = dstPort,
            payload = packet.copyOfRange(ihl + UDP_HEADER, ihl + udpLen),
        )
    }

    fun buildIpv4Udp(
        src: ByteArray,
        dst: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray,
    ): ByteArray {
        if (src.size != 4 || dst.size != 4) return ByteArray(0)
        val udpLen = UDP_HEADER + payload.size
        val totalLen = IPV4_MIN_HEADER + udpLen
        val out = ByteArray(totalLen)

        out[0] = 0x45.toByte()
        out[1] = 0
        put16(out, 2, totalLen)
        out[6] = 0x40.toByte() // Don't fragment
        out[8] = 64 // TTL
        out[9] = PROTO_UDP.toByte()
        System.arraycopy(src, 0, out, 12, 4)
        System.arraycopy(dst, 0, out, 16, 4)
        put16(out, 10, ipv4Checksum(out, IPV4_MIN_HEADER))

        put16(out, 20, srcPort)
        put16(out, 22, dstPort)
        put16(out, 24, udpLen)
        put16(out, 26, 0) // UDP checksum intentionally left 0
        System.arraycopy(payload, 0, out, 28, payload.size)

        return out
    }

    fun questionName(dns: ByteArray): String? = parseQuestion(dns)?.first

    fun questionType(dns: ByteArray): Int? = parseQuestion(dns)?.second

    fun blockedResponse(query: ByteArray): ByteArray {
        val parsed = parseQuestion(query) ?: return ByteArray(0)
        val qType = parsed.second
        val qEnd = parsed.third
        val questionLen = qEnd - DNS_HEADER
        val answerLen = if (qType == DNS_TYPE_A) 16 else 0
        val out = ByteArray(DNS_HEADER + questionLen + answerLen)

        out[0] = query[0]
        out[1] = query[1]
        out[2] = 0x81.toByte()
        out[3] = 0x80.toByte()
        put16(out, 4, 1) // QDCOUNT = 1
        put16(out, 6, if (qType == DNS_TYPE_A) 1 else 0) // ANCOUNT
        System.arraycopy(query, DNS_HEADER, out, DNS_HEADER, questionLen)

        if (qType == DNS_TYPE_A) {
            val ans = DNS_HEADER + questionLen
            out[ans] = 0xC0.toByte()
            out[ans + 1] = 0x0C.toByte() // Pointer to QNAME at offset 12
            put16(out, ans + 2, DNS_TYPE_A)
            put16(out, ans + 4, 1) // IN
            // TTL = 60s
            out[ans + 6] = 0
            out[ans + 7] = 0
            out[ans + 8] = 0
            out[ans + 9] = 60
            put16(out, ans + 10, 4) // RDLENGTH = 4 (0.0.0.0)
        }
        return out
    }

    /** Returns (domain, qtype, endOffset) for the first DNS question, or null if malformed. */
    private fun parseQuestion(dns: ByteArray): Triple<String, Int, Int>? {
        if (dns.size < DNS_HEADER + 5) return null
        if (u16(dns, 4) < 1) return null

        val labels = mutableListOf<String>()
        var pos = DNS_HEADER
        while (pos < dns.size) {
            val len = dns[pos].toInt() and 0xFF
            if (len == 0) {
                pos++
                break
            }
            if (len > 63 || pos + 1 + len >= dns.size) return null
            labels += String(dns, pos + 1, len, Charsets.UTF_8)
            pos += 1 + len
        }
        if (labels.isEmpty() || pos + 4 > dns.size) return null
        val qType = u16(dns, pos)
        return Triple(labels.joinToString("."), qType, pos + 4)
    }

    private fun u16(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)

    private fun put16(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 1] = (value and 0xFF).toByte()
    }

    private fun ipv4Checksum(buf: ByteArray, headerLen: Int): Int {
        var sum = 0
        var i = 0
        while (i < headerLen) {
            if (i != 10) sum += u16(buf, i)
            i += 2
        }
        while ((sum ushr 16) != 0) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return sum.inv() and 0xFFFF
    }
}
