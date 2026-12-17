package io.mosavi.android.base.cache

import io.mosavi.android.base.model.MomentsSquareConfig
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.lang.ref.SoftReference

/**
 * Moments square cache management
 */
object MomentsCache {
    val squareMomentsPageCache = SoftCache<ArrayList<Any>>()
    var leaveSquareTime = 0L //Time when the Moments square was left
    private val cacheScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    fun clearMomentsSoftCache() {
        leaveSquareTime = 0L
        squareMomentsPageCache.clear()
    }

    // A global Mutex (put a companion object in the class)
    private val cacheMutex = Mutex()
    private fun getCacheDir(): String {
        val cacheDir =
            File(MossSDK.getContext().filesDir, "/moments_cache/${MossSDK.keys?.pubkey}")
        if (!cacheDir.exists()) {
            cacheDir.mkdirs()
        }
        return cacheDir.absolutePath
    }


    private fun getSquarePageCacheFile(): File? {
        return try {
            val cacheDir = File(getCacheDir())
            if (cacheDir.exists() && cacheDir.isDirectory) {
                val files = cacheDir.listFiles { _, name ->
                    name.endsWith(".square") // Only files ending with .square
                }
                if (!files.isNullOrEmpty()) {
                    return files[0]  // Take the first one
                }
            }
            null
        } catch (e: Exception) {
            L.e(e)
            null
        }
    }

    fun writeSquarePageCache(cacheData: ArrayList<Any>) {
        cacheScope.launch {
            cacheMutex.withLock {
                try {
                    squareMomentsPageCache.reset(cacheData)
                    val cacheDir = File(getCacheDir())
                    val timestamp = System.currentTimeMillis()
                    // Write a temp file first
                    val tmpFile = File(cacheDir, "${timestamp}.square.tmp")
                    ObjectOutputStream(FileOutputStream(tmpFile)).use { oos ->
                        oos.writeObject(cacheData)
                        oos.flush()
                    }
                    // Rename to the final file
                    val cacheFile = File(cacheDir, "${timestamp}.square")
                    if (tmpFile.renameTo(cacheFile)) {
                        // After a successful write, clean up old files (except the current one)
                        cacheDir.listFiles { _, name ->
                            name.endsWith(".square") && name != cacheFile.name
                        }?.forEach { oldFile ->
                            if (oldFile.isFile && oldFile.exists()) {
                                try {
                                    oldFile.delete()
                                } catch (e: Exception) {
                                    L.e(e)
                                }
                            }
                        }
                    } else {
                        try {
                            tmpFile.delete() // Make sure no temp file is left behind
                        } catch (e: Exception) {
                            L.e(e)
                        }
                    }
                } catch (e: Exception) {
                    L.e(e)
                }
            }
        }
    }

    fun getSquarePageCache(onResult: (ArrayList<Any>?) -> Unit) {
        cacheScope.launch {
            val list = squareMomentsPageCache.get()
            if (!list.isNullOrEmpty()) {
                withContext(Dispatchers.Main) { onResult(list) }
            } else {
                // Only lock and read the file when the cache is empty
                val result = try {
                    val cacheFile = getSquarePageCacheFile()
                    if (cacheFile != null) {
                        ObjectInputStream(FileInputStream(cacheFile)).use { ois ->
                            ois.readObject() as ArrayList<Any>
                        }
                    } else {
                        null
                    }
                } catch (e: Exception) {
                    L.e(e)
                    null
                }
                withContext(Dispatchers.Main) { onResult(result) }
            }
        }
    }

    private fun getConfigCacheFile(): File? {
        return try {
            val cacheDir = File(getCacheDir())
            if (cacheDir.exists() && cacheDir.isDirectory) {
                val files = cacheDir.listFiles { _, name ->
                    name.endsWith(".config") // Only files ending with .config
                }
                if (!files.isNullOrEmpty()) {
                    return files[0]  // Take the first one
                }
            }
            null
        } catch (e: Exception) {
            L.e(e)
            null
        }
    }

    fun writeSquareConfigCache(configData: MomentsSquareConfig?, currentTimeMillis: Long) {
        if (configData == null) {
            return
        }
        leaveSquareTime = currentTimeMillis
        cacheScope.launch {
            try {
                val cacheDir = File(getCacheDir())
                // Only clear the Config cache
                cacheDir.listFiles { _, name ->
                    name.endsWith(".config")
                }?.forEach {
                    if (it.isFile) {
                        try {
                            it.delete()
                        } catch (e: Exception) {
                            L.e(e)
                        }
                    }
                }
                val cacheFile = File(
                    cacheDir,
                    "${System.currentTimeMillis()}.config"
                )
                ObjectOutputStream(FileOutputStream(cacheFile)).use { oos ->
                    oos.writeObject(configData)
                    oos.flush()
                }
            } catch (e: Exception) {
                L.e(e)
            }
        }
    }

    fun getSquareConfigCache(): MomentsSquareConfig? {
        return try {
            val cacheFile = getConfigCacheFile()
            if (cacheFile != null) {
                ObjectInputStream(FileInputStream(cacheFile)).use { ois ->
                    ois.readObject() as MomentsSquareConfig
                }
            } else null
        } catch (e: Exception) {
            L.e(e)
            null
        }
    }

    fun clearCache() { // Clear cache files
        cacheScope.launch {
            try {
                clearMomentsSoftCache()
                val dirPath = getCacheDir()
                val cacheDir = File(dirPath)
                if (cacheDir.exists() && cacheDir.isDirectory) {
                    cacheDir.listFiles()?.forEach { file ->
                        try {
                            if (file.isFile) {
                                file.delete()
                            }
                        } catch (e: Exception) {
                            L.e(e)
                        }
                    }
                }
            } catch (e: Exception) {
                L.e(e)
            }
        }
    }
}

class SoftCache<T> {
    private var ref: SoftReference<T>? = SoftReference(null)

    /**
     * Sets the cache
     */
    fun set(value: T) {
        ref = SoftReference(value)
    }

    /**
     * Gets the cache, or null if it was garbage collected
     */
    fun get(): T? {
        return ref?.get()
    }

    /**
     * Clears the cache
     */
    fun clear() {
        ref?.clear()
        ref = SoftReference(null)
    }

    /**
     * Creates and returns the cache if it doesn't exist
     */
    fun getOrCreate(factory: () -> T): T {
        var value = ref?.get()
        if (value == null) {
            value = factory()
            set(value)
        }
        return value as T
    }

    fun reset(value: T) {
        clear()
        set(value)
    }
}