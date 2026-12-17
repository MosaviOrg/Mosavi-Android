package io.mosavi.android.media_preview.uploader

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

internal object ChunkReader {
    /** Regular file chunk size: 5 MB */
    const val NON_VIDEO_CHUNK_SIZE = 5L * 1024 * 1024
    /** Video sub-chunk size: 1 MB */
    const val VIDEO_SUB_CHUNK_SIZE = 1L * 1024 * 1024
    /** Number of sub-chunks merged into each video upload chunk (5 x 1 MB = 5 MB) */
    const val VIDEO_SUB_CHUNKS_PER_CHUNK = 5

    private const val BUFFER_SIZE = 8192

    /**
     * Regular (non-video) file chunking: each chunk is at most [chunkSize] bytes.
     * Data is read lazily: a chunk's bytes are read only when [ChunkDataLoader] is invoked.
     */
    @Throws(IOException::class)
    fun readNonVideoChunks(
        inputStream: InputStream,
        chunkSize: Long = NON_VIDEO_CHUNK_SIZE,
    ): List<ChunkInfo> {
        val chunks = mutableListOf<ChunkInfo>()
        var chunkIndex = 0
        var totalOffset = 0L
        try {
            while (true) {
                val data = readExactly(inputStream, chunkSize)
                if (data.isEmpty()) break
                chunks.add(ChunkInfo(
                    chunkIndex = chunkIndex,
                    startOffset = totalOffset,
                    chunkSize = data.size.toLong(),
                    data = data,
                ))
                totalOffset += data.size
                chunkIndex++
            }
        } finally {
            inputStream.close()
        }
        return chunks
    }

    /**
     * Video file chunking:
     * - First split the file into small pieces of [subChunkSize] (1 MB)
     * - Merge every [subChunksPerChunk] pieces into one upload chunk (5 MB)
     *
     * This way only one merged 5 MB chunk is held in memory at a time during upload.
     */
    @Throws(IOException::class)
    fun readVideoChunks(
        inputStream: InputStream,
        subChunkSize: Long = VIDEO_SUB_CHUNK_SIZE,
        subChunksPerChunk: Int = VIDEO_SUB_CHUNKS_PER_CHUNK,
    ): List<ChunkInfo> {
        val chunks = mutableListOf<ChunkInfo>()
        var chunkIndex = 0
        var totalOffset = 0L
        try {
            while (true) {
                // Read up to subChunksPerChunk sub-chunks and merge them
                val combinedData = readAndCombineSubChunks(inputStream, subChunkSize, subChunksPerChunk)
                if (combinedData.isEmpty()) break
                chunks.add(ChunkInfo(
                    chunkIndex = chunkIndex,
                    startOffset = totalOffset,
                    chunkSize = combinedData.size.toLong(),
                    data = combinedData,
                ))
                totalOffset += combinedData.size
                chunkIndex++
            }
        } finally {
            inputStream.close()
        }
        return chunks
    }

    /**
     * Reads several sub-chunks and returns them concatenated.
     * Each sub-chunk is at most [subChunkSize] bytes; reads [count] of them or until EOF.
     */
    private fun readAndCombineSubChunks(
        inputStream: InputStream,
        subChunkSize: Long,
        count: Int,
    ): ByteArray {
        val parts = mutableListOf<ByteArray>()
        var totalSize = 0
        repeat(count) {
            val sub = readExactly(inputStream, subChunkSize)
            if (sub.isEmpty()) return@repeat
            parts.add(sub)
            totalSize += sub.size
        }
        if (parts.isEmpty()) return ByteArray(0)
        val combined = ByteArray(totalSize)
        var pos = 0
        for (part in parts) {
            System.arraycopy(part, 0, combined, pos, part.size)
            pos += part.size
        }
        return combined
    }

    /**
     * Reads the given chunk on demand (1-indexed partNumber), holding only one chunk in memory.
     * offset = (partNumber - 1) * partSize; skips the preceding data, then reads partSize bytes.
     */
    @Throws(IOException::class)
    fun readPartData(inputStream: InputStream, partNumber: Int, partSize: Long): ByteArray {
        val offset = (partNumber - 1) * partSize
        skipBytes(inputStream, offset)
        return readExactly(inputStream, partSize)
    }

    /**
     * Reads up to [maxBytes] bytes from the current position.
     */
    @Throws(IOException::class)
    fun readNextData(inputStream: InputStream, maxBytes: Long): ByteArray {
        return readExactly(inputStream, maxBytes)
    }

    @Throws(IOException::class)
    fun skipBytes(inputStream: InputStream, bytes: Long) {
        var remaining = bytes
        while (remaining > 0) {
            val skipped = inputStream.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
            } else if (inputStream.read() == -1) {
                return
            } else {
                remaining--
            }
        }
    }

    /**
     * Reads up to [maxBytes] bytes from the stream and returns the bytes actually read.
     * Returns an empty array if already at EOF.
     */
    @Throws(IOException::class)
    private fun readExactly(inputStream: InputStream, maxBytes: Long): ByteArray {
        val buffer = ByteArray(BUFFER_SIZE)
        val result = ByteArrayOutputStream()
        var remaining = maxBytes

        while (remaining > 0) {
            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
            val read = inputStream.read(buffer, 0, toRead)
            if (read == -1) break
            result.write(buffer, 0, read)
            remaining -= read
        }

        return result.toByteArray()
    }
}
