package io.mosavi.android.sdk.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Covers the concurrency gate semantics of [DbConcurrencyGate].
 *
 * Why the gate exists: WCDB checks out at most 32 handles per Database concurrently,
 * beyond that it throws Code 18 (Exceed). Before the fix, read operations on the business
 * side inherited the caller's Dispatchers.IO (64 threads by default) without any limiting,
 * so peak concurrency reached 60+ and Code 18 reproduced consistently in production.
 */
class DbConcurrencyGateTest {

    private val max = DbConcurrencyGate.MAX_CONCURRENT_DB_OPERATIONS

    /** Without withPermit, peak concurrency reaches the thread pool size (64), far above WCDB's limit of 32. */
    @Test
    fun `concurrent operations never exceed gate limit`() {
        val taskCount = 300
        val inFlight = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val executed = AtomicInteger(0)
        val failure = AtomicReference<Throwable>()
        val pool = Executors.newFixedThreadPool(64)
        val done = CountDownLatch(taskCount)
        repeat(taskCount) {
            pool.submit {
                try {
                    DbConcurrencyGate.withPermit {
                        val now = inFlight.incrementAndGet()
                        peak.updateAndGet { p -> maxOf(p, now) }
                        Thread.sleep(3)
                        inFlight.decrementAndGet()
                        executed.incrementAndGet()
                    }
                } catch (t: Throwable) {
                    failure.compareAndSet(null, t)
                } finally {
                    done.countDown()
                }
            }
        }
        assertTrue("tasks did not finish within the timeout", done.await(60, TimeUnit.SECONDS))
        pool.shutdown()
        failure.get()?.let { throw AssertionError("exception thrown inside the gate", it) }
        // Assert the tasks really ran, so this case cannot pass vacuously when the gate is disabled entirely
        assertEquals("not all tasks were executed", taskCount, executed.get())
        assertTrue("peak concurrency ${peak.get()} exceeds limit $max", peak.get() <= max)
    }

    /** Reentrancy guard: repos calling each other nest safeCall inside safeCall, a non-reentrant semaphore would deadlock here. */
    @Test
    fun `nested calls on the same thread do not deadlock`() {
        val executed = AtomicInteger(0)
        val failure = AtomicReference<Throwable>()
        val pool = Executors.newFixedThreadPool(max)
        val done = CountDownLatch(max)
        repeat(max) {
            pool.submit {
                try {
                    DbConcurrencyGate.withPermit {
                        DbConcurrencyGate.withPermit {
                            Thread.sleep(2)
                            executed.incrementAndGet()
                        }
                    }
                } catch (t: Throwable) {
                    failure.compareAndSet(null, t)
                } finally {
                    done.countDown()
                }
            }
        }
        assertTrue("nested calls deadlocked", done.await(30, TimeUnit.SECONDS))
        pool.shutdown()
        failure.get()?.let { throw AssertionError("nested call threw an exception", it) }
        assertEquals("not all nested tasks were executed", max, executed.get())
    }

    /** Write queue exemption: when reads hold every permit, exempt threads must pass straight through, otherwise reads block the write queue. */
    @Test
    fun `exempt thread is not blocked when permits are exhausted`() {
        val hold = CountDownLatch(1)
        val allAcquired = CountDownLatch(max)
        val holders = Executors.newFixedThreadPool(max)
        repeat(max) {
            holders.submit {
                DbConcurrencyGate.withPermit {
                    allAcquired.countDown()
                    hold.await(30, TimeUnit.SECONDS)
                }
            }
        }
        assertTrue("failed to take up all permits", allAcquired.await(10, TimeUnit.SECONDS))
        val probes = Executors.newFixedThreadPool(2)
        try {
            // Control group: a non-exempt call must be blocked right now, proving saturation is real
            val gated = probes.submit<String> { DbConcurrencyGate.withPermit { "through" } }
            try {
                gated.get(300, TimeUnit.MILLISECONDS)
                fail("permits are exhausted, a non-exempt call must not pass")
            } catch (expected: TimeoutException) {
                // expected to be blocked
            }
            // An exempt call must pass immediately, and the nested withPermit must not acquire a permit either
            val exempt = probes.submit<String> {
                DbConcurrencyGate.exempt {
                    DbConcurrencyGate.withPermit { "ok" }
                }
            }
            assertEquals("exempt thread was blocked by the gate", "ok", exempt.get(5, TimeUnit.SECONDS))
        } finally {
            hold.countDown()
            probes.shutdown()
            holders.shutdown()
        }
    }

    /** Permits must be released in finally, otherwise failing DB operations drain the gate one by one. */
    @Test
    fun `permit is released when block throws`() {
        repeat(max * 2) {
            runCatching { DbConcurrencyGate.withPermit { throw IllegalStateException("boom") } }
        }
        val pool = Executors.newSingleThreadExecutor()
        val result = pool.submit<String> { DbConcurrencyGate.withPermit { "ok" } }
        assertEquals("permits leaked, the gate is exhausted", "ok", result.get(10, TimeUnit.SECONDS))
        pool.shutdown()
    }
}
