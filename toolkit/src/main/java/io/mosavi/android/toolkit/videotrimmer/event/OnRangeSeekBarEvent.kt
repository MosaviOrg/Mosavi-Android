package io.mosavi.android.toolkit.videotrimmer.event

import io.mosavi.android.toolkit.videotrimmer.view.RangeSeekBarView


interface OnRangeSeekBarEvent {
    fun onCreate(rangeSeekBarView: RangeSeekBarView, index: Int, value: Float)
    fun onSeek(rangeSeekBarView: RangeSeekBarView, index: Int, value: Float)
    fun onSeekStart(rangeSeekBarView: RangeSeekBarView, index: Int, value: Float)
    fun onSeekStop(rangeSeekBarView: RangeSeekBarView, index: Int, value: Float)
}