package io.mosavi.android.contact.widget

import android.content.Context
import android.text.Html
import android.text.Spanned
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.constraintlayout.widget.ConstraintLayout
import com.drake.spannable.addSpan
import com.drake.spannable.setSpan
import com.drake.spannable.span.HighlightSpan
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.avatarGroup
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.drawableStart
import io.mosavi.android.base.util.gone
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.LayoutContactItemBinding
import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.dto.ContactRelationshipItemDto
import io.mosavi.android.sdk.model.dto.GroupMetadataDto
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.RelationShipState


class ContactItem(context: Context, attrs: AttributeSet? = null) :
    ConstraintLayout(context, attrs) {

    private var binding: LayoutContactItemBinding =
        LayoutContactItemBinding.inflate(LayoutInflater.from(context), this)

    init {
        val paddingVertical = 8.dp2px()
        val paddingHorizontal = 16.dp2px()
        binding.root.setPadding(
            paddingHorizontal, paddingVertical, paddingHorizontal, paddingVertical
        )
        binding.root.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_container)
    }

    private var myPubkey = UserManager.getCurrentUserProfile()?.pubkey

    fun setContactApplyItem(dto: ContactRelationshipItemDto) {
        binding.contactItemAvatar.avatar(dto.sourceKey, dto.picture)
        binding.contactItemName.text = dto.getShowName(myPubkey)
        if (dto.blocked) {
            binding.contactItemBio.gone()
            val params = binding.contactItemName.layoutParams as LayoutParams
            if (params.bottomToBottom != LayoutParams.PARENT_ID) {
                params.bottomToBottom = LayoutParams.PARENT_ID
            }
            return
        }
        binding.contactItemBio.text = buildString {
            if (UserManager.isMe(dto.sourceKey)) {
                append(getStr(R.string.chat_single_content_me))
                append(": ")
            }
            if (dto.text.isNullOrEmpty()) {
                append(getStr(R.string.chat_single_content_default_greetings))
            } else {
                append(dto.text)
            }
        }
        if (dto.state == RelationShipState.APPLY.value) {
            if (UserManager.isMe(dto.sourceKey)) {
                binding.contactItemStatus.drawableStart(io.mosavi.android.resource.R.drawable.ic_apply_active)
                binding.contactItemStatus.text = getStr(R.string.friend_request_status_waiting)
                binding.contactItemStatus.setTextColor(context.getColor(io.mosavi.android.resource.R.color.text_color_placeholder))
            } else {
                binding.contactItemStatus.drawableStart(0)
                binding.contactItemStatus.text = getStr(R.string.friend_request_status_view)
                binding.contactItemStatus.setTextColor(context.getColor(io.mosavi.android.resource.R.color.brand_color))
            }
        } else if (dto.state == RelationShipState.ACCEPT.value) {
            if (UserManager.isMe(dto.sourceKey)) {
                binding.contactItemStatus.drawableStart(0)
            } else {
                binding.contactItemStatus.drawableStart(io.mosavi.android.resource.R.drawable.ic_apply_active)
            }
            binding.contactItemStatus.text = getStr(R.string.friend_request_status_added)
            binding.contactItemStatus.setTextColor(context.getColor(io.mosavi.android.resource.R.color.text_color_placeholder))
        }
        if (dto.isExpired()) {
            if (dto.state == RelationShipState.APPLY.value) {
                binding.contactItemStatus.drawableStart(if (UserManager.isMe(dto.sourceKey)) io.mosavi.android.resource.R.drawable.ic_apply_active else 0)
            } else if (dto.state == RelationShipState.ACCEPT.value) {
                binding.contactItemStatus.drawableStart(if (UserManager.isMe(dto.sourceKey)) 0 else io.mosavi.android.resource.R.drawable.ic_apply_active)
            }
            binding.contactItemStatus.text = getStr(R.string.friend_request_status_expired)
            binding.contactItemStatus.setTextColor(context.getColor(io.mosavi.android.resource.R.color.text_color_placeholder))
        }
    }

    fun setContactItemDto(meta: ContactItemDto) {
        binding.contactItemAvatar.avatar(meta.pubkey, meta.picture)
        binding.contactItemBio.gone()
        if (meta.type == ConversationRoomType.TEAM.value.toString())
            binding.contactItemName.text = Html.fromHtml(meta.displayName, Html.FROM_HTML_MODE_LEGACY)
        else
            binding.contactItemName.text = meta.getShowName()
        val params = binding.contactItemName.layoutParams as LayoutParams
        if (params.bottomToBottom != LayoutParams.PARENT_ID) {
            params.bottomToBottom = LayoutParams.PARENT_ID
        }
        binding.contactItemStatus.gone()
    }

    fun setGroupMetadata(meta: GroupMetadataDto) {
        binding.contactItemAvatar.avatarGroup(meta.picture)
        binding.contactItemBio.gone()
        val name = if (meta.remark.isNullOrEmpty()) meta.name else meta.remark
        binding.contactItemName.setTextColor(context.getColor(io.mosavi.android.resource.R.color.text_color_placeholder))
        binding.contactItemName.text =
            name?.addSpan(" (${meta.count})")?.setSpan(
                HighlightSpan(
                    resources.getColor(io.mosavi.android.resource.R.color.text_color_primary)
                ), 0, name.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        val params = binding.contactItemName.layoutParams as LayoutParams
        if (params.bottomToBottom != LayoutParams.PARENT_ID) {
            params.bottomToBottom = LayoutParams.PARENT_ID
        }
        binding.contactItemStatus.gone()
    }

}