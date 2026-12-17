package io.mosavi.android.media_preview.util

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.net.http.HttpModule
import io.mosavi.android.sdk.util.FileDecryptUtils
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File

/**
 * Downloads a remote encrypted file and decrypts it in place into a temp file under cacheDir. On failure exceptions are swallowed and null is returned,
 * leaving the UI handling (loading / toast / fallback) to the caller.
 */
internal object EncryptedFileDownloader {
    suspend fun downloadAndDecrypt(
        url: String,
        fileKeyBase64: String,
        cachePrefix: String,
        ext: String = "jpg",
    ): File? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().get().url(url).build()
            HttpModule.getFileClient().newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val tempFile = File(
                    MossSDK.getContext().cacheDir,
                    "${cachePrefix}${System.currentTimeMillis()}.$ext",
                )
                tempFile.outputStream().use { out ->
                    FileDecryptUtils.decryptFile(response.body.byteStream(), out, fileKeyBase64)
                }
                tempFile
            }
        } catch (e: Exception) {
            L.e(e, "EncryptedFileDownloader downloadAndDecrypt failed url=$url")
            null
        }
    }
}
