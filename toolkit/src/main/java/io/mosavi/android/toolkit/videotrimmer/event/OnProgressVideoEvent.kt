package io.mosavi.android.toolkit.videotrimmer.event

interface OnProgressVideoEvent {
    fun updateProgress(time: Float, max: Long, scale: Long)
}