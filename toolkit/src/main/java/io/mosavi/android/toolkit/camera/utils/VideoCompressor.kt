package io.mosavi.android.toolkit.camera.utils

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import io.mosavi.android.toolkit.camera.CompressedVideo
import io.mosavi.android.toolkit.camera.MediaSize
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(UnstableApi::class)
internal object VideoCompressor {
    private const val TAG = "VideoCompressor"

    private const val MAX_SIZE_BYTES = 50 * 1024 * 1024 // 50MB
    private const val HIGH_SIZE_BYTES = 80 * 1024 * 1024 // 80MB
    private const val TOO_LARGE_BYTES = 100 * 1024 * 1024 // 100MB

    private fun generateDefaultOutputFile(context: Context): File {
        val timestamp = SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.US).format(Date())
        val outputDir = File(context.cacheDir, "compressed").apply {
            if (!exists()) mkdirs()
        }
        return File(outputDir, "compressed-$timestamp.mp4")
    }

    private fun compress(
        context: Context,
        inputUri: Uri,
        outputFile: File = generateDefaultOutputFile(context),
        onCompressionSuccess: (CompressedVideo) -> Unit = {},
        onCompressionError: (Exception) -> Unit = {},
        onStart: (() -> Unit)? = null
    ) {
        val inputMediaItem = MediaItem.fromUri(inputUri)
        val presentation = Presentation.createForHeight(720)
        val editedMediaItem = EditedMediaItem.Builder(inputMediaItem)
            .setEffects(Effects(emptyList(), listOf(presentation)))
            .setFrameRate(30)
            .build()

        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H265)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .experimentalSetTrimOptimizationEnabled(true)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    super.onCompleted(composition, exportResult)
                    Log.d(TAG, "onCompleted: ${exportResult.fileSizeBytes} bytes")
                    val result = CompressedVideo(
                        size = MediaSize(exportResult.width, exportResult.height),
                        uri = Uri.fromFile(outputFile),
                        file = outputFile,
                        durationMillis = exportResult.durationMs
                    )

                    onCompressionSuccess(result)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    super.onError(composition, exportResult, exportException)
                    Log.e(TAG, "onError: $exportResult, $exportException")
                    onCompressionError(exportException)
                }
            })
            .build()

        onStart?.invoke()
        transformer.start(editedMediaItem, outputFile.path)
        Log.d(TAG, "Started compression to ${outputFile.path}")
    }

    fun compressIfNeeded(
        context: Context,
        inputUri: Uri,
        fileSizeBytes: Long = 0,
        onStartCompression: (() -> Unit)? = null,
        onCompressionSuccess: ((CompressedVideo)) -> Unit = {},
        onCompressionError: (Exception) -> Unit = {},
        onSkipCompression: (Uri) -> Unit = {},
        onTooLarge: (() -> Unit)? = null,
    ) {
        try {
            when {
                fileSizeBytes > TOO_LARGE_BYTES -> {
                    Log.w(TAG, "File > 100MB, suggest re-record")
                    onTooLarge?.invoke()
                }

                fileSizeBytes > HIGH_SIZE_BYTES -> {
                    Log.d(TAG, "File > 80MB, compressing with 3Mbps")
                    compress(
                        context = context,
                        inputUri = inputUri,
                        onStart = onStartCompression,
                        onCompressionSuccess = onCompressionSuccess,
                        onCompressionError = onCompressionError
                    )
                }

                fileSizeBytes > MAX_SIZE_BYTES -> {
                    Log.d(TAG, "File > 50MB, compressing with 4Mbps")
                    compress(
                        context = context,
                        inputUri = inputUri,
                        onStart = onStartCompression,
                        onCompressionSuccess = onCompressionSuccess,
                        onCompressionError = onCompressionError
                    )
                }

                else -> {
                    Log.d(TAG, "File <= 50MB, skipping compression")
                    onSkipCompression(inputUri)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "compressIfNeeded() failed", e)
            onCompressionError(e)
        }
    }
}