package io.mosavi.android.sdk.repo

import java.util.concurrent.Semaphore

/**
 * Database concurrency gate: keeps concurrent business-side database operations below WCDB's handle limit.
 *
 * Each WCDB Database instance can check out at most 32 handles at once (hard-coded in C++, no Java API to change it);
 * the 33rd request gets a null handle and throws WCDBException Code 18 (Exceed). The main and search databases are two
 * separate Databases with 32 slots each; this single gate caps business-side concurrency across both at 28,
 * the stricter constraint of the two, leaving the remaining slots for the DBWriteQueueManager / SearchWriteQueueManager
 * writer threads (which bypass the gate) and WCDB-internal operations such as checkpoints.
 *
 * Business-side reads inherit the caller's Dispatchers.IO (64 threads by default), which is not rate-limited,
 * so this gate is the single concurrency choke point.
 *
 * This object deliberately references no WCDB types so the gate semantics can be verified directly in JVM unit tests.
 */
object DbConcurrencyGate {

    /** Maximum number of concurrent business-side database operations. */
    const val MAX_CONCURRENT_DB_OPERATIONS = 28

    private val permits = Semaphore(MAX_CONCURRENT_DB_OPERATIONS)

    /** Per-thread bypass marker: a permit is already held (nested call) or the write queue is exempt; otherwise null. */
    private val bypass = ThreadLocal<Boolean>()

    /**
     * Exempts [block] from the gate, for use by write queue threads.
     *
     * Write queues consume tasks sequentially on a single thread, and their handle slots are already reserved in MAX_CONCURRENT_DB_OPERATIONS;
     * without the exemption, reads via safeCall inside a queued task would block the whole write queue at the gate when business reads exhaust the permits.
     * Only the DBWriteQueueManager / SearchWriteQueueManager worker threads may call this;
     * exempting business threads would break the 32-handle budget.
     */
    fun <R> exempt(block: () -> R): R {
        if (bypass.get() == true) return block()
        bypass.set(true)
        try {
            return block()
        } finally {
            bypass.remove()
        }
    }

    /**
     * Runs one database operation inside the concurrency gate so checked-out handles never reach WCDB's limit of 32.
     *
     * Reentrant: for nested calls on the same thread only the outermost acquires a permit, avoiding self-deadlock when repos call each other (safeCall within
     * safeCall). Write queue threads are exempted via exempt and are not rate-limited.
     *
     * @throws InterruptedException when the calling thread is interrupted while waiting for a permit.
     */
    fun <R> withPermit(block: () -> R): R {
        if (bypass.get() == true) return block()
        permits.acquire()
        bypass.set(true)
        try {
            return block()
        } finally {
            bypass.remove()
            permits.release()
        }
    }
}
