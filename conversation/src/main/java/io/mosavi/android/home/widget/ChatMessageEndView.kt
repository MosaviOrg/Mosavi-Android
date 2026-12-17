package io.mosavi.android.home.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.updateLayoutParams
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.home.R
import io.mosavi.android.home.databinding.LayoutChatMessageEndBinding
import io.mosavi.android.sdk.model.dto.ConversationItemDto

class ChatMessageEndView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ConstraintLayout(context, attrs) {

    private var binding: LayoutChatMessageEndBinding =
        LayoutChatMessageEndBinding.inflate(LayoutInflater.from(context), this)


    init {
        var contentLayout = NO_ID
        var tailPadding = 0
        context.theme.obtainStyledAttributes(
            attrs,
            R.styleable.ChatMessageView,
            0,
            0
        ).apply {
            try {
                contentLayout = getResourceId(R.styleable.ChatMessageView_contentLayout, 0)
                tailPadding =
                    getDimensionPixelOffset(R.styleable.ChatMessageView_tailPadding, 12.dp2px())
            } finally {
                recycle()
            }
        }
        setPadding(0, 8.dp2px(), 0, 0)
        if (contentLayout != 0) {
            LayoutInflater.from(context)
                .inflate(contentLayout, binding.conversationContent, true)
        }
        if (tailPadding > 0) {
            binding.conversationContent.updateLayoutParams<LayoutParams> {
                marginEnd = tailPadding
            }
        }
    }

    fun setData(conversation: ConversationItemDto, burnProgress: Double) {
        binding.conversationState.setContent(
            conversation.state,
            conversation.createdAt,
            conversation.isDisappearing,
            burnProgress,
            true
        )
        binding.conversationAvatar.avatar(conversation.pubkey, conversation.userAvatar)
    }

}
