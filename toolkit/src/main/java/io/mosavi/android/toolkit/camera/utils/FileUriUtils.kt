package io.mosavi.android.toolkit.camera.utils

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.File

object FileUriUtils {

    /**
     * Gets the file size (in bytes) for a file:// Uri.
     * Only works with File-type URIs, not content URIs.
     * Returns null if the file doesn't exist or can't be accessed.
     */
    fun getFileSizeFromFileUri(uri: Uri): Long? {
        try {
            if (uri.scheme != "file") {
                Log.w("UriUtils", "Uri scheme is not 'file': $uri")
                return null
            }

            val path = uri.path
            if (path.isNullOrEmpty()) {
                Log.w("UriUtils", "Uri path is null or empty: $uri")
                return null
            }

            val file = File(path)
            if (file.exists()) {
                return file.length()
            } else {
                Log.w("UriUtils", "File does not exist: $path")
                return null
            }
        } catch (e: Exception) {
            Log.e("UriUtils", "Failed to get file size from Uri: $uri", e)
            return null
        }
    }
}
