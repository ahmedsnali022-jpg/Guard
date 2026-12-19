package com.ahmed.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class RewriteTest {

    /** An answer for one A record, the way the upstream would send it. */
    private fun answerFor(name: String, ip: ByteArray): ByteArray {
        val q = DnsPacket.queryFor(byteArrayOf(0x12, 0x34), name, 1)
        val head = q.copyOf()
        head[2] = 0x81.toByte(); head[3] = 0x80.toByte()
        head[6] = 0; head[7] = 1
        val out = java.io.ByteArrayOutputStream()
        out.write(head)
        out.write(byteArrayOf(0xC0.toByte(), 0x0C))
        out.write(byteArrayOf(0, 1, 0, 1))
        out.write(byteArrayOf(0, 0, 0, 60))
        out.write(byteArrayOf(0, ip.size.toByte()))
        out.write(ip)
        return out.toByteArray()
    }

    @Test
    fun addressOfTheSafeHostAnswersTheOriginalQuestion() {
        val upstream = answerFor("forcesafesearch.google.com", byteArrayOf(216.toByte(), 239.toByte(), 38, 106))
        val rdata = DnsPacket.firstRdata(upstream, 1)
        assertNotNull(rdata)
        assertEquals(4, rdata!!.size)

        val query = DnsPacket.queryFor(byteArrayOf(0x56, 0x78), "www.google.com", 1)
        val rewritten = DnsPacket.rewrite(query, 1, rdata, 60)
        assertNotNull(rewritten)
        val r = rewritten!!
        assertEquals(0x56, r[0].toInt() and 0xFF)
        assertEquals(1, ((r[6].toInt() and 0xFF) shl 8) or (r[7].toInt() and 0xFF))
        // questionName refuses anything with QR set, so the question is walked here.
        var i = 12
        val labels = ArrayList<String>()
        while (true) {
            val len = r[i].toInt() and 0xFF
            if (len == 0) { i += 1; break }
            labels.add(String(r, i + 1, len))
            i += 1 + len
        }
        assertEquals(listOf("www", "google", "com"), labels)
        val qEnd = i + 4
        assertEquals(0xC0, r[qEnd].toInt() and 0xFF)
        // name(2) type(2) class(2) ttl(4) rdlength(2): the last TTL byte is qEnd + 9.
        assertEquals(60, r[qEnd + 9].toInt() and 0xFF)
        val rdataAt = qEnd + 12
        assertEquals(216.toByte(), r[rdataAt])
        assertEquals(106.toByte(), r[rdataAt + 3])
    }
}
