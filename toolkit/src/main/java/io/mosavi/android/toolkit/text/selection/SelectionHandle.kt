package io.mosavi.android.toolkit.text.selection

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.PopupWindow
import androidx.annotation.ColorInt

/**
 * A draggable selection handle shown in its own popup above the text.
 *
 * The handle is a disc with one square corner. The square corner points at the selection edge:
 * up-right for the start of a selection, up-left for its end. [tipX] and [tipY] place that corner,
 * in the coordinates of the window that holds the anchor view.
 */
internal class SelectionHandle(
    context: Context,
    @ColorInt color: Int,
    private val size: Int,
    private val touchPadding: Int,
    private val listener: DragListener,
) : View(context) {

    interface DragListener {
        fun onDragStart(handle: SelectionHandle, rawX: Float, rawY: Float)
        fun onDrag(handle: SelectionHandle, rawX: Float, rawY: Float)
        fun onDragEnd(handle: SelectionHandle)
    }

    /** True while this handle marks the start of the selection, false for the end. */
    var isStart: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private val shape = Path()
    private val oval = RectF()

    private val popup = PopupWindow(this, size + touchPadding * 2, size + touchPadding).apply {
        isClippingEnabled = false
    }

    val isShowing: Boolean get() = popup.isShowing

    fun show(anchor: View, tipX: Int, tipY: Int) {
        val x = popupX(tipX)
        if (popup.isShowing) {
            popup.update(x, tipY, -1, -1)
        } else {
            popup.showAtLocation(anchor, Gravity.NO_GRAVITY, x, tipY)
        }
    }

    fun dismiss() {
        popup.dismiss()
    }

    /** The square corner sits at the right edge of the disc for a start handle, at its left edge otherwise. */
    private fun popupX(tipX: Int): Int = if (isStart) tipX - touchPadding - size else tipX - touchPadding

    override fun onDraw(canvas: Canvas) {
        val left = touchPadding.toFloat()
        val radius = size / 2f
        oval.set(left, 0f, left + size, size.toFloat())
        shape.reset()
        shape.addOval(oval, Path.Direction.CW)
        val cornerLeft = if (isStart) left + radius else left
        shape.addRect(cornerLeft, 0f, cornerLeft + radius, radius, Path.Direction.CW)
        canvas.drawPath(shape, paint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> listener.onDragStart(this, event.rawX, event.rawY)
            MotionEvent.ACTION_MOVE -> listener.onDrag(this, event.rawX, event.rawY)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> listener.onDragEnd(this)
        }
        return true
    }
}
