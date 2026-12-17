package io.mosavi.android.media_preview.downloader

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// android.net.Uri needs a real implementation to build the DataSpec.
@RunWith(RobolectricTestRunner::class)
class DataSourceInputStreamTest {

    @Test
    fun `read forwards bytes and reports progress`() {
        val source = FakeDataSource("hello".toByteArray())
        val events = mutableListOf<Triple<Int, Long, Long>>()
        val stream = DataSourceInputStream(
            dataSource = source,
            totalBytes = 5L,
            onProgress = { progress, current, total ->
                events += Triple(progress, current, total)
            },
        )

        source.open(DataSpec.Builder().setUri(Uri.EMPTY).build())
        val buffer = ByteArray(5)
        val read = stream.read(buffer, 0, buffer.size)
        val end = stream.read()
        stream.close()

        assertEquals(5, read)
        assertArrayEquals("hello".toByteArray(), buffer)
        assertEquals(-1, end)
        assertTrue(source.closed)
        assertEquals(listOf(Triple(100, 5L, 5L)), events)
    }

    private class FakeDataSource(
        private val bytes: ByteArray,
    ) : DataSource {
        private var position = 0
        var closed = false

        override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) = Unit

        override fun open(dataSpec: DataSpec): Long = bytes.size.toLong()

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (position >= bytes.size) {
                return C.RESULT_END_OF_INPUT
            }
            val toRead = minOf(length, bytes.size - position)
            System.arraycopy(bytes, position, buffer, offset, toRead)
            position += toRead
            return toRead
        }

        override fun getUri(): Uri = Uri.EMPTY

        override fun close() {
            closed = true
        }
    }
}
