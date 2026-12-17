package io.mosavi.android.media_preview.uploader

import java.io.InputStream
import java.io.OutputStream

internal object Mp4FaststartRewriter {

    /**
     * Determines whether the input stream is already in faststart layout.
     *
     * Rule: the first top-level box must be `ftyp`; then top-level boxes are scanned in order,
     * - `moov` encountered first -> `true` (already faststart, even with `free` / `skip` / unknown boxes in between)
     * - `mdat` encountered first -> `false` (needs rewrite)
     *
     * Why the rule is relaxed: common muxers insert a small `free` padding box after `ftyp`
     * (`ftyp | free | moov | mdat`), which still satisfies the faststart semantics of "the player can start playing without downloading the whole file",
     * so it shouldn't be misjudged as non-faststart and trigger an unnecessary rewrite
     * (rewrite changes the bytes and loses the server-side dedup hit).
     *
     * O(1) memory: only reuses an 8 KB IO buffer no matter how many bytes are skipped. Time is O(bytes before the first moov/mdat);
     * normal files take a few microseconds; a pathological `ftyp | huge free | moov | mdat` grows linearly with the free size,
     * but is still faster than the rewrite path (one less write-back).
     *
     * @throws Mp4ParseException If the first box isn't ftyp, the container is truncated, or the end of file is reached without seeing moov or mdat
     * @throws java.io.IOException If the underlying IO fails
     */
    fun isAlreadyFaststart(inputStream: InputStream): Boolean {
        val first = readBoxHeader(inputStream, 0L)
        if (first.type != "ftyp") {
            throw Mp4ParseException("first box is not ftyp: ${first.type}")
        }
        var cursor = first.size
        val ftypBody = first.size - first.headerSize
        if (skipFully(inputStream, ftypBody) != ftypBody) {
            throw Mp4ParseException("unexpected EOF after ftyp")
        }

        while (true) {
            val next = readBoxHeader(inputStream, cursor)
            when (next.type) {
                "moov" -> return true
                "mdat" -> return false
                // Skip other top-level boxes (free / skip / mfra / uuid, etc.) and keep scanning
            }
            val body = next.size - next.headerSize
            if (skipFully(inputStream, body) != body) {
                throw Mp4ParseException("unexpected EOF while scanning top-level boxes for moov/mdat")
            }
            cursor += next.size
        }
    }

    /**
     * Moves moov to the front of the file to produce a faststart ISO BMFF video.
     *
     * The output byte count is exactly equal to the input. Repeated calls with the same input produce identical byte sequences.
     *
     * The implementation reads the input sequentially twice:
     *   1. Scan: reads each top-level box header + the full moov payload (usually < moov size in total, ~hundreds of KB)
     *   2. Rewrite: streams bytes in output order
     *
     * @throws Mp4ParseException If container parsing fails, moov exceeds [MAX_MOOV_SIZE], or the layout is invalid
     * @throws Mp4MultipleMdatException If multiple mdat boxes are detected (unsupported in this version; triggers the upstream fallback)
     * @throws Mp4Stco32bitOverflowException If an stco entry exceeds UINT32_MAX after moving moov (this version doesn't upgrade to co64; triggers the upstream fallback)
     * @throws java.io.IOException If underlying read/write IO fails
     */
    fun rewrite(
        inputFactory: () -> InputStream,
        output: OutputStream,
        inputSize: Long,
    ) {
        // Phase 1: Scan
        val scan = inputFactory().use { scan(it, inputSize) }

        if (scan.moovSize > MAX_MOOV_SIZE) {
            throw Mp4ParseException("moov too large: ${scan.moovSize} > $MAX_MOOV_SIZE")
        }

        // Phase 1.5: read the full moov into memory
        val moovBytes = inputFactory().use { input ->
            val skipped = skipFully(input, scan.moovOffset)
            if (skipped != scan.moovOffset) {
                throw Mp4ParseException("cannot seek to moov at ${scan.moovOffset}")
            }
            val buf = ByteArray(scan.moovSize.toInt())
            readFully(input, buf, 0, buf.size)
            buf
        }

        // Phase 2: compute the delta and patch the stco / co64 entries in moov
        val locations = locateOffsetTables(moovBytes)
        val newMdatOffset = computeNewMdatOffset(scan)
        val delta = newMdatOffset - scan.mdatOffset

        // Upfront guard for 4GB stco overflow (co64 has no 32-bit limit, skipped)
        validateStcoDoesNotOverflow(moovBytes, locations, delta)

        applyOffsetDelta(moovBytes, locations, delta)

        // Phase 3: write the output
        inputFactory().use { input ->
            writeOutput(input, output, scan, moovBytes)
        }
    }

