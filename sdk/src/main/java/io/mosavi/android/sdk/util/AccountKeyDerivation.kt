package io.mosavi.android.sdk.util

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Derives per-account storage keys from the account private key, so the private key itself is never used as a
 * storage key:
 *
 * `HKDF-SHA256(ikm = hex-decoded private key, salt = label, info = label + "|" + lowercase(pubkey), L = length)`
 *
 * Each use has its own label (domain separation), so keys for different stores are independent of each other.
 * Changing a label makes data encrypted under it unreadable.
 */
internal object AccountKeyDerivation {

    private const val HMAC_ALGORITHM = "HmacSHA256"
    private const val HASH_BYTES = 32

    /**
     * @param privateKeyHex Account private key as hex (either case).
     * @param pubKey Account public key; binds the derived key to this account.
     * @param label Domain separation label for this use.
     * @param length Output length in bytes.
     * @throws IllegalArgumentException If the private key is empty or not valid hex.
     */
    fun derive(privateKeyHex: String, pubKey: String, label: String, length: Int): ByteArray {
        val keyMaterial = decodeHex(privateKeyHex)
            ?: throw IllegalArgumentException("Account private key is empty or not valid hex")
        try {
            return hkdfSha256(
                ikm = keyMaterial,
                salt = label.toByteArray(Charsets.UTF_8),
                info = "$label|${pubKey.lowercase()}".toByteArray(Charsets.UTF_8),
                length = length
            )
        } finally {
            keyMaterial.fill(0)
        }
    }

    /** RFC 5869 HKDF with HMAC-SHA256. */
    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        require(length in 1..255 * HASH_BYTES) { "Invalid HKDF output length: $length" }
        val prk = Mac.getInstance(HMAC_ALGORITHM).run {
            init(SecretKeySpec(salt, HMAC_ALGORITHM))
            doFinal(ikm)
        }
        try {
            val mac = Mac.getInstance(HMAC_ALGORITHM).apply { init(SecretKeySpec(prk, HMAC_ALGORITHM)) }
            val output = ByteArray(length)
            var previous = ByteArray(0)
            var offset = 0
            var counter = 1
            while (offset < length) {
                mac.update(previous)
                mac.update(info)
                mac.update(counter.toByte())
                previous = mac.doFinal()
                val n = minOf(previous.size, length - offset)
                System.arraycopy(previous, 0, output, offset, n)
                offset += n
                counter++
            }
            previous.fill(0)
            return output
        } finally {
            prk.fill(0)
        }
    }

    /** Strict hex decoding: null for empty input, odd length or any non-hex character. */
    private fun decodeHex(hex: String): ByteArray? {
        if (hex.isEmpty() || hex.length % 2 != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val high = nibble(hex[i * 2])
            val low = nibble(hex[i * 2 + 1])
            if (high < 0 || low < 0) {
                out.fill(0)
                return null
            }
            out[i] = ((high shl 4) or low).toByte()
        }
        return out
    }

    /** ASCII hex only, like the iOS decoder (Character.digit would also accept e.g. fullwidth digits). */
    private fun nibble(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }
}
