package io.mosavi.android.media_preview.uploader

import android.content.Context
import android.net.Uri

internal interface VideoUploadPreprocessor {
    suspend fun preprocess(
        context: Context,
        uploadRequest: UploadRequest,
        fileName: String,
        mimeType: String,
    ): ProcessedUploadSource
}

internal class NoOpVideoUploadPreprocessor : VideoUploadPreprocessor {
    override suspend fun preprocess(
        context: Context,
        uploadRequest: UploadRequest,
        fileName: String,
        mimeType: String,
    ): ProcessedUploadSource {
        return ProcessedUploadSource(fileUri = uploadRequest.fileUri)
    }
}

internal class ProcessedUploadSource(
    val fileUri: Uri,
    val isTemporaryFile: Boolean = false,
    private val cleanupAction: (() -> Unit)? = null,
) {
    fun cleanup() {
        cleanupAction?.invoke()
    }
}
