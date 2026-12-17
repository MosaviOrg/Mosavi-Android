package io.mosavi.android.media_preview.model

import com.squareup.moshi.Json

/**
 * Network DTOs for chunked file uploads.
 *
 * Placed in the `media_preview.model` package to match the global keep rule in `sdk/consumer-rules.pro`
 * `-keep class io.mosavi.android.**.model.** { *; }`, so R8 doesn't obfuscate data class property names
 * and leave reflective Moshi (`moshi-kotlin`, not codegen) unable to find fields, throwing
 * `IllegalArgumentException: No property for required constructor parameter ...`.
 *
 * In-memory model classes (`UploadRequest` / `UploadTask` / `UploadStatus` / `UploadResult` / `UploadConfig`
 * / `PendingUpload` / `ChunkInfo`) aren't JSON-serialized and stay in the uploader package.
 */

data class CheckUploadFileRequest(
    @Json(name = "file_id") val fileId: String
)

data class CheckUploadFileResponse(
    val exists: Boolean,
    val path: String?,
    @Json(name = "s3_key") val key: String?
)

data class InitUploadFileRequest(
    @Json(name = "file_id") val fileId: String,
    @Json(name = "file_name") val fileName: String,
    @Json(name = "file_size") val fileSize: Long,
    @Json(name = "content_type") val contentType: String, // File MIME type (for record only)
    @Json(name = "part_size") val partSize: Long = 5242880, // 5 MB chunks by default; don't change this value by default
)

data class InitUploadFileResponse(
    @Json(name = "upload_id") val uploadId: String,
    @Json(name = "s3_key") val key: String,
    @Json(name = "total_parts") val totalParts: Int,
    @Json(name = "part_size") val partSize: Long,
    @Json(name = "completed_parts") val completedParts: List<Int>?,
    @Json(name = "presigned_urls") val presignedUrls: List<PresignedUrlData>?
)

internal fun InitUploadFileResponse.hasAllPartsUploaded(): Boolean {
    return totalParts > 0 && (completedParts?.size ?: 0) >= totalParts
}

data class PresignedUrlData(
    @Json(name = "part_number") val partNumber: Int,
    val url: String,
    @Json(name = "expires_in") val expiresIn: Int,
)

data class CompleteUploadResponse(
    @Json(name = "s3_key") val key: String,
    val path: String,
)
