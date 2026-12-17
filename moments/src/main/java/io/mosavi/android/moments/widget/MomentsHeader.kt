package io.mosavi.android.moments.widget

import android.content.Context
import android.util.AttributeSet
import io.mosavi.android.moments.ui.moments.square.MomentsSquareActivity
import com.scwang.smart.refresh.layout.api.RefreshHeader
import com.scwang.smart.refresh.layout.api.RefreshLayout
import com.scwang.smart.refresh.layout.simple.SimpleComponent

class MomentsHeader(context: Context, attrs: AttributeSet?, defStyleAttr: Int) :
    SimpleComponent(context, attrs, defStyleAttr), RefreshHeader {

    override fun onMoving(
        isDragging: Boolean,
        percent: Float,
        offset: Int,
        height: Int,
        maxDragHeight: Int
    ) {
        super.onMoving(isDragging, percent, offset, height, maxDragHeight)
        val activity = context
        if (isDragging && percent > 1) {
            if (activity is MomentsSquareActivity) {
                activity.showSquareLoading()
            }
        }
        if (percent <= 0) {
            if (activity is MomentsSquareActivity) {
                activity.finishSquareLoading()
            }
        }
    }

    override fun onStartAnimator(
        refreshLayout: RefreshLayout, height: Int, maxDragHeight: Int
    ) {
        super.onStartAnimator(refreshLayout, height, maxDragHeight)
        val activity = context
        if (activity is MomentsSquareActivity) {
            activity.startSquareLoading()
        }
    }

    override fun onFinish(refreshLayout: RefreshLayout, success: Boolean): Int {
        cancel()
        return super.onFinish(refreshLayout, success)
    }

    override fun onReleased(refreshLayout: RefreshLayout, height: Int, maxDragHeight: Int) {
        super.onReleased(refreshLayout, height, maxDragHeight)
    }

    private fun cancel() {
        val activity = context
        if (activity is MomentsSquareActivity) {
            activity.finishSquareLoading()
        }
    }
}