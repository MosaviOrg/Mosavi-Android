package io.mosavi.android.sdk.repo

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DBCipherKeyTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val privateKey = "0000000000000000000000000000000000000000000000000000000000000003"
    private val pubkey = "f9308a019258c31049344f85f89d5229b531c845836f99b08601f113bce036f9"

    /**
     * Known answer shared with iOS (MossClientCore AccountDatabaseCipher.deriveKey). Computed independently with
     * Python hmac/hashlib (RFC 5869) and with CryptoKit's HKDF<SHA256>; both give this value. If it changes,
     * the two platforms no longer derive the same key and existing databases stop opening.
     */
    @Test
    fun derivedKeyMatchesCrossPlatformVector() {
        assertEquals(
            "580c0f89a22c89c8584c4afe1f8830d9ca2e1cf77400af5d9dd58ea93f4178af",
            DBCipherKey.derive(privateKey, pubkey).toHex()
        )
    }

    @Test
    fun derivationIsStableAndCaseInsensitive() {
        val key = DBCipherKey.derive(privateKey, pubkey)
        assertEquals(DBCipherKey.DERIVED_KEY_BYTES, key.size)
        assertArrayEquals(key, DBCipherKey.derive(privateKey, pubkey))
        assertArrayEquals(key, DBCipherKey.derive(privateKey.uppercase(), pubkey.uppercase()))
    }

    @Test
    fun differentPrivateKeysDeriveDifferentKeys() {
        val other = "0000000000000000000000000000000000000000000000000000000000000004"
        assertFalse(DBCipherKey.derive(privateKey, pubkey).contentEquals(DBCipherKey.derive(other, pubkey)))
    }

    @Test
    fun differentPubkeysDeriveDifferentKeys() {
        assertFalse(
            DBCipherKey.derive(privateKey, pubkey).contentEquals(DBCipherKey.derive(privateKey, pubkey.reversed()))
        )
    }

    @Test
    fun derivedKeyIsNotThePrivateKey() {
        val key = DBCipherKey.derive(privateKey, pubkey)
        assertNotEquals(privateKey, key.toHex())
        assertFalse(key.contentEquals(privateKey.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun invalidPrivateKeyIsRejected() {
        listOf("", "abc", "zz", "0x03", "０３", "00 3").forEach { invalid ->
            assertThrows("accepted '$invalid'", IllegalArgumentException::class.java) {
                DBCipherKey.derive(invalid, pubkey)
            }
        }
    }

    @Test
    fun plaintextHeaderDetection() {
        val plaintext = tmp.newFile("plain.db").apply {
            writeBytes("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII) + ByteArray(100))
        }
        val encrypted = tmp.newFile("enc.db").apply { writeBytes(ByteArray(116) { it.toByte() }) }
        val short = tmp.newFile("short.db").apply { writeBytes("SQLite".toByteArray()) }
        assertTrue(DBCipherKey.hasPlaintextHeader(plaintext))
        assertFalse(DBCipherKey.hasPlaintextHeader(encrypted))
        assertFalse(DBCipherKey.hasPlaintextHeader(short))
        assertFalse(DBCipherKey.hasPlaintextHeader(tmp.root.resolve("missing.db")))
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
