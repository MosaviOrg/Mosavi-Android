package io.mosavi.android.base.widget

import android.content.Context
import android.graphics.drawable.Drawable
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.View.OnFocusChangeListener
import androidx.appcompat.widget.AppCompatEditText

class ClearEditText(
    context: Context,
    attrs: AttributeSet? = null,
) : AppCompatEditText(
    context, attrs
), OnFocusChangeListener, TextWatcher {

    private var hasFocus = false
    private var mClearListener: OnClearListener? = null
    private var endDrawable: Drawable? = null

    fun setClearListener(clearListener: OnClearListener?) {
        mClearListener = clearListener
    }

    init {
        setClearIconVisible(false)
        onFocusChangeListener = this
        addTextChangedListener(this)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            compoundDrawablesRelative[2]?.let {
                val touchable =
                    event.x > width - totalPaddingRight && event.x < width - paddingRight
                if (touchable) {
                    this.setText("")
                    mClearListener?.clear()
                }
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onFocusChange(v: View, hasFocus: Boolean) {
        this.hasFocus = hasFocus
        if (hasFocus) {
            text?.let {
                setClearIconVisible(it.isNotEmpty())
            }
        } else {
            setClearIconVisible(false)
        }
    }

    private fun setClearIconVisible(visible: Boolean) {
        compoundDrawablesRelative[2]?.let {
            endDrawable = it
        }
        setCompoundDrawablesRelative(
            compoundDrawablesRelative[0],
            compoundDrawablesRelative[1],
            if (visible) endDrawable else null,
            compoundDrawablesRelative[3]
        )
    }

    override fun onTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
        if (hasFocus) {
            setClearIconVisible(s.isNotEmpty())
        }
    }

    override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}
    override fun afterTextChanged(s: Editable) {}
    interface OnClearListener {
        fun clear()
    }
}