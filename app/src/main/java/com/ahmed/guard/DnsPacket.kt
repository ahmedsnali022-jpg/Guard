package com.ahmed.guard

/**
 * Minimaler IPv4/UDP/DNS-Parser. Der Filter sieht nur Pakete an seine eigene
 * DNS-Adresse, also reicht IPv4 mit UDP Port 53.
 */
object DnsPacket {

    class Query(
        val srcIp: ByteArray,
        val dstIp: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        val dns: ByteArray,
        val name: String,
        /** A, AAAA, HTTPS... whatever the app asked for. */
        val type: Int,
    )

    /** Liest eine DNS-Anfrage aus einem IP-Paket, oder null wenn es keine ist. */
    fun parseQuery(p: ByteArray, length: Int): Query? {
        if (length < 28 || length > p.size) return null
        if (((p[0].toInt() shr 4) and 0x0F) != 4) return null
        val ihl = (p[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8) return null
        if ((p[9].toInt() and 0xFF) != 17) return null          // nur UDP
        if ((u16(p, 6) and 0x3FFF) != 0) return null            // keine Fragmente
        val total = minOf(u16(p, 2), length)

        val srcPort = u16(p, ihl)
        val dstPort = u16(p, ihl + 2)
        if (dstPort != 53) return null
        val udpLen = u16(p, ihl + 4)
        if (udpLen < 8 + 12) return null

        val start = ihl + 8
        val end = minOf(total, ihl + udpLen)
        if (end - start < 12) return null
        val dns = p.copyOfRange(start, end)
        val name = questionName(dns) ?: return null
        val type = questionEnd(dns)?.let { u16(dns, it - 4) } ?: 1
        return Query(p.copyOfRange(12, 16), p.copyOfRange(16, 20), srcPort, dstPort, dns, name, type)
    }

    /**
     * One short line naming a packet we could not turn into a question, so the log
     * says what arrived instead of nothing. Never the payload, only its shape.
     */
    fun describe(p: ByteArray, length: Int): String {
        if (length < 20) return "short packet ($length bytes)"
        val version = (p[0].toInt() shr 4) and 0x0F
        if (version != 4) return "IPv$version packet"
        val ihl = (p[0].toInt() and 0x0F) * 4
        val proto = p[9].toInt() and 0xFF
        if (length < ihl + 8) return "IPv4, cut header"
        val dst = u16(p, ihl + 2)
        val name = when (proto) {
            17 -> "UDP"
            6 -> "TCP"
            58 -> "ICMPv6"
            else -> "protocol $proto"
        }
        val frag = if ((u16(p, 6) and 0x3FFF) != 0) ", fragment" else ""
        return "IPv4 $name to port $dst$frag"
    }

    /** Name der ersten Frage in Kleinbuchstaben, oder null wenn es keine gültige Anfrage ist. */
    fun questionName(dns: ByteArray): String? {
        if (dns.size < 12) return null
        if ((dns[2].toInt() and 0x80) != 0) return null   // ist schon eine Antwort
        if (u16(dns, 4) < 1) return null                  // keine Frage enthalten
        val sb = StringBuilder()
        var i = 12
        while (true) {
            if (i >= dns.size) return null
            val len = dns[i].toInt() and 0xFF
            if (len == 0) break
            if ((len and 0xC0) != 0 || i + 1 + len > dns.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            for (k in 1..len) sb.append((dns[i + k].toInt() and 0xFF).toChar())
            i += 1 + len
            if (sb.length > 255) return null
        }
        return sb.toString().lowercase()
    }

    /** The server could not be reached: the answer that says "try later" instead of silence. */
    fun servfail(query: ByteArray): ByteArray? = header(query, rcode = 2, truncated = false)

    /** Antwort "Domain existiert nicht". */
    fun nxdomain(query: ByteArray): ByteArray? = header(query, rcode = 3, truncated = false)

    /** Leere Antwort mit TC-Bit, falls die echte Antwort zu groß ist. */
    fun truncated(query: ByteArray): ByteArray? = header(query, rcode = 0, truncated = true)

    private fun header(query: ByteArray, rcode: Int, truncated: Boolean): ByteArray? {
        val end = questionEnd(query) ?: return null
        val r = query.copyOf(end)
        var flags = (query[2].toInt() and 0x79) or 0x80          // QR setzen, Opcode und RD behalten
        if (truncated) flags = flags or 0x02
        r[2] = flags.toByte()
        r[3] = (0x80 or (rcode and 0x0F)).toByte()              // RA setzen, Fehlercode
        r[4] = 0
        r[5] = 1                                                // genau eine Frage
        for (k in 6..11) r[k] = 0                               // keine Antworten, keine Zusätze
        return r
    }

    /** Index direkt hinter der ersten Frage (Name, Typ, Klasse). */
    /** The query type of the first question, or A when it cannot be read. */
    fun questionType(dns: ByteArray): Int {
        val end = questionEnd(dns) ?: return 1
        return u16(dns, end - 4)
    }

    /** The rdata of the first answer record of this type, or null. */
    fun firstRdata(dns: ByteArray, type: Int): ByteArray? {
        val start = questionEnd(dns) ?: return null
        val answers = u16(dns, 6)
        var i = start
        var n = 0
        while (n < answers) {
            while (true) {
                if (i >= dns.size) return null
                val len = dns[i].toInt() and 0xFF
                if (len == 0) { i += 1; break }
                if ((len and 0xC0) == 0xC0) { i += 2; break }
                i += 1 + len
            }
            if (i + 10 > dns.size) return null
            val rtype = u16(dns, i)
            val rdlen = u16(dns, i + 8)
            if (i + 10 + rdlen > dns.size) return null
            if (rtype == type) return dns.copyOfRange(i + 10, i + 10 + rdlen)
            i += 10 + rdlen
            n++
        }
        return null
    }

    /**
     * Answers the original question with an address that belongs to another name. Used
     * for the search engines' safe hosts: the app asked for www.google.com and gets
     * forcesafesearch.google.com's address, which is the documented way to force it.
     */
    fun rewrite(query: ByteArray, type: Int, rdata: ByteArray, ttl: Int): ByteArray? {
        val end = questionEnd(query) ?: return null
        if (rdata.isEmpty() || rdata.size > 0xFFFF) return null
        val head = query.copyOf(end)
        head[2] = ((head[2].toInt() and 0x79) or 0x80).toByte()
        head[3] = 0x80.toByte()
        head[6] = 0; head[7] = 1
        head[8] = 0; head[9] = 0; head[10] = 0; head[11] = 0
        val out = java.io.ByteArrayOutputStream()
        out.write(head)
        out.write(byteArrayOf(0xC0.toByte(), 0x0C))
        out.write(byteArrayOf(((type ushr 8) and 0xFF).toByte(), (type and 0xFF).toByte()))
        out.write(byteArrayOf(0, 1))
        out.write(byteArrayOf(((ttl ushr 24) and 0xFF).toByte(), ((ttl ushr 16) and 0xFF).toByte(), ((ttl ushr 8) and 0xFF).toByte(), (ttl and 0xFF).toByte()))
        out.write(byteArrayOf(((rdata.size ushr 8) and 0xFF).toByte(), (rdata.size and 0xFF).toByte()))
        out.write(rdata)
        return out.toByteArray()
    }

    /** A bare query for one name, used to ask the upstream for a safe host's address. */
    fun queryFor(id: ByteArray, name: String, type: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write(id)
        out.write(byteArrayOf(0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0))
        for (label in name.trimEnd('.').split('.')) {
            if (label.isEmpty() || label.length > 63) continue
            out.write(label.length)
            out.write(label.toByteArray(Charsets.US_ASCII))
        }
        out.write(0)
        out.write(byteArrayOf(((type ushr 8) and 0xFF).toByte(), (type and 0xFF).toByte(), 0, 1))
        return out.toByteArray()
    }

    /**
     * Caps every answer TTL. A name that resolved before it was on the list, or before
     * the filter took the slot, otherwise keeps working for the TTL the upstream chose,
     * which can be hours. The cap is what makes "blocked now" mean blocked now.
     */
    fun clampTtl(dns: ByteArray, maxTtl: Int): ByteArray {
        val start = questionEnd(dns) ?: return dns
        val answers = u16(dns, 6)
        if (answers == 0) return dns
        val out = dns.copyOf()
        var i = start
        var n = 0
        while (n < answers) {
            while (true) {
                if (i >= out.size) return dns
                val len = out[i].toInt() and 0xFF
                if (len == 0) { i += 1; break }
                if ((len and 0xC0) == 0xC0) { i += 2; break }
                i += 1 + len
            }
            if (i + 10 > out.size) return dns
            val ttl = ((out[i + 4].toInt() and 0xFF) shl 24) or
                ((out[i + 5].toInt() and 0xFF) shl 16) or
                ((out[i + 6].toInt() and 0xFF) shl 8) or
                (out[i + 7].toInt() and 0xFF)
            if (ttl > maxTtl) {
                out[i + 4] = ((maxTtl ushr 24) and 0xFF).toByte()
                out[i + 5] = ((maxTtl ushr 16) and 0xFF).toByte()
                out[i + 6] = ((maxTtl ushr 8) and 0xFF).toByte()
                out[i + 7] = (maxTtl and 0xFF).toByte()
            }
            val rdlen = u16(out, i + 8)
            i += 10 + rdlen
            n++
        }
        return out
    }

    /**
     * Puts a cached answer onto a new query: the transaction id and the question section
     * are taken from the query, everything else is the cached answer. Null when the two
     * questions are not the same length, which is the only case this cannot be trusted.
     */
    fun retarget(cached: ByteArray, query: ByteArray): ByteArray? {
        val qEnd = questionEnd(query) ?: return null
        val cEnd = questionEnd(cached) ?: return null
        if (qEnd != cEnd || query.size < qEnd) return null
        val out = cached.copyOf()
        out[0] = query[0]
        out[1] = query[1]
        System.arraycopy(query, 12, out, 12, qEnd - 12)
        return out
    }

    /** The smallest TTL in the answer section, or null when the answer holds no records. */
    fun minTtl(dns: ByteArray): Int? {
        val start = questionEnd(dns) ?: return null
        val answers = u16(dns, 6)
        if (answers == 0) return null
        var i = start
        var n = 0
        var best = Int.MAX_VALUE
        while (n < answers) {
            while (true) {
                if (i >= dns.size) return null
                val len = dns[i].toInt() and 0xFF
                if (len == 0) { i += 1; break }
                if ((len and 0xC0) == 0xC0) { i += 2; break }
                i += 1 + len
            }
            if (i + 10 > dns.size) return null
            val ttl = ((dns[i + 4].toInt() and 0xFF) shl 24) or
                ((dns[i + 5].toInt() and 0xFF) shl 16) or
                ((dns[i + 6].toInt() and 0xFF) shl 8) or
                (dns[i + 7].toInt() and 0xFF)
            if (ttl < best) best = ttl
            val rdlen = u16(dns, i + 8)
            i += 10 + rdlen
            n++
        }
        return if (best == Int.MAX_VALUE) null else best
    }

    /** True when the answer was cut short by the server. Those are never cached. */
    fun truncatedAnswer(dns: ByteArray): Boolean = dns.size > 2 && (dns[2].toInt() and 0x02) != 0

    private fun questionEnd(dns: ByteArray): Int? {
        if (dns.size < 12) return null
        var i = 12
        while (true) {
            if (i >= dns.size) return null
            val len = dns[i].toInt() and 0xFF
            if (len == 0) {
                i += 1
                break
            }
            if ((len and 0xC0) != 0) return null
            i += 1 + len
        }
        return if (i + 4 <= dns.size) i + 4 else null
    }

    /** Baut das IPv4/UDP-Paket, mit dem die Antwort zurück ins System geht. */
    fun wrap(q: Query, payload: ByteArray): ByteArray {
        val udpLen = 8 + payload.size
        val total = 20 + udpLen
        val p = ByteArray(total)
        p[0] = 0x45                                  // IPv4, 20 Byte Header
        put16(p, 2, total)
        put16(p, 6, 0x4000)                          // Don't Fragment
        p[8] = 64                                    // TTL
        p[9] = 17                                    // UDP
        System.arraycopy(q.dstIp, 0, p, 12, 4)       // Absender: unsere DNS-Adresse
        System.arraycopy(q.srcIp, 0, p, 16, 4)       // Empfänger: wer gefragt hat
        put16(p, 10, ipChecksum(p))

        put16(p, 20, q.dstPort)
        put16(p, 22, q.srcPort)
        put16(p, 24, udpLen)
        System.arraycopy(payload, 0, p, 28, payload.size)
        put16(p, 26, udpChecksum(p, udpLen))
        return p
    }

    private fun ipChecksum(p: ByteArray): Int {
        var sum = 0
        for (i in 0 until 20 step 2) if (i != 10) sum += u16(p, i)
        while ((sum ushr 16) != 0) sum = (sum and 0xFFFF) + (sum ushr 16)
        return sum.inv() and 0xFFFF
    }

    private fun udpChecksum(p: ByteArray, udpLen: Int): Int {
        var sum = 0L
        sum += u16(p, 12) + u16(p, 14) + u16(p, 16) + u16(p, 18)   // Pseudo-Header: Adressen
        sum += 17 + udpLen                                       // Protokoll und Länge
        val end = 20 + udpLen
        var i = 20
        while (i + 1 < end) {
            sum += u16(p, i)
            i += 2
        }
        if (i < end) sum += (p[i].toInt() and 0xFF) shl 8
        while ((sum ushr 16) != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
        val c = (sum.inv() and 0xFFFF).toInt()
        return if (c == 0) 0xFFFF else c
    }

    private fun u16(b: ByteArray, i: Int): Int =
        ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)

    private fun put16(b: ByteArray, i: Int, v: Int) {
        b[i] = (v ushr 8).toByte()
        b[i + 1] = v.toByte()
    }
}
