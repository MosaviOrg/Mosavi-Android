package io.mosavi.android.base.util

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Environment
import io.mosavi.android.base.R
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.net.http.HttpModule
import io.mosavi.android.sdk.nostr.data.utils.Sha256Utils
import io.mosavi.android.sdk.util.FileDecryptUtils
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toHexString
import com.hjq.toast.Toaster
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import okio.buffer
import okio.sink
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap


object AudioPlayer {

    private var mediaPlayer: MediaPlayer? = null

    private val loadingUrls: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun downloadAndPlay(
        url: String,
        seek: Int? = 0,
        fileKeyBase64: String? = null,
        onFinish: () -> Unit,
        onSuccess: () -> Unit,
    ) {
        val localPath = FileCacheManager.getLocalPath(url)
        val f = if (localPath.isNullOrEmpty()) {
            File(
                MossSDK.getContext().getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                extractFileNameFromUrl(url)
            )
        } else {
            File(localPath)
        }
        if (f.exists()) {
            playAudio(f.path, seek, onFinish, onSuccess)
        } else {
            // Plaintext loads from its own URL; encrypted files fetch the raw ciphertext directly (decrypted locally), consistent with the decrypt interceptor / MossMediaResolver
            val audioUrl = if (fileKeyBase64.isNullOrEmpty()) {
                url
            } else {
                FileProxyUtils.getChunkedFileUrl(url) ?: url
            }
            download(
                audioUrl, fileKeyBase64,
                onSuccess = { downloadedFile ->
                    val playbackFile = resolveDownloadedAudioFile(url, downloadedFile)
                    playAudio(playbackFile.path, seek, onFinish, onSuccess)
                },
                onError = {
                    CoroutineScope(Dispatchers.Main).launch {
                        onFinish.invoke()
                        Toaster.show(R.string.toast_network_error)
                    }
                })
        }
    }

    private fun download(
        url: String,
        fileKeyBase64: String? = null,
        onSuccess: (file: File) -> Any?,
        onError: (Throwable) -> Any?,
    ) {
        // Validate with OkHttp's own parser; malformed URLs / URLs with a polluted host go straight to onError,
        // avoiding a crash from Request.Builder().url(...) synchronously throwing IllegalArgumentException later.
        val httpUrl = url.toHttpUrlOrNull()
        if (httpUrl == null) {
            onError(IllegalArgumentException("Invalid URL: $url"))
            return
        }
        if (!loadingUrls.add(url)) {
            L.d { "Download already in progress for URL: $url" }
            return
        }
        val client = HttpModule.getFileClient()
        val request = Request.Builder().get().url(httpUrl).build()
        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                loadingUrls.remove(url)
                L.e("url:$url--${e.message}")
                onError(e)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        if (!response.isSuccessful) {
                            val e = Exception("Response is not successful")
                            onError(e)
                            L.e(e)
                            return@use
                        }
                        response.body.let { responseBody ->
                            val f = File(
                                MossSDK.getContext()
                                    .getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                                extractFileNameFromUrl(url)
                            )
                            if (!fileKeyBase64.isNullOrEmpty()) {
                                // Decrypt mode: reuse base's streaming decryption (peak memory ~ 2x chunkSize)
                                responseBody.byteStream().use { input ->
                                    f.outputStream().use { output ->
                                        FileDecryptUtils.decryptFile(input, output, fileKeyBase64)
                                    }
                                }
                            } else {
                                // Normal mode: write directly
                                val bufferedSource = responseBody.source()
                                f.sink().buffer().use { sink ->
                                    sink.writeAll(bufferedSource)
                                }
                            }
                            L.d("Download", "File downloaded and saved: ${f.absolutePath}")
                            onSuccess(f)
                        } ?: run {
                            val e = Exception("Response body is null")
                            onError(e)
                            L.e(e)
                        }
                    }
                } catch (e: Exception) {
                    onError(e)
                    L.e(e)
                } finally {
                    loadingUrls.remove(url)
                }
            }
        })
    }

    internal fun resolveDownloadedAudioFile(
        originalUrl: String,
        downloadedFile: File,
        cacheWriter: (String, String) -> Unit = FileCacheManager::writeFileMap,
    ): File {
        cacheWriter(originalUrl, downloadedFile.absolutePath)
        return downloadedFile
    }

    private fun extractFileNameFromUrl(url: String): String {
        return "${Sha256Utils.digest(url.toByteArray()).toHexString()}.aac"
    }

    @Synchronized
    private fun playAudio(
        path: String,
        seek: Int? = 0,
        onFinish: () -> Unit,
        onSuccess: () -> Unit,
    ) {
        try {
            mediaPlayer?.release()
            mediaPlayer = null
            val usage = if (UserManager.getCurrentUserProfile()?.audioPlayable == true) {
                AudioAttributes.USAGE_MEDIA
            } else AudioAttributes.USAGE_VOICE_COMMUNICATION
            val player = MediaPlayer()
            mediaPlayer = player
            player.apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .setUsage(usage).build()
                )
                val uri = FileUtils.fileToContentUri(File(path))
                if (uri != null) {
                    setDataSource(MossSDK.getContext(), uri)
                }
                setOnErrorListener { mp, what, extra ->
                    onFinish.invoke()
                    L.d("$what $extra")
                    true
                }
                setOnPreparedListener {
                    L.d("audio start")
                    synchronized(AudioPlayer) {
                        // Superseded by a newer play request; discard ourselves to avoid two audios playing at once
                        if (mediaPlayer !== this@apply) {
                            release()
                            return@setOnPreparedListener
                        }
                        try {
                            onSuccess.invoke()
                            start()
                            seek?.let {
                                if (it > 0) {
                                    seekTo(it.toLong(), MediaPlayer.SEEK_NEXT_SYNC)
                                }
                            }
                        } catch (e: Exception) {
                            L.e(e)
                        }
                    }
                }
                setOnCompletionListener {
                    L.d("audio finish")
                    synchronized(AudioPlayer) {
                        if (mediaPlayer === this@apply) {
                            mediaPlayer = null
                        }
                    }
                    try {
                        onFinish.invoke()
                        release()
                    } catch (e: Exception) {
                        L.e(e)
                    }
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            L.e(e)
        }
    }

    @Synchronized
    fun stopAudio() {
        try {
            mediaPlayer?.release()
        } catch (e: Throwable) {
            e.printStackTrace()
        } finally {
            mediaPlayer = null
        }
    }

    @Synchronized
    fun pauseAudio(): Int? {
        try {
            mediaPlayer?.pause()
            return mediaPlayer?.currentPosition
        } catch (e: Throwable) {
            e.printStackTrace()
            return null
        }
    }

}