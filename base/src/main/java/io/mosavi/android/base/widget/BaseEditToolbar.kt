package io.mosavi.android.base.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import androidx.annotation.StringRes
import androidx.constraintlayout.widget.ConstraintLayout
import io.mosavi.android.base.databinding.LayoutBaseEditTooblarBinding
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.visible
import io.mosavi.android.sdk.model.getStr

class BaseEditToolbar(context: Context, attrs: AttributeSet? = null) :
    ConstraintLayout(context, attrs) {

    var binding: LayoutBaseEditTooblarBinding =
        LayoutBaseEditTooblarBinding.inflate(LayoutInflater.from(context), this)

    fun initToolbar(
        @StringRes title: Int,
        back: () -> Unit,
        done: () -> Unit,
    ) {
        initToolbar(getStr(title), true, back, done)
    }

    fun initToolbar(
        @StringRes title: Int,
        showDivider: Boolean = true,
        back: () -> Unit,
        done: () -> Unit,
    ) {
        initToolbar(getStr(title), showDivider, back, done)
    }

    fun initToolbar(
        title: String,
        showDivider: Boolean = false,
        back: () -> Unit,
        done: () -> Unit,
    ) {
        binding.toolbarTitle.text = title
        binding.toolbarCancel.setOnSingleClickListener {
            back()
        }
        if (showDivider) {
            binding.toolbarDivider.visible()
        } else {
            binding.toolbarDivider.gone()
        }
        binding.toolbarConfirm.setOnSingleClickListener {
            done()
        }
    }

    fun setRightMenu(@StringRes name: Int) {
        binding.toolbarConfirm.text = getStr(name)
    }

    fun setConfirmEnable(isEnable: Boolean) {
        binding.toolbarConfirm.isEnabled = isEnable
    }

    fun getRightMenu(): View {
        return binding.toolbarConfirm
    }

    fun getLeftMenu(): View {
        return binding.toolbarCancel
    }
}