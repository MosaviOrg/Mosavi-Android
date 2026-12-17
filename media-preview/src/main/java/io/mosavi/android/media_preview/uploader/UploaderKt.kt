package io.mosavi.android.media_preview.uploader

import android.app.Notification
import android.app.Service
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.app.ServiceCompat
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.coroutines.DefaultDispatcherProvider
import io.mosavi.android.sdk.model.req.FilePurpose
import io.mosavi.android.sdk.model.res.ApiResponse
import io.mosavi.android.sdk.model.res.FileUploadRes
import io.mosavi.android.sdk.model.res.isSuccess
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

internal fun ApiResponse<FileUploadRes>.isSliceUploadSuccess(): Boolean {
    return this.code == 0 || this.code == 1
}

internal fun ApiResponse<FileUploadRes>.asUploadResult(uploadId: String): UploadResult {
    return if (isSuccess() && data != null) {
        UploadResult.Success(
            uploadId = uploadId,
            data = data!!
        )
    } else {
        UploadResult.Failed(
            uploadId = uploadId,
            code = code,
            message = msg,
            error = Exception(msg)
        )
    }
}

fun File.upload(
    fileUseType: FilePurpose? = null,
    thumbnailFile: File? = null,
): UploadTask {
    return FileUploadManager.getInstance(MossSDK.getContext()).uploadFile(
        fileUri = Uri.fromFile(this),
        fileName = this.name,
        fileUseType = fileUseType,
        thumbnailFile = thumbnailFile,
    )
}

fun Context.uploadFile(
    file: File,
    fileName: String? = null,
    fileUseType: FilePurpose? = null,
    thumbnailFile: File? = null,
): UploadTask {
    return FileUploadManager.getInstance(this).uploadFile(
        fileUri = Uri.fromFile(file),
        fileName = fileName,
        fileUseType = fileUseType,
        thumbnailFile = thumbnailFile,
    )
}

fun Context.uploadFile(
    fileUri: Uri,
    fileName: String? = null,
    fileUseType: FilePurpose? = null,
    thumbnailFile: File? = null,
): UploadTask {
    return FileUploadManager.getInstance(this).uploadFile(
        fileUri = fileUri,
        fileName = fileName,
        fileUseType = fileUseType,
        thumbnailFile = thumbnailFile,
    )
}

fun Uri.upload(
    fileName: String? = null,
    fileUseType: FilePurpose? = null,
    thumbnailFile: File? = null,
): UploadTask {
    val context = MossSDK.getContext()
    return FileUploadManager.getInstance(context).uploadFile(
        fileUri = this,
        fileName = fileName ?: this.getFileName(context),
        fileUseType = fileUseType,
        thumbnailFile = thumbnailFile,
    )
}

fun Context.uploadFiles(fileUris: List<Uri>): List<UploadTask> {
    return FileUploadManager.getInstance(this).uploadMultipleFiles(fileUris)
}

/**
 * Single source of truth for whether an upload needs end-to-end encryption. Currently only chat files ([FilePurpose.CHAT]) are encrypted.
 * Shared by [FileUploadManager] and [File.uploadSilently] to avoid the encryption policy drifting between two copies.
 */
internal fun FilePurpose?.requiresEncryption(): Boolean = this == FilePurpose.CHAT

/**
 * Silent upload: runs the chunked upload directly in the caller's process, **without starting a foreground service or posting any upload notification**.
 *
 * For small files like feedback logs/images where "the user stays in the foreground and shouldn't be disturbed by notifications". Differences from [File.upload]:
 * - [File.upload] goes through [FileUploadService] (a foreground service), which Android forces to show a notification, so it can't be silent;
 * - This method drives [FileUploader] directly; the returned cold flow emits [UploadStatus.Preparing], then ends with a single
 *   [UploadStatus.Completed] and completes (so callers can await the result with `first { it is Completed }`).
 *
 * The lifecycle is bound to the caller's coroutine scope: cancelling the scope aborts it, **with no resumable upload**. The encryption policy matches
 * [FileUploadManager] (only [FilePurpose.CHAT] is encrypted).
 */
fun File.uploadSilently(fileUseType: FilePurpose? = null): Flow<UploadStatus> {
    val context = MossSDK.getContext()
    // Create the pool and uploader from the same config to avoid re-reading remote config and concurrency drift
    val uploadConfig = UploadConfig.fromRemoteConfig(context)
    val uploader = FileUploader(
        context = context,
        dispatchers = DefaultDispatcherProvider,
        chunkUploadPool = ChunkUploadPool(uploadConfig.maxConcurrentTasks),
        uploadConfig = uploadConfig,
    )
    return uploader.uploadFile(
        UploadRequest(
            fileUri = Uri.fromFile(this),
            fileName = name,
            fileUseType = fileUseType ?: FilePurpose.CHAT,
            encrypt = fileUseType.requiresEncryption(),
        )
    )
}

