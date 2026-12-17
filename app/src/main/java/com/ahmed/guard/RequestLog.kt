package com.ahmed.guard

/** One blocked request, as shown on the "Recent requests" screen. */
data class LogEntry(
    val time: Long,
    val host: String,
    val app: String,
    val layer: String,
    val pattern: String?,
)

/**
 * Ring buffer of the last blocked requests, newest first. Memory only: it is a
 * debugging view, not a history the user keeps.
 */
object RequestLog {
    private const val CAP = 500

    private val entries = ArrayDeque<LogEntry>()

    @Volatile
    var version: Int = 0
        private set

    val blockedTotal = java.util.concurrent.atomic.AtomicLong(0)
    val allowedTotal = java.util.concurrent.atomic.AtomicLong(0)

    fun add(entry: LogEntry) {
        synchronized(entries) {
            entries.addFirst(entry)
            while (entries.size > CAP) entries.removeLast()
            version++
        }
    }

    fun snapshot(): List<LogEntry> = synchronized(entries) { entries.toList() }

    fun clear() {
        synchronized(entries) {
            entries.clear()
            blockedTotal.set(0)
            allowedTotal.set(0)
            version++
        }
    }
}
