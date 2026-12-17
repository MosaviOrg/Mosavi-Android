package io.mosavi.android.media_preview.uploader

import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.concurrent.ConcurrentHashMap

/**
* Upload status observer
*
* Manages and dispatches status changes during file uploads, offering two ways to observe:
* 1. Observe status changes of all upload tasks
* 2. Observe status changes of a specific upload task
*
* Supported upload statuses: preparing, uploading, finished (succeeded/failed/cancelled)
*
* Uses the singleton pattern to keep global state consistent and manage resources efficiently
*/
internal object UploadStatusObserver {
    private val _uploadStatusFlow = MutableSharedFlow<UploadStatus>(replay = 1)
    private val uploadStatusFlow = _uploadStatusFlow.asSharedFlow()

    // Status flow for each upload ID
    private val statusStreams = ConcurrentHashMap<String, MutableSharedFlow<UploadStatus>>()

    fun emitStatus(status: UploadStatus) {
        _uploadStatusFlow.tryEmit(status)

        // Also emit to the corresponding per-upload flow
        val uploadId = status.uploadId

        statusStreams[uploadId]?.tryEmit(status)
    }

    fun observeUpload(uploadId: String): Flow<UploadStatus> {
        return statusStreams.getOrPut(uploadId) {
            MutableSharedFlow(replay = 1)
        }.asSharedFlow()
    }

    fun observeAllUploads(): Flow<UploadStatus> {
        return uploadStatusFlow
    }

    fun removeUploadStream(uploadId: String) {
        L.d("Uploader UploadStatusObserver removeUploadStream() uploadId: $uploadId")
        statusStreams.remove(uploadId)
        L.d("Uploader UploadStatusObserver removeUploadStream() " +
                "statusStreams.keys: ${statusStreams.keys}")
    }

    fun clearAllUploadStreams() {
        statusStreams.clear()
        L.d("Uploader UploadStatusObserver clearAllUploadStreams() " +
                "statusStreams.keys: ${statusStreams.keys}")
    }
}
