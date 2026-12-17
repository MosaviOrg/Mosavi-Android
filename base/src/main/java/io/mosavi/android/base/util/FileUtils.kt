package io.mosavi.android.base.util

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.util.L
import java.io.File

object FileUtils {

    fun fileToContentUri(file: File): Uri? {
        return try {
            val context = MossSDK.getContext()
            FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", file
            )
        } catch (e: IllegalArgumentException) {
            e.printStackTrace()
            null
        }
    }

    fun getMimeType(uri: Uri): String? {
        return MossSDK.getContext().contentResolver.getType(uri)
    }

    fun isImage(uri: Uri): Boolean {
        return getMimeType(uri)?.startsWith("image/") == true
    }

    fun isVideo(uri: Uri): Boolean {
        return getMimeType(uri)?.startsWith("video/") == true
    }

    fun getFileName(uri: Uri): String? {
        try {
            val cursor = MossSDK.getContext().contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )
            return cursor?.use {
                if (it.moveToFirst()) {
                    val sizeIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (sizeIndex != -1) {
                        it.getString(sizeIndex)
                    } else {
                        null
                    }
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            return null
        }
    }

    fun getFileDescriptorSize(uri: Uri): Long? {
        try {
            MossSDK.getContext().contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                val length = afd.length
                if (length > 0) return length
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    /**
     * Accesses the source file once, checking both readability and file size. May block (cloud providers may trigger a download),
     * so calling on an IO thread is recommended.
     *
     * - Returns null: the URI can't be opened (unreadable / permission revoked / provider error)
     * - Returns 0: readable but empty
     * - Returns a positive number: readable with a known size
     *
     * Better than query(SIZE) followed by openInputStream, which accesses twice and on extreme providers (e.g. Google
     * Photos REQUIRE_ORIGINAL) doubles IPC / triggers downloads.
     */
    fun openReadableSize(context: Context, uri: Uri): Long? {
        return try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                val len = afd.length
                if (len == AssetFileDescriptor.UNKNOWN_LENGTH) {
                    afd.parcelFileDescriptor.statSize.takeIf { it >= 0 }
                } else {
                    len
                }
            }
        } catch (e: Exception) {
            L.e(e)
            null
        }
    }

    fun getFileSize(uri: Uri): Long? {
        try {
            val cursor = MossSDK.getContext().contentResolver.query(
                uri, arrayOf(OpenableColumns.SIZE), null, null, null
            )
            return cursor?.use {
                if (it.moveToFirst()) {
                    val sizeIndex = it.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex > 0) {
                        it.getLong(sizeIndex)
                    } else {
                        getFileDescriptorSize(uri)
                    }
                } else {
                    getFileDescriptorSize(uri)
                }
            }
        } catch (e: Exception) {
            L.e(e)
            return getFileDescriptorSize(uri)
        }
    }

    fun formatFileSize(sizeInBytes: Long): String {
        val sizeInKB = sizeInBytes / 1024.0
        return if (sizeInKB >= 100) {
            // If larger than 100KB, show in MB
            val sizeInMB = sizeInKB / 1024.0
            String.format("%.2f MB", sizeInMB)
        } else {
            // Otherwise show in KB
            String.format("%.2f KB", sizeInKB)
        }
    }

    fun deleteAllAppFiles() {
        val filesDir = MossSDK.getContext().filesDir
        if (filesDir.exists() && filesDir.isDirectory) {
            filesDir.listFiles()?.forEach { file ->
                deleteFileOrDir(file)
            }
        }
    }

    fun writeUriToCache(uri: Uri, fileName: String): String? {
        val context = MossSDK.getContext()
        val cacheDir = File(context.cacheDir, "share")

        if (!cacheDir.exists()) {
            cacheDir.mkdirs()
        }

        try {
            val file = File(cacheDir, fileName)

            // If the file already exists, return the path directly
            if (file.exists()) {
                L.d("writeUriToCacheFile() file already exists: ${file.absolutePath}")
                return file.absolutePath
            }

            // Read the Uri content and write it to the file
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                file.outputStream().use { outputStream ->
                    inputStream.copyTo(outputStream)
                }
            }

            L.d("writeUriToCacheFile() success: ${file.absolutePath}")
            return file.absolutePath
        } catch (e: Exception) {
            L.e(e, "writeUriToCacheFile() failed: ${e.message}")
            return null
        }
    }

    fun writeShareCacheFile(fileName: String, content: ByteArray): String {
        val cacheDir = File(MossSDK.getContext().cacheDir, "share")
        if (!cacheDir.exists()) {
            cacheDir.mkdirs()
        }
        val file = File(cacheDir, fileName)
        if (!file.exists()) {
            file.writeBytes(content)
        }
        return file.absolutePath
    }

    private fun deleteFileOrDir(file: File) {
        val excludeFiles = setOf("mmkv", "mmkv.crc")
        if (file.isDirectory) {
            file.listFiles()?.forEach { child ->
                deleteFileOrDir(child) // Recursively delete children
            }
            // Delete the empty directory
            if (file.listFiles().isNullOrEmpty()) {
                file.delete()
            }
        } else {
            if (file.name !in excludeFiles) {
                file.delete()
            }
        }
    }

    /**
     * Checks whether the file at the path is readable
     * @param path file path or content://
     * @return true if readable, false otherwise
     */
    fun canRead(path: String): Boolean {
        return if (path.startsWith("content://")) {
            isUriFileReadable(MossSDK.getContext(), path.toUri())
        } else {
            canRead(File(path))
        }
    }

    fun isUriFileReadable(context: Context, uri: Uri): Boolean {
        return try {
            context.contentResolver.openInputStream(uri)?.use {
                it.read() // Try reading a little
                true
            } ?: false
        } catch (e: Exception) {
            false
        }
    }

    fun canRead(file: File?): Boolean {
        return file != null && file.exists() && file.isFile && file.canRead()
                && canActuallyRead(file)
    }

    private fun canActuallyRead(file: File): Boolean {
        return try {
            file.inputStream().use {
                it.read() // Try reading a little
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Looks up the local file for [url] in the Coil disk cache. The returned File points into the disk cache's internal storage,
     * and its bytes are the raw response body (for encrypted images, the decrypted plaintext after the CoilUtils interceptor replaced it).
     *
     * Uses `use {}` internally to make sure the [coil.disk.DiskCache.Snapshot] is closed, so LRU eviction isn't blocked.
     * After closing, the File path still points to the same cache file; callers should only check whether it exists, or immediately reload with Coil
     * (Coil opens its own snapshot again).
     */
    @OptIn(ExperimentalCoilApi::class)
    fun tryReadCoilCacheFile(url: Any?): File? {
        if (url !is String? || url.isNullOrEmpty()) return null
        val cache = MossSDK.getContext().imageLoader.diskCache ?: return null
        return cache.openSnapshot(url)?.use { it.data.toFile().takeIf(File::exists) }
    }
}
