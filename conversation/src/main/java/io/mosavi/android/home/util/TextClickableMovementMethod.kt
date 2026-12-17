package io.mosavi.android.home.util

import android.text.Selection
import android.text.Spannable
import android.text.style.ClickableSpan
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.TextView
import com.drake.spannable.movement.ClickableMovementMethod


class TextClickableMovementMethod : ClickableMovementMethod() {

    private var defaultLongPressTimeout: Int = ViewConfiguration.getLongPressTimeout()

    private var upTime = 0L

    override fun onTouchEvent(widget: TextView, buffer: Spannable, event: MotionEvent): Boolean {
        val action = event.action
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_UP) {
            if (action == MotionEvent.ACTION_DOWN) {
                upTime = System.currentTimeMillis()
            }
            var x = event.x.toInt()
            var y = event.y.toInt()
            x -= widget.totalPaddingLeft
            y -= widget.totalPaddingTop
            x += widget.scrollX
            y += widget.scrollY
            val layout = widget.layout
            val line = layout.getLineForVertical(y)
            val off = layout.getOffsetForHorizontal(line, x.toFloat())
            val links = buffer.getSpans(
                off, off, ClickableSpan::class.java
            ) as Array<ClickableSpan>
            if (links.isNotEmpty()) {
                val link = links[0]
                if (action == MotionEvent.ACTION_UP) {
                    if (System.currentTimeMillis() - upTime < defaultLongPressTimeout
                        && Selection.getSelectionEnd(buffer) == -1
                    ) {
                        link.onClick(widget)
                        Selection.removeSelection(buffer)
                        return true
                    }
                }
            }
        }
        return false
    }
}