package io.mosavi.android.sdk.repo

import android.content.Context
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.kv.MossKV
import io.mosavi.android.sdk.model.schema.ChannelMember
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.model.schema.Contact
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.model.schema.ContactTag
import io.mosavi.android.sdk.model.schema.Conversation
import io.mosavi.android.sdk.model.schema.ConversationRoom
import io.mosavi.android.sdk.model.schema.ConversationRoomMetadata
import io.mosavi.android.sdk.model.schema.DBChannelMember
import io.mosavi.android.sdk.model.schema.DBChannelMetadata
import io.mosavi.android.sdk.model.schema.DBContact
import io.mosavi.android.sdk.model.schema.DBContactRelationship
import io.mosavi.android.sdk.model.schema.DBContactTag
import io.mosavi.android.sdk.model.schema.DBConversation
import io.mosavi.android.sdk.model.schema.DBConversationRoom
import io.mosavi.android.sdk.model.schema.DBConversationRoomMetadata
import io.mosavi.android.sdk.model.schema.DBDeletedEvent
import io.mosavi.android.sdk.model.schema.DBGroupApplyInfo
import io.mosavi.android.sdk.model.schema.DBGroupKey
import io.mosavi.android.sdk.model.schema.DBGroupMember
import io.mosavi.android.sdk.model.schema.DBGroupMessageExtension
import io.mosavi.android.sdk.model.schema.DBGroupMetadata
import io.mosavi.android.sdk.model.schema.DBMomentsInteraction
import io.mosavi.android.sdk.model.schema.DBSearchContact
import io.mosavi.android.sdk.model.schema.DBSearchConversation
import io.mosavi.android.sdk.model.schema.DBSearchPyContact
import io.mosavi.android.sdk.model.schema.DBServerMetadata
import io.mosavi.android.sdk.model.schema.DBTasks
import io.mosavi.android.sdk.model.schema.DBUserMetadata
import io.mosavi.android.sdk.model.schema.DeletedEvent
import io.mosavi.android.sdk.model.schema.GroupApplyInfo
import io.mosavi.android.sdk.model.schema.GroupKey
import io.mosavi.android.sdk.model.schema.GroupMember
import io.mosavi.android.sdk.model.schema.GroupMessageExtension
import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.model.schema.MomentsInteraction
import io.mosavi.android.sdk.model.schema.SearchContact
import io.mosavi.android.sdk.model.schema.SearchConversation
import io.mosavi.android.sdk.model.schema.SearchPyContact
import io.mosavi.android.sdk.model.schema.ServerMetadata
import io.mosavi.android.sdk.model.schema.Tasks
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.repo.normal.DBWriteQueueManager
import io.mosavi.android.sdk.repo.search.SearchWriteQueueManager
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.fromJson
import com.tencent.wcdb.base.WCDBException
import com.tencent.wcdb.core.Database
import com.tencent.wcdb.fts.BuiltinTokenizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

object DB {

    private const val SPAM_DB_FILE_NAME = "spam.db"

    /**
     * Upper bound for waiting on database creation. A timeout is not a failure; it just stops blocking the caller:
     * better to let one query hit "tables not created yet" than to hang the main thread forever.
     *
     * 2s rather than 5s: 5s is exactly the input dispatch ANR threshold, so waiting that long guarantees an ANR
     * and the fallback would be useless. DB.init is called by MossSDK.setKeys on the cold-start path, most likely on the main thread.
     */
    private const val OPEN_TIMEOUT_SECONDS = 2L

    /**
     * A database plus its "ready" signal. They must be swapped together, not split into two separately volatile fields:
     * if split, getDB reads the latch and then the database, and if init switches accounts between the two reads,
     * it gets "old latch (count=0, passes immediately) + new database (tables not yet created)".
     * The DBWriteQueueManager / SearchWriteQueueManager workers are running during account switches and really do hit this.
     */
    private class DbHandle(val database: Database, val ready: CountDownLatch)

    /**
     * The two databases produced by one init. Packing them into one field published at once guarantees that the main and search
     * databases from any single read belong to the same account. With two @Volatile fields, a reader could see A's main database with
     * B's search database during an account switch (messages written to A, indexed into B's search database).
     *
     * Note this only guarantees that "the pair from a single read of handles is consistent". Callers calling getDB() and
     * getDBSearch() separately may still straddle an init; closing that window requires a paired accessor,
     * and these two getters have hundreds of call sites across the repo, which is out of scope for this change.
     */
    private class DbHandles(val main: DbHandle, val search: DbHandle)

