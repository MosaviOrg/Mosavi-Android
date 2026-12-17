package io.mosavi.android.base.util

import android.text.Spannable
import android.text.method.LinkMovementMethod
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.TextView

class NoLongPressLinkMovementMethod : LinkMovementMethod() {
    override fun onTouchEvent(widget: TextView, buffer: Spannable, event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            // Record the press time
            widget.tag = System.currentTimeMillis()
        }
        if (event.action == MotionEvent.ACTION_UP) {
            val downTime = widget.tag as? Long ?: 0L
            val duration = System.currentTimeMillis() - downTime
            if (duration > ViewConfiguration.getLongPressTimeout()) {
                // Intercept long press instead of passing it to LinkMovementMethod
                return false
            }
        }
        return super.onTouchEvent(widget, buffer, event)
    }
}