    private const val MAX_MOOV_SIZE = 32L * 1024 * 1024

    /**
     * Output layout rule: `ftyp | moov | other non-ftyp non-moov boxes (in input order)`
     *
     * New absolute offset of mdat = ftypSize + moovSize + the sum of sizes of all non-ftyp, non-moov boxes originally located before mdat
     */
    private fun computeNewMdatOffset(scan: ScanResult): Long {
        var pos = scan.ftypSize + scan.moovSize
        for (other in scan.otherBoxes) {
            if (other.offset < scan.mdatOffset) pos += other.size
        }
        return pos
    }

    private fun validateStcoDoesNotOverflow(
        moov: ByteArray,
        locations: List<OffsetTableLocation>,
        delta: Long,
    ) {
        for (loc in locations) {
            if (loc.type != OffsetTableType.STCO) continue
            for (i in 0 until loc.entryCount) {
                val off = loc.entryStart + i * 4
                val old = readInt32BE(moov, off).toLong() and 0xFFFFFFFFL
                val shifted = old + delta
                if (shifted > 0xFFFFFFFFL) {
                    throw Mp4Stco32bitOverflowException(maxShiftedOffset = shifted, delta = delta)
                }
            }
        }
    }

    private fun writeOutput(
        input: InputStream,
        output: OutputStream,
        scan: ScanResult,
        moovBytes: ByteArray,
    ) {
        // 1. Stream-copy the ftyp bytes as-is
        copyFully(input, output, scan.ftypSize)

        // 2. Write the patched moov
        output.write(moovBytes)

        // 3. Stream-copy the remaining boxes one by one in input order (skipping moov at its original position)
        var cursor = scan.ftypSize
        val ordered = orderedPostFtypBoxes(scan)
        for (entry in ordered) {
            if (entry.offset < cursor) throw Mp4ParseException("unexpected backward cursor")
            if (entry.offset > cursor) {
                val skip = entry.offset - cursor
                val skipped = skipFully(input, skip)
                if (skipped != skip) throw Mp4ParseException("skip gap failed: expected=$skip actual=$skipped")
                cursor += skip
            }
            when (entry.type) {
                "moov" -> {
                    val skipped = skipFully(input, entry.size)
                    if (skipped != entry.size) throw Mp4ParseException("skip moov failed")
                }
                else -> copyFully(input, output, entry.size)
            }
            cursor += entry.size
        }
    }

    private fun orderedPostFtypBoxes(scan: ScanResult): List<BoxEntry> {
        val list = mutableListOf<BoxEntry>()
        list += BoxEntry("moov", scan.moovOffset, scan.moovSize)
        list += BoxEntry("mdat", scan.mdatOffset, scan.mdatSize)
        scan.otherBoxes.forEach { list += BoxEntry(it.type, it.offset, it.size) }
        list.sortBy { it.offset }
        return list
    }

    private data class BoxEntry(val type: String, val offset: Long, val size: Long)

    private fun copyFully(input: InputStream, output: OutputStream, bytes: Long) {
        var remaining = bytes
        val buf = ByteArray(8192)
        while (remaining > 0) {
            val toRead = minOf(remaining, buf.size.toLong()).toInt()
            val n = input.read(buf, 0, toRead)
            if (n < 0) throw Mp4ParseException("unexpected EOF while copying, still need $remaining bytes")
            output.write(buf, 0, n)
            remaining -= n
        }
    }

    // --- Package-visible, for tests ---
    internal data class ScanResult(
        val ftypSize: Long,
        val moovOffset: Long,
        val moovSize: Long,
        val mdatOffset: Long,
        val mdatSize: Long,
        val mdatUsesLargesize: Boolean,
        val otherBoxes: List<OtherBox>,
    )

    internal data class OtherBox(
        val type: String,
        val offset: Long,
        val size: Long,
    )

    internal fun scanForTest(input: InputStream, totalSize: Long): ScanResult = scan(input, totalSize)

