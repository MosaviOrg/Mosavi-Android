package io.mosavi.android.home.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.BindingAdapter
import com.drake.brv.annotaion.DividerOrientation
import com.drake.brv.utils.dividerSpace
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.cache.ChannelOwnerTransferCache
import io.mosavi.android.base.cache.GroupOwnerTransferCache
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.drawableStatEnd
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.visible
import io.mosavi.android.home.R
import io.mosavi.android.home.databinding.LayoutConversationTopViewBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationTopAvatarBinding
import io.mosavi.android.home.model.GroupCallTop
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.dto.GroupMemberDto
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.res.ChannelOwnerTransferRes
import io.mosavi.android.sdk.model.res.ChannelOwnerTransferStatus
import io.mosavi.android.sdk.model.res.GroupOwnerTransferRes
import io.mosavi.android.sdk.model.res.GroupOwnerTransferStatus
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.util.timestampSec
import com.xiaojinzi.component.impl.Router

class ConversationTopView(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private var pubkey: String? = null
    private var adapter: BindingAdapter? = null
    private var groupCallTop: GroupCallTop? = null
    private var transfer: Any? = null

    private var binding: LayoutConversationTopViewBinding =
        LayoutConversationTopViewBinding.inflate(LayoutInflater.from(context), this)

    init {
        orientation = VERTICAL
        binding.conversationTopGroupCallJoin.setOnClickListener {
            val selectKeys = groupCallTop?.memberStatus?.mapNotNull { it.pubkey }?.toTypedArray()
            // Don't pre-check hasCallingRoom here: it includes incoming-call ringing and would also block "tap the banner to join when invited by this group";
            // busy checks and hints are handled uniformly by the call route interceptor, which lets same-group joins through
            Router.with(context).host(RouterMap.Call.HOST).path(RouterMap.Call.Group.PATH)
                .putString(RouterMap.Call.Group.Params.GROUP_ID, groupCallTop?.chatId)
                .putBoolean(RouterMap.Call.Group.Params.IS_OUTGOING, false)
                .putBoolean(RouterMap.Call.Group.Params.IS_ACTIVE, true)
                .putStringArray(RouterMap.Call.Group.Params.PUBKEYS, selectKeys).forward()
        }
        binding.conversationTopGroupJoinRequest.setOnClickListener {
            Router.with(context).host(RouterMap.Contact.HOST)
                .path(RouterMap.Contact.Group.JoinRequest.PATH).putString(
                    RouterMap.Contact.Group.Params.GROUP_ID, pubkey
                ).forward()
        }
        binding.conversationTopGroupNotice.setOnClickListener {
            Router.with(context).host(RouterMap.Contact.HOST)
                .path(RouterMap.Contact.Group.Notice.PATH)
                .putString(RouterMap.Contact.Group.Params.GROUP_ID, pubkey)
                .putInt(RouterMap.Contact.Group.Notice.Params.CHAT_TYPE, groupCallTop?.chatType)
                .forward()
        }
        binding.conversationTopGroupCalleeRecycler.dividerSpace(
            2.dp2px(), DividerOrientation.HORIZONTAL
        )
        adapter = binding.conversationTopGroupCalleeRecycler.linear(RecyclerView.HORIZONTAL).setup {
            addType<GroupMemberDto>(R.layout.recycler_item_conversation_top_avatar)
            onBind {
                val m = getModel<GroupMemberDto>()
                val binding = getBinding<RecyclerItemConversationTopAvatarBinding>()
                binding.itemConversationTopAvatar.avatar(null, m.picture)
            }
        }
        var collapsed = false
        callView(collapsed)
        binding.conversationTopGroupCallTitle.setOnClickListener {
            collapsed = !collapsed
            callView(collapsed)
        }
        binding.conversationTopGroupTranferInvite.setOnSingleClickListener {
            when (val t = transfer) {
                is ChannelOwnerTransferRes -> {
                    if (MossSDK.getTimestamp() > t.expiredAt.timestampSec()) {
                        channelCancelTransfer()
                    } else {
                        if (t.status == ChannelOwnerTransferStatus.PENDING) {
                            Router.with(context).host(RouterMap.Contact.HOST)
                                .path(RouterMap.Contact.Channel.Transfer.PATH)
                                .putString(RouterMap.Contact.Channel.Params.CHANNEL_ID, pubkey)
                                .forward()
                        } else {
                            channelCancelTransfer()
                        }
                    }
                }

                is GroupOwnerTransferRes -> {
                    if (t.status == GroupOwnerTransferStatus.PENDING.status) {
                        Router.with(context).host(RouterMap.Contact.HOST)
                            .path(RouterMap.Contact.Group.Transfer.PATH)
                            .putString(RouterMap.Contact.Group.Params.GROUP_ID, pubkey).forward()
                    } else {
                        showTransferInvalidAndHide(R.string.group_transfer_recipient_invitation_no_longer_valid_toast)
                        pubkey?.let { pubkey -> GroupOwnerTransferCache.removeCache(pubkey) }
                    }
                }
            }
        }
    }

    private fun channelCancelTransfer() {
        showTransferInvalidAndHide(R.string.channel_transfer_recipient_invitation_no_longer_valid_toast)
        pubkey?.let { pubkey -> ChannelOwnerTransferCache.removeCache(pubkey) }
    }

    private fun callView(collapsed: Boolean) {
        binding.conversationTopGroupCalleeRecycler.visible(collapsed)
        binding.conversationTopGroupCallDivider.visible(collapsed)
        binding.conversationTopGroupCallJoin.visible(collapsed)
        binding.conversationTopGroupCallTitle.drawableStatEnd(
            io.mosavi.android.resource.R.drawable.ic_conversation_group_call_top,
            if (collapsed) io.mosavi.android.resource.R.drawable.ic_right_arrow_24 else io.mosavi.android.resource.R.drawable.ic_arrow_top
        )
    }

    fun setTopInfo(
        pubkey: String?,
        groupCallTop: GroupCallTop,
        requestJoinSize: Int,
        notice: String,
        transfer: Any? = null,
    ) {
        this.pubkey = pubkey
        this.groupCallTop = groupCallTop
        if (groupCallTop.chatId.isEmpty()) {
            binding.conversationTopGroupCall.gone()
        } else {
            binding.conversationTopGroupCall.visible()
            binding.conversationTopGroupCallTitle.text =
                "${groupCallTop.memberStatus?.size} ${getStr(R.string.message_tag_group_call_member_count)}"
            adapter?.models = groupCallTop.memberStatus
        }
        binding.conversationTopGroupJoinRequest.visible(requestJoinSize > 0)
        binding.conversationTopGroupJoinRequest.text =
            "${getStr(R.string.message_tag_alarm_join_request)} ($requestJoinSize)"
        binding.conversationTopGroupNotice.visible(notice.isNotEmpty())
        binding.conversationTopGroupNotice.text = notice
        this.transfer = transfer
        binding.conversationTopGroupTranferInvite.visible(
            when (transfer) {
                is GroupOwnerTransferRes -> transfer.applyId.isNotEmpty() && transfer.status == GroupOwnerTransferStatus.PENDING.status
                is ChannelOwnerTransferRes -> transfer.applyId.isNotEmpty() && transfer.status == ChannelOwnerTransferStatus.PENDING
                else -> false
            }
        )
        binding.conversationTopGroupTranferInvite.setText(if (groupCallTop.chatType == ConversationRoomType.PRIVATE_GROUP.value) R.string.group_chat_group_transfer_ownership_invitation_banner else R.string.channel_chat_channel_transfer_ownership_invitation_banner)
    }

    private fun showTransferInvalidAndHide(content: Int) {
        AlertDialogFragment.newInstance(
            null,
            content,
            null,
            R.string.universal_done_button
        ).show(
            (context as androidx.fragment.app.FragmentActivity).supportFragmentManager,
            AlertDialogFragment.TAG
        )
        binding.conversationTopGroupTranferInvite.gone()
    }

}