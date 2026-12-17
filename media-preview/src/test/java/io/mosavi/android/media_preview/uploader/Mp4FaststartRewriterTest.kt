package io.mosavi.android.media_preview.uploader

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class Mp4FaststartRewriterScanTest {

    @Test
    fun `scan identifies ftyp_mdat_moov layout`() {
        val ftyp = Mp4SyntheticBuilder.ftyp()
        val mdat = Mp4SyntheticBuilder.mdat(ByteArray(100))
        val moov = Mp4SyntheticBuilder.minimalMoov(longArrayOf(28L + 8L))
        val input = ftyp + mdat + moov

        val result = Mp4FaststartRewriter.scanForTest(ByteArrayInputStream(input), input.size.toLong())

        assertEquals(28L, result.ftypSize)
        assertEquals(ftyp.size.toLong(), result.mdatOffset)
        assertEquals(mdat.size.toLong(), result.mdatSize)
        assertEquals((ftyp.size + mdat.size).toLong(), result.moovOffset)
        assertEquals(moov.size.toLong(), result.moovSize)
        assertTrue(result.otherBoxes.isEmpty())
    }

    @Test
    fun `scan handles largesize mdat`() {
        val ftyp = Mp4SyntheticBuilder.ftyp()
        val mdat = Mp4SyntheticBuilder.mdat(ByteArray(100), useLargesize = true)
        val moov = Mp4SyntheticBuilder.minimalMoov(longArrayOf(0L))
        val input = ftyp + mdat + moov

        val result = Mp4FaststartRewriter.scanForTest(ByteArrayInputStream(input), input.size.toLong())

        assertEquals(mdat.size.toLong(), result.mdatSize)
        assertTrue(result.mdatUsesLargesize)
    }

    @Test
    fun `scan rejects missing moov`() {
        val input = Mp4SyntheticBuilder.ftyp() + Mp4SyntheticBuilder.mdat(ByteArray(10))
        assertThrows(Mp4ParseException::class.java) {
            Mp4FaststartRewriter.scanForTest(ByteArrayInputStream(input), input.size.toLong())
        }
    }

    @Test
    fun `scan rejects multiple mdat`() {
        val input = Mp4SyntheticBuilder.ftyp() +
                Mp4SyntheticBuilder.mdat(ByteArray(10)) +
                Mp4SyntheticBuilder.mdat(ByteArray(10)) +
                Mp4SyntheticBuilder.minimalMoov(longArrayOf(0L))
        assertThrows(Mp4MultipleMdatException::class.java) {
            Mp4FaststartRewriter.scanForTest(ByteArrayInputStream(input), input.size.toLong())
        }
    }

    @Test
    fun `scan rejects non-ftyp first box`() {
        val input = Mp4SyntheticBuilder.mdat(ByteArray(10)) +
                Mp4SyntheticBuilder.minimalMoov(longArrayOf(0L))
        assertThrows(Mp4ParseException::class.java) {
            Mp4FaststartRewriter.scanForTest(ByteArrayInputStream(input), input.size.toLong())
        }
    }

    @Test
    fun `scan records non-ftyp non-moov non-mdat boxes as other`() {
        val ftyp = Mp4SyntheticBuilder.ftyp()
        val free = Mp4SyntheticBuilder.free(payloadSize = 16)
        val mdat = Mp4SyntheticBuilder.mdat(ByteArray(10))
        val moov = Mp4SyntheticBuilder.minimalMoov(longArrayOf(0L))
        val input = ftyp + free + mdat + moov

        val result = Mp4FaststartRewriter.scanForTest(ByteArrayInputStream(input), input.size.toLong())

        assertEquals(1, result.otherBoxes.size)
        assertEquals("free", result.otherBoxes[0].type)
        assertEquals(ftyp.size.toLong(), result.otherBoxes[0].offset)
    }
}

class Mp4FaststartRewriterStcoPatchTest {

