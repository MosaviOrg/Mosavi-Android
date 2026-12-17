package io.mosavi.android.sdk.repo

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.schema.Contact
import io.mosavi.android.sdk.model.schema.SearchConversation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Covers the timing contract after DB.init moved database creation to a background thread:
 * when another thread fetches the database right after init returns, it must get the **new database with tables created**, not one without tables,
 * the previous account's database, or defaultDb.
 *
 * The three cases:
 * - concurrentGetters: isDebug=true; verifies "never returns the wrong database"
 * - switchingAccount: isDebug=true, switches accounts repeatedly to hit the publish window DbHandles guards against
 * - encryptedInit: isDebug=false, the release configuration
 *
 * Both databases are always encrypted with the derived key (isDebug only enables SQL tracing), so every case runs
 * SQLCipher's PBKDF2 once per handle and getters may block on the latch for a few hundred ms.
 *
 * Creates separate database files with a timestamped temporary pubkey and deletes them by prefix afterwards.
 */
@RunWith(AndroidJUnit4::class)
class DBInitConcurrencyTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefix = "dbinittest_${System.currentTimeMillis()}"
    private val pubkey = "${prefix}_a"
    private val pubkeyB = "${prefix}_b"
    private val pubkeyEnc = "${prefix}_enc"
    private val secret = "0".repeat(64)

    /** Matches DB.OPEN_TIMEOUT_SECONDS; update both together. */
    private val OPEN_TIMEOUT_MS = 2_000L

    private val expectedPath: String
        get() = File(context.filesDir, "$pubkey.db").absolutePath

    private val expectedSearchPath: String
        get() = File(context.filesDir, "search2_$pubkey.db").absolutePath

    /** releaseDB accesses defaultDb, which depends on MossSDK.context. */
    @Before
    fun setUp() {
        MossSDK.initContext(context.applicationContext as Application)
    }

    @Test
    fun concurrentGettersSeeFullyInitializedDatabases() {
        val threads = 8
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)
        val failure = AtomicReference<String?>(null)
        val maxWait = AtomicLong(0)

        repeat(threads) {
            Thread {
                try {
                    start.await()
                    val t0 = System.currentTimeMillis()
                    val db = DB.getDB()
                    val search = DB.getDBSearch()
                    maxWait.accumulateAndGet(System.currentTimeMillis() - t0) { a, b -> maxOf(a, b) }
                    assertEquals("getDB returned a different database", expectedPath, db.path)
                    assertEquals("getDBSearch returned a different database", expectedSearchPath, search.path)
                    // Finding the table proves createTable / configureSearchDb ran before the getter returned.
                    // tableExist throws WCDBException if the database cannot be opened, so canOpen need not be checked separately.
                    assertTrue("getDB returned before tables were created", db.tableExist(Contact.TABLE_NAME))
                    assertTrue(
                        "getDBSearch returned before the FTS5 virtual table was created",
                        search.tableExist(SearchConversation.TABLE_NAME)
                    )
                } catch (e: Throwable) {
                    // Without countDown a failure degrades into "concurrent fetch timed out" and hides the real cause
                    failure.compareAndSet(null, "Thread exception: ${e.stackTraceToString()}")
                } finally {
                    done.countDown()
                }
            }.start()
        }

        // Release the threads right after init returns to hit the window before the latch counts down
        DB.init(true, context, pubkey, secret)
        start.countDown()

        assertTrue("Concurrent database fetch timed out", done.await(30, TimeUnit.SECONDS))
        assertNull(failure.get())
        // Must not hit the awaitReady timeout fallback: a timeout lets callers through to an unready database, making the assertions above meaningless
        assertTrue(
            "Max wait ${maxWait.get()}ms hit the awaitReady ${OPEN_TIMEOUT_MS}ms upper bound",
            maxWait.get() < OPEN_TIMEOUT_MS
        )
    }

    /**
     * Core invariant when switching accounts: the database read by getDB / getDBSearch and the latch it waits on must come from
     * the same DbHandle. Splitting them into two independent @Volatile fields breaks here: reading the old latch (count=0,
     * passes immediately) together with the new database (tables not yet created). This case targets that window.
     *
     * It only asserts "the returned database always has its tables", not that the main and search databases belong to the same account. That would require
     * a paired accessor: handles are published atomically, so a single read always yields a matching pair, but callers
     * call getDB() and getDBSearch() separately, and an init may still happen between the two calls.
     * See the KDoc of DB.DbHandles.
     */
    @Test
    fun switchingAccountNeverExposesAnUnbuiltDatabase() {
        val expected = setOf(
            File(context.filesDir, "$pubkey.db").absolutePath,
            File(context.filesDir, "$pubkeyB.db").absolutePath
        )
        val expectedSearch = setOf(
            File(context.filesDir, "search2_$pubkey.db").absolutePath,
            File(context.filesDir, "search2_$pubkeyB.db").absolutePath
        )
        val stop = AtomicBoolean(false)
        val failure = AtomicReference<String?>(null)
        val seen = ConcurrentHashMap.newKeySet<String>()

        DB.init(true, context, pubkey, secret)
        val readers = (1..6).map {
            Thread {
                try {
                    while (!stop.get()) {
                        val db = DB.getDB()
                        val search = DB.getDBSearch()
                        // Falling back to defaultDb (spam.db) is also caught by these two checks
                        assertTrue("getDB returned an unexpected database ${db.path}", db.path in expected)
                        assertTrue(
                            "getDBSearch returned an unexpected database ${search.path}",
                            search.path in expectedSearch
                        )
                        assertTrue(
                            "getDB returned a database without tables ${db.path}",
                            db.tableExist(Contact.TABLE_NAME)
                        )
                        assertTrue(
                            "getDBSearch returned a database without the virtual table ${search.path}",
                            search.tableExist(SearchConversation.TABLE_NAME)
                        )
                        seen.add(db.path)
                    }
                } catch (e: Throwable) {
                    failure.compareAndSet(null, "Reader thread exception: ${e.stackTraceToString()}")
                }
            }.also { it.start() }
        }

        // Keep switching until the reader threads have seen both accounts instead of a fixed round count: each reader round opens 4 WCDB handles,
        // and each init spawns two background creation threads, so under load a single round can take hundreds of ms;
        // a fixed 20 rounds caused false failures where "6 readers each finished only 1 round, all on the same account".
        val deadline = System.currentTimeMillis() + 15_000
        var i = 0
        while (System.currentTimeMillis() < deadline && seen.size < 2) {
            DB.init(true, context, if (i++ % 2 == 0) pubkeyB else pubkey, secret)
            Thread.sleep(5)
        }
        stop.set(true)
        readers.forEach { it.join(10_000) }

        assertNull(failure.get())
        // Asserting only "the readers ran" is too weak: if a bug stopped init from republishing handles, readers would keep reading the same database
        // and still pass. Requiring both accounts to be observed proves the publish actually crossed the read window.
        assertEquals("After $i switches the readers only saw $seen", 2, seen.size)
    }

    /**
     * Release configuration (isDebug=false, no SQL tracing). Every WCDB handle runs SQLCipher's
     * PBKDF2, which is the cost the async change actually targets and the reason getters can block on the latch.
     */
    @Test
    fun encryptedInitPublishesBuiltDatabases() {
        val expectedEnc = File(context.filesDir, "$pubkeyEnc.db").absolutePath
        val expectedEncSearch = File(context.filesDir, "search2_$pubkeyEnc.db").absolutePath
        val threads = 8
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)
        val failure = AtomicReference<String?>(null)
        val maxWait = AtomicLong(0)

        repeat(threads) {
            Thread {
                try {
                    start.await()
                    val t0 = System.currentTimeMillis()
                    val db = DB.getDB()
                    val search = DB.getDBSearch()
                    maxWait.accumulateAndGet(System.currentTimeMillis() - t0) { a, b -> maxOf(a, b) }
                    assertEquals("getDB returned a different database", expectedEnc, db.path)
                    assertEquals("getDBSearch returned a different database", expectedEncSearch, search.path)
                    assertTrue("getDB returned before tables were created", db.tableExist(Contact.TABLE_NAME))
                    assertTrue(
                        "getDBSearch returned before the FTS5 virtual table was created",
                        search.tableExist(SearchConversation.TABLE_NAME)
                    )
                } catch (e: Throwable) {
                    failure.compareAndSet(null, "Thread exception: ${e.stackTraceToString()}")
                } finally {
                    done.countDown()
                }
            }.start()
        }

        DB.init(false, context, pubkeyEnc, secret)
        start.countDown()

        assertTrue("Concurrent database fetch timed out", done.await(30, TimeUnit.SECONDS))
        assertNull(failure.get())
        assertTrue(
            "Max wait ${maxWait.get()}ms hit the awaitReady ${OPEN_TIMEOUT_MS}ms upper bound",
            maxWait.get() < OPEN_TIMEOUT_MS
        )
        // Printed for manual checking of whether the blocking branch was hit; not asserted because it is flaky on fast devices
        println("[encryptedInit] max wait ${maxWait.get()}ms")
    }

    @After
    fun cleanup() {
        val released = CountDownLatch(1)
        DB.releaseDB { released.countDown() }
        released.await(10, TimeUnit.SECONDS)
        context.filesDir.listFiles()?.forEach {
            if (it.name.contains(prefix)) it.delete()
        }
    }
}
