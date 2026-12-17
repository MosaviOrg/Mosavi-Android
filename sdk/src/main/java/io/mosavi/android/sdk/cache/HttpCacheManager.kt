package io.mosavi.android.sdk.cache

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.HttpCacheType
import io.mosavi.android.sdk.nostr.data.utils.Sha256Utils
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toHexString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

/**
 * Http request cache management
 */
object HttpCacheManager {

    private val cacheEnums by lazy {
        listOf(
            HttpCacheType.MOMENTS_SQUARE_FIRST_PAGE,
            HttpCacheType.NORMAL
        )
    }

    fun getCacheDir(): String {
        val f =
            File(MossSDK.getContext().externalCacheDir, "/moments_cache/${MossSDK.keys?.pubkey}")
        if (!f.exists()) {
            f.mkdirs()
        }
        return f.absolutePath
    }

    fun put(url: String, body: String, extension: String) {
        try {
            val file = File(
                getCacheDir(),
                "${Sha256Utils.digest(url.toByteArray()).toHexString()}.${extension}"
            )
            file.deleteOnExit()
            file.writeText(body)
        } catch (e: Exception) {
            L.e(e)
        }
    }

    private fun getFile(url: String, position: Int): File? {
        if (position == cacheEnums.size) {
            return null
        }
        val file = File(getCacheDir(), "${url}.${cacheEnums[position].type}")
        return if (file.exists()) {
            file
        } else {
            getFile(url, position + 1)
        }
    }

    fun get(url: String): String? {
        try {
            val file = getFile(Sha256Utils.digest(url.toByteArray()).toHexString(), 0)
            return if (file?.exists() == true) {
                val content = file.readText()
                content
            } else {
                null
            }
        } catch (e: Exception) {
            L.e(e)
            return null
        }
    }

    /**
     * Clears the cache files of the given HttpCacheType
     */
    fun cleanupCache(cacheType: HttpCacheType) {
        deleteFilesWithSuffix(getCacheDir(), cacheType.type)
    }

    fun cleanupCache(url: String) {
        try {
            val file = getFile(Sha256Utils.digest(url.toByteArray()).toHexString(), 0)
            file?.deleteOnExit()
        } catch (e: Exception) {
            L.e(e)
        }
    }

    private fun deleteFilesWithSuffix(dirPath: String, suffix: String) {
        val dir = File(dirPath)
        if (dir.exists() && dir.isDirectory) {
            dir.listFiles { file -> file.isFile && file.name.endsWith(suffix) }?.forEach { file ->
                if (file.delete()) {
                    L.d("Deleted: ${file.name}")
                } else {
                    L.e("Failed to delete: ${file.name}")
                }
            }
        } else {
            L.e("Path is not a valid directory: $dirPath")
        }
    }

    /**
     * Checks the number of cache files on each app start
     */
    fun cleanupCacheDir() {
        CoroutineScope(Dispatchers.IO).launch {
            val maxCacheSize = 500
            try {
                val files = File(getCacheDir()).listFiles()?.filter { it.isFile }
                    ?.sortedByDescending { it.lastModified() } ?: return@launch
                if (files.size > maxCacheSize) {
                    files.drop(maxCacheSize).forEach { file ->
                        file.delete()
                    }
                }
            } catch (e: Exception) {
                L.e(e)
            }
        }
    }
}