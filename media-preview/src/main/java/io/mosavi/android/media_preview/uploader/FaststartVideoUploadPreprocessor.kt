package io.mosavi.android.media_preview.uploader

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * The production implementation of `VideoUploadPreprocessor`:
 * - Probe first: if the source file is already in faststart layout, pass the original Uri through at zero cost
 * - Otherwise call [Mp4FaststartRewriter.rewrite] to produce a temp file
 * - Any business exception (parse failure, overflow, IO, size mismatch) is caught, falls back to passing through the original Uri, and reports a metric
 * - Only [CancellationException] is not caught, so coroutine cancellation propagates normally
 * - Temp file ownership is tracked by the `tempFileOwned` flag: on success it is handed over to [ProcessedUploadSource],
 *   on failure/cancellation this function's own finally cleans it up, so nothing is left dangling
 *
 * @param appContext Application Context, used only for `cacheDir`
 * @param reportSkipped Callback reporting the reason (exception class name) when rewrite falls back; no-op by default
 * @param cancelBeforeRewrite Test only: throws [CancellationException] before calling the rewriter
 * @param rewriter Test only: injects a custom rewrite implementation
 */
internal class FaststartVideoUploadPreprocessor(
    private val appContext: Context,
    private val reportSkipped: (reason: String) -> Unit = {},
    private val cancelBeforeRewrite: Boolean = false,
    private val rewriter: (() -> InputStream, OutputStream, Long) -> Unit =
        { factory, out, size -> Mp4FaststartRewriter.rewrite(factory, out, size) },
) : VideoUploadPreprocessor {

    /**
     * @throws CancellationException If the coroutine is cancelled (propagated; business exceptions are not thrown)
     */
    override suspend fun preprocess(
        context: Context,
        uploadRequest: UploadRequest,
        fileName: String,
        mimeType: String,
    ): ProcessedUploadSource = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver

        // Probe: already faststart, pass through directly
        try {
            val alreadyFaststart = resolver.openInputStream(uploadRequest.fileUri)?.use {
                Mp4FaststartRewriter.isAlreadyFaststart(it)
            } ?: throw Mp4ParseException("cannot open input uri=${uploadRequest.fileUri}")
            if (alreadyFaststart) {
                return@withContext ProcessedUploadSource(fileUri = uploadRequest.fileUri)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            L.w(e, "Faststart probe failed, fallback: ${e.javaClass.simpleName}")
            reportSkipped(e.javaClass.simpleName)
            return@withContext ProcessedUploadSource(fileUri = uploadRequest.fileUri)
        }

        // Rewrite path, with temp file ownership management
        val dir = File(appContext.cacheDir, TEMP_DIR_NAME).apply { mkdirs() }
        val tempFile = File(dir, "${uploadRequest.uploadId}.mp4")
        var tempFileOwned = true
        try {
            return@withContext try {
                if (cancelBeforeRewrite) throw CancellationException("test hook")

                val inputSize = queryInputSize(context, uploadRequest.fileUri)
                tempFile.outputStream().buffered().use { output ->
                    rewriter(
                        {
                            resolver.openInputStream(uploadRequest.fileUri)
                                ?: throw Mp4ParseException("cannot re-open input uri=${uploadRequest.fileUri}")
                        },
                        output,
                        inputSize,
                    )
                }
                check(tempFile.length() == inputSize) {
                    "faststart rewrite size mismatch: expected=$inputSize actual=${tempFile.length()}"
                }

                val source = ProcessedUploadSource(
                    fileUri = Uri.fromFile(tempFile),
                    isTemporaryFile = true,
                    cleanupAction = { runCatching { tempFile.delete() } },
                )
                tempFileOwned = false
                source
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                L.w(e, "Faststart rewrite skipped (${e.javaClass.simpleName}): fallback to original uri")
                reportSkipped(e.javaClass.simpleName)
                ProcessedUploadSource(fileUri = uploadRequest.fileUri)
            }
        } finally {
            if (tempFileOwned) {
                runCatching { tempFile.delete() }
                    .onFailure { L.w(it, "Failed to delete leaked faststart tempFile=${tempFile.path}") }
            }
        }
    }

    /**
     * @throws Mp4ParseException If the input byte count can't be determined (file doesn't exist or the ContentResolver query returns nothing)
     */
    private fun queryInputSize(context: Context, uri: Uri): Long {
        if (uri.scheme == "file") {
            val f = File(uri.path ?: "")
            if (f.exists()) return f.length()
        }
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) return it.getLong(0)
        }
        throw Mp4ParseException("cannot determine input size for uri=$uri")
    }

    companion object {
        const val TEMP_DIR_NAME = "upload_rewrite"

        /**
         * Synchronously cleans up dangling files under `cacheDir/upload_rewrite/` created/modified "earlier than [olderThanMs]".
         *
         * **Callers must run this on a background thread / `Dispatchers.IO` coroutine**, not directly on the main thread --
         * `listFiles` + batch `delete` is disk IO, and on the main thread it risks an ANR when many leftover files exist.
         *
         * **[olderThanMs] must be sampled at a point when "this process has no active uploads yet"** (typically at the entry of [FileUploadService.onCreate],
         * capturing `System.currentTimeMillis()` right before scheduling cleanup), and then this function is called asynchronously.
         * This guarantees that while this function runs, even if the upload flow concurrently creates new temp files, their `lastModified` is ≥ cutoff,
         * so they won't be deleted by mistake.
         *
         * Reference call site: [FileUploadService.onCreate] schedules it via `serviceScope.launch(Dispatchers.IO)`.
         */
        fun cleanStaleTempFiles(context: Context, olderThanMs: Long) {
            val dir = File(context.cacheDir, TEMP_DIR_NAME)
            if (!dir.exists()) return
            dir.listFiles()?.forEach { file ->
                if (file.lastModified() >= olderThanMs) return@forEach
                runCatching { if (!file.delete()) L.w("Failed to delete stale faststart tempFile=${file.path}") }
                    .onFailure { L.w(it, "Exception deleting stale faststart tempFile=${file.path}") }
            }
        }
    }
}