internal suspend fun Uri.calculateSha256(context: Context): String = withContext(Dispatchers.IO) {
    val digest = MessageDigest.getInstance("SHA-256")
    context.contentResolver.openInputStream(this@calculateSha256)?.use { inputStream ->
        val buffer = ByteArray(8192)
        var bytesRead: Int
        while (inputStream.read(buffer).also { bytesRead = it } != -1) {
            digest.update(buffer, 0, bytesRead)
        }
    }
    digest.digest().joinToString("") { "%02x".format(it) }
}

internal fun Uri.parseFileInfo(
    context: Context,
    fileName: String? = null,
    mimeType: String? = null,
): Triple<String, Long, String> {
    if (this.scheme == "file") {
        try {
            val file = File(this.path ?: "")
            if (file.exists()) {
                val name = fileName ?: file.name.takeIf { it.isNotBlank() } ?: "unknown"
                val size = file.length()
                val mime = mimeType ?: file.extension.getMimeTypeFromExtension() ?: "application/octet-stream"
                L.d("Uploader parseFileInfo() file mode: name=$name, size=$size, mime=$mime")
                return Triple(name, size, mime)
            }
        } catch (e: Exception) {
            L.e(e, "Uploader parseFileInfo() file mode failed: ${e.message}")
        }
    }

    try {
        val cursor = context.contentResolver.query(
            this,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null, null, null
        )
        L.d("Uploader parseFileInfo() cursor: $cursor")

        cursor?.use {
            val nameIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = it.getColumnIndex(OpenableColumns.SIZE)

            if (it.moveToFirst()) {
                val name = fileName ?: it.getString(nameIndex)?.takeIf { it.isNotBlank() } ?: "unknown"
                val size = it.getLong(sizeIndex)
                val mime = mimeType ?: context.contentResolver.getType(this@parseFileInfo) ?: "application/octet-stream"
                L.d("Uploader parseFileInfo() contentResolver mode: name=$name, size=$size, mime=$mime")
                return Triple(name, size, mime)
            }
        }
    } catch (e: Exception) {
        L.w(e, "Uploader parseFileInfo() contentResolver failed: ${e.message}")
    }

    // Default result
    val defaultName = fileName ?: "unknown"
    val defaultSize = 0L
    val defaultMime = mimeType ?: "application/octet-stream"
    L.d("Uploader parseFileInfo() using defaults: name=$defaultName, size=$defaultSize, mime=$defaultMime")
    return Triple(defaultName, defaultSize, defaultMime)
}

private fun Uri.getFileName(
    context: Context,
    defaultName: String = "unknown",
): String {
    // For the file:// scheme, get it directly from the file path
    if (this.scheme == "file") {
        try {
            val file = File(this.path ?: "")
            if (file.exists()) {
                val name = file.name.takeIf { it.isNotBlank() } ?: defaultName
                L.d("Uploader getFileName() file mode: name=$name")
                return name
            }
        } catch (e: Exception) {
            L.e(e, "Uploader getFileName() file mode failed: ${e.message}")
        }
    }

    try {
        val cursor = context.contentResolver.query(
            this,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null, null, null
        )
        L.d("Uploader getFileName() cursor: $cursor")

        cursor?.use {
            val nameIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)

            if (it.moveToFirst()) {
                val name = it.getString(nameIndex)?.takeIf { it.isNotBlank() } ?: defaultName
                L.d("Uploader getFileName() contentResolver mode: name=$name")
                return name
            }
        }
    } catch (e: Exception) {
        L.w(e, "Uploader getFileName() contentResolver failed: ${e.message}")
    }

    // Try to get the file name from the Uri's lastPathSegment
    try {
        val lastSegment = this.lastPathSegment
        if (!lastSegment.isNullOrBlank()) {
            val name = lastSegment.takeIf { it.isNotBlank() } ?: defaultName
            L.d("Uploader getFileName() lastPathSegment mode: name=$name")
            return name
        }
    } catch (e: Exception) {
        L.w(e, "Uploader getFileName() lastPathSegment failed: ${e.message}")
    }

    // Return the default name
    L.d("Uploader getFileName() using default: name=$defaultName")
    return defaultName
}

private fun String?.getMimeTypeFromExtension(): String? {
    return when (this?.lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "pdf" -> "application/pdf"
        "txt" -> "text/plain"
        "mp4" -> "video/mp4"
        "mp3" -> "audio/mpeg"
        "zip" -> "application/zip"
        "json" -> "application/json"
        "xml" -> "application/xml"
        else -> null
    }
}

