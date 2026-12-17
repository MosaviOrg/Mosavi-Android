package io.mosavi.android.home.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.FrameLayout
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.widget.ClearTextView
import io.mosavi.android.home.databinding.LayoutConversationQuotedMessageBinding
import io.mosavi.android.home.util.ConversationUtils
import io.mosavi.android.sdk.model.dto.ConversationItemDto
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toJson

class QuotedMessageLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    val binding = LayoutConversationQuotedMessageBinding.inflate(LayoutInflater.from(context), this, true)

    private var onClearListener: () -> Unit? = {}

    fun setOnClearListener(listener: ()-> Unit) {
        this.onClearListener = listener
    }

    init {
        binding.textQuote.setClearListener(object : ClearTextView.OnClearListener {
            override fun clear() {
                onClearListener.invoke()
            }
        })
    }

    fun showQuote(data: ConversationItemDto) {
        L.d("showQuote() data: ${data.toJson()}")
        visible()
        with(binding) {
            textQuote.text = ConversationUtils.toQuoteInputContent(data)
            textQuote.visible()
        }
    }

    fun clearQuote() {
        gone()
        binding.textQuote.text = ""
    }
}

val QuotedMessageLayout.text: CharSequence
    get() = binding.textQuote.text
