package io.mosavi.android.toolkit.text

import android.content.Context
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import androidx.core.widget.PopupWindowCompat
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.toolkit.text.model.ToolItem
import kotlin.math.ceil

class ToolWindow(val context: Context) : PopupWindow() {

    private lateinit var g: GestureDetector
    private var size = 0
    private var touchPosition = Pair(0f, 0f)


    init {
        contentView = ToolWindowView(context)
        width = ViewGroup.LayoutParams.WRAP_CONTENT
        height = ViewGroup.LayoutParams.WRAP_CONTENT
        isFocusable = true
        setGestureDetector()
    }

    fun setItem(items: List<ToolItem>, onClick: (ToolItem) -> Unit) {
        size = items.size
        (contentView as ToolWindowView).setItem(items, onClick)
    }

    fun show(anchor: View) {
        val with = (4 - (size % 4)) * 45.dp2px()
        val height = ceil(size / 4.0).toInt() * 65.dp2px() + 50.dp2px()
        PopupWindowCompat.setOverlapAnchor(this, true)
        PopupWindowCompat.showAsDropDown(
            this,
            anchor,
            touchPosition.first.toInt() - with,
            touchPosition.second.toInt() - height,
            Gravity.NO_GRAVITY
        )
    }

    fun conversationShow(anchor: View) {
        val height = ceil(size / 4.0).toInt() * 65.dp2px()
        PopupWindowCompat.setOverlapAnchor(this, true)
        PopupWindowCompat.showAsDropDown(
            this,
            anchor,
            0,
            -height,
            Gravity.NO_GRAVITY
        )
    }

    private fun setGestureDetector() {
        g = GestureDetector(context, object : GestureDetector.OnGestureListener {
            override fun onDown(e: MotionEvent): Boolean {
                touchPosition = Pair(e.x, e.y)
                return true
            }

            override fun onShowPress(e: MotionEvent) {
            }

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                return false
            }

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float,
            ): Boolean {
                return false
            }

            override fun onLongPress(e: MotionEvent) {
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float,
            ): Boolean {
                return false
            }
        })
    }

    fun onWindowTouchEvent(ev: MotionEvent) {
        g.onTouchEvent(ev)
    }

}