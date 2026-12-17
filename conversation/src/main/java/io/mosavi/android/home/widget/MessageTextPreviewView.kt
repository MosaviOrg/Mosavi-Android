package io.mosavi.android.home.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.constraintlayout.widget.ConstraintLayout
import coil.load
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.home.databinding.LayoutMessageTextPreviewViewBinding
import io.mosavi.android.sdk.nostr.model.TextPreview

class MessageTextPreviewView(context: Context, attrs: AttributeSet? = null) :
    ConstraintLayout(context, attrs) {

    private var binding: LayoutMessageTextPreviewViewBinding =
        LayoutMessageTextPreviewViewBinding.inflate(LayoutInflater.from(context), this)

    private var paddingHor = 8.dp2px()
    private var paddingVer = 6.dp2px()

    init {
        setPadding(paddingHor, paddingVer, paddingHor, paddingVer)
        setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_container_radius)
    }

    fun setContent(content: TextPreview?) {
        show(content)
    }

    private fun show(it: TextPreview?) {
        binding.textPreviewIcon.load(it?.icon)
        binding.textPreviewTitle.text = it?.title?.trim()
        binding.textPreviewDescription.text = it?.description?.trim()
    }
}