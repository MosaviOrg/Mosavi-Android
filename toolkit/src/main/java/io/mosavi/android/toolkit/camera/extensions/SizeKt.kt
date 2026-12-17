package io.mosavi.android.toolkit.camera.extensions

import android.graphics.BitmapFactory
import io.mosavi.android.toolkit.camera.MediaSize
import java.io.File

val File.imageSize: MediaSize
    get() = try {
        val options = BitmapFactory.Options()
        options.inJustDecodeBounds = true
        BitmapFactory.decodeFile(this.absolutePath, options)
        MediaSize(options.outWidth, options.outHeight)
    } catch (e: Exception) {
        MediaSize(0, 0)
    }

infix fun MediaSize.adjustBy(compressedSize: MediaSize): MediaSize {
    if (compressedSize.width == 0 || compressedSize.height == 0) {
        return this
    }

    val isLandscape = this.width > this.height
    val compressedIsLandscape = compressedSize.width > compressedSize.height

    return if (isLandscape == compressedIsLandscape) {
        compressedSize
    } else {
        MediaSize(compressedSize.height, compressedSize.width)
    }
}

fun MediaSize.adjustForOrientation(isLandscape: Boolean): MediaSize {
    return if (isLandscape) this else MediaSize(this.height, this.width)
}