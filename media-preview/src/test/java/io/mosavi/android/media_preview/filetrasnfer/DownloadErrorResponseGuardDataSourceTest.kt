package io.mosavi.android.media_preview.filetrasnfer

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownloadErrorResponseGuardDataSourceTest {

    private companion object {
        const val ERROR_JSON = """{"code":4630,"msg":"Failed to download file","data":null}"""
    }

    private class FakeUpstream(
        private val headers: Map<String, List<String>>,
        private val body: ByteArray,
    ) : DataSource {
        private var position = 0
        var closed = false
            private set

        override fun addTransferListener(transferListener: TransferListener) = Unit

        override fun open(dataSpec: DataSpec): Long = body.size.toLong()

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (position >= body.size) return C.RESULT_END_OF_INPUT
            val count = minOf(length, body.size - position)
            System.arraycopy(body, position, buffer, offset, count)
            position += count
            return count
        }

        override fun getUri(): Uri? =
            Uri.parse("https://example.com/api/v2/download/files/x.mp4")

        override fun getResponseHeaders(): Map<String, List<String>> = headers

        override fun close() {
            closed = true
        }
    }

    private fun open(guard: DataSource): Long =
        guard.open(DataSpec.Builder().setUri(Uri.parse("https://example.com/x.mp4")).build())

    @Test
    fun `json error body throws with parsed code and msg and closes upstream`() {
        val upstream = FakeUpstream(
            headers = mapOf("Content-Type" to listOf("application/json")),
            body = ERROR_JSON.toByteArray(),
        )
        val guard = DownloadErrorResponseGuardDataSource(upstream)

        val e = assertThrows(DownloadApiException::class.java) { open(guard) }

        assertEquals(4630, e.businessCode)
        assertEquals("Failed to download file", e.businessMsg)
        assertTrue(upstream.closed)
    }

    @Test
    fun `json content type with charset suffix is rejected`() {
        val guard = DownloadErrorResponseGuardDataSource(
            FakeUpstream(
                headers = mapOf("Content-Type" to listOf("application/json; charset=utf-8")),
                body = ERROR_JSON.toByteArray(),
            ),
        )

        assertThrows(DownloadApiException::class.java) { open(guard) }
    }

    @Test
    fun `html hijack page is rejected with null business fields`() {
        val guard = DownloadErrorResponseGuardDataSource(
            FakeUpstream(
                headers = mapOf("Content-Type" to listOf("text/html; charset=gbk")),
                body = "<html><body>blocked</body></html>".toByteArray(),
            ),
        )

        val e = assertThrows(DownloadApiException::class.java) { open(guard) }

        assertNull(e.businessCode)
        assertNull(e.businessMsg)
    }

    @Test
    fun `content type header key is matched case-insensitively`() {
        val guard = DownloadErrorResponseGuardDataSource(
            FakeUpstream(
                headers = mapOf("content-type" to listOf("application/json")),
                body = ERROR_JSON.toByteArray(),
            ),
        )

        assertThrows(DownloadApiException::class.java) { open(guard) }
    }

    @Test
    fun `media response passes through untouched`() {
        val media = byteArrayOf(0x00, 0x00, 0x00, 0x18, 'f'.code.toByte(), 't'.code.toByte())
        val upstream = FakeUpstream(
            headers = mapOf("Content-Type" to listOf("application/octet-stream")),
            body = media,
        )
        val guard = DownloadErrorResponseGuardDataSource(upstream)

        val length = open(guard)
        val readBuffer = ByteArray(media.size)
        val read = guard.read(readBuffer, 0, readBuffer.size)

        assertEquals(media.size.toLong(), length)
        assertEquals(media.size, read)
        assertArrayEquals(media, readBuffer)
        assertFalse(upstream.closed)
    }

    @Test
    fun `response without content type passes through`() {
        val upstream = FakeUpstream(
            headers = emptyMap(),
            body = ERROR_JSON.toByteArray(),
        )
        val guard = DownloadErrorResponseGuardDataSource(upstream)

        assertEquals(ERROR_JSON.length.toLong(), open(guard))
        assertFalse(upstream.closed)
    }
}
