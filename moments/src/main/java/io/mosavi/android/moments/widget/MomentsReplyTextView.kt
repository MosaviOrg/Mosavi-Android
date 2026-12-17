package io.mosavi.android.moments.widget

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatTextView

class MomentsReplyTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatTextView(context, attrs) {

    var onEmptyClick: (() -> Unit)? = null

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            val layout = layout ?: return super.onTouchEvent(event)
            val x = event.x.toInt() - totalPaddingLeft + scrollX
            val y = event.y.toInt() - totalPaddingTop + scrollY
            val line = layout.getLineForVertical(y)
            val textWidth = layout.getLineMax(line)
            isLongClickable = if (x > textWidth) {
                // Disable long press to avoid triggering it later
                false
            } else {
                true
            }
        }

        if (event.action == MotionEvent.ACTION_UP) {
            val layout = layout ?: return super.onTouchEvent(event)
            val x = event.x.toInt() - totalPaddingLeft + scrollX
            val y = event.y.toInt() - totalPaddingTop + scrollY
            val line = layout.getLineForVertical(y)
            val textWidth = layout.getLineMax(line)
            if (x > textWidth) {
                onEmptyClick?.invoke()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}