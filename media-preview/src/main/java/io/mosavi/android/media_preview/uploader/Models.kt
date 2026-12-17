package io.mosavi.android.media_preview.uploader

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import io.mosavi.android.sdk.model.req.FilePurpose
import io.mosavi.android.sdk.model.res.FileUploadRes
import io.mosavi.android.sdk.util.RemoteConfigUtils
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.util.Locale
import java.util.UUID

internal data class UploadRequest(
    val fileUri: Uri,
    val fileName: String? = null,
    val mimeType: String? = null,
    val fileUseType: FilePurpose = FilePurpose.CHAT,
    val uploadId: String = UUID.randomUUID().toString(),
    val encrypt: Boolean = true,
    val thumbnailFile: File? = null,
)

/**
 * MIME whitelist for the ISO Base Media File Format (ISO/IEC 14496-12) family.
 * Only these containers may put moov (including the sample table) at the end of the file, forcing the receiver
 * to download the whole file before decoding -- which is what this faststart preprocessing solves.
 * Other video containers (WebM/MKV/AVI/FLV/MPEG-TS/WMV/OGV) don't have an equivalent issue and pass through directly.
 */
private val ISO_BMFF_VIDEO_MIMES = setOf(
    "video/mp4",
    "video/quicktime",
    "video/3gpp",
    "video/3gpp2",
)

internal fun UploadRequest.shouldPreprocessVideoUpload(mimeType: String): Boolean {
    // Use Locale.ROOT to avoid the default locale's case rules interfering (e.g. "I" -> "ı" in Turkish)
    return encrypt &&
            fileUseType == FilePurpose.CHAT &&
            mimeType.lowercase(Locale.ROOT) in ISO_BMFF_VIDEO_MIMES
}

data class UploadTask(
    val uploadId: String,
    val fileUri: Uri,
    val fileName: String,
    val fileSize: Long,
    val fileUseType: FilePurpose = FilePurpose.CHAT,
    val fileSha256: String,
    val chunks: List<ChunkInfo>,
    val statusFlow: Flow<UploadStatus>,
)

class ChunkInfo(
    val chunkIndex: Int,
    val startOffset: Long,
    val chunkSize: Long,
    val data: ByteArray
) {
    override fun toString(): String {
        return "ChunkInfo(chunkIndex=$chunkIndex, startOffset=$startOffset, " +
                "chunkSize=$chunkSize, data.size=${data.size})"
    }
}

sealed class UploadResult {
    data class Success(
        val uploadId: String,
        val data: FileUploadRes
    ) : UploadResult()

    data class Failed(
        val uploadId: String,
        val code: Int = -1,
        val message: String = "",
        val error: Throwable
    ) : UploadResult()

    data class Cancelled(val uploadId: String) : UploadResult()

    companion object {
        const val CODE_ENCRYPTED_FILE_SALT_MISSING = -20001

        fun missingEncryptedFileSaltFailure(
            uploadId: String,
            message: String = "encryptedFileSalt is empty or invalid",
            error: Throwable = IllegalStateException(message),
        ): Failed = Failed(
            uploadId = uploadId,
            code = CODE_ENCRYPTED_FILE_SALT_MISSING,
            message = message,
            error = error,
        )
    }
}

sealed class UploadStatus {
    data class Queued(val uploadId: String) : UploadStatus()
    data class Preparing(val uploadId: String) : UploadStatus()
    data class Completed(val result: UploadResult) : UploadStatus()
}

/**
 * @param nonVideoChunkSize  Chunk size for regular files, 5 MB by default
 * @param videoSubChunkSize  Encrypted sub-chunk size for video files, 1 MB by default; the number of sub-chunks per upload part is computed dynamically
 *                           to meet S3's requirement that non-final parts are >= 5 MiB
 * @param maxConcurrentTasks Default concurrency limit for active uploading files; chunk PUTs share a global concurrency pool
 */
internal data class UploadConfig(
    val nonVideoChunkSize: Long = ChunkReader.NON_VIDEO_CHUNK_SIZE,
    val videoSubChunkSize: Long = ChunkReader.VIDEO_SUB_CHUNK_SIZE,
    val maxConcurrentTasks: Int = DEFAULT_MAX_CONCURRENT_TASKS,
) {
    companion object {
        const val DEFAULT_MAX_CONCURRENT_TASKS = 3

        /**
         * Dynamically computes the maximum concurrency from currently available memory: availableMem * 30% / nonVideoChunkSize
         * The result is clamped to [1, 5]. The divisor uses the actual (remotely configurable) regular file chunk size,
         * so the memory budget matches the real in-flight chunk usage.
         */
        fun calcMaxConcurrentTasks(
            context: Context,
            nonVideoChunkSizeBytes: Long = resolveNonVideoChunkSizeBytes(),
        ): Int {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            val budgetBytes = (memInfo.availMem * 0.3).toLong()
            val calculated = (budgetBytes / nonVideoChunkSizeBytes.coerceAtLeast(1L)).toInt()
            return calculated.coerceIn(1, 5)
        }

        /** Regular file chunk size (bytes), from the remote config `upload_chunk_size` (MB). */
        private fun resolveNonVideoChunkSizeBytes(): Long =
            RemoteConfigUtils.getUploadFileConfig().uploadChunkSize.toLong() * 1024L * 1024L

        /**
         * Builds an UploadConfig from remote config:
         * - `upload_chunk_size` (MB)→ [nonVideoChunkSize]
         * - `upload_chunk_size_for_video` (MB)→ [videoSubChunkSize]
         * - [maxConcurrentTasks] is computed dynamically from available memory and [nonVideoChunkSize]
         */
        fun fromRemoteConfig(context: Context): UploadConfig {
            val remote = RemoteConfigUtils.getUploadFileConfig()
            val nonVideoChunkSize = remote.uploadChunkSize.toLong() * 1024L * 1024L
            return UploadConfig(
                nonVideoChunkSize = nonVideoChunkSize,
                videoSubChunkSize = remote.uploadChunkSizeForVideo.toLong() * 1024L * 1024L,
                maxConcurrentTasks = calcMaxConcurrentTasks(context, nonVideoChunkSize),
            )
        }
    }
}

internal data class PendingUpload(
    val context: Context,
    val uploadId: String,
    val fileUri: Uri,
    val fileName: String?,
    val fileUseType: FilePurpose?,
    val encrypt: Boolean = true,
    val thumbnailFile: File? = null,
)

// Network DTOs moved to io.mosavi.android.media_preview.model.UploadDtos
// Reason: to match the global `**.model.**` keep rule, so reflective Moshi can still find properties after R8 obfuscates field names.
