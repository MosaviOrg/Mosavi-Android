package io.mosavi.android.base.widget

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatTextView
import io.mosavi.android.sdk.util.L

class ClearTextView(
    context: Context,
    attrs: AttributeSet? = null,
) : AppCompatTextView(
    context, attrs
) {

    private var mClearListener: OnClearListener? = null

    fun setClearListener(clearListener: OnClearListener?) {
        mClearListener = clearListener
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        L.d("onTouchEvent: $event")
        if (event.action == MotionEvent.ACTION_UP) {
            compoundDrawablesRelative[2]?.let {
                val touchable =
                    event.x > width - totalPaddingRight && event.x < width - paddingRight
                if (touchable) {
                    this.text = ""
                    mClearListener?.clear()
                }
            }
        }
        return super.onTouchEvent(event)
    }

    interface OnClearListener {
        fun clear()
    }
}