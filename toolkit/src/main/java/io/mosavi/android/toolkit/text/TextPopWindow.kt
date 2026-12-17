package io.mosavi.android.toolkit.text

import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.toolkit.R

/**
 * Menu of actions shown next to a long-pressed message.
 *
 * Each item is (icon resource, title resource, click listener). Up to [COLUMNS] items sit in one
 * row centered on [msgView]; more items wrap into rows centered on the screen. The menu prefers
 * the space above [msgView] and falls back to below it.
 */
class TextPopWindow(
    private val context: Context,
    private val msgView: View,
    private val itemList: MutableList<Triple<Int, Int, OnSeparateItemClickListener>>,
) {

    interface OnSeparateItemClickListener {
        fun onClick(titleResId: Int)
    }

    interface OnDismissListener {
        fun onDismiss()
    }

    /** Called when the menu closes, for any reason. */
    var mDismissListener: PopupWindow.OnDismissListener? = null

    private var itemClickListener: OnSeparateItemClickListener? = null

    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_home_add_window)
        val padding = CONTENT_PADDING_DP.dp2px()
        setPadding(padding, padding, padding, padding)
    }

    private val popupWindow = PopupWindow(
        content,
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
        false,
    ).apply {
        isOutsideTouchable = true
        setOnDismissListener { mDismissListener?.onDismiss() }
    }

    fun isShowing(): Boolean = popupWindow.isShowing

    /** Listener notified after any item's own listener runs. */
    fun setOnSeparateItemClickListener(listener: OnSeparateItemClickListener) {
        itemClickListener = listener
    }

    /** Removes [removes], moves [adds] to the end, then shows or relayouts the menu. */
    fun updates(
        adds: List<Triple<Int, Int, OnSeparateItemClickListener>>,
        removes: List<Triple<Int, Int, OnSeparateItemClickListener>>,
    ) {
        itemList.removeAll(adds)
        itemList.removeAll(removes)
        itemList.addAll(adds)
        showOrUpdate()
    }

    fun show() {
        if (itemList.isEmpty()) return
        showOrUpdate()
    }

    fun dismiss() {
        popupWindow.dismiss()
    }

    private fun showOrUpdate() {
        if (!msgView.isAttachedToWindow) return
        if (itemList.isEmpty()) {
            dismiss()
            return
        }
        bindItems()
        content.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val width = content.measuredWidth
        val height = content.measuredHeight
        val (x, y) = menuPosition(width, height)
        if (popupWindow.isShowing) {
            popupWindow.update(x, y, width, height)
        } else {
            popupWindow.width = width
            popupWindow.height = height
            popupWindow.showAtLocation(msgView, Gravity.NO_GRAVITY, x, y)
        }
    }

    private fun bindItems() {
        content.removeAllViews()
        val inflater = LayoutInflater.from(context)
        var row: LinearLayout? = null
        itemList.toList().forEachIndexed { index, item ->
            if (index % COLUMNS == 0) {
                row = LinearLayout(context).also { content.addView(it) }
            }
            val itemView = inflater.inflate(R.layout.item_text_action, row, false)
            itemView.findViewById<ImageView>(R.id.text_action_icon).setImageResource(item.first)
            itemView.findViewById<TextView>(R.id.text_action_label).setText(item.second)
            itemView.setOnClickListener { onItemClick(item) }
            row?.addView(itemView)
        }
    }

    private fun onItemClick(item: Triple<Int, Int, OnSeparateItemClickListener>) {
        val titleResId = item.second
        item.third.onClick(titleResId)
        itemClickListener?.onClick(titleResId)
        // "Select all" changes the selection and keeps the menu open for the next action.
        if (titleResId != io.mosavi.android.base.R.string.chat_message_menu_select_all) {
            dismiss()
        }
    }

    /** Top-left corner of the menu, in screen coordinates. */
    private fun menuPosition(width: Int, height: Int): Pair<Int, Int> {
        val metrics = context.resources.displayMetrics
        val screenWidth = metrics.widthPixels
        val screenHeight = metrics.heightPixels
        val statusBarHeight = ViewCompat.getRootWindowInsets(msgView)
            ?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
        val edgeMargin = EDGE_MARGIN_DP.dp2px()
        val gap = GAP_DP.dp2px()

        val anchor = IntArray(2)
        msgView.getLocationOnScreen(anchor)
        val anchorTop = anchor[1]
        val anchorBottom = anchorTop + msgView.height

        val x = if (itemList.size > COLUMNS) {
            (screenWidth - width) / 2
        } else {
            val centered = anchor[0] + msgView.width / 2 - width / 2
            centered.coerceIn(edgeMargin, (screenWidth - edgeMargin - width).coerceAtLeast(edgeMargin))
        }

        val fitsAbove = anchorTop - gap - height > statusBarHeight
        val y = when {
            fitsAbove -> anchorTop - gap - height
            // Keep clear of the input bar when the message reaches the bottom of the screen.
            anchorBottom > screenHeight - BOTTOM_RESERVED_DP.dp2px() -> screenHeight * 3 / 4
            else -> anchorBottom + gap
        }
        return x to y
    }

    private companion object {
        const val COLUMNS = 5
        const val CONTENT_PADDING_DP = 8
        const val EDGE_MARGIN_DP = 12
        const val GAP_DP = 8
        const val BOTTOM_RESERVED_DP = 164
    }
}
