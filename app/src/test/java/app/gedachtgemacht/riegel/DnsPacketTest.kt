package app.gedachtgemacht.riegel

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsPacketTest {

    private fun dnsQuery(name: String, id: Int = 0x1234): ByteArray {
        val out = ArrayList<Byte>()
        fun b(v: Int) = out.add(v.toByte())
        b(id shr 8); b(id); b(0x01); b(0x00)       // ID, Flags: RD
        b(0); b(1); b(0); b(0); b(0); b(0); b(0); b(0)
        for (label in name.split('.')) {
            b(label.length)
            label.forEach { b(it.code) }
        }
        b(0); b(0); b(1); b(0); b(1)               // Typ A, Klasse IN
        return out.toByteArray()
    }

    private fun ipUdp(dns: ByteArray, dstPort: Int = 53): ByteArray {
        val total = 28 + dns.size
        val p = ByteArray(total)
        p[0] = 0x45
        p[2] = (total shr 8).toByte(); p[3] = total.toByte()
        p[8] = 64; p[9] = 17
        byteArrayOf(10, 111, 222.toByte(), 1).copyInto(p, 12)
        byteArrayOf(10, 111, 222.toByte(), 2).copyInto(p, 16)
        p[20] = 0x9C.toByte(); p[21] = 0x40                 // Quellport 40000
        p[22] = (dstPort shr 8).toByte(); p[23] = dstPort.toByte()
        val udp = 8 + dns.size
        p[24] = (udp shr 8).toByte(); p[25] = udp.toByte()
        dns.copyInto(p, 28)
        return p
    }

    @Test fun parsesQuery() {
        val pkt = ipUdp(dnsQuery("WWW.TikTok.com"))
        val q = DnsPacket.parseQuery(pkt, pkt.size)
        assertNotNull(q)
        assertEquals("www.tiktok.com", q!!.name)
        assertEquals(40000, q.srcPort)
        assertEquals(53, q.dstPort)
    }

    @Test fun ignoresOtherPortsAndTruncatedPackets() {
        val other = ipUdp(dnsQuery("a.com"), dstPort = 80)
        assertNull(DnsPacket.parseQuery(other, other.size))
        val ok = ipUdp(dnsQuery("a.com"))
        assertNull(DnsPacket.parseQuery(ok, 20))
    }

    @Test fun nxdomainKeepsIdAndQuestion() {
        val query = dnsQuery("tiktok.com", id = 0xBEEF)
        val r = DnsPacket.nxdomain(query)!!
        assertEquals(0xBE, r[0].toInt() and 0xFF); assertEquals(0xEF, r[1].toInt() and 0xFF)
        assertTrue((r[2].toInt() and 0x80) != 0)            // QR
        assertEquals(3, r[3].toInt() and 0x0F)              // NXDOMAIN
        assertEquals(1, r[5].toInt()); assertEquals(0, r[7].toInt())
        assertEquals(query.size, r.size)
        // Eine Antwort darf nicht wieder als Anfrage durchgehen.
        assertNull(DnsPacket.questionName(r))
    }

    @Test fun truncatedSetsTcBit() {
        val r = DnsPacket.truncated(dnsQuery("tiktok.com"))!!
        assertTrue((r[2].toInt() and 0x02) != 0)
        assertEquals(0, r[3].toInt() and 0x0F)
    }

    @Test fun wrapSwapsAddressesAndPortsWithValidChecksums() {
        val pkt = ipUdp(dnsQuery("tiktok.com"))
        val q = DnsPacket.parseQuery(pkt, pkt.size)!!
        val payload = DnsPacket.nxdomain(q.dns)!!
        val out = DnsPacket.wrap(q, payload)

        assertArrayEquals(byteArrayOf(10, 111, 222.toByte(), 2), out.copyOfRange(12, 16))
        assertArrayEquals(byteArrayOf(10, 111, 222.toByte(), 1), out.copyOfRange(16, 20))
        assertEquals(53, ((out[20].toInt() and 0xFF) shl 8) or (out[21].toInt() and 0xFF))
        assertEquals(40000, ((out[22].toInt() and 0xFF) shl 8) or (out[23].toInt() and 0xFF))

        // IP-Header samt Prüfsumme muss sich zu 0xFFFF aufsummieren.
        var sum = 0
        for (i in 0 until 20 step 2) sum += ((out[i].toInt() and 0xFF) shl 8) or (out[i + 1].toInt() and 0xFF)
        while (sum ushr 16 != 0) sum = (sum and 0xFFFF) + (sum ushr 16)
        assertEquals(0xFFFF, sum)
    }

    @Test fun rejectsCompressionPointersInQuestion() {
        val bad = dnsQuery("a.com")
        bad[12] = 0xC0.toByte()
        assertNull(DnsPacket.questionName(bad))
    }
}
