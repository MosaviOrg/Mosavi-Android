package io.mosavi.android.media_preview.video

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.ByteArrayOutputStream
import java.io.IOException

@UnstableApi
class UpstreamRangeRequestExecutor(
    private val dataSourceFactory: DataSource.Factory,
) : EncryptedVideoRequestExecutor {

    private val lock = Any()
    private val inFlightSources = HashSet<DataSource>()

    override fun execute(uri: Uri, position: Long, length: Long): ByteArray {
        val bytes = readRange(uri, position, length)
        if (bytes.size.toLong() != length) {
            throw IOException("Short read from upstream: expected=$length actual=${bytes.size} uri=$uri")
        }
        return bytes
    }

    override fun executeUpToLength(uri: Uri, position: Long, length: Long): ByteArray {
        return readRange(uri, position, length)
    }

    /**
     * Immediately closes all running upstream DataSources, cancelling the current in-flight fetch.
     *
     * Closing the socket is the only reliable way to interrupt a blocking read() -- OkHttp/HUC synchronous reads
     * don't respond to thread interrupts.
     *
     * Doesn't mark the executor as permanently unusable -- during mp4 parsing ExoPlayer's seek-to-moov flow
     * repeatedly closes and reopens the same DataSource, so cancel must only affect in-flight work, and new fetches must still work.
     */
    override fun cancel() {
        val snapshot = synchronized(lock) {
            inFlightSources.toList()
        }
        snapshot.forEach { source ->
            runCatching { source.close() }
        }
    }

    private fun readRange(uri: Uri, position: Long, length: Long): ByteArray {
        require(position >= 0L) { "position must be >= 0, got $position" }
        require(length >= 0L) { "length must be >= 0, got $length" }
        require(length <= Int.MAX_VALUE.toLong()) { "length too large for in-memory fetch: $length" }

        val upstream = dataSourceFactory.createDataSource()
        synchronized(lock) {
            inFlightSources.add(upstream)
        }
        try {
            val dataSpec = DataSpec.Builder()
                .setUri(uri)
                .setPosition(position)
                .setLength(length)
                .build()

            upstream.open(dataSpec)
            val out = ByteArrayOutputStream(length.toInt().coerceAtLeast(0))
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var remaining = length
            var zeroReads = 0

            while (remaining > 0L) {
                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                val read = upstream.read(buffer, 0, toRead)
                if (read == -1) {
                    break
                }
                if (read == 0) {
                    zeroReads++
                    if (zeroReads >= 3) {
                        throw IOException(
                            "Upstream returned 0 bytes repeatedly: uri=$uri position=$position length=$length",
                        )
                    }
                    continue
                }

                zeroReads = 0
                out.write(buffer, 0, read)
                remaining -= read.toLong()
            }

            return out.toByteArray()
        } finally {
            synchronized(lock) {
                inFlightSources.remove(upstream)
            }
            runCatching { upstream.close() }
        }
    }
}
