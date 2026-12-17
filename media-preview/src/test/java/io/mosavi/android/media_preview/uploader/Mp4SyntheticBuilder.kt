package io.mosavi.android.media_preview.uploader

import java.io.ByteArrayOutputStream

/**
 * Test only: builds a minimal MP4 byte array bit by bit.
 *
 * All integers are written big-endian, as specified by ISO/IEC 14496-12.
 */
internal object Mp4SyntheticBuilder {

    /** ftyp box, fixed 28 bytes (major_brand + minor_version + 3 compatible_brands). */
    fun ftyp(): ByteArray = box(type = "ftyp", payload = buildBytes {
        writeAscii("isom")          // major_brand
        writeInt32(0x200)           // minor_version
        writeAscii("isom")          // compatible_brand 1
        writeAscii("iso2")          // compatible_brand 2
        writeAscii("avc1")          // compatible_brand 3
    })

    /**
     * mdat box with arbitrary payload bytes.
     * @param useLargesize If true, uses size=1 + an 8-byte largesize extension; header is 16 bytes
     */
    fun mdat(payload: ByteArray, useLargesize: Boolean = false): ByteArray = buildBytes {
        if (useLargesize) {
            writeInt32(1)                               // size = 1 means largesize
            writeAscii("mdat")
            writeInt64(payload.size.toLong() + 16L)     // largesize: total length = header(16) + payload
            writeBytes(payload)
        } else {
            writeInt32(payload.size + 8)
            writeAscii("mdat")
            writeBytes(payload)
        }
    }

    /** free box with the given payload length (zero-filled). */
    fun free(payloadSize: Int): ByteArray = box("free", ByteArray(payloadSize))

    /**
     * Builds a moov box containing a minimal trak → mdia → minf → stbl → stco|co64.
     *
     * @param stcoOffsets Entry values for stco/co64. Empty list = no stco/co64 written (invalid moov, for error tests only)
     * @param useCo64 If true, writes co64 (8B big-endian per entry); otherwise writes stco (4B per entry)
     */
    fun minimalMoov(stcoOffsets: LongArray, useCo64: Boolean = false): ByteArray {
        val stblChild = if (useCo64) co64(stcoOffsets) else stco(stcoOffsets)
        val stbl = box("stbl", stblChild)
        val minf = box("minf", stbl)
        val mdia = box("mdia", minf)
        val trak = box("trak", mdia)
        return box("moov", trak)
    }

    /** Multi-trak moov; each trak has its own stco entries. */
    fun multiTrakMoov(perTrakStcoOffsets: List<LongArray>, useCo64: Boolean = false): ByteArray {
        val traks = perTrakStcoOffsets.joinToByteArray { offsets ->
            val stbl = box("stbl", if (useCo64) co64(offsets) else stco(offsets))
            val mdia = box("mdia", box("minf", stbl))
            box("trak", mdia)
        }
        return box("moov", traks)
    }

    // ---- Internal helpers ----

    private fun stco(offsets: LongArray): ByteArray = box("stco", buildBytes {
        writeInt32(0)                  // version(1) + flags(3)
        writeInt32(offsets.size)       // entry_count
        offsets.forEach { writeInt32(it.toInt()) }
    })

    private fun co64(offsets: LongArray): ByteArray = box("co64", buildBytes {
        writeInt32(0)
        writeInt32(offsets.size)
        offsets.forEach { writeInt64(it) }
    })

    private fun box(type: String, payload: ByteArray): ByteArray = buildBytes {
        writeInt32(payload.size + 8)
        writeAscii(type)
        writeBytes(payload)
    }

    private inline fun buildBytes(block: ByteArrayOutputStream.() -> Unit): ByteArray =
        ByteArrayOutputStream().apply(block).toByteArray()

    private fun ByteArrayOutputStream.writeInt32(value: Int) {
        write((value ushr 24) and 0xFF)
        write((value ushr 16) and 0xFF)
        write((value ushr 8) and 0xFF)
        write(value and 0xFF)
    }

    private fun ByteArrayOutputStream.writeInt32(value: Long) = writeInt32(value.toInt())

    private fun ByteArrayOutputStream.writeInt64(value: Long) {
        for (i in 7 downTo 0) write(((value ushr (i * 8)) and 0xFF).toInt())
    }

    private fun ByteArrayOutputStream.writeAscii(s: String) {
        require(s.length == 4) { "box type must be 4 ASCII chars: '$s'" }
        write(s.toByteArray(Charsets.US_ASCII))
    }

    private fun ByteArrayOutputStream.writeBytes(bytes: ByteArray) = write(bytes)

    private fun <T> Iterable<T>.joinToByteArray(transform: (T) -> ByteArray): ByteArray =
        ByteArrayOutputStream().apply { forEach { write(transform(it)) } }.toByteArray()
}
