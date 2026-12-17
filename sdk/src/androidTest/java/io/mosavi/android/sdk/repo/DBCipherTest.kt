package io.mosavi.android.sdk.repo

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.schema.Contact
import io.mosavi.android.sdk.model.schema.DBContact
import io.mosavi.android.sdk.model.schema.SearchConversation
import com.tencent.wcdb.base.WCDBException
import com.tencent.wcdb.core.Database
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Database encryption with the derived key (#2623): debug builds are encrypted too, the derived key is the only key
 * that opens a database, and a main database created by an earlier version (raw private key, or plaintext) is refused
 * rather than reopened as plaintext, and left untouched. Only the main database is kept: an earlier version's search
 * database is rebuilt as an empty encrypted index (see DB.rebuildEmptySearchDB), which these tests do not assert.
 */
@RunWith(AndroidJUnit4::class)
class DBCipherTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefix = "dbciphertest_${System.currentTimeMillis()}"
    private val pubkey = "${prefix}_a"
    private val secret = "1".repeat(64)
    private val otherSecret = "2".repeat(64)

    private val mainFile get() = File(context.filesDir, "$pubkey.db")
    private val searchFile get() = File(context.filesDir, "search2_$pubkey.db")

    @Before
    fun setUp() {
        MossSDK.initContext(context.applicationContext as Application)
    }

    @Test
    fun debugInitEncryptsBothDatabases() {
        DB.init(true, context, pubkey, secret)

        assertTrue(DB.getDB().tableExist(Contact.TABLE_NAME))
        assertTrue(DB.getDBSearch().tableExist(SearchConversation.TABLE_NAME))
        assertFalse("main database is plaintext", DBCipherKey.hasPlaintextHeader(mainFile))
        assertFalse("search database is plaintext", DBCipherKey.hasPlaintextHeader(searchFile))
    }

    @Test
    fun onlyTheDerivedKeyOpensTheDatabase() {
        val path = mainFile.absolutePath
        Database(path).apply {
            setCipherKey(DBCipherKey.derive(secret, pubkey))
            createTable(Contact.TABLE_NAME, DBContact)
            close()
        }

        assertCannotOpen(path) { setCipherKey(DBCipherKey.derive(otherSecret, pubkey)) }
        assertCannotOpen(path) { setCipherKey(DBCipherKey.derive(secret, "${pubkey}_other")) }
        assertCannotOpen(path) { setCipherKey(secret.toByteArray(Charsets.UTF_8)) }

        Database(path).apply {
            setCipherKey(DBCipherKey.derive(secret, pubkey))
            assertTrue(tableExist(Contact.TABLE_NAME))
            close()
        }
    }

    /** Release builds of earlier versions used the raw private key as the passphrase. */
    @Test
    fun legacyRawKeyMainDatabaseIsRefusedAndKept() {
        createLegacyDatabase { setCipherKey(secret.toByteArray(Charsets.UTF_8)) }
        val before = mainFile.readBytes()

        DB.init(false, context, pubkey, secret)

        assertThrows(WCDBException::class.java) { DB.getDB().tableExist(Contact.TABLE_NAME) }
        assertTrue("legacy main database was deleted", mainFile.exists())
        assertArrayEquals("legacy main database was modified", before, mainFile.readBytes())
    }

    /** Debug builds of earlier versions did not encrypt at all. */
    @Test
    fun legacyPlaintextMainDatabaseIsRefusedAndKept() {
        createLegacyDatabase { }
        assertTrue(DBCipherKey.hasPlaintextHeader(mainFile))
        val before = mainFile.readBytes()

        DB.init(true, context, pubkey, secret)

        assertThrows(WCDBException::class.java) { DB.getDB().tableExist(Contact.TABLE_NAME) }
        assertTrue("legacy main database was deleted", mainFile.exists())
        assertArrayEquals("legacy main database was modified", before, mainFile.readBytes())
    }

    private fun createLegacyDatabase(configure: Database.() -> Unit) {
        Database(mainFile.absolutePath).apply {
            configure()
            createTable(Contact.TABLE_NAME, DBContact)
            close()
        }
    }

    private fun assertCannotOpen(path: String, configure: Database.() -> Unit) {
        val db = Database(path)
        try {
            db.configure()
            assertThrows(WCDBException::class.java) { db.tableExist(Contact.TABLE_NAME) }
        } finally {
            db.close()
        }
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
