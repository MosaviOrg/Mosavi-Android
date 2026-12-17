package io.mosavi.android.media_preview.util

import android.os.Environment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FileSaverTest {

    @Test
    fun `resolve encrypted content type falls back to filename`() {
        val contentType = FileSaver.resolveEncryptedContentType(
            responseContentType = null,
            displayName = "report.pdf",
        )

        assertEquals("application/pdf", contentType)
    }

    @Test
    fun `resolve encrypted content type keeps image response type`() {
        val contentType = FileSaver.resolveEncryptedContentType(
            responseContentType = "image/jpeg",
            displayName = null,
        )

        assertEquals("image/jpeg", contentType)
    }

    @Test
    fun `video save path uses movies directory`() {
        val path = FileSaver.getSaveFilePath("video/mp4")

        assertEquals("${Environment.DIRECTORY_MOVIES}/${FileSaver.FILE_APP_DIR}", path)
    }

    @Test
    fun `progress dispatch only fires when percent changes or completes`() {
        assertTrue(FileSaver.shouldDispatchProgress(lastProgress = null, progress = 0, currentBytes = 1, totalBytes = 100))
        assertFalse(FileSaver.shouldDispatchProgress(lastProgress = 0, progress = 0, currentBytes = 2, totalBytes = 100))
        assertTrue(FileSaver.shouldDispatchProgress(lastProgress = 0, progress = 1, currentBytes = 2, totalBytes = 100))
        assertTrue(FileSaver.shouldDispatchProgress(lastProgress = 99, progress = 99, currentBytes = 100, totalBytes = 100))
    }
}
