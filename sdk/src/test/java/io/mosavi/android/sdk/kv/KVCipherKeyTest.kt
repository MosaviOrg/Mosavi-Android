package io.mosavi.android.sdk.kv

import io.mosavi.android.sdk.repo.DBCipherKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class KVCipherKeyTest {

    private val privateKey = "0000000000000000000000000000000000000000000000000000000000000003"
    private val pubkey = "f9308a019258c31049344f85f89d5229b531c845836f99b08601f113bce036f9"

    /** Computed independently with Python hmac/hashlib (RFC 5869) and Node crypto.hkdfSync; both give this value. */
    @Test
    fun derivedKeyMatchesReferenceVector() {
        assertEquals("QUcfxfme5GN4p/O9", KVCipherKey.derive(privateKey, pubkey))
    }

    @Test
    fun derivationIsStableAndCaseInsensitive() {
        val key = KVCipherKey.derive(privateKey, pubkey)
        assertEquals(key, KVCipherKey.derive(privateKey, pubkey))
        assertEquals(key, KVCipherKey.derive(privateKey.uppercase(), pubkey.uppercase()))
    }

    /** MMKV keeps at most 16 bytes of the crypt key: the key must be exactly that long in UTF-8, so none of it is dropped. */
    @Test
    fun keyFitsMmkvLimitExactly() {
        val key = KVCipherKey.derive(privateKey, pubkey)
        assertEquals(KVCipherKey.MMKV_MAX_KEY_BYTES, key.toByteArray(Charsets.UTF_8).size)
        assertTrue(key.all { it.code in 0x21..0x7e })
    }

    @Test
    fun differsFromTheDatabaseKeyAndThePrivateKey() {
        val kvKey = Base64.getDecoder().decode(KVCipherKey.derive(privateKey, pubkey))
        val dbKey = DBCipherKey.derive(privateKey, pubkey)
        assertFalse("KV key is a prefix of the database key", dbKey.copyOf(kvKey.size).contentEquals(kvKey))
        assertNotEquals(KVCipherKey.derive(privateKey, pubkey), privateKey.take(KVCipherKey.MMKV_MAX_KEY_BYTES))
    }

    @Test
    fun differentAccountsDeriveDifferentKeys() {
        val otherPrivateKey = "0000000000000000000000000000000000000000000000000000000000000004"
        val key = KVCipherKey.derive(privateKey, pubkey)
        assertNotEquals(key, KVCipherKey.derive(otherPrivateKey, pubkey))
        assertNotEquals(key, KVCipherKey.derive(privateKey, pubkey.reversed()))
    }

    @Test
    fun invalidPrivateKeyIsRejected() {
        listOf("", "abc", "zz", "０３").forEach { invalid ->
            assertThrows("accepted '$invalid'", IllegalArgumentException::class.java) {
                KVCipherKey.derive(invalid, pubkey)
            }
        }
    }
}
