package io.mosavi.android.media_preview.uploader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class Mp4SyntheticBuilderTest {

    @Test
    fun `ftyp has correct size field and type`() {
        val bytes = Mp4SyntheticBuilder.ftyp()
        assertEquals(28, bytes.size)
        assertEquals(28, readInt32BE(bytes, 0))
        assertEquals("ftyp", String(bytes, 4, 4, Charsets.US_ASCII))
    }

    @Test
    fun `mdat with regular size writes 8-byte header`() {
        val payload = ByteArray(10) { it.toByte() }
        val bytes = Mp4SyntheticBuilder.mdat(payload)
        assertEquals(18, bytes.size)
        assertEquals(18, readInt32BE(bytes, 0))
        assertEquals("mdat", String(bytes, 4, 4, Charsets.US_ASCII))
        assertArrayEquals(payload, bytes.copyOfRange(8, 18))
    }

    @Test
    fun `mdat with largesize writes 16-byte header and size==1 flag`() {
        val payload = ByteArray(10) { it.toByte() }
        val bytes = Mp4SyntheticBuilder.mdat(payload, useLargesize = true)
        assertEquals(26, bytes.size)
        assertEquals(1, readInt32BE(bytes, 0))                     // size=1 marks largesize
        assertEquals("mdat", String(bytes, 4, 4, Charsets.US_ASCII))
        assertEquals(26L, readInt64BE(bytes, 8))                   // largesize = total length
        assertArrayEquals(payload, bytes.copyOfRange(16, 26))
    }

    @Test
    fun `minimalMoov contains stco with given offsets`() {
        val offsets = longArrayOf(1000L, 2000L, 3000L)
        val moov = Mp4SyntheticBuilder.minimalMoov(offsets)
        // Must be able to find the stco type + correct entry_count in the byte sequence
        val stcoIndex = indexOfAscii(moov, "stco")
        assertEquals(3, readInt32BE(moov, stcoIndex + 8))          // entry_count is after type + 4B (version+flags)
        assertEquals(1000, readInt32BE(moov, stcoIndex + 12))
        assertEquals(2000, readInt32BE(moov, stcoIndex + 16))
        assertEquals(3000, readInt32BE(moov, stcoIndex + 20))
    }

    @Test
    fun `minimalMoov with co64 encodes 8-byte offsets`() {
        val offsets = longArrayOf(5_000_000_000L)
        val moov = Mp4SyntheticBuilder.minimalMoov(offsets, useCo64 = true)
        val co64Index = indexOfAscii(moov, "co64")
        assertEquals(1, readInt32BE(moov, co64Index + 8))
        assertEquals(5_000_000_000L, readInt64BE(moov, co64Index + 12))
    }

    private fun readInt32BE(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
        ((b[off + 1].toInt() and 0xFF) shl 16) or
        ((b[off + 2].toInt() and 0xFF) shl 8) or
        (b[off + 3].toInt() and 0xFF)

    private fun readInt64BE(b: ByteArray, off: Int): Long {
        var v = 0L
        for (i in 0 until 8) v = (v shl 8) or (b[off + i].toLong() and 0xFF)
        return v
    }

    private fun indexOfAscii(b: ByteArray, s: String): Int {
        val needle = s.toByteArray(Charsets.US_ASCII)
        outer@ for (i in 0..b.size - needle.size) {
            for (j in needle.indices) if (b[i + j] != needle[j]) continue@outer
            return i   // Returns the start of the type field (size is 4 bytes before type)
        }
        error("needle not found: $s")
    }
}
