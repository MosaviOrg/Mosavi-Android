package io.mosavi.android.sdk.cache

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.util.fromJson
import java.io.File
import java.security.MessageDigest

/**
 * JSON cache management; caches JSON data by url or key
 */
object JsonFileCache {

    private const val DIR_NAME = "api_cache"

    /* ================= Write ================= */

    fun writeByUrl(url: String, json: String) {
        write(cacheKey = url, json)
    }

    fun writeByKey(key: String, json: String) {
        write(cacheKey = key, json)
    }

    private fun write(cacheKey: String, json: String) {
        runCatching {
            cacheFile(cacheKey).writeText(json)
        }
    }

    /* ================= Read (object) ================= */

    inline fun <reified T : Any> readByUrl(url: String): T? =
        read(cacheKey = url)

    inline fun <reified T : Any> readByKey(key: String): T? =
        read(cacheKey = key)

    inline fun <reified T : Any> read(cacheKey: String): T? {
        val file = cacheFile(cacheKey)
        if (!file.exists()) return null
        return file.readText().fromJson<T>()
    }

    /* ================= Read (raw JSON) ================= */

    fun readRawByUrl(url: String): String? =
        readRaw(cacheKey = url)

    fun readRawByKey(key: String): String? =
        readRaw(cacheKey = key)

    private fun readRaw(cacheKey: String): String? {
        val file = cacheFile(cacheKey)
        return if (file.exists()) file.readText() else null
    }

    /* ================= Delete ================= */

    fun clearByUrl(url: String) {
        cacheFile(url).delete()
    }

    fun clearByKey(key: String) {
        cacheFile(key).delete()
    }

    fun clearAll() {
        cacheDir().deleteRecursively()
    }

    private fun cacheDir(): File {
        val ctx = MossSDK.getContext()
        return File(ctx.filesDir, DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    fun cacheFile(cacheKey: String): File {
        return File(cacheDir(), "${cacheKey.md5()}.json")
    }

    private fun String.md5(): String {
        val md = MessageDigest.getInstance("MD5")
        return md.digest(toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}