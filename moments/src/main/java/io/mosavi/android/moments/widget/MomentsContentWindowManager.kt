package io.mosavi.android.moments.widget


import android.graphics.Color
import android.widget.PopupWindow
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import io.mosavi.android.base.R
import io.mosavi.android.base.util.ClipboardUtils
import io.mosavi.android.toolkit.text.TextPopWindow


object MomentsContentWindowManager {
    fun pop(
        activity: AppCompatActivity,
        content: String,
        view: TextView,
        @ColorRes selectBgColor: Int? = null
    ) {
        val items = mutableListOf<Triple<Int, Int, TextPopWindow.OnSeparateItemClickListener>>()
        items.add(
            Triple(
                io.mosavi.android.resource.R.drawable.ic_tool_pop_copy,
                R.string.chat_message_menu_copy,
                object : TextPopWindow.OnSeparateItemClickListener {
                    override fun onClick(titleResId: Int) {
                        copy(activity, content)
                    }
                })
        )
        val pop = TextPopWindow(activity, view, items)
        pop.show()
        pop.mDismissListener = PopupWindow.OnDismissListener {
            view.setBackgroundColor(Color.TRANSPARENT)
            pop.mDismissListener = null
        }
        view.setBackgroundColor(
            ContextCompat.getColor(
                activity,
                selectBgColor ?: io.mosavi.android.resource.R.color.bg_color_button_background
            )
        )
    }

    private fun copy(activity: AppCompatActivity, selectedText: String?) {
        ClipboardUtils.write(selectedText)
    }
}