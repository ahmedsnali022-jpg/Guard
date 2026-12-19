package com.ahmed.guard

import org.junit.Assert.assertEquals
import org.junit.Test

class TtlTest {

    /** Header, one question (a.example.com A), one A record with the given TTL. */
    private fun response(ttl: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write(byteArrayOf(0x12, 0x34, 0x81.toByte(), 0x80.toByte(), 0, 1, 0, 1, 0, 0, 0, 0))
        for (label in listOf("a", "example", "com")) {
            out.write(label.length)
            out.write(label.toByteArray())
        }
        out.write(0)
        out.write(byteArrayOf(0, 1, 0, 1))
        out.write(byteArrayOf(0xC0.toByte(), 0x0C))
        out.write(byteArrayOf(0, 1, 0, 1))
        out.write(byteArrayOf((ttl ushr 24).toByte(), (ttl ushr 16).toByte(), (ttl ushr 8).toByte(), ttl.toByte()))
        out.write(byteArrayOf(0, 4, 1, 2, 3, 4))
        return out.toByteArray()
    }

    private fun skipName(dns: ByteArray, from: Int): Int {
        var i = from
        while (true) {
            val len = dns[i].toInt() and 0xFF
            if (len == 0) return i + 1
            if ((len and 0xC0) == 0xC0) return i + 2
            i += 1 + len
        }
    }

    private fun answerTtl(dns: ByteArray): Int {
        val afterQuestion = skipName(dns, 12) + 4
        val i = skipName(dns, afterQuestion)
        return ((dns[i + 4].toInt() and 0xFF) shl 24) or
            ((dns[i + 5].toInt() and 0xFF) shl 16) or
            ((dns[i + 6].toInt() and 0xFF) shl 8) or
            (dns[i + 7].toInt() and 0xFF)
    }

    @Test
    fun longTtlIsCapped() {
        assertEquals(300, answerTtl(DnsPacket.clampTtl(response(3600), 300)))
    }

    @Test
    fun shortTtlIsLeftAlone() {
        assertEquals(60, answerTtl(DnsPacket.clampTtl(response(60), 300)))
    }
}
