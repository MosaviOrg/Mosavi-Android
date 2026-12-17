package io.mosavi.android.base.util

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.FileCacheManager

object FileProxyUtils {

    /**
     * Common prefixes of Android local file paths. Matching any of them means a local file, which should be passed through as-is
     * so components like Coil/ExoPlayer handle it as a file, without prepending a host.
     *
     * `File(url).exists()` isn't used because helpers shouldn't do disk IO; the prefix heuristic
     * balances coverage and performance, covering common roots of app-internal / shared storage / SD cards on Android.
     */
    // Note: on modern Android the traditional SD card path is a symlink to /storage/emulated/0/,
    // which is already covered by /storage/, so it needn't be listed separately.
    private val LOCAL_FILE_PREFIXES = listOf(
        "/storage/", "/data/", "/mnt/", "/system/",
    )

    fun isLocalFilePath(url: String): Boolean {
        if (url.startsWith("file:") || url.startsWith("content:")) return true
        return LOCAL_FILE_PREFIXES.any { url.startsWith(it) }
    }

    /** Whether this is a full remote http(s) URL (as opposed to a relative filePath from chunked upload or a local file path). */
    fun isRemoteHttpUrl(url: String?): Boolean = url?.startsWith("http") == true

    /**
     * For the new chunked upload, encrypted or not, this method combines MossSDK.BASE_URL and filePath into the full URL
     */
    fun getChunkedFileUrl(fileUrl: String?): String? {
        if (fileUrl == null || isLocalFilePath(fileUrl)) return fileUrl
        return FileCacheManager.getLocalPath(fileUrl) ?: "${MossSDK.BASE_URL}$fileUrl"
    }

    /**
     * Prepends the access address to a new chunked-upload file path to get an accessible full URL, without the local cache lookup of
     * [getChunkedFileUrl]. Not limited to images -- applies to any chunked-upload file such as logs, hence the parameter name [filePath].
     */
    fun getChunkedRemoteFileUrl(filePath: String): String = "${MossSDK.BASE_URL}$filePath"

    /**
     * Resolves a relative chunked-upload filePath into an accessible URL (returns the local path on a local cache hit).
     * null / empty strings, and when [getChunkedFileUrl] returns null, all become an empty string,
     * to avoid building an invalid host-only address from an empty string.
     */
    fun chunkedUrlOrEmpty(path: String?): String =
        path?.takeIf { it.isNotEmpty() }?.let { getChunkedFileUrl(it) } ?: ""

    /**
     * Resolves the thumbnail URL to show in a Moments image preview.
     *
     * Old vs. new media is determined the same way as the sender's MomentsUtils.convertImageData: old data stores a full http(s) URL,
     * new chunked uploads store a relative filePath (needs the host prepended). Don't decide by whether thumbnail is empty -- GIF chunked uploads
     * have an empty thumbnail, so they'd be misjudged as old data and the url wouldn't get the host, failing to load.
     *
     * @return old data: local cache first, otherwise the original URL; chunked upload: the thumbnail, falling back to the original image when a GIF's thumbnail is empty.
     */
    fun resolveMomentsImageThumbUrl(url: String, thumbnail: String?): String? =
        if (isRemoteHttpUrl(url)) {
            FileCacheManager.getLocalPath(url) ?: url
        } else {
            chunkedUrlOrEmpty(thumbnail).ifEmpty { chunkedUrlOrEmpty(url) }
        }

    /**
     * Resolves the cover URL to show in a Moments video preview; determined the same way as [resolveMomentsImageThumbUrl].
     *
     * @return old data: the cover URL as-is; chunked upload: the URL built from thumbnail.
     */
    fun resolveMomentsVideoThumbUrl(url: String, thumbnail: String?, cover: String?): String? =
        if (isRemoteHttpUrl(url)) {
            cover
        } else {
            chunkedUrlOrEmpty(thumbnail)
        }
}