    private fun scan(input: InputStream, totalSize: Long): ScanResult {
        var offset = 0L
        var ftypSize = -1L
        var moovOffset = -1L
        var moovSize = -1L
        var mdatOffset = -1L
        var mdatSize = -1L
        var mdatUsesLargesize = false
        val others = mutableListOf<OtherBox>()
        var mdatCount = 0
        var isFirst = true

        while (offset < totalSize) {
            val header = readBoxHeader(input, offset)
            val boxEnd = offset + header.size
            if (header.size <= 0 || boxEnd > totalSize) {
                throw Mp4ParseException("invalid box size=${header.size} at offset=$offset totalSize=$totalSize")
            }

            if (isFirst) {
                if (header.type != "ftyp") {
                    throw Mp4ParseException("first box must be ftyp, got ${header.type}")
                }
                ftypSize = header.size
                isFirst = false
            } else when (header.type) {
                "moov" -> {
                    if (moovOffset >= 0) throw Mp4ParseException("multiple moov boxes")
                    moovOffset = offset
                    moovSize = header.size
                }
                "mdat" -> {
                    mdatCount++
                    if (mdatCount > 1) throw Mp4MultipleMdatException(mdatCount)
                    mdatOffset = offset
                    mdatSize = header.size
                    mdatUsesLargesize = header.usesLargesize
                }
                else -> others.add(OtherBox(type = header.type, offset = offset, size = header.size))
            }

            val bodyBytes = header.size - header.headerSize
            val skipped = skipFully(input, bodyBytes)
            if (skipped != bodyBytes) {
                throw Mp4ParseException("unexpected EOF while skipping ${header.type} at offset=$offset")
            }
            offset = boxEnd
        }

        if (ftypSize < 0) throw Mp4ParseException("missing ftyp")
        if (moovOffset < 0) throw Mp4ParseException("missing moov")
        if (mdatOffset < 0) throw Mp4ParseException("missing mdat")

        return ScanResult(
            ftypSize = ftypSize,
            moovOffset = moovOffset,
            moovSize = moovSize,
            mdatOffset = mdatOffset,
            mdatSize = mdatSize,
            mdatUsesLargesize = mdatUsesLargesize,
            otherBoxes = others.toList(),
        )
    }

    private data class BoxHeader(
        val type: String,
        val size: Long,
        val headerSize: Int,
        val usesLargesize: Boolean,
    )

    private fun readBoxHeader(input: InputStream, absoluteOffset: Long): BoxHeader {
        val head = ByteArray(8)
        readFully(input, head, 0, 8)
        val size32 = readInt32BE(head, 0).toLong() and 0xFFFFFFFFL
        val type = String(head, 4, 4, Charsets.US_ASCII)
        return when (size32) {
            1L -> {
                val ext = ByteArray(8)
                readFully(input, ext, 0, 8)
                BoxHeader(type = type, size = readInt64BE(ext, 0), headerSize = 16, usesLargesize = true)
            }
            0L -> throw Mp4ParseException("size=0 boxes (to EOF) not supported at offset=$absoluteOffset")
            else -> BoxHeader(type = type, size = size32, headerSize = 8, usesLargesize = false)
        }
    }

    private fun readFully(input: InputStream, buf: ByteArray, off: Int, len: Int) {
        var read = 0
        while (read < len) {
            val n = input.read(buf, off + read, len - read)
            if (n < 0) throw Mp4ParseException("unexpected EOF while reading header")
            read += n
        }
    }

