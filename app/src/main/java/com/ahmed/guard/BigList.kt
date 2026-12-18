package com.ahmed.guard

import android.content.Context
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * The phone-wide block list: the same table SafeWeb ships, so the DNS filter blocks
 * the same domains the browser does, for every app on the phone.
 *
 * Format: N * 8 bytes, each a 64-bit FNV-1a hash of a domain, little-endian, sorted
 * ascending as UNSIGNED values. An entry may be a bare TLD ("casino"), which covers
 * everything under it. Kotlin's Long is signed, so every comparison here is unsigned;
 * a signed one would silently miss about half the table.
 *
 * The table is copied once out of assets into app-private storage and memory-mapped,
 * so 1.88M entries cost no heap and no boot scan: a lookup hashes the host once per
 * label and binary-searches. Nothing is parsed into a Set, which is what makes a list
 * this size possible on a phone.
 */
object BigList {
    private const val TAG = "guard.biglist"
    private const val ASSET = "policy/hard-block-h64.bin"
    /** Bumped when the shipped table changes, so an update copies the new one. */
    private const val VERSION = "2026.12.15.1"

    @Volatile
    private var table: Table? = null

    /** What the status screen shows: loaded with a count, or why it is not. */
    @Volatile
    var state: String = "not loaded"
        private set

    @Volatile
    var entries: Int = 0
        private set

    fun loaded(): Boolean = table != null

    /** Copies the table out of assets once, then maps it. Safe to call from any thread. */
    fun load(ctx: Context) {
        if (table != null) return
        synchronized(this) {
            if (table != null) return
            state = "loading"
            try {
                val dir = File(ctx.filesDir, "policy/$VERSION").apply { mkdirs() }
                val file = File(dir, "hard-block.bin")
                if (!file.isFile || file.length() < 8) {
                    val tmp = File(dir, "hard-block.tmp")
                    ctx.assets.open(ASSET).use { input ->
                        tmp.outputStream().use { out -> input.copyTo(out, 1 shl 16) }
                    }
                    if (tmp.length() < 8) throw java.io.IOException("empty table")
                    if (file.exists()) file.delete()
                    if (!tmp.renameTo(file)) throw java.io.IOException("copy failed")
                }
                val t = Table(file)
                table = t
                entries = t.size
                state = "${t.size} domains"
            } catch (e: Exception) {
                Log.w(TAG, "load", e)
                state = "list not loaded: ${e.javaClass.simpleName}"
            }
        }
    }

    /** True if the host, or any parent of it, is in the shipped table. */
    fun blocked(host: String): Boolean = table?.matches(host) ?: false

    /** FNV-1a, 64-bit, over the UTF-8 bytes of the lowercased domain. */
    private fun hash(domain: String): Long {
        var h = -0x340d631b7bdddcdbL // 0xcbf29ce484222325 as a signed Long
        for (b in domain.lowercase().toByteArray(Charsets.UTF_8)) {
            h = h xor (b.toLong() and 0xffL)
            h *= 0x100000001b3L
        }
        return h
    }

    /** Long is signed; the table is sorted as unsigned, so comparisons flip the sign bit. */
    private fun less(a: Long, b: Long): Boolean = (a xor Long.MIN_VALUE) < (b xor Long.MIN_VALUE)

    private class Table(file: File) {
        private val buf: ByteBuffer = file.inputStream().channel
            .map(FileChannel.MapMode.READ_ONLY, 0, file.length())
            .order(ByteOrder.LITTLE_ENDIAN)
        val size: Int = (file.length() / 8).toInt()

        private fun has(target: Long): Boolean {
            var lo = 0
            var hi = size - 1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val v = buf.getLong(mid * 8)
                if (v == target) return true
                if (less(v, target)) lo = mid + 1 else hi = mid - 1
            }
            return false
        }

        fun matches(host: String): Boolean {
            var h = host.lowercase().trimEnd('.')
            if (h.isEmpty()) return false
            while (true) {
                if (has(hash(h))) return true
                val dot = h.indexOf('.')
                if (dot < 0) return false
                h = h.substring(dot + 1)
            }
        }
    }
}
