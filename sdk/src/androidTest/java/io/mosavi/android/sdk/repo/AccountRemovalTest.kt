package io.mosavi.android.sdk.repo

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.kv.KVCipherKey
import io.mosavi.android.sdk.kv.MossKV
import com.tencent.mmkv.MMKV
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/**
 * Removing an account must not need its private key. When the Keystore entry is lost, UserManager keeps the account
 * with an empty secretKey; deleting it from the account list must still remove its KV and database files.
 * Before the fix, removeDB derived the KV key from the (empty) secret, threw, and stopped before deleting any file.
 */
@RunWith(AndroidJUnit4::class)
class AccountRemovalTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefix = "accountremovaltest_${System.currentTimeMillis()}"
    private val pubkey = "${prefix}_a"
    private val otherPubkey = "${prefix}_b"
    private val secret = "3".repeat(64)

    @Before
    fun setUp() {
        MossSDK.initContext(context.applicationContext as Application)
        MMKV.initialize(context)
    }

    /** The account's KV was written with its derived key, which removeDB is never given. */
    @Test
    fun accountWithLostKeyIsRemoved() {
        MMKV.mmkvWithID(pubkey, MMKV.SINGLE_PROCESS_MODE, KVCipherKey.derive(secret, pubkey))
            .encode("draft", "hello")
        val dbFiles = listOf("$pubkey.db", "$pubkey.db-wal", "search2_$pubkey.db")
            .map { File(context.filesDir, it).apply { writeText("x") } }
        val cacheDir = File(context.filesDir, "moments_cache/$pubkey").apply { mkdirs() }
        File(cacheDir, "post").writeText("x")
        assertTrue(mmkvFiles(pubkey).any { it.exists() })

        removeAndAssertSuccess(pubkey)

        dbFiles.forEach { assertFalse("${it.name} was not deleted", it.exists()) }
        assertFalse("moments cache was not deleted", cacheDir.exists())
        mmkvFiles(pubkey).forEach { assertFalse("${it.name} was not deleted", it.exists()) }
    }

    /** The signed-in account: its open KV is cleared at once and its files go on the next initSecret. */
    @Test
    fun currentAccountIsClearedAndDeletedOnNextInit() {
        MossKV.initSecret(pubkey, secret)
        MossKV.getSecretKV().putString("draft", "hello")

        removeAndAssertSuccess(pubkey)

        assertEquals("none", MossKV.getSecretKV().getString("draft", "none"))
        MossKV.initSecret(otherPubkey, secret)
        mmkvFiles(pubkey).forEach { assertFalse("${it.name} was not deleted", it.exists()) }
    }

    private fun removeAndAssertSuccess(target: String) {
        val error = AtomicReference<Exception?>(null)
        var succeeded = false
        DB.removeDB(target, { error.set(it) }, { succeeded = true })
        assertNull("removeDB failed: ${error.get()}", error.get())
        assertTrue("removeDB did not call onSuccess", succeeded)
    }

    private fun mmkvFiles(id: String) = listOf(File(MMKV.getRootDir(), id), File(MMKV.getRootDir(), "$id.crc"))

    @After
    fun cleanup() {
        MMKV.removeStorage(pubkey)
        MMKV.removeStorage(otherPubkey)
        context.filesDir.listFiles()?.forEach {
            if (it.name.contains(prefix)) it.deleteRecursively()
        }
        File(context.filesDir, "moments_cache").listFiles()?.forEach {
            if (it.name.contains(prefix)) it.deleteRecursively()
        }
    }
}
