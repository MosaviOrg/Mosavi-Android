package io.mosavi.android.media_preview.util

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Bitmap.CompressFormat
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.media_preview.R
import io.mosavi.android.media_preview.downloader.DataSourceInputStream
import io.mosavi.android.media_preview.video.EncryptedVideoDataSourceFactory
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.net.http.HttpModule
import io.mosavi.android.sdk.util.FileDecryptUtils
import io.mosavi.android.sdk.util.L
import com.hjq.toast.Toaster
import com.luck.picture.lib.entity.LocalMedia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.IOException
import okio.Source
import okio.buffer
import okio.sink
import okio.source
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.net.URLConnection
import java.util.UUID
import io.mosavi.android.base.permission.PermissionRequester


object FileSaver {

    /** App subdirectory name under the system gallery / Downloads directory. */
    const val FILE_APP_DIR = "Mosavi"

    /**
     * Convenience wrapper around `saveEncryptedFile`: shows the standard toast on both success and failure, and calls [onCleanup]
     * so the caller can finish its own UI (dismiss dialog / reset the download bar, etc.). When `fileKey` is empty,
     * `saveEncryptedFile` falls back to plaintext `saveFile` internally, so this covers both encrypted and plaintext files.
     *
     * Note: [onCleanup] is called on the FileSaver callback thread (IO or main, not fixed); post UI operations
     * to the main thread yourself.
     */
    fun saveWithResultToast(
        context: Context,
        url: String,
        fileKey: String?,
        isImage: Boolean,
        onCleanup: () -> Unit,
        onProgress: ((progress: Int, currentBytes: Long, totalBytes: Long) -> Unit)? = null,
        cacheKey: String? = null,
    ) {
        val onSuccess: (String) -> Unit = {
            onCleanup()
            Toaster.show(R.string.image_preview_image_saved)
        }
        val onError: (Throwable) -> Unit = {
            onCleanup()
            Toaster.show(R.string.image_preview_image_save_failed)
        }
        if (isImage) {
            // Images: download/decrypt to the local cache and register under cacheKey first (for reuse by preview/lists), then copy into the gallery
            saveImageLocalFirst(context, url, fileKey, cacheKey, onSuccess, onError, onProgress)
        } else {
            saveEncryptedFile(context, url, fileKey, isImage, onSuccess, onError, onProgress)
        }
    }

