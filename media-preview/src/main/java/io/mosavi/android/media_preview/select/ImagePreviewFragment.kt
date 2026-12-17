package io.mosavi.android.media_preview.select

import android.os.Bundle
import android.view.View
import com.luck.picture.lib.PictureSelectorPreviewFragment
import com.luck.picture.lib.adapter.holder.BasePreviewHolder
import com.luck.picture.lib.entity.LocalMedia

class ImagePreviewFragment : PictureSelectorPreviewFragment() {

    private var previewEventListener: BasePreviewHolder.OnPreviewEventListener? = null

    fun setOnPreviewEventListener(previewEventListener: BasePreviewHolder.OnPreviewEventListener) {
        this.previewEventListener = previewEventListener
    }

    fun setExternalPreviewData(
        position: Int,
        totalNum: Int,
        data: ArrayList<LocalMedia>,
    ) {
        mData = data
        this.totalNum = totalNum
        curPosition = position
        this.isDisplayDelete = false
        isExternalPreview = true
    }

    companion object {
        fun newInstance() = ImagePreviewFragment()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        previewEventListener?.let {
            viewPageAdapter.setOnPreviewEventListener(it)
        }
    }
}