    /** null before init; getDB / getDBSearch then fall back to defaultDb. */
    @Volatile
    private var handles: DbHandles? = null

    private val tables = listOf(
        Pair(Contact.TABLE_NAME, DBContact),
        Pair(ContactRelationship.TABLE_NAME, DBContactRelationship),
        Pair(ContactTag.TABLE_NAME, DBContactTag),
        Pair(UserMetadata.TABLE_NAME, DBUserMetadata),
        Pair(Conversation.TABLE_NAME, DBConversation),
        Pair(ConversationRoom.TABLE_NAME, DBConversationRoom),
        Pair(DeletedEvent.TABLE_NAME, DBDeletedEvent),
        Pair(GroupMetadata.TABLE_NAME, DBGroupMetadata),
        Pair(GroupMember.TABLE_NAME, DBGroupMember),
        Pair(GroupKey.TABLE_NAME, DBGroupKey),
        Pair(GroupMessageExtension.TABLE_NAME, DBGroupMessageExtension),
        Pair(ServerMetadata.TABLE_NAME, DBServerMetadata),
        Pair(ConversationRoomMetadata.TABLE_NAME, DBConversationRoomMetadata),
        Pair(Tasks.TABLE_NAME, DBTasks),
        Pair(MomentsInteraction.TABLE_NAME, DBMomentsInteraction),
        Pair(GroupApplyInfo.TABLE_NAME, DBGroupApplyInfo),
        Pair(ChannelMetadata.TABLE_NAME, DBChannelMetadata),
        Pair(ChannelMember.TABLE_NAME, DBChannelMember)
    )
    private val searchTables = listOf(
        Pair(SearchConversation.TABLE_NAME, DBSearchConversation),
        Pair(SearchContact.TABLE_NAME, DBSearchContact),
        Pair(SearchPyContact.TABLE_NAME, DBSearchPyContact)
    )

    /**
     * Opens the main and search databases for [pubKey]. Table and search database creation runs on background threads and this function does not wait;
     * getDB / getDBSearch synchronize on first actual use.
     *
     * Both databases are always encrypted with a key derived from [secret] (see [DBCipherKey]); the private key itself is
     * never used as the SQLCipher passphrase. [isDebug] only turns on SQL tracing.
     *
     * Opening is fail-closed: a database the derived key cannot open (wrong key, or a file created by an earlier version
     * with the raw private key or without encryption) is never reopened as plaintext.
     * - Main database: left untouched, never deleted. Table creation fails in openAsync and every later operation on it
     *   throws WCDBException.
     * - Search database: WCDB reports it as corrupted (NOTADB), so [rebuildEmptySearchDB] deletes it and recreates an
     *   empty index encrypted with the derived key. It only holds a rebuildable index, and an old plaintext copy is
     *   better gone.
     *
     * @throws IllegalArgumentException If [secret] is empty or not valid hex. Thrown before anything is published, so no
     *         database is created for this account.
     *
     * Otherwise does not throw: Database(path) and setCipherKey only record configuration and don't open a handle (WCDB handles are
     * created lazily on first operation). The open operations that can actually fail are in openAsync, where exceptions are caught and
     * logged with L.e; they show up as "database available but tables not created", not as exceptions to the caller.
     */
    internal fun init(isDebug: Boolean, context: Context, pubKey: String, secret: String) {
        L.i("DB init start pubKey:$pubKey")
        val cipherKey = DBCipherKey.derive(secret, pubKey)
        val path = File(context.filesDir.absolutePath, "${pubKey}.db").absolutePath
        val database = Database(path)
        L.i("DB init path:${database.path} hashcode:${database.hashCode()}")
        database.setCipherKey(cipherKey)
        if (isDebug) {
            database.setFullSQLTraceEnable(true)
            var rowSql = ""
            var execTime = 0L
            database.tracePerformance { tag, path, handleId, sql, info ->
                rowSql = sql
                execTime = info.costInNanoseconds / 1000000
            }
            database.traceSQL { tag, path, handleId, sql, info ->
                if (sql == rowSql) {
                    val txt = String.format(
                        Locale.getDefault(),
                        "MossDB trace : handleId: %d execTime:[%d]ms info: %s sql: %s",
                        handleId,
                        execTime,
                        info,
                        sql
                    )
                    if (execTime > 100) {
                        L.e(txt)
                    } else if (execTime > 50) {
                        L.i(txt)
                    } else {
                        L.d(txt)
                    }
                }
            }
        }
        // globalTraceException is a global setter; repeated init on account switch overwrites rather than stacks, so no one-time guard is needed
        Database.globalTraceException { exception ->
            when (exception.code) {
                WCDBException.Code.Warning -> {
                    if (isDebug) {
                        L.w("MossDB trace warning %s", exception)
                    }
                }

                WCDBException.Code.OK -> {
                    // ignore
                }

                else -> {
                    L.e("MossDB trace error %s", exception)
                }
            }
        }
        val mainReady = CountDownLatch(1)
        val searchReady = CountDownLatch(1)
        // Database(path) only creates the object without opening a handle, which is cheap, so it can be published right after construction on the main thread
        val searchDatabase = newSearchDb(context, pubKey, cipherKey)
        handles = DbHandles(DbHandle(database, mainReady), DbHandle(searchDatabase, searchReady))
        // createTable and configureSearchDb each open a WCDB handle, and with encryption each handle
        // runs SQLCipher's PBKDF2 (measured at about 190ms of pure CPU). They are independent,
        // so they run on two parallel threads without blocking the main thread; getDB / getDBSearch synchronize via the latch on actual use.
        openAsync("moss-db-open", mainReady) {
            createTable(database)
            reportIfPlaintext(database)
        }
        openAsync("moss-search-db-open", searchReady) {
            configureSearchDb(searchDatabase, context, cipherKey)
        }
        L.i("DB init dispatched pubKey:$pubKey db:${database.hashCode()}")
    }

