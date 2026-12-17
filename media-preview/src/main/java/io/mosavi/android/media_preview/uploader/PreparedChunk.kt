package io.mosavi.android.media_preview.uploader

internal class PreparedChunk(
    val partNumber: Int,
    val presignedUrl: String,
    val data: ByteArray,
)
