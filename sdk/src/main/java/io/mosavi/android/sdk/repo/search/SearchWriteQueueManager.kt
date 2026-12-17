package io.mosavi.android.sdk.repo.search

import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.DbConcurrencyGate
import io.mosavi.android.sdk.util.L
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Single-threaded write queue for the search database.
 *
 * When FTS tables are written one at a time, each task commits implicitly (one WAL flush each), and the massive writes of login sync would clog the queue.
 * Strict FIFO is preserved; only when there is a backlog are consecutive tasks merged into one transaction,
 * and when idle a single task runs directly, same as the old implementation.
 */
object SearchWriteQueueManager {

    // Batch cap prevents oversized transactions; however large the backlog, commit at most 200 tasks at a time
    private const val MAX_BATCH = 200

    private val queue = LinkedBlockingQueue<() -> Unit>()

    @Volatile
    private var worker: Thread? = null

    @Volatile
    private var closed = false

    fun init() {
        worker?.interrupt()
        queue.clear()
        closed = false
        worker = Thread(::loop, "search-db-writer").also { it.start() }
    }

    fun enqueueTask(task: () -> Unit) {
        if (!closed) {
            queue.offer(task)
        }
    }

    fun close() {
        closed = true
        worker?.interrupt()
        worker = null
    }

    // Write queue threads bypass the DB concurrency gate so reads inside tasks aren't blocked by business-side rate limiting
    private fun loop() = DbConcurrencyGate.exempt {
        val batch = ArrayList<() -> Unit>(MAX_BATCH)
        // Use poll with a timeout instead of take: if a task swallows the interrupt, the old thread can still notice on the next round
        // that the worker was replaced and exit, so old and new threads never consume the queue at the same time
        while (worker === Thread.currentThread()) {
            val first = try {
                queue.poll(1, TimeUnit.SECONDS)
            } catch (e: InterruptedException) {
                return@exempt
            } ?: continue
            batch.clear()
            batch.add(first)
            queue.drainTo(batch, MAX_BATCH - 1)
            runBatch(batch)
        }
    }

    private fun runBatch(batch: List<() -> Unit>) {
        if (batch.size == 1) {
            runSafe(batch[0])
            return
        }
        try {
            // WCDB transactions are thread-bound: reads and writes via DB.getDBSearch() in tasks on this thread reuse the transaction handle
            DB.getDBSearch().runTransaction {
                batch.forEach { runSafe(it) }
                true
            }
        } catch (e: Throwable) {
            // If beginning/committing the transaction itself fails (e.g. database closed), roll back and fall back to running tasks one by one as before
            L.e(e)
            batch.forEach { runSafe(it) }
        }
    }

    private fun runSafe(task: () -> Unit) {
        try {
            task.invoke()
        } catch (e: Throwable) {
            L.e(e)
        }
    }
}
