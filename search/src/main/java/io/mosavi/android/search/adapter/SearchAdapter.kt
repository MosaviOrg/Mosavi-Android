package io.mosavi.android.search.adapter

import android.content.Intent
import android.text.Html
import androidx.appcompat.app.AppCompatActivity.RESULT_OK
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.databinding.RecyclerItemResultNoBinding
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.Divider
import io.mosavi.android.base.model.EmptyItem
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.avatarChannel
import io.mosavi.android.base.util.avatarGroup
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.dto.GroupContactItemDto
import io.mosavi.android.sdk.model.dto.GroupMemberDto
import io.mosavi.android.sdk.model.dto.GroupMetadataDto
import io.mosavi.android.sdk.model.dto.SearchConversionResultDto
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.FriendType
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.util.TimeUtils
import io.mosavi.android.search.R
import io.mosavi.android.search.SearchActivity
import io.mosavi.android.search.SearchActivity.Companion.TYPE_GROUP_MEMBER
import io.mosavi.android.search.databinding.RecyclerItemResultContactBinding
import io.mosavi.android.search.databinding.RecyclerItemResultDividerBinding
import io.mosavi.android.search.databinding.RecyclerItemResultRoomBinding
import io.mosavi.android.search.databinding.RecyclerItemResultSearchContactBinding
import io.mosavi.android.search.databinding.RecyclerItemResultTitleBinding
import io.mosavi.android.search.model.JoinedChannelItem
import io.mosavi.android.search.model.MoreItem
import io.mosavi.android.search.model.RoomItem
import io.mosavi.android.search.model.SearchItem
import io.mosavi.android.search.model.TitleItem
import io.mosavi.android.search.model.UnjoinedChannelItem
import io.mosavi.android.service_interface.contact.SelectContactService
import com.xiaojinzi.component.impl.Router
import com.xiaojinzi.component.impl.service.service

