package io.mosavi.android.media_preview.uploader

import io.mosavi.android.media_preview.filetrasnfer.ApiService
import io.mosavi.android.media_preview.model.CheckUploadFileRequest
import io.mosavi.android.media_preview.model.CheckUploadFileResponse
import io.mosavi.android.media_preview.model.CompleteUploadResponse
import io.mosavi.android.media_preview.model.InitUploadFileRequest
import io.mosavi.android.media_preview.model.InitUploadFileResponse
import io.mosavi.android.sdk.model.res.ApiResponse
import io.mosavi.android.sdk.net.http.BaseRepository
import io.mosavi.android.sdk.util.L
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

internal object FileUploadRepository : BaseRepository<ApiService>() {

    /** Characters outside the whitelist for the file_name reported to the server are replaced with `_`. */
    private val unsafeFileNameChars = Regex("[^A-Za-z0-9._-]")

    private val presignedUploadClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Step 1: Instant upload check.
     * When exists=true the file already exists and path is used directly; when exists=false the upload flow continues.
     */
    suspend fun checkUploadFile(
        fileId: String,
    ): ApiResponse<CheckUploadFileResponse> {
        val request = CheckUploadFileRequest(
            fileId = fileId,
        )
        L.i("Uploader FileUploadRepository checkUploadFile() request: $request")
        return getService<ApiService>().checkUploadFile(request)
    }

    /**
     * Step 2: Initializes the multipart upload and gets the list of presigned URLs.
     * The server handles resumable upload automatically: completed_parts are already uploaded, presigned_urls are the parts to upload this time.
     */
    suspend fun initUploadFile(
        fileId: String,
        fileName: String,
        fileSize: Long,
        contentType: String,
        partSize: Long = ChunkReader.NON_VIDEO_CHUNK_SIZE,
    ): ApiResponse<InitUploadFileResponse> {
        val request = InitUploadFileRequest(
            fileId = fileId,
            fileName = sanitizeFileName(fileName),
            fileSize = fileSize,
            contentType = contentType,
            partSize = partSize,
        )
        L.i("Uploader FileUploadRepository initUploadFile() request: $request")
        return getService<ApiService>().initUploadFile(request)
    }

    /**
     * Sanitizes the file_name reported to the server: keeps only `A-Za-z0-9._-`, replaces other characters with `_`, and truncates to 200 characters.
     *
     * file_name goes into the Data segment of the API signature string; characters like `&` / `=` break the server's signature reconstruction
     * (init returned HTTP 401 in testing), and non-ASCII characters also risk serialization escaping differences, hence the whitelist.
     * This field is only server-side metadata; the file name shown in messages comes from the message's extra.fileName, so sanitizing doesn't affect the UI,
     * nor does it participate in fileId (derived from the file content hash), so instant upload/resume hits are unaffected.
     */
    private fun sanitizeFileName(fileName: String): String {
        return fileName.replace(unsafeFileNameChars, "_").take(200)
    }

    /**
     * Step 3: PUTs the chunk data to the presigned URL.
     * Presigned URLs point directly to object storage without business auth, so the shared OkHttpClient is used.
     */
    fun putChunkToPresignedUrl(presignedUrl: String, chunkData: ByteArray): Boolean {
        val requestBody = chunkData.toRequestBody("application/octet-stream".toMediaType())
        val request = Request.Builder()
            .url(presignedUrl)
            .put(requestBody)
            .build()
        val partNumber = request.url.queryParameter("partNumber") ?: "unknown"
        L.i("Uploader putChunkToPresignedUrl() partNumber=$partNumber size=${chunkData.size}")
        return try {
            presignedUploadClient.newCall(request).execute().use { response ->
                val ok = response.isSuccessful
                L.i("Uploader putChunkToPresignedUrl() partNumber=$partNumber code=${response.code} ok=$ok")
                ok
            }
        } catch (e: Exception) {
            L.e(e, "Uploader putChunkToPresignedUrl() failed partNumber=$partNumber")
            false
        }
    }

    /**
     * Step 4: Notifies the server to merge once all chunks are uploaded.
     */
    suspend fun completeUpload(
        fileId: String
    ): ApiResponse<CompleteUploadResponse> {
        val request = CheckUploadFileRequest(
            fileId = fileId
        )
        L.i("Uploader FileUploadRepository completeUpload() request: $request")
        return getService<ApiService>().completeUpload(request)
    }
}
