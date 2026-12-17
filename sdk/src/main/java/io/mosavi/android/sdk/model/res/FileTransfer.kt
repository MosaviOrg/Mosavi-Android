package io.mosavi.android.sdk.model.res

data class FileUploadRes(
    val chunkIndex: Int,
    val uploadedChunks: List<Int>,
    val uploadId: String,
    var filePath: String?,
    val s3Key: String?,
    val cover: String?,
    /** Base64-encoded file encryption key, used for end-to-end encryption */
    val fileKey: String? = null,
    /** Thumbnail file path (the path returned by the upload API) */
    val thumbnailPath: String? = null,
)
