package io.mosavi.android.base.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.annotation.StringRes
import io.mosavi.android.base.databinding.LayoutSearchHintBinding
import io.mosavi.android.resource.R

class SearchHintView(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {

    private var binding: LayoutSearchHintBinding =
        LayoutSearchHintBinding.inflate(LayoutInflater.from(context), this)

    init {
        setBackgroundResource(R.drawable.bg_search_hint)
    }

    fun setHint(@StringRes hint: Int) {
        binding.searchHint.setText(hint)
    }
}