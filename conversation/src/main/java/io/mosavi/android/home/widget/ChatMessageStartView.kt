package io.mosavi.android.home.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.drawableStart
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.invisible
import io.mosavi.android.base.util.visible
import io.mosavi.android.home.R
import io.mosavi.android.home.databinding.LayoutChatMessageStartBinding
import io.mosavi.android.sdk.model.dto.ConversationItemDto
import io.mosavi.android.sdk.model.schema.ChannelMemberRole
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.GroupMemberRole
import io.mosavi.android.resource.R as RResource

class ChatMessageStartView(
    context: Context,
    attrs: AttributeSet? = null,
) : ConstraintLayout(context, attrs) {

    private var binding: LayoutChatMessageStartBinding =
        LayoutChatMessageStartBinding.inflate(LayoutInflater.from(context), this)

    /**
     * Conversation pubkey currently bound to this View, used during async profile backfill to check whether the View has been recycled for another conversation.
     */
    private var boundPubkey: String? = null

    init {
        var contentLayout = NO_ID
        var tailPadding = 0
        context.theme.obtainStyledAttributes(
            attrs, R.styleable.ChatMessageView, 0, 0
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
            LayoutInflater.from(context).inflate(contentLayout, binding.conversationContent, true)
        }
        if (tailPadding > 0) {
            binding.conversationContent.updateLayoutParams<LayoutParams> {
                marginStart = tailPadding
            }
        }
    }

    fun setData(
        isShowName: Boolean, conversation: ConversationItemDto, burnProgress: Double
    ) {
        binding.conversationState.setContent(
            conversation.state,
            conversation.createdAt,
            conversation.isDisappearing,
            burnProgress,
            false
        )
        renderUserMark(conversation)
        renderUsername(isShowName, conversation)
        renderOther(conversation, isShowName)
    }

    private fun renderOther(
        conversation: ConversationItemDto,
        isShowName: Boolean
    ) {
        boundPubkey = conversation.pubkey
        binding.conversationAvatar.avatar(conversation.pubkey, conversation.userAvatar)
        if (binding.conversationUserMarkLayout.isGone && binding.conversationUserName.isGone) {
            binding.conversationContent.setPadding(0, 0, 0, 0)
        } else {
            binding.conversationContent.setPadding(0, 4.dp2px(), 0, 0)
        }
        if (conversation.userName == null) {
            val target = conversation.pubkey
            DBOperatorManager.fetchUserProfile(target, successCb = { user ->
                if (user == null || user.pubkey != target) return@fetchUserProfile
                // Switch back to the main thread to refresh, and check the View hasn't been recycled for another conversation
                binding.root.post {
                    if (boundPubkey != target) return@post
                    conversation.userName = user.name
                    conversation.userAvatar = user.picture
                    renderUserMark(conversation)
                    renderUsername(isShowName, conversation)
                    binding.conversationAvatar.avatar(conversation.pubkey, conversation.userAvatar)
                }
            })
        }
    }

    private fun renderUsername(
        isShowName: Boolean,
        conversation: ConversationItemDto
    ) {
        if (isShowName) {
            binding.conversationUserName.text = conversation.userName
            binding.conversationUserName.visible()
            binding.conversationUserName.setPadding(0, 0, 4.dp2px(), 0)
        } else if (binding.conversationUserMarkLayout.isVisible) {
            binding.conversationUserName.text = ""
            binding.conversationUserName.invisible()
            binding.conversationUserName.setPadding(0, 0, 0, 0)
        } else {
            binding.conversationUserName.setPadding(0, 0, 0, 0)
            binding.conversationUserName.gone()
        }
    }

    private fun renderUserMark(conversation: ConversationItemDto) {
        val isGroup = conversation.chatType == ConversationRoomType.PRIVATE_GROUP.value
        val isChannel = conversation.chatType == ConversationRoomType.CHANNEL.value
        // Triple(text, drawableStart icon, background)
        val markSpec: Triple<Int, Int, Int>? = when {
            !(isGroup || isChannel) || conversation.role <= 0 -> null
            isChannel && conversation.role == ChannelMemberRole.OWNER.value ->
                Triple(
                    R.string.channel_member_role_badge_owner,
                    RResource.drawable.ic_member_role_owner,
                    RResource.drawable.bg_member_role_owner
                )

            isGroup && conversation.role == GroupMemberRole.OWNER.value ->
                Triple(
                    R.string.group_member_role_badge_owner,
                    RResource.drawable.ic_member_role_owner,
                    RResource.drawable.bg_member_role_owner
                )

            isChannel && conversation.role == ChannelMemberRole.ADMIN.value ->
                Triple(
                    R.string.channel_member_role_badge_admin,
                    RResource.drawable.ic_member_role_admin,
                    RResource.drawable.bg_member_role_admin
                )

            isGroup && conversation.role == GroupMemberRole.ADMIN.value ->
                Triple(
                    R.string.group_member_role_badge_admin,
                    RResource.drawable.ic_member_role_admin,
                    RResource.drawable.bg_member_role_admin
                )

            else -> null
        }
        if (markSpec == null) {
            binding.conversationUserMarkLayout.gone()
            return
        }
        binding.conversationUserMarkLayout.visible()
        binding.conversationUserMark.setText(markSpec.first)
        binding.conversationUserMark.drawableStart(markSpec.second)
        binding.conversationUserMark.setBackgroundResource(markSpec.third)
    }

    fun setVoiceReceivedData(
        isShowName: Boolean, showRed: Boolean, conversation: ConversationItemDto
    ) {
        binding.conversationState.setVoiceReceivedContent(
            showRed, conversation.createdAt
        )
        renderUserMark(conversation)
        renderUsername(isShowName, conversation)
        renderOther(conversation, isShowName)
    }
}
