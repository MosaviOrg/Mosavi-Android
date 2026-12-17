package io.mosavi.android.sdk.cache

import androidx.core.net.toUri
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.nostr.data.utils.Sha256Utils
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toHexString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Global mapping from file URLs to local paths
 * Account-independent, keyed only by the sha256 of the http url
 */
object FileCacheManager {

    private val cacheDirFile: File by lazy {
        val f = File(MossSDK.getContext().cacheDir, "/file_cache")
        return@lazy f
    }

    /**
     * Writes the cached file path
     * @param url The file's http url
     * @param localPath Local path
     */
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    fun writeFileMap(url: String, localPath: String) {
        scope.launch {
            try {
                if (!cacheDirFile.exists()) {
                    cacheDirFile.mkdirs()
                }
                val file = File(cacheDirFile, Sha256Utils.digest(url.toByteArray()).toHexString())
                file.writeText(localPath)
            } catch (e: Exception) {
                L.e(e)
            }
        }
    }

    /**
     *
     * Gets the cached file path (checks that the local file exists); returns the local path if it exists, otherwise null
     * @param url The file's http url
     */
    fun getLocalPath(url: String?): String? {
        try {
            if (url == null) return null
            val file = File(cacheDirFile, Sha256Utils.digest(url.toByteArray()).toHexString())
            if (file.exists()) {
                val content = file.readText()
                if (content.startsWith("content://")) {
                    try {
                        MossSDK.getContext().contentResolver.openInputStream(content.toUri())
                            ?.close()
                        return content
                    } catch (e: Exception) {
                        L.e(e)
                        return null
                    }
                } else {
                    return if (File(content).exists()) {
                        content
                    } else {
                        null
                    }
                }
            } else {
                return null
            }
        } catch (e: Exception) {
            L.e("getLocalPath", e)
            return null
        }
    }

}