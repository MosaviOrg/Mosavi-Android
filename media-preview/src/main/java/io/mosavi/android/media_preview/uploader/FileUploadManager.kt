package io.mosavi.android.media_preview.uploader

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import io.mosavi.android.sdk.model.req.FilePurpose
import kotlinx.coroutines.flow.Flow
import java.io.File

class FileUploadManager private constructor(private val context: Context) {

    companion object {
        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var INSTANCE: FileUploadManager? = null

        fun getInstance(context: Context): FileUploadManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: FileUploadManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    // Single file upload - returns the upload ID and status flow
    fun uploadFile(
        fileUri: Uri,
        fileName: String? = null,
        fileUseType: FilePurpose? = null,
        thumbnailFile: File? = null,
    ): UploadTask {
        val encrypt = fileUseType.requiresEncryption()
        val uploadId = FileUploadServiceManager.startUpload(
            context = context,
            fileUri = fileUri,
            fileName = fileName,
            fileUseType = fileUseType,
            encrypt = encrypt,
            thumbnailFile = thumbnailFile,
        )

        val statusFlow = UploadStatusObserver.observeUpload(uploadId)

        return UploadTask(
            uploadId = uploadId,
            fileUri = fileUri,
            fileName = fileName ?: "UnKnown",
            fileSize = 0L,
            fileUseType = fileUseType ?: FilePurpose.CHAT,
            fileSha256 = "",
            chunks = emptyList(),
            statusFlow = statusFlow
        )
    }

    // Multiple file upload - returns the list of upload tasks
    fun uploadMultipleFiles(
        fileUris: List<Uri>,
        fileNames: List<String>? = null,
        fileUseTypes: List<FilePurpose>? = null,
    ): List<UploadTask> {
        return fileUris.mapIndexed { index, uri ->
            uploadFile(
                uri,
                fileNames?.getOrNull(index),
                fileUseTypes?.getOrNull(index)
            )
        }
    }

    // Batch upload
    fun uploadFiles(vararg uploads: Pair<Uri, String?>): List<UploadTask> {
        return uploads.map { (uri, fileName) ->
            uploadFile(uri, fileName)
        }
    }

    // Cancel an upload
    fun cancelUpload(uploadId: String) {
        FileUploadService.cancelUpload(context, uploadId)
    }

    // Cancel all uploads
    fun cancelAllUploads() {
        FileUploadService.cancelAllUploads(context)
    }

    // Observe all upload statuses
    fun observeAllUploads(): Flow<UploadStatus> {
        return UploadStatusObserver.observeAllUploads()
    }

    /**
     * Dynamically adjusts the concurrency limit for active uploading files (default [UploadConfig.DEFAULT_MAX_CONCURRENT_TASKS]).
     * Chunk-level PUTs share a global concurrency pool; the file-level limit controls how many tasks enter prepare/producer.
     * Takes effect immediately for tasks that start waiting after the change.
     */
    fun setMaxConcurrentTasks(max: Int) {
        FileUploadService.setMaxConcurrentTasks(context, max)
    }
}
