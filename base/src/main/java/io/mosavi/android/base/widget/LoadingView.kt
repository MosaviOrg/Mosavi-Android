package io.mosavi.android.base.widget

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.LinearLayout
import androidx.annotation.StringRes
import io.mosavi.android.base.databinding.LayoutLoadingViewBinding
import io.mosavi.android.resource.LottieAssetNames

class LoadingView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private val binding: LayoutLoadingViewBinding =
        LayoutLoadingViewBinding.inflate(LayoutInflater.from(context), this)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        binding.loadingLottie.setAnimation(LottieAssetNames.LOADING)
        binding.loadingLottie.playAnimation()
    }

    fun setTitle(@StringRes title: Int) {
        binding.loadingText.setText(title)
    }

}
