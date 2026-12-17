package io.mosavi.android.base.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.mosavi.android.base.databinding.LayoutEmptyViewBinding
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.sdk.model.getStr

class EmptyView(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    var binding: LayoutEmptyViewBinding =
        LayoutEmptyViewBinding.inflate(LayoutInflater.from(context), this)

    init {
        orientation = VERTICAL
    }

    fun setTip(@StringRes tip: Int) {
        binding.emptyImg.visible()
        binding.emptyTip.text = getStr(tip)
    }

    fun setData(@DrawableRes img: Int, @StringRes tip: Int) {
        binding.emptyImg.visible()
        binding.emptyTip.text = getStr(tip)
        binding.emptyImg.setImageResource(img)
    }

    /**
     * Text-only empty state: hides the illustration.
     *
     * Centering and other layout is left to the user via android:gravity in XML; this component makes no global assumptions --
     * init runs after the super constructor parses the XML attributes, so setting gravity in init would silently override the user's XML.
     */
    fun setTipNoImg(@StringRes tip: Int) {
        binding.emptyTip.text = getStr(tip)
        binding.emptyImg.gone()
    }

}