class SearchAdapter(
    val activity: SearchActivity,
    recycler: RecyclerView,
    type: String?,
    selectAction: String?,
    val roomId: String?
) {

    private val paddingVel = 2.dp2px()
    private val paddingHoz = 16.dp2px()

    private val dividerSmallHeight = (0.3f).dp2px().toInt()
    private val dividerHeight = (8).dp2px()

    private val adapter = recycler.linear().setup {
        addType<TitleItem>(R.layout.recycler_item_result_title)
        addType<ContactItemDto>(R.layout.recycler_item_result_contact)
        addType<SearchConversionResultDto>(R.layout.recycler_item_result_contact)
        addType<Divider>(R.layout.recycler_item_result_divider)
        addType<MoreItem>(R.layout.recycler_item_result_title)
        addType<SearchItem>(R.layout.recycler_item_result_search_contact)
        addType<EmptyItem>(io.mosavi.android.base.R.layout.recycler_item_result_no)
        addType<RoomItem>(R.layout.recycler_item_result_room)
        addType<GroupContactItemDto>(R.layout.recycler_item_result_contact)
        addType<UnjoinedChannelItem>(R.layout.recycler_item_result_contact)
        addType<JoinedChannelItem>(R.layout.recycler_item_result_contact)
        addType<GroupMetadataDto>(R.layout.recycler_item_result_contact)
        addType<GroupMemberDto>(R.layout.recycler_item_result_contact)

        onBind {
            when (val m = getModel<Any>()) {
                is TitleItem -> {
                    val binding = getBinding<RecyclerItemResultTitleBinding>()
                    binding.root.text = getStr(m.title)
                    binding.root.setTextColor(context.getColor(io.mosavi.android.resource.R.color.text_color_placeholder))
                    binding.root.setPadding(paddingHoz, paddingVel, paddingHoz, paddingVel)
                }

                is SearchConversionResultDto -> {
                    val binding = getBinding<RecyclerItemResultContactBinding>()
                    if (m.roomType == ConversationRoomType.PRIVATE_GROUP.value) {
                        binding.contactItemAvatar.avatarGroup(m.picture)
                    } else if (m.roomType == ConversationRoomType.CHANNEL.value) {
                        binding.contactItemAvatar.avatarChannel(m.picture)
                    } else {
                        binding.contactItemAvatar.avatar(m.pubkey, m.picture)
                    }
                    binding.contactItemName.text = m.getShowName()
                    if (m.count > 1) {
                        val mark =
                            if (m.count > 999) "999+ ${getStr(R.string.search_chat_history_message_count)}"
                            else "${m.count} ${getStr(R.string.search_chat_history_message_count)}"
                        binding.contactItemAlias.text = mark
                        binding.contactItemTime.gone()
                    } else {
                        binding.contactItemTime.visible()
                        binding.contactItemTime.text = TimeUtils.conversationRoomTime(m.createdAt)
                        val content =
                            if (m.msgType == MessageType.CONTACT_CARD.value) "[${getStr(R.string.message_tag_contact)}]" else m.plaintext
                        if (!content.isNullOrEmpty()) {
                            binding.contactItemAlias.text =
                                Html.fromHtml(content, Html.FROM_HTML_MODE_LEGACY)
                        }
                    }
                    binding.contactItemAlias.visible()
                    binding.contactItemAlias.setTextColor(context.getColor(io.mosavi.android.resource.R.color.text_color_placeholder))
                }

                is GroupContactItemDto -> {
                    val binding = getBinding<RecyclerItemResultContactBinding>()
                    if (m.type == ConversationRoomType.CHANNEL.value.toString()) {
                        binding.contactItemAvatar.avatarChannel(m.picture)
                    } else {
                        binding.contactItemAvatar.avatarGroup(m.picture)
                    }
                    m.name?.let {
                        binding.contactItemName.text =
                            Html.fromHtml(m.name, Html.FROM_HTML_MODE_LEGACY)
                    } ?: run {
                        binding.contactItemName.text = ""
                    }
                    val showName = if (m.groupAlias?.isNotEmpty() == true) m.groupAlias
                    else if (m.alias?.isNotEmpty() == true) m.alias
                    else m.displayName ?: ""
                    if (showName?.isNotEmpty() == true) {
                        binding.contactItemAlias.text = Html.fromHtml(
                            "${getStr(R.string.universal_group_member)}: $showName",
                            Html.FROM_HTML_MODE_LEGACY
                        )
                        binding.contactItemAlias.visible()
                    } else {
                        binding.contactItemAlias.gone()
                    }
                    binding.contactItemTime.gone()
                    binding.contactItemAlias.setTextColor(context.getColor(io.mosavi.android.resource.R.color.text_color_primary))
                }

                is UnjoinedChannelItem -> {
                    val binding = getBinding<RecyclerItemResultContactBinding>()
                    binding.contactItemAvatar.avatarChannel(m.avatar)
                    binding.contactItemName.text = Html.fromHtml(m.name, Html.FROM_HTML_MODE_LEGACY)
                    binding.contactItemAlias.text = getStr(
                        R.string.channel_share_link_landing_page_member_count,
                        m.memberCount.toString()
                    )
                    binding.contactItemAlias.visible()
                    binding.contactItemTime.gone()
                }

                is JoinedChannelItem -> {
                    val binding = getBinding<RecyclerItemResultContactBinding>()
                    binding.contactItemAvatar.avatarChannel(m.avatar)
                    binding.contactItemName.text =
                        Html.fromHtml(m.name, Html.FROM_HTML_MODE_LEGACY)
                    binding.contactItemAlias.gone()
                    binding.contactItemTime.gone()
                }

                is ContactItemDto -> {
                    val binding = getBinding<RecyclerItemResultContactBinding>()
                    binding.contactItemAvatar.avatar(m.pubkey, m.picture)
                    m.name?.let {
                        binding.contactItemName.text =
                            Html.fromHtml(m.name, Html.FROM_HTML_MODE_LEGACY)
                    } ?: run {
                        binding.contactItemName.text = ""
                    }
                    if (m.alias.isNullOrEmpty()) {
                        binding.contactItemAlias.gone()
                    } else {
                        binding.contactItemAlias.visible()
                        if (m.type == FriendType.GROUP.value) {
                            binding.contactItemAlias.text = Html.fromHtml(
                                "${getStr(R.string.universal_group_member)}: ${m.alias}",
                                Html.FROM_HTML_MODE_LEGACY
                            )
                        } else {
                            binding.contactItemAlias.text = Html.fromHtml(
                                "${getStr(R.string.universal_alias)}: ${m.alias}",
                                Html.FROM_HTML_MODE_LEGACY
                            )
                        }
                    }
                    binding.contactItemTime.gone()
                    binding.contactItemAlias.setTextColor(context.getColor(io.mosavi.android.resource.R.color.text_color_primary))
                }

                is GroupMetadataDto -> {
                    val binding = getBinding<RecyclerItemResultContactBinding>()
                    binding.contactItemAvatar.avatar(null, m.picture)
                    m.name?.let {
                        binding.contactItemName.text =
                            Html.fromHtml(m.name, Html.FROM_HTML_MODE_LEGACY)
                    } ?: run {
                        binding.contactItemName.text = ""
                    }
                    binding.contactItemTime.gone()
                }

                is GroupMemberDto -> {
                    val binding = getBinding<RecyclerItemResultContactBinding>()
                    binding.contactItemAvatar.avatar(null, m.picture)
                    m.name?.let {
                        binding.contactItemName.text =
                            Html.fromHtml(m.name, Html.FROM_HTML_MODE_LEGACY)
                    } ?: run {
                        binding.contactItemName.text = ""
                    }
                    if (m.nameLatin.isNullOrEmpty()) {
                        binding.contactItemAlias.text = ""
                        binding.contactItemAlias.gone()
                    } else {
                        binding.contactItemAlias.text = Html.fromHtml(
                            getStr(
                                io.mosavi.android.base.R.string.universal_label_value_format,
                                getStr(R.string.universal_alias),
                                m.nameLatin ?: ""
                            ),
                            Html.FROM_HTML_MODE_LEGACY
                        )
                        binding.contactItemAlias.visible()
                    }
                    binding.contactItemTime.gone()
                    if (selectAction == RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_MENTION && m.pubkey == UserManager.getCurrentUserProfile()?.pubkey) {
                        binding.root.alpha = 0.6f
                    } else {
                        binding.root.alpha = 1f
                    }
                }

                is Divider -> {
                    val binding = getBinding<RecyclerItemResultDividerBinding>()
                    if (m.start == Divider.DIVIDER) {
                        binding.root.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_middle_divider)
                        binding.root.updateLayoutParams {
                            height = dividerSmallHeight
                        }
                    } else {
                        binding.root.updateLayoutParams {
                            height = dividerHeight
                        }
                        binding.root.setBackgroundColor(binding.root.context.getColor(io.mosavi.android.resource.R.color.bg_color_page))
                    }
                }

                is MoreItem -> {
                    val binding = getBinding<RecyclerItemResultTitleBinding>()
                    binding.root.text = getStr(m.title)
                    binding.root.setPadding(paddingHoz, paddingVel, paddingHoz, paddingVel)
                    binding.root.setTextColor(context.getColor(io.mosavi.android.resource.R.color.friend_color3))
                }

                is SearchItem -> {
                    val binding = getBinding<RecyclerItemResultSearchContactBinding>()
                    binding.root.setItem(
                        "${getStr(R.string.search_no_result_search_pubkey)} \"${m.pubkey}\"",
                        "",
                        io.mosavi.android.resource.R.drawable.ic_search_contact
                    )
                }

                is EmptyItem -> {
                    val binding = getBinding<RecyclerItemResultNoBinding>()
                    binding.root.setTip(R.string.search_no_result)
                }

                is RoomItem -> {
                    val binding = getBinding<RecyclerItemResultRoomBinding>()
                    binding.contactItemName.text = m.name
                    if (m.type == ConversationRoomType.CHANNEL.value) {
                        binding.contactItemAvatar.avatarChannel(m.avatar)
                    } else if (m.type == ConversationRoomType.PRIVATE_GROUP.value) {
                        binding.contactItemAvatar.avatarGroup(m.avatar)
                    } else {
                        binding.contactItemAvatar.avatar(null, m.avatar)
                    }
                }
            }
        }

        onClick(R.id.result_item) {
            val m = getModel<Any>()
            if (m is SearchConversionResultDto) {
                if (m.count == 1) {
                    Router.with(activity).host(RouterMap.Conversation.HOST)
                        .path(RouterMap.Conversation.Detail.PATH)
                        .putString(RouterMap.Conversation.Detail.Params.PUBKEY, m.chatId)
                        .putInt(RouterMap.Conversation.Detail.Params.TYPE, m.roomType)
                        .putString(RouterMap.Conversation.Detail.Params.MSG_ID, m.id).forward()
                } else {
                    activity.startActivity(
                        SearchActivity.intentByRoom(
                            activity, false, activity.input, m.chatId
                        )
                    )
                }
            } else if (m is GroupMetadataDto) {
                Router.with(activity).host(RouterMap.Conversation.HOST)
                    .path(RouterMap.Conversation.Detail.PATH).putInt(
                        RouterMap.Conversation.Detail.Params.TYPE,
                        RouterMap.Conversation.Detail.Type.GROUP
                    ).putString(RouterMap.Conversation.Detail.Params.PUBKEY, m.id).forward()
            } else if (m is GroupMemberDto) {
                groupMemberClick(selectAction, m.pubkey, activity)
            } else if (m is ContactItemDto) {
                if (type == TYPE_GROUP_MEMBER) {
                    groupMemberClick(selectAction, m.pubkey, activity)
                } else {
                    if (activity.isSelectContact) {
                        val s = SelectContactService::class.service()
                        val fragment = s?.getFragment(
                            activity.roomId, activity.sourceKey ?: "", m.pubkey ?: "", false
                        )
                        fragment?.show(activity.supportFragmentManager, "SelectContactService")
                    } else if (activity.selectAction == RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_SHARE) {
                        val s = SelectContactService::class.service()
                        val fragment = s?.getFragment(
                            activity.roomId, activity.sourceKey ?: "", m.pubkey ?: "", true
                        )
                        fragment?.show(activity.supportFragmentManager, "SelectContactService")
                    } else {
                        Router.with(activity).host(RouterMap.Conversation.HOST)
                            .path(RouterMap.Conversation.Detail.PATH).putInt(
                                RouterMap.Conversation.Detail.Params.TYPE,
                                if (m.type == FriendType.GROUP.value) RouterMap.Conversation.Detail.Type.GROUP
                                else if (m.type == ConversationRoomType.TEAM.value.toString()) RouterMap.Conversation.Detail.Type.TEAM
                                else if (m.type == ConversationRoomType.CHANNEL.value.toString()) RouterMap.Conversation.Detail.Type.CHANNEL
                                else RouterMap.Conversation.Detail.Type.NORMAL
                            ).putString(RouterMap.Conversation.Detail.Params.PUBKEY, m.pubkey)
                            .forward()
                    }
                }
            } else if (m is MoreItem) {
                if (m.title == R.string.search_section_more_contacts) {
                    activity.startActivity(
                        SearchActivity.intentByType(
                            activity, SearchActivity.TYPE_MORE_CONTACT, m.content
                        )
                    )
                } else if (m.title == R.string.search_section_more_chat_history) {
                    activity.startActivity(
                        SearchActivity.intentByType(
                            activity, SearchActivity.TYPE_SEARCH_CONVERSATION, m.content
                        )
                    )
                } else if (m.title == R.string.search_section_more_group_chat) {
                    activity.startActivity(
                        SearchActivity.intentByType(
                            activity, SearchActivity.TYPE_GROUP, m.content
                        )
                    )
                } else if (m.title == R.string.search_section_channel_joined_more_btn) {
                    activity.startActivity(
                        SearchActivity.intentByType(
                            activity, SearchActivity.TYPE_JOINED_CHANNEL, m.content
                        )
                    )
                } else if (m.title == R.string.search_section_channel_not_joined_more_btn) {
                    activity.startActivity(
                        SearchActivity.intentByType(
                            activity, SearchActivity.TYPE_UNJOINED_CHANNEL, m.content
                        )
                    )
                }
            } else if (m is SearchItem) {
                Router.with(activity).host(RouterMap.Contact.HOST)
                    .path(RouterMap.Contact.Profile.PATH)
                    .putString(RouterMap.Contact.Profile.Params.PUBKEY, m.pubkey).forward()
            } else if (m is RoomItem) {
                Router.with(activity).host(RouterMap.Conversation.HOST)
                    .path(RouterMap.Conversation.Detail.PATH).putInt(
                        RouterMap.Conversation.Detail.Params.TYPE, m.type
                    ).putString(RouterMap.Conversation.Detail.Params.PUBKEY, m.pubkey).forward()
            } else if (m is UnjoinedChannelItem) {
                Router.with(activity).host(RouterMap.Contact.Channel.HOST)
                    .putString(RouterMap.Contact.Channel.Params.CHANNEL_ID, m.channelId).forward()
            } else if (m is JoinedChannelItem) {
                Router.with(activity).host(RouterMap.Conversation.HOST)
                    .path(RouterMap.Conversation.Detail.PATH).putInt(
                        RouterMap.Conversation.Detail.Params.TYPE,
                        RouterMap.Conversation.Detail.Type.CHANNEL
                    ).putString(RouterMap.Conversation.Detail.Params.PUBKEY, m.channelId)
                    .forward()
            }
        }
    }

    private fun groupMemberClick(
        selectAction: String?, pubkey: String?, activity: SearchActivity
    ) {
        if (selectAction == RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_MENTION) {
            if (pubkey == UserManager.getCurrentUserProfile()?.pubkey) {
                return
            }
            activity.setResult(
                RESULT_OK, Intent().putExtra(
                    RouterMap.Contact.Select.Params.SELECTED_PUBKEYS, arrayOf(pubkey)
                )
            )
            activity.finish()
        } else if (selectAction == RouterMap.Contact.Select.SelectAction.GROUP_TRANSFER) {
            if (pubkey == UserManager.getCurrentUserProfile()?.pubkey) {
                return
            }
            showGroupTransferDialog(pubkey)
        } else {
            Router.with(activity).host(RouterMap.Contact.HOST).path(RouterMap.Contact.Profile.PATH)
                .putString(RouterMap.Contact.Profile.Params.PUBKEY, pubkey).forward()
        }
    }

    fun update(data: List<Any>?) {
        adapter.models = data
    }

    fun addMore(data: List<Any>?) {
        adapter.addModels(data, false)
    }

    /**
     * Inserts the "other public channels" network search results into the list without affecting already rendered local results.
     *
     * Position: directly above the "Chat History" section (i.e. before the [Divider.DIVIDER_CONTACT] preceding it); if there is no chat history section,
     * append to the end. If the list currently only has the empty placeholder ([EmptyItem]), clear it first so channels don't follow "No results".
     */
    fun addUnjoinedChannels(data: List<Any>?) {
        if (data.isNullOrEmpty()) return
        val current =
            adapter.models?.filterNot { it is EmptyItem }?.toMutableList() ?: mutableListOf()
        val chatTitleIndex = current.indexOfFirst {
            it is TitleItem && it.title == R.string.search_section_name_chat_history
        }
        val insertIndex = when {
            chatTitleIndex < 0 -> current.size
            chatTitleIndex > 0 && current[chatTitleIndex - 1] is Divider -> chatTitleIndex - 1
            else -> chatTitleIndex
        }
        current.addAll(insertIndex, data)
        adapter.models = current
    }

    fun clear() {
        adapter.models = null
    }

    private fun showGroupTransferDialog(pubkey: String?) {
        val gm = GroupMemberRepo.instance.queryDtoSync(roomId, pubkey)
        val f = AlertDialogFragment.newInstance(
            0, getStr(
                R.string.group_transfer_invite_new_owner_popup_content,
                gm?.getShowName(gm.pubkey) ?: ""
            ), R.string.universal_cancel_button, R.string.universal_ok_button
        )
        f.show(activity.supportFragmentManager, AlertDialogFragment.TAG)
        activity.supportFragmentManager.setFragmentResultListener(
            AlertDialogFragment.REQUEST_KEY, activity
        ) { _, bundle ->
            if (bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)) {
                activity.setResult(
                    RESULT_OK, Intent().putExtra(
                        RouterMap.Contact.Select.Params.SELECTED_PUBKEYS, arrayOf(pubkey)
                    )
                )
                activity.onBackPressedDispatcher.onBackPressed()
            }
        }
    }
}