    @Test
    fun `patch stco offsets shifts single-trak entries by delta`() {
        val offsets = longArrayOf(100L, 200L, 300L)
        val moov = Mp4SyntheticBuilder.minimalMoov(offsets)
        val patched = moov.copyOf()

        val locations = Mp4FaststartRewriter.locateOffsetTablesForTest(patched)
        Mp4FaststartRewriter.applyOffsetDeltaForTest(patched, locations, delta = 50L)

        assertEquals(150L, readStcoOffset(patched, 0))
        assertEquals(250L, readStcoOffset(patched, 1))
        assertEquals(350L, readStcoOffset(patched, 2))
    }

    @Test
    fun `patch stco handles multi-trak`() {
        val trakA = longArrayOf(1000L)
        val trakB = longArrayOf(2000L, 3000L)
        val moov = Mp4SyntheticBuilder.multiTrakMoov(listOf(trakA, trakB))
        val patched = moov.copyOf()

        val locations = Mp4FaststartRewriter.locateOffsetTablesForTest(patched)
        Mp4FaststartRewriter.applyOffsetDeltaForTest(patched, locations, delta = 10L)

        assertEquals(listOf(1010L, 2010L, 3010L), readAllStcoOffsets(patched))
    }

    @Test
    fun `patch co64 shifts 64-bit entries by delta`() {
        val offsets = longArrayOf(5_000_000_000L, 6_000_000_000L)
        val moov = Mp4SyntheticBuilder.minimalMoov(offsets, useCo64 = true)
        val patched = moov.copyOf()

        val locations = Mp4FaststartRewriter.locateOffsetTablesForTest(patched)
        Mp4FaststartRewriter.applyOffsetDeltaForTest(patched, locations, delta = 1_000L)

        val co64Idx = indexOfAscii(patched, "co64")
        // co64 payload start = co64Idx + 4(type) + 4(version+flags) = co64Idx + 8
        // entries start = co64Idx + 12 (after version+flags(4) + entry_count(4))
        assertEquals(5_000_001_000L, readInt64BE(patched, co64Idx + 12))
        assertEquals(6_000_001_000L, readInt64BE(patched, co64Idx + 20))
    }

    @Test
    fun `locateOffsetTables returns empty when moov has no stco or co64`() {
        // Hand-build a moov containing only mvhd, without trak/stbl/stco
        // moov size = 8 + 8 = 16; mvhd size = 8; total 16
        val moov = byteArrayOf(
            0, 0, 0, 16, 'm'.code.toByte(), 'o'.code.toByte(), 'o'.code.toByte(), 'v'.code.toByte(),
            0, 0, 0, 8, 'm'.code.toByte(), 'v'.code.toByte(), 'h'.code.toByte(), 'd'.code.toByte(),
        )
        val locations = Mp4FaststartRewriter.locateOffsetTablesForTest(moov)
        assertEquals(0, locations.size)
    }

    private fun readStcoOffset(moov: ByteArray, index: Int): Long {
        val stcoIdx = indexOfAscii(moov, "stco")
        // stco payload: +4 version+flags, +4 entry_count, entries at +12
        val entryStart = stcoIdx + 12 + index * 4
        return (moov[entryStart].toLong() and 0xFF shl 24) or
                (moov[entryStart + 1].toLong() and 0xFF shl 16) or
                (moov[entryStart + 2].toLong() and 0xFF shl 8) or
                (moov[entryStart + 3].toLong() and 0xFF)
    }

    private fun readAllStcoOffsets(moov: ByteArray): List<Long> {
        val results = mutableListOf<Long>()
        var from = 0
        while (true) {
            val idx = indexOfAsciiFrom(moov, "stco", from)
            if (idx < 0) return results
            val entryCount = readInt32BE(moov, idx + 8)
            for (i in 0 until entryCount) {
                val off = idx + 12 + i * 4
                results.add(readInt32BE(moov, off).toLong() and 0xFFFFFFFFL)
            }
            from = idx + 4
        }
    }

    private fun indexOfAscii(b: ByteArray, s: String): Int = indexOfAsciiFrom(b, s, 0)