    /**
     * Image download: download (and decrypt if encrypted) to a local file in cacheDir, register it in [FileCacheManager] under [cacheKey]
     * for reuse by preview/lists, then copy it into the gallery via saveLocalFile.
     * When [url] is already a local path, skip the download and register + copy directly.
     */
    private fun saveImageLocalFirst(
        context: Context,
        url: String,
        fileKey: String?,
        cacheKey: String?,
        onSuccess: ((String) -> Unit)?,
        onError: ((Throwable) -> Unit)?,
        onProgress: ((progress: Int, currentBytes: Long, totalBytes: Long) -> Unit)?,
    ) {
        if (!url.lowercase().startsWith("http")) {
            ioScope.launch {
                cacheKey?.let { FileCacheManager.writeFileMap(it, url) }
                saveLocalFile(url, onSuccess, onError)
            }
            return
        }
        ioScope.launch {
            val local = try {
                if (fileKey.isNullOrEmpty()) {
                    downloadImageToCache(url, onProgress)
                } else {
                    EncryptedFileDownloader.downloadAndDecrypt(url, fileKey, "dl_img_", extensionFromUrl(url, true))
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                L.e(e, "saveImageLocalFirst download failed url=$url")
                null
            }
            if (local == null) {
                notifyError(onError, Exception("download image failed"))
                return@launch
            }
            cacheKey?.let { FileCacheManager.writeFileMap(it, local.absolutePath) }
            saveLocalFile(local.absolutePath, onSuccess, onError)
        }
    }

    private fun downloadImageToCache(
        url: String,
        onProgress: ((progress: Int, currentBytes: Long, totalBytes: Long) -> Unit)?,
    ): File? {
        val client = HttpModule.getFileClient()
        val request = Request.Builder().get().url(url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body
            val ext = extensionFromUrl(url, true)
            val file = File.createTempFile("dl_img_", ".$ext", MossSDK.getContext().cacheDir)
            val source = ProgressSource(body.source(), body.contentLength(), onProgress)
            file.sink().buffer().use { it.writeAll(source) }
            return file
        }
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun saveFile(
        context: Context,
        url: String,
        isImage: Boolean,
        onSuccess: ((path: String) -> Unit)?,
        onError: ((Throwable) -> Unit)?,
        onProgress: ((progress: Int, currentBytes: Long, totalBytes: Long) -> Unit)?,
        displayName: String? = null,
    ) {
        if (!url.lowercase().startsWith("http")) {
            saveLocalFile(url, onSuccess, onError)
            return
        }
        val client = HttpModule.getFileClient()
        val request = Request.Builder().get().url(url).build()
        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                e.printStackTrace()
                onError?.invoke(e)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        if (response.isSuccessful) {
                            response.body.let { responseBody ->
                                val contentLength = responseBody.contentLength()
                                val bufferedSource = responseBody.source()
                                val ext = extensionFromUrl(url, isImage)
                                val fileName = displayName
                                    ?: ("${System.currentTimeMillis()}.$ext")
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    val contentType = response.header("Content-Type")
                                        ?: mimeFromExtension(ext, isImage)
                                    val path = saveContentQ(
                                        displayName = fileName,
                                        contentType = contentType,
                                        contentSource = ProgressSource(
                                            bufferedSource, contentLength, onProgress
                                        ).buffer(),
                                        contentResolver = context.contentResolver
                                    )
                                    onSuccess?.invoke(path)
                                } else {
                                    val notGrantedPermissions = PermissionUtils.hasPermissions()
                                    if (notGrantedPermissions.isNotEmpty()) {
                                        ioScope.launch {
                                            val ok = PermissionRequester.await(notGrantedPermissions)
                                            if (ok) {
                                                try {
                                                    val path = saveContentDefault(
                                                        fileName = fileName,
                                                        contentSource = ProgressSource(
                                                            bufferedSource,
                                                            contentLength,
                                                            onProgress
                                                        ).buffer(),
                                                        context = context
                                                    )
                                                    onSuccess?.invoke(path)
                                                } catch (e: Exception) {
                                                    onError?.invoke(e)
                                                }
                                            } else {
                                                onError?.invoke(Exception("permission denied"))
                                            }
                                        }
                                    } else {
                                        try {
                                            val path = saveContentDefault(
                                                fileName = fileName, contentSource = ProgressSource(
                                                    bufferedSource, contentLength, onProgress
                                                ).buffer(), context = context
                                            )
                                            onSuccess?.invoke(path)
                                        } catch (e: Exception) {
                                            onError?.invoke(e)
                                        }
                                    }
                                }
                            } ?: run {
                                onError?.invoke(Exception("Response body is null"))
                            }
                        } else {
                            onError?.invoke(Exception("Response is not successful"))
                        }
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    e.printStackTrace()
                    onError?.invoke(e)
                }
            }
        })
    }

    /**
     * Downloads an encrypted file, decrypts it, and saves it.
     *
     * Uses the player's plaintext DataSource ([EncryptedVideoDataSourceFactory]), which internally fetches ranges per chunk
     * through the CacheDataSource of [io.mosavi.android.media_preview.filetrasnfer.EncryptedVideoCache],
     * filling the disk cache with encrypted chunks during the download,
     * so later playback/downloads hit locally. The bytes read are already decrypted plaintext and are written straight to the gallery.
     *
     * @param fileKeyBase64 Base64-encoded file_key; when null, falls back to a regular download
     */
    @OptIn(UnstableApi::class)
    fun saveEncryptedFile(
        context: Context,
        url: String,
        fileKeyBase64: String?,
        isImage: Boolean,
        onSuccess: ((path: String) -> Unit)?,
        onError: ((Throwable) -> Unit)?,
        onProgress: ((progress: Int, currentBytes: Long, totalBytes: Long) -> Unit)?,
        displayName: String? = null,
    ) {
        if (fileKeyBase64.isNullOrEmpty()) {
            saveFile(context, url, isImage, onSuccess, onError, onProgress, displayName)
            return
        }
        if (!url.lowercase().startsWith("http")) {
            // url is already a local decrypted temp file path (e.g. dec_img_*.jpg from PreviewImageFragment),
            // so use saveFile's local copy branch to save straight to the gallery, skipping the chunked download pipeline.
            saveFile(context, url, isImage, onSuccess, onError, onProgress, displayName)
            return
        }
        ioScope.launch {
            var lastProgress: Int? = null
            val dataSource = EncryptedVideoDataSourceFactory(context, fileKeyBase64).createDataSource()
            val dataSpec = DataSpec.Builder()
                .setUri(url.toUri())
                .setPosition(0)
                .setLength(C.LENGTH_UNSET.toLong())
                .build()
            val totalBytes = try {
                dataSource.open(dataSpec)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                L.e(e, "saveEncryptedFile open failed url=$url")
                notifyError(onError, e)
                return@launch
            }
            val plainInput = DataSourceInputStream(
                dataSource = dataSource,
                totalBytes = if (totalBytes == C.LENGTH_UNSET.toLong()) 0L else totalBytes,
                onProgress = { progress, current, total ->
                    if (shouldDispatchProgress(lastProgress, progress, current, total)) {
                        lastProgress = progress
                        notifyProgress(onProgress, progress, current, total)
                    }
                },
            )
            try {
                val ext = extensionFromUrl(url, isImage)
                val fileName = displayName
                    ?: ("${System.currentTimeMillis()}.$ext")
                val contentType = mimeFromExtension(ext, isImage)
                val path = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    writeEncryptedContentQ(
                        displayName = fileName,
                        contentType = contentType,
                        contentResolver = context.contentResolver,
                    ) { outputStream ->
                        plainInput.copyTo(outputStream)
                    }
                } else {
                    val notGrantedPermissions = PermissionUtils.hasPermissions()
                    if (notGrantedPermissions.isNotEmpty()) {
                        val ok = PermissionRequester.await(notGrantedPermissions)
                        if (!ok) {
                            throw Exception("permission denied")
                        }
                    }
                    writeEncryptedContentDefault(
                        fileName = fileName,
                        context = context,
                    ) { outputStream ->
                        plainInput.copyTo(outputStream)
                    }
                }
                notifySuccess(onSuccess, path)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                L.e(e, "saveEncryptedFile write failed url=$url")
                notifyError(onError, e)
            } finally {
                runCatching { plainInput.close() }
            }
        }
    }

    fun saveEncryptedFileDirect(
        context: Context,
        url: String,
        fileKeyBase64: String?,
        onSuccess: ((path: String) -> Unit)?,
        onError: ((Throwable) -> Unit)?,
        onProgress: ((progress: Int, currentBytes: Long, totalBytes: Long) -> Unit)?,
        displayName: String? = null,
    ) {
        if (fileKeyBase64.isNullOrEmpty()) {
            saveFile(context, url, false, onSuccess, onError, onProgress, displayName)
            return
        }
        if (!url.lowercase().startsWith("http")) {
            notifyError(onError, Exception("Encrypted file must be downloaded from HTTP URL"))
            return
        }
        ioScope.launch {
            try {
                val client = HttpModule.getFileClient()
                val request = Request.Builder().get().url(url).build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        notifyError(onError, Exception("Response is not successful: ${response.code}"))
                        return@launch
                    }
                    val responseBody = response.body
                    val contentType = resolveEncryptedContentType(
                        responseContentType = response.header("Content-Type"),
                        displayName = displayName,
                    )
                    val fileName = displayName ?: buildDefaultEncryptedFileName(contentType)
                    val contentLength = responseBody.contentLength()
                    val progressSource = ProgressSource(
                        source = responseBody.source(),
                        totalBytes = contentLength,
                        onProgress = onProgress,
                    )
                    val path = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        writeDecryptedContentQ(
                            displayName = fileName,
                            contentType = contentType,
                            contentResolver = context.contentResolver,
                        ) { outputStream ->
                            FileDecryptUtils.decryptFile(
                                progressSource.buffer().inputStream(),
                                outputStream,
                                fileKeyBase64,
                            )
                        }
                    } else {
                        val notGrantedPermissions = PermissionUtils.hasPermissions()
                        if (notGrantedPermissions.isNotEmpty()) {
                            val ok = PermissionRequester.await(notGrantedPermissions)
                            if (!ok) {
                                throw Exception("permission denied")
                            }
                        }
                        writeDecryptedContentDefault(
                            fileName = fileName,
                            contentType = contentType,
                            context = context,
                        ) { outputStream ->
                            FileDecryptUtils.decryptFile(
                                progressSource.buffer().inputStream(),
                                outputStream,
                                fileKeyBase64,
                            )
                        }
                    }
                    notifySuccess(onSuccess, path)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                e.printStackTrace()
                notifyError(onError, e)
            }
        }
    }

    fun saveLocalFile(
        path: String,
        onSuccess: ((path: String) -> Unit)?,
        onError: ((Throwable) -> Unit)?,
    ) {
        try {
            var buffer: BufferedSource? = null
            var fileName: String
            val contentType = if (path.startsWith("content://")) {
                val uri = path.toUri()
                MossSDK.getContext().contentResolver.openInputStream(uri)?.readBytes()?.let { bf ->
                    buffer = Buffer().write(bf)
                }
                fileName = FileUtils.getFileName(uri) ?: UUID.randomUUID().toString()
                MossSDK.getContext().contentResolver.getType(uri) ?: "*/*"
            } else if (path.startsWith(ContentResolver.SCHEME_ANDROID_RESOURCE)) {
                val uri = path.toUri()
                MossSDK.getContext().contentResolver.openInputStream(uri)?.readBytes()
                    ?.let { bf ->
                        buffer = Buffer().write(bf)
                    }
                fileName = FileUtils.getFileName(uri) ?: UUID.randomUUID().toString()
                getMimeTypeFromResUri(uri) ?: "*/*"
            } else {
                val file = File(path)
                buffer = file.source().buffer()
                fileName = file.name
                URLConnection.guessContentTypeFromName(path)
            }
            if (buffer == null) {
                onError?.invoke(Exception("buffer is null"))
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val np = saveContentQ(
                    displayName = fileName,
                    contentType = contentType,
                    contentSource = buffer,
                    contentResolver = MossSDK.getContext().contentResolver
                )
                onSuccess?.invoke(np)
            } else {
                val notGrantedPermissions = PermissionUtils.hasPermissions()
                if (notGrantedPermissions.isNotEmpty()) {
                    ioScope.launch {
                        val ok = PermissionRequester.await(notGrantedPermissions)
                        if (ok) {
                            try {
                                val np = saveContentDefault(
                                    fileName = fileName,
                                    contentSource = buffer,
                                    context = MossSDK.getContext()
                                )
                                onSuccess?.invoke(np)
                            } catch (e: Exception) {
                                onError?.invoke(e)
                            }
                        } else {
                            onError?.invoke(Exception("permission denied"))
                        }
                    }
                } else {
                    try {
                        val np = saveContentDefault(
                            fileName = fileName,
                            contentSource = buffer,
                            context = MossSDK.getContext()
                        )
                        onSuccess?.invoke(np)
                    } catch (e: Exception) {
                        onError?.invoke(e)
                    }
                }
            }
        } catch (e: Exception) {
            L.e(e)
            onError?.invoke(e)
        }
    }

    fun getMimeTypeFromResUri(uri: Uri): String? {
        if (uri.scheme == ContentResolver.SCHEME_ANDROID_RESOURCE) {
            try {
                val resId = uri.lastPathSegment?.toIntOrNull() ?: return null
                val resources = MossSDK.getContext().resources
                val fileName = resources.getResourceEntryName(resId) // Resource name, without extension
                val typeName = resources.getResourceTypeName(resId) // e.g. "drawable"
                // Simple MIME guess based on the resource type
                return when (typeName) {
                    "drawable", "mipmap" -> "image/png"
                    "raw" -> {
                        when {
                            fileName.endsWith(".mp3", true) -> "audio/mpeg"
                            fileName.endsWith(".mp4", true) -> "video/mp4"
                            else -> "application/octet-stream"
                        }
                    }

                    else -> null
                }
            } catch (e: Exception) {
                L.e(e)
            }
        }
        return null
    }

    class ProgressSource(
        private val source: Source,
        private val totalBytes: Long,
        private val onProgress: ((progress: Int, currentBytes: Long, totalBytes: Long) -> Unit)?,
    ) : ForwardingSource(source) {
        private var totalBytesRead = 0L
        private var lastProgress: Int? = null

        override fun read(sink: Buffer, byteCount: Long): Long {
            val bytesRead = super.read(sink, byteCount)
            if (bytesRead != -1L && totalBytes > 0L) {
                totalBytesRead += bytesRead
                val progress = (100 * totalBytesRead / totalBytes).toInt()
                if (shouldDispatchProgress(lastProgress, progress, totalBytesRead, totalBytes)) {
                    lastProgress = progress
                    onProgress?.invoke(progress, totalBytesRead, totalBytes)
                }
            }
            return bytesRead
        }
    }

    fun saveBitmap(
        bitmap: Bitmap,
        context: Context,
        onSuccess: (path: String) -> Any?,
        onError: (Throwable) -> Any?,
    ) {
        try {
            val extension = "jpeg"
            val stream = ByteArrayOutputStream()
            bitmap.compress(CompressFormat.JPEG, 100, stream)
            val buffer: InputStream = ByteArrayInputStream(stream.toByteArray())

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val path = saveContentQ(
                    displayName = UUID.randomUUID().toString(),
                    contentType = "image/jpeg",
                    contentSource = buffer.source().buffer(),
                    contentResolver = context.contentResolver,
                )
                onSuccess(path)
            } else {
                val notGrantedPermissions = PermissionUtils.hasPermissions()
                if (notGrantedPermissions.isNotEmpty()) {
                    ioScope.launch {
                        val ok = PermissionRequester.await(notGrantedPermissions)
                        if (ok) {
                            try {
                                val path = saveContentDefault(
                                    fileName = UUID.randomUUID().toString() + ".$extension",
                                    contentSource = buffer.source().buffer(),
                                    context = context,
                                )
                                onSuccess(path)
                            } catch (e: Exception) {
                                onError.invoke(e)
                            }
                        } else {
                            onError.invoke(Exception("permission denied"))
                        }
                    }
                } else {
                    try {
                        val path = saveContentDefault(
                            fileName = UUID.randomUUID().toString() + ".$extension",
                            contentSource = buffer.source().buffer(),
                            context = context,
                        )
                        onSuccess(path)
                    } catch (e: Exception) {
                        onError.invoke(e)
                    }
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            e.printStackTrace()
            onError(e)
        }
    }

    /**
     * Extracts the extension from the URL path (without `.`, lowercased).
     * Falls back to defaultExt when parsing fails / the path has no extension.
     * Used so the saved file name's extension matches the source file.
     */
    private fun extensionFromUrl(url: String?, isImage: Boolean): String {
        if (url.isNullOrEmpty()) return defaultExt(isImage)
        val path = try {
            URI(url).path
        } catch (_: Exception) {
            return defaultExt(isImage)
        } ?: return defaultExt(isImage)
        val lastSegment = path.substringAfterLast('/')
        val dot = lastSegment.lastIndexOf('.')
        if (dot > 0 && dot < lastSegment.length - 1) {
            val ext = lastSegment.substring(dot + 1).lowercase()
            if (ext.length in 1..5 && ext.all { c -> c.isLetterOrDigit() }) return ext
        }
        return defaultExt(isImage)
    }

    private fun defaultExt(isImage: Boolean): String = if (isImage) "jpg" else "mp4"

    /**
     * Maps an extension to a MIME type; unmatched extensions fall back to image/jpeg | video/mp4 depending on isImage.
     */
    private fun mimeFromExtension(ext: String, isImage: Boolean): String = when (ext.lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "heic" -> "image/heic"
        "heif" -> "image/heif"
        "bmp" -> "image/bmp"
        "mp4" -> "video/mp4"
        "mov" -> "video/quicktime"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "mkv" -> "video/x-matroska"
        else -> if (isImage) "image/jpeg" else "video/mp4"
    }

    /**
     * Inserts `_<timestamp>` before the file name extension so every save produces a new file name.
     *
     * Works around some Chinese OEM ROMs that, on MediaStore name conflicts, append a `（1）` suffix after the extension
     * (e.g. `foo.pdf（1）`), breaking extension recognition.
     *
     * Example: `foo.pdf` -> `foo_1731234567890.pdf`, `README` -> `README_1731234567890`
     */
    private fun appendTimestampToFileName(name: String): String {
        val timestamp = System.currentTimeMillis()
        val dotIndex = name.lastIndexOf('.')
        return if (dotIndex <= 0) {
            "${name}_$timestamp"
        } else {
            "${name.substring(0, dotIndex)}_$timestamp${name.substring(dotIndex)}"
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveContentQ(
        displayName: String,
        contentType: String?,
        contentSource: BufferedSource,
        contentResolver: ContentResolver,
    ): String {
        try {
            val finalName = appendTimestampToFileName(displayName)
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, finalName)
                put(MediaStore.MediaColumns.MIME_TYPE, contentType)
            }

            val masterUri = if (contentType?.startsWith("image") == true) {
                contentValues.put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    getSaveFilePath(contentType),
                )
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            } else if (contentType?.startsWith("video") == true) {
                contentValues.put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    getSaveFilePath(contentType),
                )
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                contentValues.put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    getSaveFilePath(contentType),
                )
                MediaStore.Downloads.EXTERNAL_CONTENT_URI
            }

            contentResolver.insert(masterUri, contentValues)?.let {
                val outputStream = contentResolver.openOutputStream(it)
                outputStream?.use { i -> contentSource.readAll(i.sink()) }
                return it.toString()
            }
            return ""
        } catch (e: Exception) {
            L.e(e)
            return ""
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeEncryptedContentQ(
        displayName: String,
        contentType: String,
        contentResolver: ContentResolver,
        writer: (OutputStream) -> Unit,
    ): String {
        return try {
            val finalName = appendTimestampToFileName(displayName)
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, finalName)
                put(MediaStore.MediaColumns.MIME_TYPE, contentType)
            }

            val masterUri = if (contentType.startsWith("image")) {
                contentValues.put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    getSaveFilePath(contentType),
                )
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            } else {
                contentValues.put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    getSaveFilePath(contentType),
                )
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }

            val targetUri = contentResolver.insert(masterUri, contentValues) ?: return ""
            val outputStream = contentResolver.openOutputStream(targetUri) ?: return ""
            outputStream.use(writer)
            targetUri.toString()
        } catch (e: Exception) {
            L.e(e)
            ""
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeDecryptedContentQ(
        displayName: String,
        contentType: String?,
        contentResolver: ContentResolver,
        writer: (OutputStream) -> Unit,
    ): String {
        return try {
            val finalName = appendTimestampToFileName(displayName)
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, finalName)
                put(MediaStore.MediaColumns.MIME_TYPE, contentType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, getSaveFilePath(contentType))
            }

            val masterUri = when {
                contentType?.startsWith("image") == true -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                contentType?.startsWith("video") == true -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
            }

            val targetUri = contentResolver.insert(masterUri, contentValues) ?: return ""
            val outputStream = contentResolver.openOutputStream(targetUri) ?: return ""
            outputStream.use(writer)
            targetUri.toString()
        } catch (e: Exception) {
            L.e(e)
            ""
        }
    }

    private fun saveContentDefault(
        fileName: String,
        contentSource: BufferedSource,
        context: Context,
    ): String {
        try {
            val finalName = appendTimestampToFileName(fileName)
            val subdirectory = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                FILE_APP_DIR,
            )

            if (!subdirectory.exists()) {
                subdirectory.mkdirs()
            }

            val outputFile = File(subdirectory, finalName)

            outputFile.outputStream().use { contentSource.readAll(it.sink()) }

            // Call the media scanner manually, so the image
            // appears in the gallery faster.
            MediaScannerConnection.scanFile(context, arrayOf(outputFile.toString()), null, null)
            return outputFile.absolutePath
        } catch (e: Exception) {
            throw e
        }
    }

    private fun writeEncryptedContentDefault(
        fileName: String,
        context: Context,
        writer: (OutputStream) -> Unit,
    ): String {
        val finalName = appendTimestampToFileName(fileName)
        val subdirectory = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
            FILE_APP_DIR,
        )
        if (!subdirectory.exists()) {
            subdirectory.mkdirs()
        }

        val outputFile = File(subdirectory, finalName)
        outputFile.outputStream().use(writer)
        MediaScannerConnection.scanFile(context, arrayOf(outputFile.toString()), null, null)
        return outputFile.absolutePath
    }

    private fun writeDecryptedContentDefault(
        fileName: String,
        contentType: String?,
        context: Context,
        writer: (OutputStream) -> Unit,
    ): String {
        val finalName = appendTimestampToFileName(fileName)
        val baseDirectory = when {
            contentType?.startsWith("image") == true -> {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            }

            contentType?.startsWith("video") == true -> {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            }

            else -> {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            }
        }
        val subdirectory = File(baseDirectory, FILE_APP_DIR)
        if (!subdirectory.exists()) {
            subdirectory.mkdirs()
        }

        val outputFile = File(subdirectory, finalName)
        outputFile.outputStream().use(writer)
        MediaScannerConnection.scanFile(context, arrayOf(outputFile.toString()), null, null)
        return outputFile.absolutePath
    }

    internal fun resolveEncryptedContentType(
        responseContentType: String?,
        displayName: String?,
    ): String {
        return responseContentType?.substringBefore(";")?.trim()?.takeIf { it.isNotEmpty() }
            ?: displayName?.let { URLConnection.guessContentTypeFromName(it) }
            ?: "application/octet-stream"
    }

    private fun buildDefaultEncryptedFileName(contentType: String?): String {
        val extension = when {
            contentType?.startsWith("image") == true -> "jpg"
            contentType?.startsWith("video") == true -> "mp4"
            contentType == "application/pdf" -> "pdf"
            contentType == "audio/mpeg" -> "mp3"
            else -> "bin"
        }
        return "${System.currentTimeMillis()}.$extension"
    }

    private fun notifySuccess(onSuccess: ((String) -> Unit)?, path: String) {
        mainHandler.post {
            onSuccess?.invoke(path)
        }
    }

    private fun notifyError(onError: ((Throwable) -> Unit)?, throwable: Throwable) {
        mainHandler.post {
            onError?.invoke(throwable)
        }
    }

    private fun notifyProgress(
        onProgress: ((progress: Int, currentBytes: Long, totalBytes: Long) -> Unit)?,
        progress: Int,
        currentBytes: Long,
        totalBytes: Long,
    ) {
        mainHandler.post {
            onProgress?.invoke(progress, currentBytes, totalBytes)
        }
    }

    internal fun shouldDispatchProgress(
        lastProgress: Int?,
        progress: Int,
        currentBytes: Long,
        totalBytes: Long,
    ): Boolean {
        if (totalBytes in 1..currentBytes) {
            return true
        }
        return lastProgress == null || lastProgress != progress
    }

    fun uriToExternalCacheFile(context: Context, uri: Uri, fileName: String): File? {
        val dir = "${context.externalCacheDir}/Files"
        if (!File(dir).exists()) {
            File(dir).mkdirs()
        }
        val file = File(dir, fileName)
        try {
            val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
            val outputStream = FileOutputStream(file)
            inputStream?.use { input ->
                outputStream.use { output ->
                    input.copyTo(output)
                }
            }

            return file
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    fun getLocalMediaPath(m: LocalMedia): String {
        return when {
            !m.cutPath.isNullOrEmpty() -> m.cutPath
            !m.originalPath.isNullOrEmpty() -> m.realPath
            !m.sandboxPath.isNullOrEmpty() -> m.sandboxPath
            else -> m.realPath
        }
    }

    fun getLocalMediaSize(m: LocalMedia): Pair<Int, Int> {
        val width = if (m.cropImageWidth > 0) m.cropImageWidth else m.width
        val height = if (m.cropImageHeight > 0) m.cropImageHeight else m.height
        return Pair(width, height)
    }

    fun getSaveFilePath(mimeType: String?): String {
        return if (mimeType?.startsWith("image") == true || mimeType?.startsWith("video") == true) {
            if (mimeType.startsWith("image")) {
                Environment.DIRECTORY_PICTURES + File.separatorChar + FILE_APP_DIR
            } else {
                Environment.DIRECTORY_MOVIES + File.separatorChar + FILE_APP_DIR
            }
        } else {
            Environment.DIRECTORY_DOWNLOADS + File.separatorChar + FILE_APP_DIR
        }
    }

}
