package io.mosavi.android.base.util

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.FileCacheManager

/**
 * The "raw description" of a media item: computed in the model / utility layer and passed through to lists / previews / video / downloads,
 * and resolved uniformly by [MossMediaResolver] / the loading layer, to avoid building URLs repeatedly in many places.
 *
 * @param rawPath the raw address (relative path / full url / local path).
 * @param fileKey encryption key (Base64); non-empty means an encrypted file, and the loading layer attaches the `X-MOSS-FILE-KEY` header accordingly.
 * @param chunked whether this is new chunked data (relative path, needs `BASE_URL` prepended); false for old data (full url).
 */
data class MossMediaRef(
    val rawPath: String?,
    val fileKey: String?,
    val chunked: Boolean,
)

/**
 * Media loading source.
 * @param data the load target handed to Coil / the player: local path / full remote url (decryption is handled by the Coil interceptor).
 * @param cacheKey unified cache key (the same "raw key" used by each `FileCacheManager.writeFileMap` writer); null for direct local pass-through.
 */
data class MossMediaSource(val data: String?, val cacheKey: String?)

/**
 * Resolves "raw address + fileKey + whether chunked (new)" into a loading source and cache key,
 * consolidating the address logic previously scattered across model `getXxxPath` / quote / team / Moments `convertImageData`.
 *
 * Rules:
 * - Local file / content / file:// -> passed through as-is, not part of the cache key.
 * - Hit in [FileCacheManager] (by [cacheKey]) -> returns the local path.
 * - Chunked (new) data: relative paths become `BASE_URL+path`; decryption is left to the Coil interceptor (with header);
 *   original video files are fed directly to the player.
 * - Old data (full url): loaded as-is from its own URL.
 *
 * Note: whether to attach the `X-MOSS-FILE-KEY` header is decided by the loading layer from [fileKey]; this method only handles data and key.
 */
object MossMediaResolver {

    fun resolve(
        rawPath: String?,
        fileKey: String?,
        chunked: Boolean,
    ): MossMediaSource {
        if (rawPath.isNullOrEmpty()) return MossMediaSource(null, null)
        if (FileProxyUtils.isLocalFilePath(rawPath)) return MossMediaSource(rawPath, null)

        // Chunked (new): prepend BASE_URL to the relative path; if it's already a full url (e.g. a Moments address after convert), use it as-is to avoid double prefixing
        val fetchUrl = if (chunked && !rawPath.startsWith("http")) "${MossSDK.BASE_URL}$rawPath" else rawPath
        val local = FileCacheManager.getLocalPath(rawPath)
        return MossMediaSource(local ?: fetchUrl, rawPath)
    }

    fun resolve(ref: MossMediaRef): MossMediaSource =
        resolve(ref.rawPath, ref.fileKey, ref.chunked)
}
