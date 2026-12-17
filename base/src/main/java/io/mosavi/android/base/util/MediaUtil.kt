package io.mosavi.android.base.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.util.L
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.floor

object MediaUtil {

    val imageMaxSize: Int by lazy {
        135.dp2px()
    }
    val imageMinSize: Int by lazy {
        50.dp2px()
    }

    val momentsImageMaxSize: Int by lazy {
        160.dp2px()
    }

    val momentsImageMinSize: Int by lazy {
        120.dp2px()
    }

    val momentsImageFixedSize: Int by lazy {
        78.dp2px()
    }

    /**
     * Gets an image's width and height (corrected for EXIF orientation, returning the displayed width and height).
     * Returns (0, 0) when decoding fails (e.g. [filePath] unreadable or not an image), the same failure contract as the uri overload.
     *
     * @param filePath path of the image file
     * @return the image's width and height, (0, 0) on failure
     */
    fun getImageDimensions(filePath: String): Pair<Int, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(filePath, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return Pair(0, 0)
        return if (isExifOrientationSwapped(readExifOrientation(filePath))) {
            Pair(options.outHeight, options.outWidth)
        } else {
            Pair(options.outWidth, options.outHeight)
        }
    }

    /**
     * content uri overload of [getImageDimensions], also corrected for EXIF orientation.
     * When opening / decoding fails (e.g. [uri] unreadable, no permission) the exception is swallowed and it falls back to (0, 0), keeping the same no-throw contract as the path overload.
     */
    fun getImageDimensions(uri: Uri): Pair<Int, Int> {
        return try {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            MossSDK.getContext().contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            }
            if (options.outWidth <= 0 || options.outHeight <= 0) return Pair(0, 0)
            if (isExifOrientationSwapped(readExifOrientation(uri))) {
                Pair(options.outHeight, options.outWidth)
            } else {
                Pair(options.outWidth, options.outHeight)
            }
        } catch (e: Exception) {
            L.e(e, "getImageDimensions(uri) failed")
            Pair(0, 0)
        }
    }

    /** Whether the EXIF orientation swaps width and height (rotate 90/270, including transpose/transverse). */
    private fun isExifOrientationSwapped(orientation: Int): Boolean = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifInterface.ORIENTATION_ROTATE_270,
        ExifInterface.ORIENTATION_TRANSPOSE,
        ExifInterface.ORIENTATION_TRANSVERSE -> true

        else -> false
    }

    /** Reads a file's EXIF orientation; falls back to [ExifInterface.ORIENTATION_NORMAL] on failure. */
    private fun readExifOrientation(filePath: String): Int = try {
        ExifInterface(filePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        )
    } catch (e: IOException) {
        L.e(e, "readExifOrientation(path) failed")
        ExifInterface.ORIENTATION_NORMAL
    }

    /** content uri overload of [readExifOrientation]. */
    private fun readExifOrientation(uri: Uri): Int = try {
        MossSDK.getContext().contentResolver.openInputStream(uri)?.use {
            readExifOrientation(it)
        } ?: ExifInterface.ORIENTATION_NORMAL
    } catch (e: IOException) {
        L.e(e, "readExifOrientation(uri) failed")
        ExifInterface.ORIENTATION_NORMAL
    }

    /** input stream overload of [readExifOrientation]; falls back to [ExifInterface.ORIENTATION_NORMAL] on failure. */
    private fun readExifOrientation(input: InputStream): Int = try {
        ExifInterface(input).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        )
    } catch (e: IOException) {
        L.e(e, "readExifOrientation(stream) failed")
        ExifInterface.ORIENTATION_NORMAL
    }

    /**
     * Rotates / flips the decoded [bitmap] to the display orientation specified by EXIF and returns it (returned as-is when the orientation is normal).
     *
     * Handles some OEMs (Huawei / Honor, etc.) whose decoders already rotate by EXIF: when, for a 90/270-type orientation, the decoded
     * size is already swapped relative to the raw header size [rawWidth]x[rawHeight], it's treated as already rotated and returned directly to avoid rotating twice.
     * The size check is only used when the original isn't square: a square has the same size before and after rotation, so it can't tell; in that case always
     * handle it like a standard device (apply rotation), prioritizing correctness on mainstream AOSP devices.
     * Note: 180 / flip-type orientations can't be detected by size, so they're always applied; a rare "auto-rotated + 180" device may be processed twice.
     * Recycles the original when creating a new bitmap; returns the original on OOM.
     */
    private fun applyExifOrientation(
        bitmap: Bitmap,
        orientation: Int,
        rawWidth: Int,
        rawHeight: Int,
    ): Bitmap {
        if (isExifOrientationSwapped(orientation) &&
            rawWidth > 0 && rawHeight > 0 &&
            rawWidth != rawHeight &&
            bitmap.width == rawHeight && bitmap.height == rawWidth
        ) {
            return bitmap
        }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }

            else -> return bitmap
        }
        return try {
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmap.recycle()
            rotated
        } catch (e: OutOfMemoryError) {
            L.e(e, "applyExifOrientation OOM")
            bitmap
        }
    }

    /**
     * Gets a video's width and height
     *
     * @param filePath path of the video file
     * @return the video's width and height, or null on failure
     */
    fun getVideoDimensions(filePath: String): Pair<Int, Int>? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(filePath)
            val width =
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) ?: "0"
            val height =
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT) ?: "0"
            val rotation =
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull() ?: 0

            val actualWidth = if (rotation == 90 || rotation == 270) height else width
            val actualHeight = if (rotation == 90 || rotation == 270) width else height

            Pair(actualWidth.toInt(), actualHeight.toInt())

        } catch (e: Exception) {
            e.printStackTrace()
            null
        } finally {
            retriever.release()
        }
    }

    fun getVideoDimensions(uri: Uri): Pair<Int, Int>? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(MossSDK.getContext(), uri)
            val width =
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) ?: "0"
            val height =
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT) ?: "0"
            val rotation =
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull() ?: 0

            val actualWidth = if (rotation == 90 || rotation == 270) height else width
            val actualHeight = if (rotation == 90 || rotation == 270) width else height

            Pair(actualWidth.toInt(), actualHeight.toInt())

        } catch (e: Exception) {
            e.printStackTrace()
            null
        } finally {
            retriever.release()
        }
    }

    fun getMediaDuration(filePath: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(filePath)
            val durationStr =
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            durationStr?.toLong() ?: 0L
        } catch (e: Exception) {
            e.printStackTrace()
            0L
        } finally {
            retriever.release()
        }
    }

    fun getMediaDuration(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(MossSDK.getContext(), uri)
            val durationStr =
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            durationStr?.toLong() ?: 0L
        } catch (e: Exception) {
            e.printStackTrace()
            0L
        } finally {
            retriever.release()
        }
    }

    fun getAudioDuration(filePath: String): Int {
        val mediaPlayer = MediaPlayer()
        var duration = 0
        try {
            mediaPlayer.setDataSource(filePath)
            mediaPlayer.prepare()
            duration = mediaPlayer.duration
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            mediaPlayer.release()
        }
        return duration
    }

    /**
     *  pair<width, height, ratio>
     */

    fun getMediaRatio(dim: String?): Triple<Int, Int, String>? {
        if (dim.isNullOrEmpty()) {
            return null
        }
        val size = dim.split("x")
        val orgW = size[0].toInt()
        val orgH = size[1].toInt()
        var width: Int
        var height: Int
        if (orgW == 0 || orgH == 0) {
            return null
        }
        if (orgW > orgH) {
            width = imageMaxSize
            height = (width * orgH) / orgW
        } else {
            height = imageMaxSize
            width = (height * orgW) / orgH
        }
        if (width < imageMinSize) {
            width = imageMinSize
        }
        if (height < imageMinSize) {
            height = imageMinSize
        }
        simplifyRatio(orgW, orgH).apply {
            return Triple(width, height, "${first}:${second}")
        }
    }

    /**
     *  pair<width, height, ratio>
     */

    fun getMomentsMediaRatio(width: Int, height: Int, isVideo: Boolean): Pair<Int, Int> {
        if (width == 0 || height == 0) {
            return Pair(momentsImageMaxSize, momentsImageMaxSize)
        }
        if (isVideo) {
            return if (width > height) { // Landscape video
                Pair(210.dp2px(), 150.dp2px())
            } else { // Portrait video
                Pair(150.dp2px(), 210.dp2px())
            }
        } else {
            val ratio = width.toFloat() / height.toFloat()
            val epsilon = 0.01f // Float comparison tolerance
            if (width > height) { // Landscape image
                return when {
                    abs(ratio - 1f) < epsilon -> Pair(
                        momentsImageMaxSize,
                        momentsImageMaxSize,
                    )

                    (ratio > 1f && ratio <= 16f / 9f) || abs(ratio - 16f / 9f) < epsilon -> // Landscape ratio between 1:1 and 16:9, inclusive of 16:9
                        Pair(
                            momentsImageMaxSize,
                            (momentsImageMaxSize.toFloat() * height / width).toInt(),
                        )

                    ratio > 16f / 9f ->// Landscape wider than 16:9
                        Pair(210.dp2px(), 70.dp2px())

                    else -> Pair(momentsImageMaxSize, momentsImageMaxSize)
                }
            } else if (width < height) { // Portrait image
                return when {
                    abs(ratio - 1f) < epsilon -> Pair(
                        momentsImageMaxSize,
                        momentsImageMaxSize,
                    )

                    abs(ratio - 9f / 16f) < epsilon || (ratio > 9f / 16f && ratio < 1f) -> // Portrait ratio between 9:16 and 1:1, inclusive of 9:16
                        Pair(
                            (momentsImageMaxSize.toFloat() * width / height).toInt(),
                            momentsImageMaxSize,
                        )

                    ratio < 9f / 16f -> // Portrait taller than 9:16
                        Pair(70.dp2px(), 210.dp2px())

                    else -> Pair(momentsImageMaxSize, momentsImageMaxSize)
                }
            } else {
                return Pair(momentsImageMaxSize, momentsImageMaxSize)
            }
        }
    }

    private fun gcd(a: Int, b: Int): Int {
        var num1 = a
        var num2 = b
        while (num2 != 0) {
            val temp = num2
            num2 = num1 % num2
            num1 = temp
        }
        return num1
    }

    private fun simplifyRatio(width: Int, height: Int): Pair<Int, Int> {
        val gcdValue = gcd(width, height)
        return Pair(width / gcdValue, height / gcdValue)
    }

    /** Maximum thumbnail file size (bytes), 100KB by default */
    var thumbnailMaxBytes: Long = 100L * 1024

    /** Target pixels for the thumbnail's short side; only scales down, never up */
    const val THUMBNAIL_SHORT_SIDE: Int = 320

    /**
     * Checks whether the given local path is an animated image (GIF).
     * Two-level fallback: quick check by extension -> decode the header with [BitmapFactory] to read the MIME.
     * Any exception is swallowed and returns false, so the caller's main flow isn't affected.
     */
    fun isAnimatedGif(imagePath: String): Boolean {
        if (imagePath.lowercase().endsWith(".gif")) return true
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(imagePath, opts)
            opts.outMimeType == "image/gif"
        } catch (e: Exception) {
            L.e(e, "isAnimatedGif(path) failed: ${e.message}")
            false
        }
    }

    /**
     * content uri overload of [isAnimatedGif]. Prefers the ContentResolver MIME,
     * falling back to decoding the header with [BitmapFactory] to read the MIME.
     * Any exception is swallowed and returns false.
     */
    fun isAnimatedGif(uri: Uri): Boolean {
        return try {
            val ctx = MossSDK.getContext()
            val mime = ctx.contentResolver.getType(uri)
            when {
                mime == "image/gif" -> true
                mime != null -> false
                else -> {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    ctx.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, opts)
                    }
                    opts.outMimeType == "image/gif"
                }
            }
        } catch (e: Exception) {
            L.e(e, "isAnimatedGif(uri) failed: ${e.message}")
            false
        }
    }

    /**
     * Generates an image thumbnail: the short side is scaled down proportionally to [THUMBNAIL_SHORT_SIDE] (down only), then quality-compressed to within [thumbnailMaxBytes].
     * Animated images (GIF) return null directly; the caller falls back to using the original as the thumbnail, keeping the animation.
     * @return the thumbnail file, or null on failure or for animated images
     */
    fun createImageThumbnail(imagePath: String): File? {
        return try {
            if (isAnimatedGif(imagePath)) return null
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(imagePath, boundsOpts)
            val decoded = BitmapFactory.decodeFile(imagePath) ?: return null
            val bitmap = applyExifOrientation(
                decoded, readExifOrientation(imagePath), boundsOpts.outWidth, boundsOpts.outHeight,
            )
            val thumbFile = createTempFile("thumb_img_", ".jpg")
            compressBitmapToFile(bitmap, thumbFile)
            bitmap.recycle()
            thumbFile
        } catch (e: Exception) {
            L.e(e, "createImageThumbnail failed: ${e.message}")
            null
        }
    }

    /**
     * content uri overload of [createImageThumbnail]: generates thumbnails for images coming from the system share sheet.
     * Animated images (GIF) return null directly; the caller falls back to using the original as the thumbnail.
     * Returns null on failure; the main file upload is unaffected.
     */
    fun createImageThumbnail(uri: Uri): File? {
        return try {
            if (isAnimatedGif(uri)) return null
            // A content uri stream can't be reset, so read the bytes once and reuse them for bounds decoding, full decoding and EXIF reading, avoiding reopening the stream.
            val bytes = MossSDK.getContext().contentResolver
                .openInputStream(uri)?.use { it.readBytes() } ?: return null
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val orientation = bytes.inputStream().use { readExifOrientation(it) }
            val bitmap = applyExifOrientation(
                decoded, orientation, boundsOpts.outWidth, boundsOpts.outHeight,
            )
            val thumbFile = createTempFile("thumb_img_", ".jpg")
            compressBitmapToFile(bitmap, thumbFile)
            bitmap.recycle()
            thumbFile
        } catch (e: Exception) {
            L.e(e, "createImageThumbnail(uri) failed: ${e.message}")
            null
        }
    }

    /**
     * Extracts the first video frame as a cover thumbnail: the short side is scaled down proportionally to [THUMBNAIL_SHORT_SIDE] (down only), then quality-compressed to within [thumbnailMaxBytes].
     * @return the thumbnail file, or null on failure
     */
    fun createVideoThumbnail(videoPath: String): File? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoPath)
            extractFirstFrameThumbnail(retriever)
        } catch (e: Exception) {
            L.e(e, "createVideoThumbnail failed: ${e.message}")
            null
        } finally {
            retriever.release()
        }
    }

    /**
     * content uri overload of [createVideoThumbnail]: generates a first-frame cover for videos coming from the system share sheet,
     * avoiding copying the whole video to cache just to get a path. Returns null on failure; the main file upload is unaffected.
     */
    fun createVideoThumbnail(uri: Uri): File? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(MossSDK.getContext(), uri)
            extractFirstFrameThumbnail(retriever)
        } catch (e: Exception) {
            L.e(e, "createVideoThumbnail(uri) failed: ${e.message}")
            null
        } finally {
            retriever.release()
        }
    }

    private fun extractFirstFrameThumbnail(retriever: MediaMetadataRetriever): File? {
        val bitmap = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: return null
        val thumbFile = createTempFile("thumb_video_", ".jpg")
        compressBitmapToFile(bitmap, thumbFile)
        bitmap.recycle()
        return thumbFile
    }

    /**
     * Scales the short side down proportionally to [THUMBNAIL_SHORT_SIDE] (floored, minimum 1, down only).
     * Returned as-is when the short side is already within the target (never scaled up).
     */
    private fun scaleForThumbnail(bitmap: Bitmap): Bitmap {
        val shortSide = minOf(bitmap.width, bitmap.height)
        if (shortSide <= THUMBNAIL_SHORT_SIDE) return bitmap
        val scale = THUMBNAIL_SHORT_SIDE.toDouble() / shortSide
        val targetW = floor(bitmap.width * scale).toInt().coerceAtLeast(1)
        val targetH = floor(bitmap.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    /**
     * Scales the Bitmap's short side to [THUMBNAIL_SHORT_SIDE] first, then quality-compresses and writes it to the file, targeting [thumbnailMaxBytes].
     * If after scaling the highest quality is already within the target size, it's written directly without lowering quality;
     * otherwise binary search finds the highest quality that satisfies the size limit (not required to be strictly below the target).
     *
     * @throws FileNotFoundException when [outFile] cannot be opened or created for writing.
     * @throws IOException when writing the compressed bytes to [outFile] fails.
     */
    private fun compressBitmapToFile(bitmap: Bitmap, outFile: File) {
        val scaled = scaleForThumbnail(bitmap)
        val baos = ByteArrayOutputStream()

        // After scaling, compress once at the highest quality; if already within the target size there's no need to lower quality
        scaled.compress(Bitmap.CompressFormat.JPEG, 100, baos)
        if (baos.size() > thumbnailMaxBytes) {
            var low = 10
            var high = 99
            var bestQuality = low
            while (low <= high) {
                val mid = (low + high) / 2
                baos.reset()
                scaled.compress(Bitmap.CompressFormat.JPEG, mid, baos)
                if (baos.size() <= thumbnailMaxBytes) {
                    bestQuality = mid
                    low = mid + 1
                } else {
                    high = mid - 1
                }
            }
            baos.reset()
            scaled.compress(Bitmap.CompressFormat.JPEG, bestQuality, baos)
        }

        FileOutputStream(outFile).use { it.write(baos.toByteArray()) }
        if (scaled !== bitmap) scaled.recycle()
    }

    private fun createTempFile(prefix: String, suffix: String): File {
        val cacheDir = File(MossSDK.getContext().cacheDir, "thumbnails")
        if (!cacheDir.exists()) cacheDir.mkdirs()
        return File.createTempFile(prefix, suffix, cacheDir)
    }
}
