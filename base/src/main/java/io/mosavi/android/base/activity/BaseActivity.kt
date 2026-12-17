package io.mosavi.android.base.activity

import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.viewbinding.ViewBinding
import io.mosavi.android.base.data.Constant
import io.mosavi.android.sdk.util.L


abstract class BaseActivity<Binding : ViewBinding> : BaseRootActivity() {

    val binding: Binding by lazy { obtainViewBinding() }

    private var firstLoad = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L.d("BaseActivity onCreate() this: $this")
        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val imeHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            if (imeHeight > 0 && Constant.keyboardHeight == 0) {
                Constant.keyboardHeight = imeHeight
            } else {
                if (imeHeight > 0 && Constant.keyboardHeight != imeHeight) {
                    if (imeHeight < Constant.keyboardHeight && (Constant.keyboardHeight - imeHeight) < 200) {
                        Constant.keyboardHeight = imeHeight
                    }
                }
            }
            if (firstLoad && systemBars.top > 0) {
                val edge = getEdge(systemBars)
                v.setPadding(edge.left, edge.top, edge.right, edge.bottom)
                firstLoad = false
            }
            insets
        }
        setContentView(binding.root)
        binding.root.background?.let {
            if (it is ColorDrawable) {
                window.decorView.setBackgroundColor(it.color)
            }
        }
    }

    abstract fun obtainViewBinding(): Binding

    open fun getEdge(systemBars: Insets): Insets {
        return systemBars
    }

    open fun canTouchHideInput() = true

    open fun getIgnoreHideInputView(): ArrayList<View> = arrayListOf()

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        try {
            if (ev.action == MotionEvent.ACTION_DOWN) {
                val v = currentFocus
                if (canTouchHideInput() && isShouldHideInput(v, ev)
                    && !isInIgnoreHideInputViews(ev)
                ) {
                    val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.hideSoftInputFromWindow(v?.windowToken, 0)
                    v?.clearFocus()
                    return true
                }
                return super.dispatchTouchEvent(ev)
            }
            return window.superDispatchTouchEvent(ev) || onTouchEvent(ev)

        } catch (e: Exception) {
            L.e(e)
            return super.dispatchTouchEvent(ev)
        }
    }

    private fun isShouldHideInput(view: View?, event: MotionEvent): Boolean {
        var res = false
        view?.let { v ->
            if (v is EditText) {
                res = !calculateTouchInView(v, event)
            }
        }
        return res
    }

    fun isInIgnoreHideInputViews(event: MotionEvent): Boolean {
        if (getIgnoreHideInputView().isEmpty()) {
            return false
        }
        getIgnoreHideInputView().forEach { v ->
            val res = calculateTouchInView(v, event)
            if (res) return true
        }
        return false
    }

    fun calculateTouchInView(v: View, event: MotionEvent): Boolean {
        val leftTop = intArrayOf(0, 0)
        v.getLocationInWindow(leftTop)
        val left = leftTop[0]
        val top = leftTop[1]
        val bottom = top + v.height
        val right = left + v.width
        return (event.x > left && event.x < right && event.y > top && event.y < bottom)
    }

}