    private fun skipFully(input: InputStream, bytes: Long): Long {
        var remaining = bytes
        val sink = ByteArray(8192)
        while (remaining > 0) {
            val toRead = minOf(remaining, sink.size.toLong()).toInt()
            val n = input.read(sink, 0, toRead)
            if (n < 0) return bytes - remaining
            remaining -= n
        }
        return bytes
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

    // --- Locating and fixing stco / co64 ---

    internal enum class OffsetTableType { STCO, CO64 }

    /**
     * Location of an stco or co64 box within the moov byte array.
     * - tableStart: start of the size field preceding the 4-byte box type ('stco'/'co64')
     * - entryStart: start of the first offset entry (skipping size(4) + type(4) + version+flags(4) + entry_count(4) = 16 bytes)
     */
    internal data class OffsetTableLocation(
        val type: OffsetTableType,
        val tableStart: Int,
        val entryCount: Int,
        val entryStart: Int,
    ) {
        val entrySize: Int get() = if (type == OffsetTableType.CO64) 8 else 4
    }

    internal fun locateOffsetTablesForTest(moov: ByteArray): List<OffsetTableLocation> =
        locateOffsetTables(moov)

    internal fun applyOffsetDeltaForTest(
        moov: ByteArray,
        locations: List<OffsetTableLocation>,
        delta: Long,
    ) = applyOffsetDelta(moov, locations, delta)

    private fun locateOffsetTables(moov: ByteArray): List<OffsetTableLocation> {
        val results = mutableListOf<OffsetTableLocation>()
        // moov itself is a box; skip its 8B header and start traversing the subtree
        collectOffsetTables(moov, start = 8, end = moov.size, out = results)
        return results
    }

    private fun collectOffsetTables(
        data: ByteArray,
        start: Int,
        end: Int,
        out: MutableList<OffsetTableLocation>,
    ) {
        walkBoxes(data, start, end) { type, payloadStart, payloadEnd ->
            when (type) {
                // Container box: recurse down to the level containing stco/co64
                "trak", "mdia", "minf", "stbl" -> collectOffsetTables(data, payloadStart, payloadEnd, out)
                "stco", "co64" -> {
                    val entryCount = readInt32BE(data, payloadStart + 4)
                    out.add(
                        OffsetTableLocation(
                            type = if (type == "stco") OffsetTableType.STCO else OffsetTableType.CO64,
                            tableStart = payloadStart,
                            entryCount = entryCount,
                            entryStart = payloadStart + 8,
                        )
                    )
                }
                else -> Unit   // Don't descend into other boxes (mvhd / tkhd / udta, etc.)
            }
        }
    }

    private fun walkBoxes(
        data: ByteArray,
        start: Int,
        end: Int,
        block: (type: String, payloadStart: Int, payloadEnd: Int) -> Unit,
    ) {
        var p = start
        while (p < end) {
            if (p + 8 > end) throw Mp4ParseException("truncated box header at $p")
            val size32 = readInt32BE(data, p).toLong() and 0xFFFFFFFFL
            val type = String(data, p + 4, 4, Charsets.US_ASCII)
            val payloadStart: Int
            val totalSize: Int
            when (size32) {
                1L -> {
                    if (p + 16 > end) throw Mp4ParseException("truncated largesize header at $p")
                    val ls = readInt64BE(data, p + 8)
                    payloadStart = p + 16
                    totalSize = ls.toInt()
                }
                0L -> throw Mp4ParseException("size=0 inside moov not supported at $p")
                else -> {
                    payloadStart = p + 8
                    totalSize = size32.toInt()
                }
            }
            val boxEnd = p + totalSize
            if (boxEnd > end) throw Mp4ParseException("box $type overruns parent at $p")
            block(type, payloadStart, boxEnd)
            p = boxEnd
        }
    }

    private fun applyOffsetDelta(moov: ByteArray, locations: List<OffsetTableLocation>, delta: Long) {
        for (loc in locations) {
            for (i in 0 until loc.entryCount) {
                val off = loc.entryStart + i * loc.entrySize
                when (loc.type) {
                    OffsetTableType.STCO -> {
                        val old = readInt32BE(moov, off).toLong() and 0xFFFFFFFFL
                        val new = old + delta
                        require(new in 0L..0xFFFFFFFFL) {
                            "stco offset overflow after shift: old=$old delta=$delta"
                        }
                        writeInt32BE(moov, off, new.toInt())
                    }
                    OffsetTableType.CO64 -> {
                        val old = readInt64BE(moov, off)
                        writeInt64BE(moov, off, old + delta)
                    }
                }
            }
        }
    }

    private fun writeInt32BE(b: ByteArray, off: Int, value: Int) {
        b[off] = ((value ushr 24) and 0xFF).toByte()
        b[off + 1] = ((value ushr 16) and 0xFF).toByte()
        b[off + 2] = ((value ushr 8) and 0xFF).toByte()
        b[off + 3] = (value and 0xFF).toByte()
    }

    private fun writeInt64BE(b: ByteArray, off: Int, value: Long) {
        for (i in 0 until 8) b[off + i] = ((value ushr ((7 - i) * 8)) and 0xFF).toByte()
    }
}
