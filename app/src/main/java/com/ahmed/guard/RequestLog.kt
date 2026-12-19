package com.ahmed.guard

/** One lookup, as shown on the "Recent requests" screen. */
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

    /** Packets the tunnel received but could not turn into a question. */
    val unparsedTotal = java.util.concurrent.atomic.AtomicLong(0)

    /** Questions whose answer threw before it could be sent. */
    val errorTotal = java.util.concurrent.atomic.AtomicLong(0)

    /**
     * A packet we could not read, kept in the same list as the lookups so it is
     * visible instead of silent. This is what tells a dropped query from a filter
     * that never saw one.
     */
    fun unparsed(what: String) {
        unparsedTotal.incrementAndGet()
        add(LogEntry(System.currentTimeMillis(), what, "-", "unparsed", null))
    }

    /** A line about the filter itself, not about a lookup. */
    fun note(what: String) {
        add(LogEntry(System.currentTimeMillis(), what, "-", "info", null))
    }

    fun failed(host: String, what: String) {
        errorTotal.incrementAndGet()
        add(LogEntry(System.currentTimeMillis(), host, "-", "error: $what", null))
    }

    /** Proof the filter is seeing the phone's lookups at all, and the last one it saw. */
    @Volatile
    var lastHost: String = ""
        private set

    @Volatile
    var lastAt: Long = 0L
        private set

    fun sawQuery(host: String, at: Long) {
        lastHost = host
        lastAt = at
    }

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
            unparsedTotal.set(0)
            errorTotal.set(0)
            version++
        }
    }
}
