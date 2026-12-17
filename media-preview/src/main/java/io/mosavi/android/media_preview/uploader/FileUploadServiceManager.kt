package io.mosavi.android.media_preview.uploader

import android.content.Context
import android.net.Uri
import io.mosavi.android.base.util.AppLifecycleObserver
import io.mosavi.android.base.util.AppStateManager
import io.mosavi.android.sdk.model.req.FilePurpose
import io.mosavi.android.sdk.util.L
import java.io.File
import java.util.UUID

internal object FileUploadServiceManager : AppLifecycleObserver.AppStateListener {

    private val pendingUploads = mutableListOf<PendingUpload>()

    init {
        AppLifecycleObserver.addListener(this)
    }

    override fun onForeground() {
        L.i("Uploader FileUploadServiceManager App in foreground, " +
                "processing ${pendingUploads.size} pending uploads")
        pendingUploads.forEach { upload ->
            startUploadSafely(
                upload.context,
                upload.uploadId,
                upload.fileUri,
                upload.fileName,
                upload.fileUseType,
                upload.encrypt,
                upload.thumbnailFile,
            )
        }
        pendingUploads.clear()
    }

    override fun onBackground() {
        L.i("Uploader FileUploadServiceManager App in background!")
    }

    fun startUpload(
        context: Context,
        fileUri: Uri,
        fileName: String? = null,
        fileUseType: FilePurpose? = null,
        encrypt: Boolean = true,
        thumbnailFile: File? = null,
    ): String {
        val uploadId = UUID.randomUUID().toString()
        val isAppInForeground = AppLifecycleObserver.isAppInForeground &&
                AppStateManager.isAppInForeground()
        L.i("Uploader FileUploadServiceManager startUpload() " +
                "isAppInForeground: $isAppInForeground")
        if (isAppInForeground) {
            startUploadSafely(
                context = context,
                uploadId = uploadId,
                fileUri = fileUri,
                fileName = fileName,
                fileUseType = fileUseType,
                encrypt = encrypt,
                thumbnailFile = thumbnailFile,
            )
        } else {
            pendingUploads.add(
                PendingUpload(
                    context = context,
                    uploadId = uploadId,
                    fileUri = fileUri,
                    fileName = fileName,
                    fileUseType = fileUseType,
                    encrypt = encrypt,
                    thumbnailFile = thumbnailFile,
                )
            )
        }
        return uploadId
    }

    private fun startUploadSafely(
        context: Context,
        uploadId: String,
        fileUri: Uri,
        fileName: String?,
        fileUseType: FilePurpose?,
        encrypt: Boolean = true,
        thumbnailFile: File? = null,
    ) {
        return FileUploadService.startUpload(
            context = context,
            uploadId = uploadId,
            fileUri = fileUri,
            fileName = fileName,
            fileUseType = fileUseType,
            encrypt = encrypt,
            thumbnailFile = thumbnailFile,
        )
    }

    fun cleanup() {
        AppLifecycleObserver.removeListener(this)
    }
}
