package io.mosavi.android.sdk.nostr.data.utils

import fr.acinq.secp256k1.Hex
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.random.Random

class Bech32Test {

    // Valid Bech32 strings from BIP-173's "Test vectors" section.
    private val bip173Valid = listOf(
        "A12UEL5L",
        "a12uel5l",
        "an83characterlonghumanreadablepartthatcontainsthenumber1andtheexcludedcharactersbio1tt5tgs",
        "abcdef1qpzry9x8gf2tvdw0s3jn54khce6mua7lmqqqxw",
        "11qqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqqc8247j",
        "split1checkupstagehandshakeupstreamerranterredcaperred2y9e3w",
        "?1ezyfcl",
    )

    // Invalid Bech32 strings from BIP-173, with the reason it gives.
    private val bip173Invalid = listOf(
        " " + "1nwldj5", // HRP character out of range
        "\u007F" + "1axkwrx", // HRP character out of range
        "\u0080" + "1eym55h", // HRP character out of range
        // Overall max length exceeded; rejected here for its 84-character HRP.
        "an84characterslonghumanreadablepartthatcontainsthenumber1andtheexcludedcharactersbio1569pvx",
        "pzry9x0s0muk", // No separator character
        "1pzry9x0s0muk", // Empty HRP
        "x1b4n0q5v", // Invalid data character
        "li1dgmt3", // Too short checksum
        "de1lg7wt" + "ÿ", // Invalid character in checksum
        "A1G7SGD8", // Checksum calculated with uppercase form of HRP
        "10a06t8", // Empty HRP
        "1qzzfhee", // Empty HRP
    )

    @Test
    fun `accepts every valid BIP-173 test vector`() {
        for (vector in bip173Valid) {
            val (hrp, _, encoding) = Bech32.decodeValues(vector)
            assertEquals(vector, vector.substring(0, vector.lastIndexOf('1')).lowercase(), hrp)
            assertEquals(vector, Bech32.Encoding.Bech32, encoding)
        }
    }

    @Test
    fun `rejects every invalid BIP-173 test vector`() {
        for (vector in bip173Invalid) {
            assertThrows(vector, IllegalArgumentException::class.java) { Bech32.decodeValues(vector) }
            assertThrows(vector, IllegalArgumentException::class.java) { Bech32.decodeBytes(vector) }
        }
    }

    @Test
    fun `rejects a valid vector with one character changed`() {
        val vector = "abcdef1qpzry9x8gf2tvdw0s3jn54khce6mua7lmqqqxw"
        val tampered = vector.dropLast(1) + "q"
        assertThrows(IllegalArgumentException::class.java) { Bech32.decodeValues(tampered) }
    }

    @Test
    fun `rejects mixed case`() {
        assertThrows(IllegalArgumentException::class.java) { Bech32.decodeBytes("A12uEL5L") }
    }

    @Test
    fun `decodes and encodes the NIP-19 npub and nsec examples`() {
        val npub = "npub10elfcs4fr0l0r8af98jlmgdh9c8tcxjvz9qkw038js35mp4dma8qzvjptg"
        val pubkey = "7e7e9c42a91bfef19fa929e5fda1b72e0ebc1a4c1141673e2794234d86addf4e"
        val nsec = "nsec1vl029mgpspedva04g90vltkh6fvh240zqtv9k0t9af8935ke9laqsnlfe5"
        val privkey = "67dea2ed018072d675f5415ecfaed7d2597555e202d85b3d65ea4e58d2d92ffa"

        val (npubHrp, npubBytes, npubEncoding) = Bech32.decodeBytes(npub)
        assertEquals("npub", npubHrp)
        assertEquals(pubkey, Hex.encode(npubBytes))
        assertEquals(Bech32.Encoding.Bech32, npubEncoding)
        assertEquals(npub, Bech32.encode("npub", Hex.decode(pubkey)))

        val (nsecHrp, nsecBytes, _) = Bech32.decodeBytes(nsec)
        assertEquals("nsec", nsecHrp)
        assertEquals(privkey, Hex.encode(nsecBytes))
        assertEquals(nsec, Bech32.encode("nsec", Hex.decode(privkey)))
    }

