package io.mosavi.android.media_preview.uploader

import android.net.Uri
import io.mosavi.android.sdk.model.req.FilePurpose
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class VideoUploadPreprocessorTest {

    private val originalLocale: Locale = Locale.getDefault()

    @After
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    @Test
    fun `eligible only for encrypted chat videos`() {
        val request = UploadRequest(
            fileUri = Uri.parse("file:///tmp/video.mp4"),
            fileUseType = FilePurpose.CHAT,
            encrypt = true,
        )

        assertTrue(request.shouldPreprocessVideoUpload("video/mp4"))
        assertTrue(request.shouldPreprocessVideoUpload("VIDEO/MP4"))
        assertFalse(request.shouldPreprocessVideoUpload("image/jpeg"))
    }

    @Test
    fun `eligible for all ISO BMFF family mimes`() {
        val request = UploadRequest(
            fileUri = Uri.parse("file:///tmp/video"),
            fileUseType = FilePurpose.CHAT,
            encrypt = true,
        )

        assertTrue(request.shouldPreprocessVideoUpload("video/mp4"))
        assertTrue(request.shouldPreprocessVideoUpload("video/quicktime"))
        assertTrue(request.shouldPreprocessVideoUpload("video/3gpp"))
        assertTrue(request.shouldPreprocessVideoUpload("video/3gpp2"))
        // Case-insensitive
        assertTrue(request.shouldPreprocessVideoUpload("VIDEO/MP4"))
        assertTrue(request.shouldPreprocessVideoUpload("Video/QuickTime"))
    }

    @Test
    fun `not eligible for non ISO BMFF video mimes`() {
        val request = UploadRequest(
            fileUri = Uri.parse("file:///tmp/video"),
            fileUseType = FilePurpose.CHAT,
            encrypt = true,
        )

        assertFalse(request.shouldPreprocessVideoUpload("video/webm"))
        assertFalse(request.shouldPreprocessVideoUpload("video/x-matroska"))    // MKV
        assertFalse(request.shouldPreprocessVideoUpload("video/avi"))
        assertFalse(request.shouldPreprocessVideoUpload("video/x-msvideo"))     // Another spelling for AVI
        assertFalse(request.shouldPreprocessVideoUpload("video/x-flv"))
        assertFalse(request.shouldPreprocessVideoUpload("video/mp2t"))          // MPEG-TS
        assertFalse(request.shouldPreprocessVideoUpload("video/x-ms-wmv"))
        assertFalse(request.shouldPreprocessVideoUpload("video/ogg"))
    }

    @Test
    fun `not eligible for non chat uploads or plain uploads`() {
        val avatarRequest = UploadRequest(
            fileUri = Uri.parse("file:///tmp/video.mp4"),
            fileUseType = FilePurpose.AVATAR,
            encrypt = true,
        )
        val momentsRequest = UploadRequest(
            fileUri = Uri.parse("file:///tmp/video.mp4"),
            fileUseType = FilePurpose.MOMENTS,
            encrypt = true,
        )
        val plainRequest = UploadRequest(
            fileUri = Uri.parse("file:///tmp/video.mp4"),
            fileUseType = FilePurpose.CHAT,
            encrypt = false,
        )

        assertFalse(avatarRequest.shouldPreprocessVideoUpload("video/mp4"))
        assertFalse(momentsRequest.shouldPreprocessVideoUpload("video/mp4"))
        assertFalse(plainRequest.shouldPreprocessVideoUpload("video/mp4"))
    }

    @Test
    fun `noop preprocessor returns original upload source`() {
        val sourceUri = Uri.parse("file:///tmp/video.mp4")
        val preprocessor = NoOpVideoUploadPreprocessor()
        val request = UploadRequest(
            fileUri = sourceUri,
            fileUseType = FilePurpose.CHAT,
            encrypt = true,
        )

        val result = runBlocking {
            preprocessor.preprocess(
                context = org.robolectric.RuntimeEnvironment.getApplication(),
                uploadRequest = request,
                fileName = "video.mp4",
                mimeType = "video/mp4",
            )
        }

        assertEquals(sourceUri, result.fileUri)
        assertFalse(result.isTemporaryFile)
    }

    @Test
    fun `gate uses locale-insensitive lowercase for turkish dotted I`() {
        // Under the Turkish locale, locale-sensitive lowercase turns "I" into "ı" (dotless i);
        // if the gate used locale-sensitive normalization, "VIDEO/MP4" would become "vıdeo/mp4"
        // and fail to match the ASCII whitelist "video/mp4", wrongly skipping faststart preprocessing.
        //
        // What this test does:
        //   1. Proves that locale-sensitive lowercase really produces a dotless i under tr-TR
        //   2. Proves that shouldPreprocessVideoUpload normalizes with Locale.ROOT, unaffected by the default locale
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))

        // sanity check: explicitly use the default-locale path to prove the problem really exists in the locale-sensitive API
        assertEquals(
            "Locale.getDefault() lowercase should produce dotless i in tr-TR",
            "vıdeo/mp4",
            "VIDEO/MP4".lowercase(Locale.getDefault()),
        )

        val request = UploadRequest(
            fileUri = Uri.parse("file:///tmp/video.mp4"),
            fileUseType = FilePurpose.CHAT,
            encrypt = true,
        )

        // Mixed-case input should still match the whitelist under the Turkish locale (because Locale.ROOT is used)
        assertTrue(request.shouldPreprocessVideoUpload("VIDEO/MP4"))
        assertTrue(request.shouldPreprocessVideoUpload("Video/QuickTime"))
        assertTrue(request.shouldPreprocessVideoUpload("VIDEO/3GPP"))

        // Lowercase ASCII constants are also unaffected under the Turkish locale
        assertTrue(request.shouldPreprocessVideoUpload("video/mp4"))

        // Non-whitelisted types are still rejected
        assertFalse(request.shouldPreprocessVideoUpload("VIDEO/WEBM"))
    }
}
