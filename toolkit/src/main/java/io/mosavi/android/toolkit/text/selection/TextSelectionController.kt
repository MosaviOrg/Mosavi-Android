package io.mosavi.android.toolkit.text.selection

import android.graphics.Rect
import android.text.Layout
import android.text.Spannable
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.core.view.doOnLayout
import io.mosavi.android.toolkit.text.TextPopWindow

/**
 * Selects part of a non-editable [TextView] with two draggable handles and keeps [menu] next to it.
 *
 * Call [selectAll] to start. The selection is drawn as a background span on the text, so the
 * text itself is never changed. While the window scrolls, the handles and the menu hide and come
 * back once scrolling stops. [onSelectionChanged] receives the selected text whenever a selection
 * is made or a drag ends. The controller releases itself when [textView] leaves the window.
 */
class TextSelectionController(
    private val textView: TextView,
    private val menu: TextPopWindow,
    @ColorInt highlightColor: Int,
    @ColorInt handleColor: Int,
    handleSize: Int,
    private val onSelectionChanged: (CharSequence) -> Unit,
) {

    private val dragListener = object : SelectionHandle.DragListener {
        override fun onDragStart(handle: SelectionHandle, rawX: Float, rawY: Float) =
            startDrag(handle, rawX, rawY)

        override fun onDrag(handle: SelectionHandle, rawX: Float, rawY: Float) =
            drag(handle, rawX, rawY)

        override fun onDragEnd(handle: SelectionHandle) = endDrag(handle)
    }

    private val highlight = BackgroundColorSpan(highlightColor)
    private val firstHandle = SelectionHandle(textView.context, handleColor, handleSize, handleSize, dragListener)
        .apply { isStart = true }
    private val secondHandle = SelectionHandle(textView.context, handleColor, handleSize, handleSize, dragListener)
        .apply { isStart = false }

    private var selectionStart = 0
    private var selectionEnd = 0
    private var active = false
    private var released = false

    private var dragging: SelectionHandle? = null
    private var dragAnchor = 0
    private var dragOffsetX = 0f
    private var dragOffsetY = 0f
    private var dragLine = -1

    private var hiddenForScroll = false
    private val showAfterScroll = Runnable {
        hiddenForScroll = false
        if (active && dragging == null) showDecorations()
    }

    private val scrollListener = ViewTreeObserver.OnScrollChangedListener { onWindowScrolled() }
    private val attachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = Unit
        override fun onViewDetachedFromWindow(v: View) = release()
    }

    init {
        textView.viewTreeObserver.addOnScrollChangedListener(scrollListener)
        textView.addOnAttachStateChangeListener(attachListener)
        menu.setOnSeparateItemClickListener(object : TextPopWindow.OnSeparateItemClickListener {
            override fun onClick(titleResId: Int) {
                if (titleResId != io.mosavi.android.base.R.string.chat_message_menu_select_all) {
                    clearSelection()
                }
            }
        })
    }

    fun selectAll() {
        if (released) return
        if (!applySelection(0, textView.text.length)) return
        firstHandle.isStart = true
        secondHandle.isStart = false
        onSelectionChanged(selectedText())
        showDecorations()
    }

    /** Pass every touch the window receives; a new touch outside the handles and menu ends the selection. */
    fun onWindowTouch(event: MotionEvent) {
        if (active && event.actionMasked == MotionEvent.ACTION_DOWN) {
            clearSelection()
        }
    }

    fun clearSelection() {
        active = false
        dragging = null
        textView.removeCallbacks(showAfterScroll)
        (textView.text as? Spannable)?.removeSpan(highlight)
        hideDecorations()
    }

    fun release() {
        if (released) return
        clearSelection()
        released = true
        textView.viewTreeObserver.removeOnScrollChangedListener(scrollListener)
        textView.removeOnAttachStateChangeListener(attachListener)
    }

    private fun startDrag(handle: SelectionHandle, rawX: Float, rawY: Float) {
        if (!active) return
        val layout = textView.layout ?: return
        dragging = handle
        dragAnchor = if (handle.isStart) selectionEnd else selectionStart
        dragLine = layout.getLineForOffset(if (handle.isStart) selectionStart else maxOf(selectionEnd - 1, 0))
        textView.removeCallbacks(showAfterScroll)
        menu.dismiss()
        // Remember where the finger is relative to the handle tip so the tip does not jump to the finger.
        val origin = textOriginOnScreen()
        val tip = edgePoint(layout, if (handle.isStart) selectionStart else selectionEnd, handle.isStart)
        dragOffsetX = origin[0] + tip.x - rawX
        dragOffsetY = origin[1] + tip.y - rawY
    }

    private fun drag(handle: SelectionHandle, rawX: Float, rawY: Float) {
        if (dragging !== handle) return
        val layout = textView.layout ?: return
        val origin = textOriginOnScreen()
        val x = rawX + dragOffsetX - origin[0]
        // The tip sits on the bottom of a line; aim at the middle of the line above it.
        val y = rawY + dragOffsetY - origin[1] - lineHeight(layout) / 2f
        val line = lineAt(layout, y)
        dragLine = line
        val offset = layout.getOffsetForHorizontal(line, x)
        if (offset == dragAnchor) return

        val draggedIsStart = offset < dragAnchor
        handle.isStart = draggedIsStart
        otherHandle(handle).isStart = !draggedIsStart
        val start = minOf(offset, dragAnchor)
        val end = maxOf(offset, dragAnchor)
        if (start == selectionStart && end == selectionEnd) return
        if (applySelection(start, end)) placeHandles()
    }

    private fun endDrag(handle: SelectionHandle) {
        if (dragging !== handle) return
        dragging = null
        if (!active) return
        onSelectionChanged(selectedText())
        showDecorations()
    }

    private fun applySelection(start: Int, end: Int): Boolean {
        val text = spannableText() ?: return false
        val from = start.coerceIn(0, text.length)
        val to = end.coerceIn(from, text.length)
        if (from == to) return false
        selectionStart = from
        selectionEnd = to
        text.setSpan(highlight, from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        active = true
        return true
    }

    private fun selectedText(): CharSequence =
        textView.text.subSequence(selectionStart, selectionEnd).toString()

    /** The text as a [Spannable], converting the TextView's buffer once if needed. */
    private fun spannableText(): Spannable? {
        val text = textView.text
        if (text is Spannable) return text
        textView.setText(text, TextView.BufferType.SPANNABLE)
        return textView.text as? Spannable
    }

    private fun onWindowScrolled() {
        if (!active || dragging != null) return
        if (!hiddenForScroll) {
            hiddenForScroll = true
            hideDecorations()
        }
        textView.removeCallbacks(showAfterScroll)
        textView.postDelayed(showAfterScroll, SHOW_AFTER_SCROLL_MS)
    }

    private fun showDecorations() {
        showHandles()
        menu.show()
    }

    private fun hideDecorations() {
        firstHandle.dismiss()
        secondHandle.dismiss()
        menu.dismiss()
    }

    private fun showHandles() {
        if (!textView.isAttachedToWindow) return
        // Converting the text to a Spannable resets the layout; place the handles after the next pass.
        if (textView.layout == null || textView.isLayoutRequested) {
            textView.doOnLayout { if (active && dragging == null && !hiddenForScroll) placeHandles() }
        } else {
            placeHandles()
        }
    }

    private fun placeHandles() {
        val layout = textView.layout ?: return
        // Handles are placed with showAtLocation, which takes screen coordinates; in a window that
        // does not start at the top of the screen (not edge-to-edge) window coordinates are off by its top.
        val onScreen = IntArray(2)
        textView.getLocationOnScreen(onScreen)
        val inWindow = IntArray(2)
        textView.getLocationInWindow(inWindow)
        val originX = onScreen[0] + textView.totalPaddingLeft - textView.scrollX
        val originY = onScreen[1] + textView.totalPaddingTop - textView.scrollY
        val visible = Rect()
        val anyVisible = textView.getGlobalVisibleRect(visible)
        // getGlobalVisibleRect is in window coordinates.
        visible.offset(onScreen[0] - inWindow[0], onScreen[1] - inWindow[1])
        for (handle in listOf(firstHandle, secondHandle)) {
            val offset = if (handle.isStart) selectionStart else selectionEnd
            val tip = edgePoint(layout, offset, handle.isStart)
            val tipX = originX + tip.x
            val tipY = originY + tip.y
            // A handle whose line has scrolled out of view would float over other content.
            if (anyVisible && tipY > visible.top && tipY <= visible.bottom + 1) {
                handle.show(textView, tipX, tipY)
            } else {
                handle.dismiss()
            }
        }
    }

    /** Where a handle tip goes for [offset]: the bottom of its line, at the edge of the character. */
    private fun edgePoint(layout: Layout, offset: Int, isStart: Boolean): android.graphics.Point {
        // An end offset at the start of a wrapped line belongs to the end of the line before it.
        if (!isStart && offset > 0) {
            val line = layout.getLineForOffset(offset)
            val previousLine = layout.getLineForOffset(offset - 1)
            if (line != previousLine) {
                return android.graphics.Point(
                    layout.getLineRight(previousLine).toInt(),
                    layout.getLineBottom(previousLine),
                )
            }
        }
        val line = layout.getLineForOffset(offset)
        return android.graphics.Point(layout.getPrimaryHorizontal(offset).toInt(), layout.getLineBottom(line))
    }

    /** The line at [y], staying on the current line until the finger is clearly past it. */
    private fun lineAt(layout: Layout, y: Float): Int {
        val candidate = layout.getLineForVertical(y.toInt())
        val current = dragLine
        if (current < 0 || candidate == current) return candidate
        val slop = lineHeight(layout) / 4f
        val stays = y >= layout.getLineTop(current) - slop && y <= layout.getLineBottom(current) + slop
        return if (stays) current else candidate
    }

    private fun lineHeight(layout: Layout): Int =
        if (layout.lineCount == 0) 0 else layout.getLineBottom(0) - layout.getLineTop(0)

    private fun textOriginOnScreen(): IntArray {
        val onScreen = IntArray(2)
        textView.getLocationOnScreen(onScreen)
        onScreen[0] += textView.totalPaddingLeft - textView.scrollX
        onScreen[1] += textView.totalPaddingTop - textView.scrollY
        return onScreen
    }

    private fun otherHandle(handle: SelectionHandle): SelectionHandle =
        if (handle === firstHandle) secondHandle else firstHandle

    private companion object {
        const val SHOW_AFTER_SCROLL_MS = 150L
    }
}