    @Test
    fun `decodes upper-case input and lowercases the human-readable part`() {
        val npub = "npub10elfcs4fr0l0r8af98jlmgdh9c8tcxjvz9qkw038js35mp4dma8qzvjptg"
        val (hrp, bytes, _) = Bech32.decodeBytes(npub.uppercase())
        assertEquals("npub", hrp)
        assertArrayEquals(Bech32.decodeBytes(npub).second, bytes)
        assertEquals(npub, Bech32.encode("NPUB", bytes))
    }

    @Test
    fun `round-trips payloads of every length up to 300 bytes`() {
        val random = Random(2615)
        for (size in 0..300) {
            val data = random.nextBytes(size)
            val encoded = Bech32.encode("nevent", data)
            val (hrp, decoded, encoding) = Bech32.decodeBytes(encoded)
            assertEquals("nevent", hrp)
            assertArrayEquals("size $size", data, decoded)
            assertEquals(Bech32.Encoding.Bech32, encoding)
        }
    }

    @Test
    fun `decodes without a checksum when asked to`() {
        val npub = "npub10elfcs4fr0l0r8af98jlmgdh9c8tcxjvz9qkw038js35mp4dma8qzvjptg"
        val withoutChecksum = npub.dropLast(6)
        val (hrp, bytes, encoding) = Bech32.decodeBytes(withoutChecksum, noChecksum = true)
        assertEquals("npub", hrp)
        assertEquals("7e7e9c42a91bfef19fa929e5fda1b72e0ebc1a4c1141673e2794234d86addf4e", Hex.encode(bytes))
        assertEquals(Bech32.Encoding.Bech32WithoutChecksum, encoding)
    }

    @Test
    fun `rejects non-zero padding`() {
        // "npub1" followed by one data character whose low bits are set: 5 bits
        // cannot form a byte, and the padding is not zero.
        val values = listOf(31)
        val hrp = "npub"
        val encoded = hrp + "1" + values.joinToString("") { Bech32.CHARSET[it].toString() }
        assertThrows(IllegalArgumentException::class.java) { Bech32.decodeBytes(encoded, noChecksum = true) }
    }

    @Test
    fun `rejects an invalid human-readable part when encoding`() {
        assertThrows(IllegalStateException::class.java) { Bech32.encode("", ByteArray(1)) }
        assertThrows(IllegalStateException::class.java) { Bech32.encode("a".repeat(84), ByteArray(1)) }
        assertThrows(IllegalStateException::class.java) { Bech32.encode("np ub", ByteArray(1)) }
    }

    @Test
    fun `EncodingUtils keeps using Bech32 for npub and nsec`() {
        val pubkey = "7e7e9c42a91bfef19fa929e5fda1b72e0ebc1a4c1141673e2794234d86addf4e"
        val npub = EncodingUtils.hexToNpub(pubkey)
        assertEquals("npub10elfcs4fr0l0r8af98jlmgdh9c8tcxjvz9qkw038js35mp4dma8qzvjptg", npub)
        assertEquals(pubkey, EncodingUtils.npubToHex(npub))
        assertEquals(null, EncodingUtils.npubToHex("npub1invalid"))

        val privkey = "67dea2ed018072d675f5415ecfaed7d2597555e202d85b3d65ea4e58d2d92ffa"
        val nsec = EncodingUtils.hexToNsec(privkey)
        assertEquals("nsec1vl029mgpspedva04g90vltkh6fvh240zqtv9k0t9af8935ke9laqsnlfe5", nsec)
        assertEquals(privkey, EncodingUtils.nsecToHex(nsec))
    }
}
