package io.mosavi.android.base.widget

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.res.ResourcesCompat
import io.mosavi.android.base.databinding.LayoutBaseToolbarBinding
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.visible
import io.mosavi.android.sdk.model.getStr

class BaseToolbar(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {

    var binding: LayoutBaseToolbarBinding =
        LayoutBaseToolbarBinding.inflate(LayoutInflater.from(context), this)

    fun initToolbar(@StringRes title: Int) {
        initToolbar(false, getStr(title))
    }

    fun initToolbar(@StringRes title: Int, showDivider: Boolean = true, back: () -> Unit) {
        initToolbar(getStr(title), showDivider, back)
    }

    fun initToolbar(hideBack: Boolean, @StringRes title: Int) {
        initToolbar(hideBack, getStr(title))
    }

    fun initToolbar(hideBack: Boolean, title: String) {
        binding.toolbarTitle.text = title
        if (hideBack) {
            binding.toolbarBack.gone()
        } else {
            binding.toolbarBack.visible()
        }
    }

    fun initToolbar(title: String, showDivider: Boolean = true, back: () -> Unit) {
        binding.toolbarTitle.text = title
        binding.toolbarBack.setOnClickListener {
            back()
        }
        if (showDivider) {
            binding.toolbarDivider.visible()
        } else {
            binding.toolbarDivider.gone()
        }
    }

    fun hideDivider() {
        binding.toolbarDivider.gone()
    }

    fun setTitleColor(@ColorRes color: Int) {
        binding.toolbarTitle.setTextColor(ResourcesCompat.getColor(resources, color, null))
    }

    fun setTitle(titleRes: Int) {
        val title = getStr(titleRes)
        if (title != binding.toolbarTitle.text.toString()) {
            binding.toolbarTitle.text = title
        }
    }

    fun setTitle(title: String) {
        binding.toolbarTitle.text = title
    }

    fun setLeftMenu(@StringRes name: Int, click: () -> Unit) {
        setLeftMenu(getStr(name), click)
    }

    fun setLeftMenu(name: String, click: () -> Unit) {
        binding.toolbarBack.gone()
        binding.toolbarLeftMenu.visible()
        binding.toolbarLeftMenu.text = name
        binding.toolbarLeftMenu.setOnClickListener {
            click()
        }
    }

    fun setLeftMenuDrawable(@DrawableRes menuDrawRes: Int, click: () -> Unit) {
        binding.toolbarMenuImg.gone()
        binding.toolbarBack.setImageResource(menuDrawRes)
        binding.toolbarBack.visible()
        binding.toolbarBack.setOnClickListener {
            click()
        }
    }

    fun setRightMenu(name: String, click: () -> Unit) {
        binding.toolbarMenu.visible()
        binding.toolbarMenuImg.gone()
        binding.toolbarMenu.text = name
        binding.toolbarMenu.setOnSingleClickListener {
            click()
        }
    }

    fun setRightMenu(textColor: Int?) {
        if (textColor == null) {
            return
        }
        binding.toolbarMenu.setTextColor(textColor)
    }

    fun setRightMenu(@DrawableRes menuDrawRes: Int, click: (v: View) -> Unit) {
        binding.toolbarMenuImg.visible()
        binding.toolbarMenu.gone()
        binding.toolbarMenuImg.setImageResource(menuDrawRes)
        binding.toolbarMenuImg.setOnSingleClickListener {
            click(it)
        }
    }

    fun hideRightMenu(){
        binding.toolbarMenuImg.gone()
        binding.toolbarMenu.gone()
    }

    fun setBackIcon(drawableResId: Int, click: () -> Unit = {}) {
        binding.toolbarBack.setImageDrawable(
            ResourcesCompat.getDrawable(
                resources,
                drawableResId,
                null
            )
        )
        binding.toolbarBack.setOnClickListener { click() }
    }

    fun setFontBold(isBold: Boolean) {
        binding.toolbarTitle.typeface = if (isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }
}