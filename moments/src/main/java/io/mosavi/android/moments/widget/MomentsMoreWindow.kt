package io.mosavi.android.moments.widget

import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import androidx.core.widget.PopupWindowCompat
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.getDimensionPixelSizeByAttr
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.moments.databinding.LayoutMomentsMoreWindowBinding

/**
 * Three-dot toolbar menu on the Moments details page, styled like HomeAddWindow on the home page
 */
class MomentsMoreWindow(private val context: Context, onReport: () -> Unit) : PopupWindow() {

    init {
        val binding = LayoutMomentsMoreWindowBinding.inflate(LayoutInflater.from(context))
        binding.root.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_home_add_window)
        binding.root.setOnSingleClickListener {
            dismiss()
            onReport()
        }
        contentView = binding.root
        width = 148.dp2px()
        height = ViewGroup.LayoutParams.WRAP_CONTENT
        isFocusable = true
        isOutsideTouchable = true
    }

    fun show(anchor: View) {
        PopupWindowCompat.setOverlapAnchor(this, true)
        val actionbarSize = context.getDimensionPixelSizeByAttr(android.R.attr.actionBarSize)
        PopupWindowCompat.showAsDropDown(
            this, anchor, -(108.dp2px()), actionbarSize - 10.dp2px(), Gravity.NO_GRAVITY
        )
    }
}
