package io.mosavi.android.sdk.nostr.data.utils

/**
 * Bech32 encoding as specified in BIP-173
 * (https://github.com/bitcoin/bips/blob/master/bip-0173.mediawiki), used for
 * NIP-19 identifiers such as `npub` and `nsec`.
 *
 * Two departures from BIP-173, both required by NIP-19:
 * - the payload is arbitrary bytes, not a SegWit witness program;
 * - the 90-character length limit is not enforced, because TLV entities such
 *   as `nprofile` and `nevent` are longer.
 *
 * Bech32m (BIP-350) is not supported.
 */
object Bech32 {
    const val CHARSET: String = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"

    enum class Encoding(val constant: Int) {
        Bech32(1),
        Bech32WithoutChecksum(0),
    }

    private const val SEPARATOR = '1'
    private const val CHECKSUM_LENGTH = 6
    private const val MAX_HRP_LENGTH = 83
    private val PRINTABLE_ASCII = 33..126
    private val GENERATOR = intArrayOf(0x3b6a57b2, 0x26508e6d, 0x1ea119fa, 0x3d4233dd, 0x2a1462b3)

    /** ASCII code to 5-bit value; -1 for characters outside [CHARSET]. */
    private val CHARSET_VALUES = IntArray(128) { -1 }.also { values ->
        CHARSET.forEachIndexed { value, char -> values[char.code] = value }
    }

    /**
     * Encodes [data] under the human-readable part [humanReadablePart], which is
     * lowercased. Throws [IllegalStateException] if the human-readable part is
     * empty, longer than 83 characters or not printable ASCII.
     */
    fun encode(humanReadablePart: String, data: ByteArray): String {
        check(humanReadablePart.length in 1..MAX_HRP_LENGTH) {
            "human-readable part must be 1 to $MAX_HRP_LENGTH characters"
        }
        check(humanReadablePart.all { it.code in PRINTABLE_ASCII }) {
            "human-readable part must be printable ASCII"
        }
        val hrp = humanReadablePart.lowercase()
        val values = regroupBits(data.map { it.toInt() and 0xff }, fromBits = 8, toBits = 5, pad = true)
        return buildString(hrp.length + 1 + values.size + CHECKSUM_LENGTH) {
            append(hrp)
            append(SEPARATOR)
            (values + checksum(hrp, values)).forEach { append(CHARSET[it]) }
        }
    }

    /**
     * Decodes [bech32] into its lowercase human-readable part and payload bytes.
     *
     * With [noChecksum] the checksum is neither expected nor verified, and every
     * data character is part of the payload. Throws [IllegalArgumentException]
     * for any malformed input.
     */
    fun decodeBytes(
        bech32: String,
        noChecksum: Boolean = false,
    ): Triple<String, ByteArray, Encoding> {
        val (hrp, values, encoding) = decodeValues(bech32, noChecksum)
        val bytes = regroupBits(values, fromBits = 5, toBits = 8, pad = false)
        return Triple(hrp, ByteArray(bytes.size) { bytes[it].toByte() }, encoding)
    }

    /**
     * Decodes [bech32] down to its 5-bit data values, checksum removed. This is
     * the full BIP-173 decoding step; [decodeBytes] adds the 5-to-8-bit
     * conversion.
     */
    internal fun decodeValues(
        bech32: String,
        noChecksum: Boolean = false,
    ): Triple<String, List<Int>, Encoding> {
        require(bech32.all { it.code in PRINTABLE_ASCII }) { "bech32 string contains an invalid character" }
        require(bech32 == bech32.lowercase() || bech32 == bech32.uppercase()) {
            "mixed case strings are not valid bech32"
        }
        val input = bech32.lowercase()
        val separatorIndex = input.lastIndexOf(SEPARATOR)
        require(separatorIndex >= 1) { "bech32 string has no human-readable part or separator" }
        val hrp = input.substring(0, separatorIndex)
        require(hrp.length <= MAX_HRP_LENGTH) { "human-readable part must be 1 to $MAX_HRP_LENGTH characters" }

        val values = input.substring(separatorIndex + 1).map { char ->
            CHARSET_VALUES[char.code].also { require(it >= 0) { "invalid data character '$char'" } }
        }
        if (noChecksum) {
            return Triple(hrp, values, Encoding.Bech32WithoutChecksum)
        }
        require(values.size >= CHECKSUM_LENGTH) { "bech32 data part is shorter than the checksum" }
        require(polymod(expandHrp(hrp) + values) == Encoding.Bech32.constant) { "invalid checksum for $bech32" }
        return Triple(hrp, values.dropLast(CHECKSUM_LENGTH), Encoding.Bech32)
    }

    /** The BIP-173 checksum polynomial over GF(32). */
    private fun polymod(values: List<Int>): Int {
        var checksum = 1
        for (value in values) {
            val top = checksum ushr 25
            checksum = ((checksum and 0x1ffffff) shl 5) xor value
            for (i in GENERATOR.indices) {
                if ((top ushr i) and 1 != 0) checksum = checksum xor GENERATOR[i]
            }
        }
        return checksum
    }

    /** High bits of each character, a zero, then low bits of each character. */
    private fun expandHrp(hrp: String): List<Int> =
        hrp.map { it.code ushr 5 } + 0 + hrp.map { it.code and 31 }

    private fun checksum(hrp: String, values: List<Int>): List<Int> {
        val mod = polymod(expandHrp(hrp) + values + List(CHECKSUM_LENGTH) { 0 }) xor Encoding.Bech32.constant
        return List(CHECKSUM_LENGTH) { i -> (mod ushr (5 * (CHECKSUM_LENGTH - 1 - i))) and 31 }
    }

    /**
     * Regroups a sequence of [fromBits]-bit values into [toBits]-bit values.
     * With [pad] the last group is zero-padded; without it, leftover bits must
     * be fewer than [fromBits] and all zero.
     */
    private fun regroupBits(values: List<Int>, fromBits: Int, toBits: Int, pad: Boolean): List<Int> {
        val maxValue = (1 shl toBits) - 1
        val output = ArrayList<Int>(values.size * fromBits / toBits + 1)
        var accumulator = 0
        var bits = 0
        for (value in values) {
            require(value ushr fromBits == 0) { "value $value does not fit in $fromBits bits" }
            accumulator = ((accumulator shl fromBits) or value) and 0xfff
            bits += fromBits
            while (bits >= toBits) {
                bits -= toBits
                output.add((accumulator ushr bits) and maxValue)
            }
        }
        if (pad) {
            if (bits > 0) output.add((accumulator shl (toBits - bits)) and maxValue)
        } else {
            require(bits < fromBits) { "excess padding in bech32 data" }
            require((accumulator shl (toBits - bits)) and maxValue == 0) { "non-zero padding in bech32 data" }
        }
        return output
    }
}
