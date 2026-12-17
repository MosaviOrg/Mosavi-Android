package io.mosavi.android.toolkit.camera

import android.net.Uri
import android.os.Parcelable
import io.mosavi.android.toolkit.camera.utils.ByteUtils
import kotlinx.parcelize.Parcelize
import java.io.File

sealed class CaptureResult() {
    abstract val srcFile: File
    abstract val uri: Uri
    abstract val sizeInBytes: Long
    abstract val formattedSize: String
    abstract val mediaSize: MediaSize

    @Parcelize
    data class ImageResult(
        override val srcFile: File,
        override val uri: Uri,
        override val sizeInBytes: Long,
        override val formattedSize: String,
        override val mediaSize: MediaSize,
    ) : CaptureResult(), Parcelable {

        companion object {
            fun of(
                srcFile: File,
                uri: Uri,
                sizeInBytes: Long,
                formattedSize: String = ByteUtils.formatBytes(sizeInBytes),
                mediaSize: MediaSize,
            ): ImageResult {
                return ImageResult(
                    srcFile = srcFile,
                    uri = uri,
                    sizeInBytes = sizeInBytes,
                    formattedSize = formattedSize,
                    mediaSize = mediaSize
                )
            }
        }
    }

    @Parcelize
    data class VideoResult(
        override val srcFile: File,
        override val uri: Uri,
        override val sizeInBytes: Long,
        override val formattedSize: String,
        override val mediaSize: MediaSize,
        val durationMillis: Long,
    ) : CaptureResult(), Parcelable {

        companion object {
            fun of(
                srcFile: File,
                uri: Uri,
                durationMillis: Long,
                sizeInBytes: Long,
                formattedSize: String = ByteUtils.formatBytes(sizeInBytes),
                size: MediaSize,
            ): VideoResult {
                return VideoResult(
                    srcFile = srcFile,
                    uri = uri,
                    sizeInBytes = sizeInBytes,
                    formattedSize = formattedSize,
                    mediaSize = size,
                    durationMillis = durationMillis
                )
            }
        }
    }
}

@Parcelize
data class MediaSize(
    val width: Int,
    val height: Int
) : Parcelable


data class CompressedVideo(
    val size: MediaSize,
    val uri: Uri,
    val file: File,
    val durationMillis: Long
)
