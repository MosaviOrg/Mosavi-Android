package io.mosavi.android.base.widget

import android.content.Context
import android.content.res.Resources
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import android.widget.CompoundButton
import android.widget.LinearLayout
import androidx.annotation.ColorRes
import androidx.annotation.DimenRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.mosavi.android.base.R
import io.mosavi.android.base.databinding.LayoutCommonItemBinding
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.drawableEnd
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.sdk.model.getStr

class CommonItemView(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private var binding: LayoutCommonItemBinding =
        LayoutCommonItemBinding.inflate(LayoutInflater.from(context), this)
    private var onCheck: ((CompoundButton, Boolean) -> Unit)? = null
    private var isSwitchUpdating = false

    init {
        var paddingStart = 0
        context.theme.obtainStyledAttributes(
            attrs,
            R.styleable.CommonItem,
            0,
            0
        ).apply {
            try {
                paddingStart = getDimensionPixelOffset(R.styleable.CommonItem_innerPaddingStart, 0)
            } finally {
                recycle()
            }
        }
        val padding = 16.dp2px()
        binding.root.setPadding(padding + paddingStart, padding, padding, padding)
        binding.root.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_container)
        binding.commonItemSwitch.setOnCheckedChangeListener { v, isChecked ->
            if (isSwitchUpdating) {
                return@setOnCheckedChangeListener
            }
            onCheck?.invoke(v, isChecked)
        }
    }

    fun setItem(
        @StringRes titleRes: Int,
        content: String? = "",
        @DrawableRes titleDrawable: Int = 0,
    ) {
        setItem(getStr(titleRes), content, titleDrawable)
    }

    fun setItem(
        @StringRes titleRes: Int,
        @StringRes contentRes: Int,
        @DrawableRes titleDrawable: Int = 0,
    ) {
        setItem(
            getStr(titleRes),
            if (contentRes != Resources.ID_NULL) getStr(contentRes) else "",
            titleDrawable
        )
    }

    fun setItem(title: String, content: String? = "", @DrawableRes titleDrawable: Int = 0) {
        binding.commonItemTitle.text = title
        binding.commonItemContent.text = content
        binding.commonItemContent.drawableEnd(io.mosavi.android.resource.R.drawable.ic_arrow_right_gray)
        binding.commonItemContent.visible()
        binding.commonItemSwitch.gone()
        onCheck = null
        if (titleDrawable != 0) {
            binding.commonItemTitle.setCompoundDrawablesRelativeWithIntrinsicBounds(
                titleDrawable, 0, 0, 0
            )
        }
    }

    fun setItemSwitch(
        titleRes: Int,
        checked: Boolean = false,
        onCheck: (CompoundButton, Boolean) -> Unit
    ) {
        binding.commonItemTitle.text = getStr(titleRes)
        binding.commonItemContent.gone()
        binding.commonItemSwitch.visible()
        this.onCheck = onCheck
        updateSwitchCheckedSilently(checked)
    }

    fun setSwitchCheck(checked: Boolean = false) {
        updateSwitchCheckedSilently(checked)
    }

    fun rollbackSwitch(expected: Boolean) {
        if (binding.commonItemSwitch.isChecked != expected) {
            updateSwitchCheckedSilently(expected)
        }
    }

    private fun updateSwitchCheckedSilently(checked: Boolean) {
        isSwitchUpdating = true
        binding.commonItemSwitch.isChecked = checked
        isSwitchUpdating = false
    }

    fun setSwitchEnable(enable: Boolean = false) {
        binding.commonItemSwitch.isEnabled = enable
    }

    fun setTitleFontBold(isBold: Boolean = false) {
        binding.commonItemTitle.typeface = if (isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    fun setTitleColor(@ColorRes color: Int) {
        binding.commonItemTitle.setTextColor(resources.getColor(color))
    }

    fun setContent(content: String?) {
        binding.commonItemContent.text = content
    }

    fun setContentStyle(@ColorRes color: Int, @DimenRes size: Int) {
        binding.commonItemContent.setTextColor(resources.getColor(color))
        binding.commonItemContent.setTextSize(
            TypedValue.COMPLEX_UNIT_PX,
            resources.getDimension(size)
        )
    }

    fun hideArrow() {
        binding.commonItemContent.drawableEnd(0)
    }

    fun setContent(@StringRes content: Int) {
        binding.commonItemContent.text = getStr(content)
    }

    fun getContent(): String {
        return binding.commonItemContent.text.toString()
    }

}