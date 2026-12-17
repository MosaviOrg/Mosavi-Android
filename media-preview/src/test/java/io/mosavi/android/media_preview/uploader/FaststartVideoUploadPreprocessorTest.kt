package io.mosavi.android.media_preview.uploader

import android.net.Uri
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.req.FilePurpose
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class FaststartVideoUploadPreprocessorTest {

    private val context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        // MossSDK.getContext() is called indirectly by the logger; in tests, initContext first to avoid a lateinit NPE
        MossSDK.initContext(context)
    }

    @After
    fun tearDown() {
        File(context.cacheDir, FaststartVideoUploadPreprocessor.TEMP_DIR_NAME).deleteRecursively()
    }

    private fun writeTempSourceFile(bytes: ByteArray): Uri {
        val file = File(context.cacheDir, "src-${UUID.randomUUID()}.mp4")
        file.writeBytes(bytes)
        return Uri.fromFile(file)
    }

    private fun buildFaststartInput(): ByteArray =
        Mp4SyntheticBuilder.ftyp() +
                Mp4SyntheticBuilder.minimalMoov(longArrayOf(0L)) +
                Mp4SyntheticBuilder.mdat(ByteArray(10))

    private fun buildMoovAtEndInput(): ByteArray {
        val ftyp = Mp4SyntheticBuilder.ftyp()
        val mdat = Mp4SyntheticBuilder.mdat(ByteArray(100))
        val stco = longArrayOf(ftyp.size.toLong() + 8L)
        return ftyp + mdat + Mp4SyntheticBuilder.minimalMoov(stco)
    }

    @Test
    fun `passthrough when source is already faststart`() = runBlocking {
        val uri = writeTempSourceFile(buildFaststartInput())
        val request = UploadRequest(fileUri = uri, fileUseType = FilePurpose.CHAT, encrypt = true)
        val preprocessor = FaststartVideoUploadPreprocessor(context)

        val result = preprocessor.preprocess(context, request, "source.mp4", "video/mp4")

        assertEquals(uri, result.fileUri)
        assertFalse(result.isTemporaryFile)
        assertTempDirEmpty()
    }

    @Test
    fun `rewrites and returns temp file when source has moov at end`() = runBlocking {
        val bytes = buildMoovAtEndInput()
        val uri = writeTempSourceFile(bytes)
        val request = UploadRequest(fileUri = uri, fileUseType = FilePurpose.CHAT, encrypt = true)
        val preprocessor = FaststartVideoUploadPreprocessor(context)

        val result = preprocessor.preprocess(context, request, "source.mp4", "video/mp4")

        assertTrue(result.isTemporaryFile)
        val tempFile = File(result.fileUri.path!!)
        assertTrue(tempFile.exists())
        assertEquals(bytes.size.toLong(), tempFile.length())

        result.cleanup()
        assertFalse(tempFile.exists())
    }

    @Test
    fun `falls back on rewriter exception`() = runBlocking {
        // Write an invalid box header (size=8 but type="badx"); probe would fail to recognize it as ftyp
        // More directly: the first box isn't ftyp -> Mp4ParseException
        val uri = writeTempSourceFile(
            byteArrayOf(0, 0, 0, 8, 'b'.code.toByte(), 'a'.code.toByte(), 'd'.code.toByte(), 'x'.code.toByte())
        )
        val request = UploadRequest(fileUri = uri, fileUseType = FilePurpose.CHAT, encrypt = true)
        var reason: String? = null
        val preprocessor = FaststartVideoUploadPreprocessor(context, reportSkipped = { reason = it })

        val result = preprocessor.preprocess(context, request, "source.mp4", "video/mp4")

        assertEquals(uri, result.fileUri)
        assertFalse(result.isTemporaryFile)
        assertEquals("Mp4ParseException", reason)
        assertTempDirEmpty()
    }

    @Test
    fun `falls back when rewriter produces wrong size`() = runBlocking {
        val bytes = buildMoovAtEndInput()
        val uri = writeTempSourceFile(bytes)
        val request = UploadRequest(fileUri = uri, fileUseType = FilePurpose.CHAT, encrypt = true)
        var reason: String? = null
        // Deliberately make the rewriter write fewer bytes than inputSize to trigger a check() failure
        val misbehavingRewriter: (() -> java.io.InputStream, java.io.OutputStream, Long) -> Unit =
            { _, out, _ -> out.write(byteArrayOf(1, 2, 3)) }
        val preprocessor = FaststartVideoUploadPreprocessor(
            appContext = context,
            reportSkipped = { reason = it },
            rewriter = misbehavingRewriter,
        )

        val result = preprocessor.preprocess(context, request, "source.mp4", "video/mp4")

        assertEquals(uri, result.fileUri)
        assertFalse(result.isTemporaryFile)
        assertEquals("IllegalStateException", reason)
        assertTempDirEmpty()
    }

    @Test
    fun `cancellation propagates without leaking temp file`() {
        val uri = writeTempSourceFile(buildMoovAtEndInput())
        val request = UploadRequest(fileUri = uri, fileUseType = FilePurpose.CHAT, encrypt = true)
        val preprocessor = FaststartVideoUploadPreprocessor(context, cancelBeforeRewrite = true)

        try {
            runBlocking { preprocessor.preprocess(context, request, "source.mp4", "video/mp4") }
            error("expected CancellationException")
        } catch (e: CancellationException) {
            // expected
        }
        assertTempDirEmpty()
    }

    @Test
    fun `cleanStaleTempFiles removes orphan files older than cutoff`() {
        val dir = File(context.cacheDir, FaststartVideoUploadPreprocessor.TEMP_DIR_NAME).apply { mkdirs() }
        val orphan = File(dir, "orphan.mp4").apply {
            writeBytes(byteArrayOf(1, 2, 3))
            setLastModified(1_000L)   // Force an mtime well before the cutoff
        }
        assertTrue(orphan.exists())

        // cutoff is set to now -- orphan.mtime (1s) < cutoff, so it should be deleted
        FaststartVideoUploadPreprocessor.cleanStaleTempFiles(
            context,
            olderThanMs = System.currentTimeMillis(),
        )
        assertFalse(orphan.exists())
    }

    @Test
    fun `cleanStaleTempFiles preserves files newer than cutoff (concurrent upload safety)`() {
        val dir = File(context.cacheDir, FaststartVideoUploadPreprocessor.TEMP_DIR_NAME).apply { mkdirs() }
        // Simulated scenario: after Service.onCreate captures the cutoff, a new upload coroutine has already created a temp file
        val cutoffMs = System.currentTimeMillis()
        val inFlight = File(dir, "in-flight.mp4").apply {
            writeBytes(byteArrayOf(4, 5, 6))
            setLastModified(cutoffMs + 10_000L)   // Explicitly set after the cutoff
        }
        // Also add an older orphan to confirm the cutoff logic is correct for both kinds of files
        val orphan = File(dir, "orphan.mp4").apply {
            writeBytes(byteArrayOf(7, 8, 9))
            setLastModified(cutoffMs - 10_000L)
        }

        FaststartVideoUploadPreprocessor.cleanStaleTempFiles(context, olderThanMs = cutoffMs)

        assertTrue("in-flight tempFile (mtime >= cutoff) must not be deleted", inFlight.exists())
        assertFalse("orphan tempFile (mtime < cutoff) should be deleted", orphan.exists())
    }

    private fun assertTempDirEmpty() {
        val dir = File(context.cacheDir, FaststartVideoUploadPreprocessor.TEMP_DIR_NAME)
        val files = dir.listFiles() ?: emptyArray()
        assertEquals("temp dir should be empty, got ${files.map { it.name }}", 0, files.size)
    }
}
