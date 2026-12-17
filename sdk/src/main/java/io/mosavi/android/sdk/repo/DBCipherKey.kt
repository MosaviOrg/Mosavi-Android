package io.mosavi.android.sdk.repo

import io.mosavi.android.sdk.util.AccountKeyDerivation
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/**
 * Database key derivation for the account databases (main and search).
 *
 * Must stay byte-for-byte identical to `AccountDatabaseCipher.deriveKey(privateKey:pubkey:)` in
 * MossClientCore (`Sources/MossClientDB`), so both platforms derive the same key from the same account:
 *
 * `HKDF-SHA256(ikm = hex-decoded private key, salt = "moss-db-v1", info = "moss-db-v1|" + lowercase(pubkey), L = 32)`
 *
 * The private key itself is never handed to SQLCipher.
 */
internal object DBCipherKey {

    /** Domain separation label. Changing it makes every existing encrypted database unreadable. */
    const val KEY_DERIVATION_LABEL = "moss-db-v1"

    /** Length of the derived key, in bytes. */
    const val DERIVED_KEY_BYTES = 32

    /** First 16 bytes of every plaintext SQLite database file. */
    private val PLAINTEXT_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    /**
     * Derives the database key for an account.
     *
     * @param privateKeyHex Account private key as hex (either case).
     * @param pubKey Account public key; binds the derived key to this account.
     * @return A new [DERIVED_KEY_BYTES]-byte key.
     * @throws IllegalArgumentException If the private key is empty or not valid hex.
     */
    fun derive(privateKeyHex: String, pubKey: String): ByteArray =
        AccountKeyDerivation.derive(privateKeyHex, pubKey, KEY_DERIVATION_LABEL, DERIVED_KEY_BYTES)

    /**
     * Whether [file] starts with the plaintext SQLite header. False for a missing or short file.
     * An encrypted SQLCipher database never starts with this header.
     */
    fun hasPlaintextHeader(file: File): Boolean {
        if (!file.isFile) return false
        val header = ByteArray(PLAINTEXT_HEADER.size)
        val read = try {
            FileInputStream(file).use { input ->
                var total = 0
                while (total < header.size) {
                    val n = input.read(header, total, header.size - total)
                    if (n < 0) break
                    total += n
                }
                total
            }
        } catch (e: IOException) {
            return false
        }
        return read == header.size && header.contentEquals(PLAINTEXT_HEADER)
    }
}
