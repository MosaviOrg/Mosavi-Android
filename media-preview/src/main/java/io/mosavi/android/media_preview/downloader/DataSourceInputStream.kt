package io.mosavi.android.media_preview.downloader

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import java.io.InputStream

@UnstableApi
class DataSourceInputStream(
    private val dataSource: DataSource,
    private val totalBytes: Long,
    private val onProgress: ((progress: Int, current: Long, total: Long) -> Unit)?,
) : InputStream() {

    private val singleByteBuffer = ByteArray(1)
    private var totalBytesRead = 0L

    override fun read(): Int {
        val read = read(singleByteBuffer, 0, 1)
        return if (read == -1) -1 else singleByteBuffer[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) {
            return 0
        }
        val read = dataSource.read(b, off, len)
        if (read == C.RESULT_END_OF_INPUT) {
            return -1
        }
        if (read > 0) {
            totalBytesRead += read.toLong()
            if (totalBytes > 0L) {
                val progress = (100 * totalBytesRead / totalBytes).toInt().coerceAtMost(100)
                onProgress?.invoke(progress, totalBytesRead, totalBytes)
            }
        }
        return read
    }

    override fun close() {
        dataSource.close()
    }
}
