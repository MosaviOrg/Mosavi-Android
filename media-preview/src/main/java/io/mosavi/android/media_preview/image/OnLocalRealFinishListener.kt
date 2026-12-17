package io.mosavi.android.media_preview.image

internal interface OnLocalRealFinishListener {
    fun onGoLoad(filePath: String?, maxImageSize: IntArray, isWeb: Boolean)
}