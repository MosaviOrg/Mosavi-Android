package io.mosavi.android.home.widget

import android.content.Context
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.view.isVisible
import io.mosavi.android.base.util.gone
import io.mosavi.android.sdk.util.TimeUtils

class AttachAwareTextView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : AppCompatTextView(context, attrs, defStyleAttr) {
    var recallTime: Long? = null

    fun setRecallTime(time: Long) {
        recallTime = time
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isVisible && recallTime != null) {
            if (!TimeUtils.isWithinValidPeriod(recallTime ?: 0, System.currentTimeMillis())
            ) {
                gone()
            }
        }
    }
}