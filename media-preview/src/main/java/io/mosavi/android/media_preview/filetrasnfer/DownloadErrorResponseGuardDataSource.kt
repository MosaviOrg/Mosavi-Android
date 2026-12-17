package io.mosavi.android.media_preview.filetrasnfer

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * The download endpoint returned a business error (HTTP 2xx + JSON/HTML body instead of the file byte stream).
 *
 * The message includes a body excerpt, so when the exception is printed through the ExoPlayer error pipeline (EventLogger / onPlayError)
 * the server error content can be located directly without extra logging.
 *
 * @property businessCode Business code from the error body (e.g. 4630), or null if it can't be parsed.
 * @property businessMsg msg from the error body, or null if it can't be parsed.
 */
class DownloadApiException(
    val businessCode: Int?,
    val businessMsg: String?,
    contentType: String,
    uri: Uri?,
    bodySnippet: String,
) : IOException(
    "download api returned non-media response: contentType=$contentType code=$businessCode " +
        "msg=$businessMsg uri=$uri body=$bodySnippet",
)

/**
 * Guard against business error responses from the download API.
 *
 * By server convention the HTTP layer is always 200 and business failures are put in the body (e.g.
 * `{"code":4630,"msg":"Failed to download file","data":null}`); while on success the download endpoint's body
 * is the raw file binary stream. The upstream HTTP DataSource only intercepts non-2xx, so the error JSON would pass through as media bytes
 * and then be cached permanently as a complete file by [androidx.media3.datasource.cache.CacheDataSource]
 * (cache poisoning: every later playback hits the bad cache, showing up as a misleading UnrecognizedInputFormatException).
 *
 * After [open] succeeds, the guard checks the response Content-Type: for JSON/HTML responses (business errors or domain hijack pages) it reads
 * a body excerpt and throws [DownloadApiException]. The exception happens before CacheDataSource writes the cache, so the bad response
 * never hits disk; all other responses pass through untouched.
 */
@UnstableApi
class DownloadErrorResponseGuardDataSource(
    private val upstream: DataSource,
) : DataSource {

    private companion object {
        /** Error bodies are JSON of a few dozen bytes; reading this much is enough to extract code/msg and also guards against huge error pages. */
        const val MAX_ERROR_BODY_BYTES = 1024

        /** Maximum length of the body excerpt carried in the exception message. */
        const val MAX_BODY_SNIPPET_CHARS = 200

        val ERROR_CONTENT_TYPE_PREFIXES = listOf("application/json", "text/html")
        val CODE_REGEX = Regex("\"code\"\\s*:\\s*(-?\\d+)")
        val MSG_REGEX = Regex("\"msg\"\\s*:\\s*\"([^\"]*)\"")
    }

    /**
     * Opens the upstream and validates the response type.
     *
     * @throws DownloadApiException when the upstream responds with a JSON/HTML Content-Type
     * (download API business error or hijack page); the upstream has been closed by then.
     * @throws IOException when the upstream [DataSource.open] fails (network errors, non-2xx status codes, etc.,
     * rethrown as-is from the upstream).
     */
    override fun open(dataSpec: DataSpec): Long {
        val length = upstream.open(dataSpec)
        val contentType = upstream.responseHeaders.entries
            .firstOrNull { it.key?.equals("Content-Type", ignoreCase = true) == true }
            ?.value
            ?.firstOrNull()
            ?.lowercase()
            ?: return length
        if (ERROR_CONTENT_TYPE_PREFIXES.none { contentType.startsWith(it) }) {
            return length
        }
        val uri = upstream.uri
        val body = readErrorBody(length)
        runCatching { upstream.close() }
        throw DownloadApiException(
            businessCode = CODE_REGEX.find(body)?.groupValues?.get(1)?.toIntOrNull(),
            businessMsg = MSG_REGEX.find(body)?.groupValues?.get(1),
            contentType = contentType,
            uri = uri,
            bodySnippet = body.take(MAX_BODY_SNIPPET_CHARS).replace('\n', ' '),
        )
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        upstream.read(buffer, offset, length)

    override fun addTransferListener(transferListener: TransferListener) =
        upstream.addTransferListener(transferListener)

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() = upstream.close()

    /** Best-effort read of the error body (up to [MAX_ERROR_BODY_BYTES]); returns what was read so far if reading fails. */
    private fun readErrorBody(openLength: Long): String {
        val cap = if (openLength in 1..MAX_ERROR_BODY_BYTES.toLong()) {
            openLength.toInt()
        } else {
            MAX_ERROR_BODY_BYTES
        }
        val buffer = ByteArray(cap)
        var offset = 0
        while (offset < buffer.size) {
            val read = try {
                upstream.read(buffer, offset, buffer.size - offset)
            } catch (e: IOException) {
                break
            }
            if (read == C.RESULT_END_OF_INPUT || read <= 0) break
            offset += read
        }
        return String(buffer, 0, offset, Charsets.UTF_8)
    }
}