    private fun indexOfAsciiFrom(b: ByteArray, s: String, from: Int): Int {
        val needle = s.toByteArray(Charsets.US_ASCII)
        outer@ for (i in from..b.size - needle.size) {
            for (j in needle.indices) if (b[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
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
}

class Mp4FaststartRewriterEndToEndTest {

    @Test
    fun `rewrite rejects oversized moov`() {
        // Stuff a 33 MB free box into moov so it exceeds the 32 MB hard cap
        val fatFree = Mp4SyntheticBuilder.free(payloadSize = 33 * 1024 * 1024)
        val moovSize = 8 + fatFree.size
        val moov = ByteArray(moovSize).apply {
            this[0] = ((moovSize ushr 24) and 0xFF).toByte()
            this[1] = ((moovSize ushr 16) and 0xFF).toByte()
            this[2] = ((moovSize ushr 8) and 0xFF).toByte()
            this[3] = (moovSize and 0xFF).toByte()
            "moov".toByteArray(Charsets.US_ASCII).copyInto(this, 4)
            fatFree.copyInto(this, 8)
        }
        val input = Mp4SyntheticBuilder.ftyp() + Mp4SyntheticBuilder.mdat(ByteArray(10)) + moov

        assertThrows(Mp4ParseException::class.java) {
            Mp4FaststartRewriter.rewrite(
                { ByteArrayInputStream(input) },
                ByteArrayOutputStream(),
                input.size.toLong(),
            )
        }
    }

    @Test
    fun `rewrite single mdat stco produces ftyp moov mdat layout`() {
        val ftyp = Mp4SyntheticBuilder.ftyp()
        val mdatPayload = ByteArray(200) { it.toByte() }
        val mdat = Mp4SyntheticBuilder.mdat(mdatPayload)
        val stcoOffsets = longArrayOf(ftyp.size.toLong() + 8L, ftyp.size.toLong() + 100L)
        val moov = Mp4SyntheticBuilder.minimalMoov(stcoOffsets)
        val input = ftyp + mdat + moov

        val output = ByteArrayOutputStream()
        Mp4FaststartRewriter.rewrite(
            inputFactory = { ByteArrayInputStream(input) },
            output = output,
            inputSize = input.size.toLong(),
        )

        val result = output.toByteArray()

        // 1. Total byte count unchanged
        assertEquals(input.size, result.size)

        // 2. Layout ftyp | moov | mdat
        assertEquals(ftyp.toList(), result.slice(0 until ftyp.size).toList())
        assertEquals("moov", String(result, ftyp.size + 4, 4, Charsets.US_ASCII))
        val newMoovEnd = ftyp.size + moov.size
        assertEquals("mdat", String(result, newMoovEnd + 4, 4, Charsets.US_ASCII))

        // 3. Each stco entry += delta (delta = moovSize)
        val stcoIdx = indexOfAscii(result, "stco")
        val entry0 = readInt32BE(result, stcoIdx + 12).toLong() and 0xFFFFFFFFL
        val entry1 = readInt32BE(result, stcoIdx + 16).toLong() and 0xFFFFFFFFL
        val delta = moov.size.toLong()
        assertEquals(stcoOffsets[0] + delta, entry0)
        assertEquals(stcoOffsets[1] + delta, entry1)

        // 4. mdat payload unchanged
        val newMdatPayloadStart = newMoovEnd + 8
        assertArrayEquals(mdatPayload, result.copyOfRange(newMdatPayloadStart, newMdatPayloadStart + mdatPayload.size))
    }

    @Test
    fun `rewrite is deterministic`() {
        val input = Mp4SyntheticBuilder.ftyp() +
                Mp4SyntheticBuilder.mdat(ByteArray(100) { it.toByte() }) +
                Mp4SyntheticBuilder.minimalMoov(longArrayOf(28L + 8L))

        val out1 = ByteArrayOutputStream()
        val out2 = ByteArrayOutputStream()
        Mp4FaststartRewriter.rewrite({ ByteArrayInputStream(input) }, out1, input.size.toLong())
        Mp4FaststartRewriter.rewrite({ ByteArrayInputStream(input) }, out2, input.size.toLong())
        assertArrayEquals(out1.toByteArray(), out2.toByteArray())
    }

    @Test
    fun `rewrite preserves total byte count`() {
        val input = Mp4SyntheticBuilder.ftyp() +
                Mp4SyntheticBuilder.mdat(ByteArray(777) { (it % 256).toByte() }) +
                Mp4SyntheticBuilder.minimalMoov(longArrayOf(28L + 8L))

        val output = ByteArrayOutputStream()
        Mp4FaststartRewriter.rewrite({ ByteArrayInputStream(input) }, output, input.size.toLong())

        assertEquals(input.size, output.toByteArray().size)
    }

    // Returns the start of the type field (position of the first byte of the 4-char ASCII)
    // Convention: stcoIdx + 4 = version+flags, +8 = entry_count, entries start at +12
    private fun indexOfAscii(b: ByteArray, s: String): Int {
        val needle = s.toByteArray(Charsets.US_ASCII)
        outer@ for (i in 0..b.size - needle.size) {
            for (j in needle.indices) if (b[i + j] != needle[j]) continue@outer
            return i
        }
        error("needle not found: $s")
    }

    private fun readInt32BE(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
        ((b[off + 1].toInt() and 0xFF) shl 16) or
        ((b[off + 2].toInt() and 0xFF) shl 8) or
        (b[off + 3].toInt() and 0xFF)
}

class Mp4FaststartRewriterLargesizeCo64Test {

    @Test
    fun `rewrite preserves largesize mdat header bytes`() {
        val ftyp = Mp4SyntheticBuilder.ftyp()
        val mdat = Mp4SyntheticBuilder.mdat(ByteArray(300) { it.toByte() }, useLargesize = true)
        // largesize mdat header = 16 bytes; payload starts at offset+16
        val stcoOffsets = longArrayOf(ftyp.size.toLong() + 16L)
        val moov = Mp4SyntheticBuilder.minimalMoov(stcoOffsets)
        val input = ftyp + mdat + moov

        val output = ByteArrayOutputStream()
        Mp4FaststartRewriter.rewrite({ ByteArrayInputStream(input) }, output, input.size.toLong())
        val result = output.toByteArray()

        val newMoovEnd = ftyp.size + moov.size
        // largesize mdat header: size=1 (4B) + "mdat" (4B) + largesize (8B)
        assertEquals(1, readInt32BE(result, newMoovEnd))
        assertEquals("mdat", String(result, newMoovEnd + 4, 4, Charsets.US_ASCII))
        assertEquals(mdat.size.toLong(), readInt64BE(result, newMoovEnd + 8))
    }

    @Test
    fun `rewrite handles co64 offsets unchanged format`() {
        val ftyp = Mp4SyntheticBuilder.ftyp()
        val mdat = Mp4SyntheticBuilder.mdat(ByteArray(100))
        val co64Offsets = longArrayOf(ftyp.size.toLong() + 8L, ftyp.size.toLong() + 50L)
        val moov = Mp4SyntheticBuilder.minimalMoov(co64Offsets, useCo64 = true)
        val input = ftyp + mdat + moov

        val output = ByteArrayOutputStream()
        Mp4FaststartRewriter.rewrite({ ByteArrayInputStream(input) }, output, input.size.toLong())
        val result = output.toByteArray()

        val co64Idx = indexOfAscii(result, "co64")
        // co64Idx = type start; +4 version+flags; +8 entry_count; +12 entry[0] (8B); +20 entry[1]
        val delta = moov.size.toLong()
        assertEquals(co64Offsets[0] + delta, readInt64BE(result, co64Idx + 12))
        assertEquals(co64Offsets[1] + delta, readInt64BE(result, co64Idx + 20))
    }

    private fun indexOfAscii(b: ByteArray, s: String): Int {
        val needle = s.toByteArray(Charsets.US_ASCII)
        outer@ for (i in 0..b.size - needle.size) {
            for (j in needle.indices) if (b[i + j] != needle[j]) continue@outer
            return i
        }
        error("needle not found: $s")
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
}

class Mp4FaststartRewriterOtherBoxTest {

    @Test
    fun `rewrite preserves free box between ftyp and mdat`() {
        val ftyp = Mp4SyntheticBuilder.ftyp()
        val free = Mp4SyntheticBuilder.free(payloadSize = 16)
        val mdat = Mp4SyntheticBuilder.mdat(ByteArray(100))
        val stcoOffsets = longArrayOf(ftyp.size.toLong() + free.size.toLong() + 8L)
        val moov = Mp4SyntheticBuilder.minimalMoov(stcoOffsets)
        val input = ftyp + free + mdat + moov

        val output = ByteArrayOutputStream()
        Mp4FaststartRewriter.rewrite({ ByteArrayInputStream(input) }, output, input.size.toLong())
        val result = output.toByteArray()

        // Output order: ftyp | moov | free | mdat
        assertEquals(input.size, result.size)
        assertEquals("ftyp", String(result, 4, 4, Charsets.US_ASCII))
        assertEquals("moov", String(result, ftyp.size + 4, 4, Charsets.US_ASCII))
        val freeStart = ftyp.size + moov.size
        assertEquals("free", String(result, freeStart + 4, 4, Charsets.US_ASCII))
        val mdatStart = freeStart + free.size
        assertEquals("mdat", String(result, mdatStart + 4, 4, Charsets.US_ASCII))
    }

    @Test
    fun `rewrite preserves free box between mdat and moov`() {
        val ftyp = Mp4SyntheticBuilder.ftyp()
        val mdat = Mp4SyntheticBuilder.mdat(ByteArray(100))
        val free = Mp4SyntheticBuilder.free(payloadSize = 8)
        val stcoOffsets = longArrayOf(ftyp.size.toLong() + 8L)
        val moov = Mp4SyntheticBuilder.minimalMoov(stcoOffsets)
        val input = ftyp + mdat + free + moov

        val output = ByteArrayOutputStream()
        Mp4FaststartRewriter.rewrite({ ByteArrayInputStream(input) }, output, input.size.toLong())
        val result = output.toByteArray()

        // Output: ftyp | moov | mdat | free
        assertEquals(input.size, result.size)
        val mdatStart = ftyp.size + moov.size
        assertEquals("mdat", String(result, mdatStart + 4, 4, Charsets.US_ASCII))
        val freeStart = mdatStart + mdat.size
        assertEquals("free", String(result, freeStart + 4, 4, Charsets.US_ASCII))
    }
}

class Mp4FaststartRewriterOverflowTest {

    @Test
    fun `accepts stco when max plus delta equals UINT32_MAX exactly`() {
        val ftyp = Mp4SyntheticBuilder.ftyp()
        val mdat = Mp4SyntheticBuilder.mdat(ByteArray(1))
        // Construct: make the max offset in stco plus delta exactly = UINT32_MAX (overflow only triggers when strictly greater)
        // delta = new mdat offset - old mdat offset
        //       = (ftypSize + moovSize) - ftypSize
        //       = moovSize
        val placeholder = Mp4SyntheticBuilder.minimalMoov(longArrayOf(0L))
        val moovSize = placeholder.size.toLong()
        val maxOffset = 0xFFFF_FFFFL - moovSize   // Exactly UINT32_MAX after adding delta
        val moov = Mp4SyntheticBuilder.minimalMoov(longArrayOf(maxOffset))
        require(moov.size.toLong() == moovSize) { "moov size differs from placeholder" }
        val input = ftyp + mdat + moov

        val output = ByteArrayOutputStream()
        Mp4FaststartRewriter.rewrite({ ByteArrayInputStream(input) }, output, input.size.toLong())
        assertEquals(input.size, output.toByteArray().size)
    }

    @Test
    fun `rejects stco when max plus delta exceeds UINT32_MAX`() {
        val ftyp = Mp4SyntheticBuilder.ftyp()
        val mdat = Mp4SyntheticBuilder.mdat(ByteArray(1))
        val placeholder = Mp4SyntheticBuilder.minimalMoov(longArrayOf(0L))
        val moovSize = placeholder.size.toLong()
        val maxOffset = 0xFFFF_FFFFL - moovSize + 1L  // = UINT32_MAX + 1 after adding delta
        val moov = Mp4SyntheticBuilder.minimalMoov(longArrayOf(maxOffset))
        val input = ftyp + mdat + moov

        assertThrows(Mp4Stco32bitOverflowException::class.java) {
            Mp4FaststartRewriter.rewrite(
                { ByteArrayInputStream(input) },
                ByteArrayOutputStream(),
                input.size.toLong(),
            )
        }
    }
}

class Mp4FaststartProbeTest {

    @Test
    fun `probe detects ftyp_moov_mdat as already faststart`() {
        val input = Mp4SyntheticBuilder.ftyp() +
                Mp4SyntheticBuilder.minimalMoov(longArrayOf(0L)) +
                Mp4SyntheticBuilder.mdat(ByteArray(10))
        assertTrue(Mp4FaststartRewriter.isAlreadyFaststart(ByteArrayInputStream(input)))
    }

    @Test
    fun `probe detects ftyp_mdat_moov as not faststart`() {
        val input = Mp4SyntheticBuilder.ftyp() +
                Mp4SyntheticBuilder.mdat(ByteArray(10)) +
                Mp4SyntheticBuilder.minimalMoov(longArrayOf(0L))
        assertFalse(Mp4FaststartRewriter.isAlreadyFaststart(ByteArrayInputStream(input)))
    }

    @Test
    fun `probe rejects non-ftyp first box`() {
        val input = Mp4SyntheticBuilder.mdat(ByteArray(10))
        assertThrows(Mp4ParseException::class.java) {
            Mp4FaststartRewriter.isAlreadyFaststart(ByteArrayInputStream(input))
        }
    }

    // --- Relaxed rule: skip padding boxes between ftyp and moov ---

    @Test
    fun `probe treats ftyp_free_moov_mdat as already faststart`() {
        // Common case: the muxer inserts a small padding free box after ftyp
        val input = Mp4SyntheticBuilder.ftyp() +
                Mp4SyntheticBuilder.free(payloadSize = 24) +
                Mp4SyntheticBuilder.minimalMoov(longArrayOf(0L)) +
                Mp4SyntheticBuilder.mdat(ByteArray(10))
        assertTrue(Mp4FaststartRewriter.isAlreadyFaststart(ByteArrayInputStream(input)))
    }

    @Test
    fun `probe treats multiple leading free boxes before moov as already faststart`() {
        val input = Mp4SyntheticBuilder.ftyp() +
                Mp4SyntheticBuilder.free(payloadSize = 16) +
                Mp4SyntheticBuilder.free(payloadSize = 32) +
                Mp4SyntheticBuilder.minimalMoov(longArrayOf(0L)) +
                Mp4SyntheticBuilder.mdat(ByteArray(10))
        assertTrue(Mp4FaststartRewriter.isAlreadyFaststart(ByteArrayInputStream(input)))
    }

    @Test
    fun `probe treats ftyp_free_mdat_moov as not faststart`() {
        // A free box before mdat doesn't change the fact that "moov comes after mdat"
        val input = Mp4SyntheticBuilder.ftyp() +
                Mp4SyntheticBuilder.free(payloadSize = 16) +
                Mp4SyntheticBuilder.mdat(ByteArray(10)) +
                Mp4SyntheticBuilder.minimalMoov(longArrayOf(0L))
        assertFalse(Mp4FaststartRewriter.isAlreadyFaststart(ByteArrayInputStream(input)))
    }

    @Test
    fun `probe treats ftyp_mdat_free_moov as not faststart`() {
        // mdat before moov is not faststart, even with a free box in between
        val input = Mp4SyntheticBuilder.ftyp() +
                Mp4SyntheticBuilder.mdat(ByteArray(10)) +
                Mp4SyntheticBuilder.free(payloadSize = 16) +
                Mp4SyntheticBuilder.minimalMoov(longArrayOf(0L))
        assertFalse(Mp4FaststartRewriter.isAlreadyFaststart(ByteArrayInputStream(input)))
    }

    @Test
    fun `probe throws when input has neither moov nor mdat after ftyp`() {
        val input = Mp4SyntheticBuilder.ftyp() +
                Mp4SyntheticBuilder.free(payloadSize = 16)
        assertThrows(Mp4ParseException::class.java) {
            Mp4FaststartRewriter.isAlreadyFaststart(ByteArrayInputStream(input))
        }
    }
}
