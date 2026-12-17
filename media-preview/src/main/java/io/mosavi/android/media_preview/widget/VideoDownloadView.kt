package io.mosavi.android.media_preview.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.constraintlayout.widget.ConstraintLayout
import io.mosavi.android.base.util.visible
import io.mosavi.android.media_preview.databinding.LayoutVideoDownloadBinding

class VideoDownloadView(context: Context, attrs: AttributeSet?) : ConstraintLayout(context, attrs) {

    private var binding: LayoutVideoDownloadBinding =
        LayoutVideoDownloadBinding.inflate(LayoutInflater.from(context), this)

    fun setData(percent: Int, currentSize: Long, totalSize: Long) {
        binding.downloadProgressTxt.text = "${bytesToMB(currentSize)}M / ${bytesToMB(totalSize)}M"
        binding.downloadProgress.progress = percent
        binding.downloadProgressPercent.text = "$percent%"
        binding.downloadProgress.visible()
    }

    fun clear() {
        binding.downloadProgressTxt.text = ""
        binding.downloadProgressPercent.text = ""
        binding.downloadProgress.progress = 0
    }

    private fun bytesToMB(bytes: Long): String {
        val bytesInMB = 1024 * 1024
        return String.format("%.2f", bytes.toFloat() / bytesInMB)
    }

}