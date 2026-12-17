package io.mosavi.android.base.widget

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import android.view.View.OnClickListener
import androidx.annotation.DrawableRes
import androidx.appcompat.widget.AppCompatImageView
import io.mosavi.android.base.util.ClipboardUtils
import io.mosavi.android.resource.R

class CopyView(context: Context, attrs: AttributeSet? = null) : AppCompatImageView(context, attrs),
    OnClickListener {

    private var handler: Handler
    private var content: String? = ""
    private var copyIcon: Int = 0
    private var isSensitive: Boolean = false

    init {
        copyIcon = R.drawable.ic_generate_key_btn_copy
        setImageResource(copyIcon)
        setOnClickListener(this)
        handler = Handler(Looper.getMainLooper())
    }

    fun setContent(
        content: String?,
        @DrawableRes copyIcon: Int = R.drawable.ic_generate_key_btn_copy,
        isSensitive: Boolean = false,
    ) {
        this.content = content
        this.copyIcon = copyIcon
        this.isSensitive = isSensitive
        setImageResource(copyIcon)
    }

    override fun onClick(v: View?) {
        ClipboardUtils.write(content, isSensitive = isSensitive)
        setImageResource(R.drawable.ic_generate_key_copied)
        handler.postDelayed({
            setImageResource(copyIcon)
        }, 3000)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacksAndMessages(null)
    }

}