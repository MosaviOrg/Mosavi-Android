package io.mosavi.android.toolkit.camera.utils

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import io.mosavi.android.media_preview.util.FileSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

object MediaSaver {

    enum class MediaType {
        IMAGE, VIDEO
    }

    fun saveToGallery(
        context: Context,
        srcFile: File,
        type: MediaType,
        mimeType: String = when (type) {
            MediaType.IMAGE -> "image/jpeg"
            MediaType.VIDEO -> "video/mp4"
        }
    ): Uri? {
        return try {
            val resolver = context.contentResolver
            val appName = FileSaver.FILE_APP_DIR
            val name = SimpleDateFormat("yyyy-MM-dd-HH-mm-ss-SSS", Locale.US)
                .format(System.currentTimeMillis())

            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        when (type) {
                            MediaType.IMAGE -> "Pictures/$appName"
                            MediaType.VIDEO -> "Movies/$appName"
                        }
                    )
                }
            }

            val collectionUri = when (type) {
                MediaType.IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                MediaType.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }

            val uri = resolver.insert(collectionUri, contentValues)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { outputStream ->
                    srcFile.inputStream().use { inputStream ->
                        inputStream.copyTo(outputStream)
                    }
                }
            }
            uri
        } catch (e: Exception) {
            Log.e("MediaSaver", "Failed to save media file", e)
            null
        }
    }

    suspend fun saveToGalleryAsync(
        context: Context,
        srcFile: File,
        type: MediaType,
        mimeType: String = when (type) {
            MediaType.IMAGE -> "image/jpeg"
            MediaType.VIDEO -> "video/mp4"
        }
    ): Uri? = withContext(Dispatchers.IO) {
        saveToGallery(
            context,
            srcFile,
            type,
            mimeType
        )
    }

    fun saveImage(context: Context, file: File): Uri? =
        saveToGallery(
            context,
            file,
            MediaType.IMAGE
        )

    fun saveVideo(context: Context, file: File): Uri? =
        saveToGallery(
            context,
            file,
            MediaType.VIDEO
        )

    suspend fun saveImageAsync(context: Context, file: File): Uri? =
        saveToGalleryAsync(
            context,
            file,
            MediaType.IMAGE
        )

    suspend fun saveVideoAsync(context: Context, file: File): Uri? =
        saveToGalleryAsync(
            context,
            file,
            MediaType.VIDEO
        )
}