@Throws(IOException::class)
internal fun Uri.readNonVideoChunks(
    context: Context,
    chunkSize: Long = ChunkReader.NON_VIDEO_CHUNK_SIZE,
): List<ChunkInfo> {
    return context.contentResolver.openInputStream(this)?.let { stream ->
        ChunkReader.readNonVideoChunks(stream, chunkSize)
    } ?: throw IOException("Failed to open Uri: $this")
}

@Throws(IOException::class)
internal fun Uri.readVideoChunks(
    context: Context,
    subChunkSize: Long = ChunkReader.VIDEO_SUB_CHUNK_SIZE,
    subChunksPerChunk: Int = ChunkReader.VIDEO_SUB_CHUNKS_PER_CHUNK,
): List<ChunkInfo> {
    return context.contentResolver.openInputStream(this)?.let { stream ->
        ChunkReader.readVideoChunks(stream, subChunkSize, subChunksPerChunk)
    } ?: throw IOException("Failed to open Uri: $this")
}

internal val UploadStatus.uploadId: String
    get() = when (this) {
        is UploadStatus.Queued -> uploadId
        is UploadStatus.Preparing -> uploadId
        is UploadStatus.Completed -> result.uploadId
    }

internal val UploadResult.uploadId: String
    get() = when (this) {
        is UploadResult.Success -> uploadId
        is UploadResult.Failed -> uploadId
        is UploadResult.Cancelled -> uploadId
    }

suspend fun UploadStatus.fold(
    onQueued: (suspend (UploadStatus.Queued) -> Unit)? = null,
    onPreparing: (suspend (UploadStatus.Preparing) -> Unit)? = null,
    onSuccess: (suspend (UploadResult.Success) -> Unit)? = null,
    onFailed: (suspend (UploadResult.Failed) -> Unit)? = null,
    onCancelled: (suspend (UploadResult.Cancelled) -> Unit)? = null,
) {
    when (this) {
        is UploadStatus.Queued -> onQueued?.invoke(this)
        is UploadStatus.Preparing -> onPreparing?.invoke(this)
        is UploadStatus.Completed -> {
            when (result) {
                is UploadResult.Success -> onSuccess?.invoke(result)
                is UploadResult.Failed -> onFailed?.invoke(result)
                is UploadResult.Cancelled -> onCancelled?.invoke(result)
            }
        }
    }
}

suspend fun UploadTask.observeStatus(
    onSuccess: (suspend (UploadResult.Success) -> Unit)? = null,
    onFailed: (suspend (UploadResult.Failed) -> Unit)? = null,
) {
    statusFlow.collect { status ->
        L.d("Uploader UploadTask observeStatus() status: $status")
        status.fold(
            onSuccess = onSuccess,
            onFailed = onFailed
        )
    }
}

fun UploadTask.observeStatus(
    scope: CoroutineScope,
    onSuccess: ((UploadResult.Success) -> Unit)? = null,
    onFailed: ((UploadResult.Failed) -> Unit)? = null,
): Job {
    return scope.launch {
        statusFlow.collect { status ->
            L.d("Uploader UploadTask observeStatus() status: $status")
            status.fold(
                onSuccess = { result ->
                    onSuccess?.invoke(result)
                },
                onFailed = { result ->
                    onFailed?.invoke(result)
                }
            )
        }
    }
}

internal fun Service.startForegroundSafely(
    notificationId: Int,
    notification: Notification,
    foregroundServiceType: Int = 0
) {
    try {
        ServiceCompat.startForeground(this, notificationId, notification, foregroundServiceType)
    } catch (throwable: Throwable) {
        L.e(throwable, "Uploader Service Failed to start foreground service")
        throw throwable
    }
}

internal fun Service.stopForegroundSafely(
    startId: Int,
    @ServiceCompat.StopForegroundFlags
    flags: Int = ServiceCompat.STOP_FOREGROUND_REMOVE,
    stopService: Boolean = true
) {
    try {
        ServiceCompat.stopForeground(this, flags)
    } catch (throwable: Throwable) {
        L.e(throwable, "Uploader Service Failed to stop foreground service")
    } finally {
        if (stopService) {
            stopSelf(startId)
        }
    }
}

internal fun Service.stopForegroundSafely(
    @ServiceCompat.StopForegroundFlags
    flags: Int = ServiceCompat.STOP_FOREGROUND_REMOVE,
    stopService: Boolean = false
) {
    try {
        ServiceCompat.stopForeground(this, flags)
    } catch (throwable: Throwable) {
        L.e(throwable, "Uploader Service Failed to stop foreground service")
    } finally {
        if (stopService) {
            stopSelf()
        }
    }
}
