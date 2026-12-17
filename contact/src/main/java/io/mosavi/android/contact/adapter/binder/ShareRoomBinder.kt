package io.mosavi.android.contact.adapter.binder

import android.text.Html
import android.view.View
import com.drake.brv.BindingAdapter
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.avatarChannel
import io.mosavi.android.base.util.avatarGroup
import io.mosavi.android.base.util.drawableStart
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.contact.OnSelectUsersListener
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.RecyclerItemMultiSelectContactBinding
import io.mosavi.android.sdk.model.dto.SelectConversationRoomItem
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.util.RemoteConfigUtils
import io.mosavi.android.sdk.util.TimeUtils

/**
 * Binding unit for "conversation rows" (contacts / groups / channels / recent conversations) in the share flow.
 *
 * Corresponds to the addType / onBind / onClick of [SelectConversationRoomItem] in the original `ContactAdapter`.
 * Channel rows additionally render an "invisible / mute all" status icon, and are grayed out and unselectable when invisible or muted.
 */
class ShareRoomBinder(
    private val fromSearch: Boolean,
    private val selectUsersListener: OnSelectUsersListener?,
) : ContactItemBinder {

    override fun register(adapter: BindingAdapter) {
        adapter.addType<SelectConversationRoomItem>(R.layout.recycler_item_multi_select_contact)
    }

    override fun handles(model: Any): Boolean = model is SelectConversationRoomItem

    override fun onBind(holder: BindingAdapter.BindingViewHolder, model: Any) {
        val m = model as? SelectConversationRoomItem ?: return
        val binding = holder.getBinding<RecyclerItemMultiSelectContactBinding>()
        binding.contactItemName.text =
            Html.fromHtml(m.getRealName(), Html.FROM_HTML_MODE_LEGACY)
        binding.contactItemTime.gone()
        binding.contactItemAlias.drawableStart(0)
        when (m.chatType) {
            ConversationRoomType.PRIVATE.value ->
                binding.contactItemAvatar.avatar(m.id, m.userAvatar)

            ConversationRoomType.CHANNEL.value ->
                binding.contactItemAvatar.avatarChannel(m.userAvatar)

            else ->
                binding.contactItemAvatar.avatarGroup(m.userAvatar)
        }
        m.burnAt?.takeIf { it > 0 }?.let { ttl ->
            binding.contactItemAlias.drawableStart(io.mosavi.android.resource.R.drawable.ic_burn_open_hint)
            binding.contactItemAlias.text = TimeUtils.parseTTL(ttl).third
            binding.contactItemAlias.visible()
        } ?: run {
            if (m.displayName?.isNotEmpty() == true) {
                binding.contactItemAlias.text = Html.fromHtml(
                    "${getStr(io.mosavi.android.search.R.string.universal_group_member)}: ${m.displayName}",
                    Html.FROM_HTML_MODE_LEGACY,
                )
                binding.contactItemAlias.visible()
            } else {
                binding.contactItemAlias.gone()
            }
        }
        binding.contactItemSelected.isSelected = m.isSelect
        if (m.isSticky == true) {
            binding.contactItem.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_conversation_sticky)
        } else {
            binding.contactItem.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_container)
        }

        // Channel status indicator: right after the name, a single icon switched by condition (muted takes precedence over invisible); the whole row is grayed out and unselectable when invisible or muted.
        // Owner/admin (channelManageable) can bypass mute-all, so muting doesn't apply and the mute icon is not shown; the UI matches a normal row.
        val isChannel = m.chatType == ConversationRoomType.CHANNEL.value
        val statusIcon = when {
            !isChannel -> null
            m.channelMuted && !m.channelManageable -> io.mosavi.android.resource.R.drawable.ic_channel_role_mute
            m.channelHidden -> io.mosavi.android.resource.R.drawable.ic_channel_role_hidden
            else -> null
        }
        if (statusIcon != null) {
            binding.contactItemChannelStatus.setImageResource(statusIcon)
            binding.contactItemChannelStatus.visibility = View.VISIBLE
        } else {
            binding.contactItemChannelStatus.visibility = View.GONE
        }
        binding.contactItem.alpha = if (m.selectable) 1f else 0.5f
    }

    override val clickIds: IntArray = intArrayOf(R.id.contact_item)

    override fun onClick(
        adapter: BindingAdapter,
        holder: BindingAdapter.BindingViewHolder,
        viewId: Int,
        model: Any,
    ): Boolean {
        val m = model as? SelectConversationRoomItem ?: return false
        // Channel invisible / mute all -> not selectable; swallow the click.
        if (!m.selectable) return true
        if (!m.isSelect &&
            (selectUsersListener?.getSelectRooms() ?: 0) >=
            RemoteConfigUtils.getChatConfig().maxNumberOfSharedChats
        ) {
            selectUsersListener?.onSelectRoomsUpToLimit()
        } else {
            m.toggleSelect()
            m.time = if (m.isSelect) System.currentTimeMillis() else 0
            adapter.notifyItemChanged(holder.modelPosition)
            selectUsersListener?.onSelectRoom(fromSearch, m)
        }
        return true
    }
}