    /** Runs [block] on a separate thread and releases [ready] whether it succeeds or fails, so an exception can't hang waiters forever. */
    private fun openAsync(name: String, ready: CountDownLatch, block: () -> Unit) {
        Thread({
            val start = System.currentTimeMillis()
            try {
                block()
            } catch (e: Throwable) {
                L.e(e)
            } finally {
                ready.countDown()
                L.i("DB $name finish cost:${System.currentTimeMillis() - start}ms")
            }
        }, name).start()
    }

    /**
     * Waits for the database to be ready, up to OPEN_TIMEOUT_SECONDS; logs only when it actually had to wait,
     * to find out who is blocking the first frame.
     *
     * Never throws to the caller: an unbounded await would hang the calling thread (possibly the main thread) forever if the creation thread got stuck;
     * InterruptedException must not leak either: getDB / getDBSearch are public APIs,
     * and SearchWriteQueueManager.close() stops its writer thread with interrupt().
     * After a timeout the caller continues with the published database object and never falls back to defaultDb (that would write data into spam.db);
     * it falls back to defaultDb only when init has never run and the handle is null.
     */
    private fun awaitReady(ready: CountDownLatch, what: String) {
        if (ready.count == 0L) return
        val start = System.currentTimeMillis()
        val finished = try {
            ready.await(OPEN_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (e: InterruptedException) {
            // Restore the interrupt flag and let the caller decide whether to exit
            Thread.currentThread().interrupt()
            false
        }
        val cost = System.currentTimeMillis() - start
        if (!finished) {
            L.e("DB $what wait unfinished after ${cost}ms on thread:${Thread.currentThread().name}")
        } else if (cost > 0) {
            L.i("DB $what waited ${cost}ms on thread:${Thread.currentThread().name}")
        }
    }

    /** null means init never ran, so fall back to defaultDb; otherwise return the published database once the latch is released. */
    private fun DbHandle?.resolve(what: String): Database {
        val handle = this ?: run {
            L.w("DB $what before initialization, using defaultDb")
            return defaultDb
        }
        awaitReady(handle.ready, what)
        return handle.database
    }

    fun getDB(): Database = handles?.main.resolve("getDB")

    private val defaultDb: Database by lazy {
        val db = Database(
            File(
                MossSDK.getContext().filesDir.absolutePath, SPAM_DB_FILE_NAME
            ).absolutePath
        )
        L.i("DB init spamDBName:${db.hashCode()}")
        db
    }

    fun getDBSearch(): Database = handles?.search.resolve("getDBSearch")

    private fun createTable(db: Database) {
        L.i("DB init createTable start dbPath:${db.path}")
        tables.forEach { (tableName, tableBinding) ->
            db.createTable(tableName, tableBinding)
        }
        L.i("DB init createTable finish dbPath:${db.path}")
    }

    /**
     * Detection only, run after the first handle is open: reports a database file that is still plaintext SQLite.
     * WCDB always links SQLCipher on Android, so this should never trigger. It exists so that a build or configuration
     * change that silently stops encrypting shows up in the logs instead of going unnoticed.
     *
     * It does not block the database: the handle stays published and later operations can still open it. (Unpublishing
     * would make getDB fall back to defaultDb, which is no better.) The file is left in place.
     */
    private fun reportIfPlaintext(db: Database) {
        if (DBCipherKey.hasPlaintextHeader(File(db.path))) {
            val message = "DB ${db.path} is not encrypted although a cipher key is set"
            L.reportLog(message)
            throw IllegalStateException(message)
        }
    }

    /**
     * Only constructs the search database object and attaches the corruption callback, without any configuration that opens a handle;
     * the expensive part is in configureSearchDb, which init runs on a background thread.
     *
     * [cipherKey] is not used here; it is only captured in the corruption callback for reuse during recreation.
     */
    private fun newSearchDb(
        context: Context, pubKey: String, cipherKey: ByteArray
    ): Database {
        val path = File(
            context.filesDir.absolutePath, "search2_${pubKey}.db"
        ).absolutePath
        val dbSearch = Database(path)
        // After WCDB reports SQLITE_CORRUPT/NOTADB it runs integrity_check asynchronously to confirm, and calls back only if confirmed (background thread)
        dbSearch.setNotificationWhenCorrupted { corrupted ->
            rebuildEmptySearchDB(context, corrupted, cipherKey)
        }
        return dbSearch
    }

    /** Configures the search database: key, pinyin dictionary, tokenizer, FTS5 virtual tables. Shared by open and corruption recreation so both are configured identically. */
    private fun configureSearchDb(
        db: Database, context: Context, cipherKey: ByteArray
    ) {
        db.setCipherKey(cipherKey)
        configPyDic(context)
        db.addTokenizer(BuiltinTokenizer.Verbatim)
        db.addTokenizer(BuiltinTokenizer.Pinyin)
        searchTables.forEach { (tableName, tableBinding) ->
            db.createVirtualTable(tableName, tableBinding)
        }
        reportIfPlaintext(db)
    }

    private val rebuildingSearch = AtomicBoolean(false)

    /**
     * After corruption, delete the files and recreate empty tables without backfilling history (new messages are re-indexed naturally).
     * This also runs for a search database the derived key cannot open (an earlier version's raw-key or plaintext file),
     * since WCDB reports it as NOTADB.
     */
    private fun rebuildEmptySearchDB(
        context: Context, corrupted: Database, cipherKey: ByteArray
    ) {
        if (!rebuildingSearch.compareAndSet(false, true)) return
        try {
            L.e("search db corrupted, closing & recreating empty index: ${corrupted.path}")
            SearchWriteQueueManager.close()   // Stop the writer thread and release its handle
            corrupted.close()                 // Close before deleting to release all handles
            corrupted.removeFiles()           // Atomically delete db + wal/shm/journal
            configureSearchDb(corrupted, context, cipherKey)  // Recreate empty, encrypted virtual tables
            // Opening successfully counts as recovered
            L.reportLog("search db rebuilt, canOpen=${corrupted.canOpen()}")
        } catch (e: Exception) {
            L.reportLog("search db rebuilt, error= ${e.stackTraceToString()}")
        } finally {
            SearchWriteQueueManager.init()    // Restart the writer thread
            rebuildingSearch.set(false)
        }
    }

    /** Database.configPinyinDict is process-global and independent of Database instances; installing once is enough. */
    private val pyDicInstalled = AtomicBoolean(false)

    /**
     * Installs the pinyin dictionary. The flag is set only after configPinyinDict is actually called: readJsonFromAssets swallows
     * all exceptions and returns an empty string, so setting the flag on read failure would mean the dictionary is never installed
     * or retried for the whole process lifetime (account switches and corruption recreation would skip it), silently breaking pinyin search.
     *
     * Using get() instead of CAS is intentional: in rare cases the init search thread and the corruption recreation thread may both enter
     * and each install it; configPinyinDict is an idempotent global setter, and doing it twice is far better than breaking permanently.
     */
    private fun configPyDic(context: Context) {
        if (pyDicInstalled.get()) return
        val dic = readJsonFromAssets(context, "py_dic.json")
        if (dic.isEmpty()) return
        val org = dic.fromJson<List<Map<String, String>>>() ?: return
        val pyDic = mutableMapOf<String, List<String>>()
        for (i in org) {
            val k = i.keys.first()
            getWords(i.values.first()).forEach {
                pyDic[it] = listOf(k)
            }
        }
        Database.configPinyinDict(pyDic)
        pyDicInstalled.set(true)
    }

    private fun getWords(content: String): MutableList<String> {
        val cs = mutableListOf<String>()
        val codePoints = content.codePoints().toArray()
        for (codePoint in codePoints) {
            val s = String(Character.toChars(codePoint))
            cs.add(s)
        }
        return cs
    }

    private fun readJsonFromAssets(context: Context, fileName: String): String {
        val jsonString: String
        try {
            val inputStream = context.assets.open(fileName)
            val bufferedReader = BufferedReader(InputStreamReader(inputStream))
            val stringBuilder = StringBuilder()
            var line: String?
            while (bufferedReader.readLine().also { line = it } != null) {
                stringBuilder.append(line)
            }
            jsonString = stringBuilder.toString()
        } catch (e: Exception) {
            e.printStackTrace()
            return ""
        }
        return jsonString
    }

    /**
     * Deletes the account's KV, caches and database files. Needs no key, so an account whose private key is lost can
     * still be removed.
     */
    fun removeDB(
        pubkey: String, errorCb: (Exception) -> Unit, onSuccess: () -> Unit
    ) {
        try {
            L.i("DB init removeDB start key:$pubkey")
            MossKV.removeTargetSecretKv(pubkey)
            deleteAccountCacheDirs(pubkey)
            deleteDbFilesContainName("$pubkey.", errorCb, onSuccess)
            L.i("DB init removeDB finish key:$pubkey")
        } catch (e: Exception) {
            L.e(e)
            errorCb.invoke(e)
        }
    }

    /**
     * Safe to run concurrently with the moss-db-open / moss-search-db-open threads started by init:
     * it waits for the latch before closing, so it won't interrupt table creation; if creation throws, openAsync's finally
     * has already released the latch, so this won't hang. Recheck this when changing openAsync's exception handling.
     *
     * [onSuccess] is called exactly once: it is the only continuation signal of the logout flow, and missing it hangs forever.
     * The two databases are closed separately, each with its own exception handling, so the final step is always reached.
     */
    fun releaseDB(onSuccess: () -> Unit) {
        L.i("DB releaseDB start")
        DBWriteQueueManager.close()
        SearchWriteQueueManager.close()
        CoroutineScope(Dispatchers.IO).launch {
            L.i("DB handle close start ")
            // Capture the pair being closed now and use only it from here on, without rereading the field: a new account
            // may have run init while closing. Rereading midway would close the newly created database, and clearing would likewise wipe it
            // (downstream would then fall back to defaultDb and write data into spam.db).
            val closing = handles
            closing?.main?.let { awaitReady(it.ready, "releaseDB") }
            closing?.search?.let { awaitReady(it.ready, "releaseDB") }
            // Database.close is synchronous (blockade → wait for handles to return → callback → unblockade),
            // so no nested callbacks are needed. Closing separately is required: if chained, a failure closing the main database would skip the search database,
            // and the clearing right after would make that unclosed database unreachable, leaking the native handle permanently with no retry.
            closeQuietly(closing?.main?.database ?: defaultDb, "db")
            closeQuietly(closing?.search?.database ?: defaultDb, "search db")
            // Clear even if close fails: no caller ever retries releaseDB, and leaving a half-closed database
            // for getDB() to keep returning is worse than falling back to defaultDb
            if (handles === closing) handles = null
            L.i("DB releaseDB onSuccess")
            onSuccess.invoke()
        }
    }

    /**
     * Closes the database; failures are only logged, never thrown.
     *
     * Database.close declares WCDBException (it deadlock-errors when the calling thread still holds a handle that wasn't invalidated);
     * letting it propagate would kill the logout coroutine and `onSuccess` would never be called; a stuck logout is far worse than losing one handle.
     */
    private fun closeQuietly(db: Database, what: String) {
        runCatching { db.close() }
            .onSuccess { L.i("DB $what close done") }
            .onFailure { L.e(it) }
    }

    /** Deletes the account's moments caches (MomentsCache in filesDir, HttpCacheManager in externalCacheDir). */
    private fun deleteAccountCacheDirs(pubkey: String) {
        val context = MossSDK.getContext()
        File(context.filesDir, "moments_cache/$pubkey").deleteRecursively()
        context.externalCacheDir?.let { File(it, "moments_cache/$pubkey").deleteRecursively() }
    }

    fun deleteDbFilesContainName(
        keyword: String, errorCb: (Exception) -> Unit, onSuccess: () -> Unit
    ) {
        try {
            val dir = File(MossSDK.getContext().filesDir.absolutePath)
            if (!dir.exists() || !dir.isDirectory) return
            dir.listFiles()?.forEach { file ->
                // Only handle files, not directories
                if (file.isFile && file.name.contains(keyword)) {
                    file.delete()
                }
            }
            onSuccess.invoke()
        } catch (e: Exception) {
            errorCb.invoke(e)
        }

    }
}