package io.mosavi.android.contact.adapter

import android.content.Intent
import android.text.Html
import android.view.View
import androidx.activity.result.ActivityResultLauncher
import androidx.appcompat.app.AppCompatActivity.RESULT_OK
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.listener.ItemDifferCallback
import com.drake.brv.listener.OnHoverAttachListener
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.compose.nav.Nav3Launcher
import io.mosavi.android.base.databinding.RecyclerItemResultNoBinding
import io.mosavi.android.base.manager.ChannelRoute
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.model.Divider
import io.mosavi.android.base.model.EmptyItem
import io.mosavi.android.base.model.Footer
import io.mosavi.android.base.model.HeaderItem
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.badgeContact
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.drawableEnd
import io.mosavi.android.base.util.drawableStart
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.contact.OnSearchListener
import io.mosavi.android.contact.OnSelectUsersListener
import io.mosavi.android.contact.ProfileActivity
import io.mosavi.android.contact.R
import io.mosavi.android.contact.adapter.binder.ShareRoomBinder
import io.mosavi.android.contact.channel.ChannelMemberEditActions
import io.mosavi.android.contact.databinding.RecyclerItemContactDividerBinding
import io.mosavi.android.contact.databinding.RecyclerItemContactFooterBinding
import io.mosavi.android.contact.databinding.RecyclerItemContactHeaderNormalBinding
import io.mosavi.android.contact.databinding.RecyclerItemContactHeaderSearchBinding
import io.mosavi.android.contact.databinding.RecyclerItemContactStickyBinding
import io.mosavi.android.contact.databinding.RecyclerItemContactUserBinding
import io.mosavi.android.contact.databinding.RecyclerItemMultiSelectContactBinding
import io.mosavi.android.contact.group.GroupsActivity
import io.mosavi.android.contact.model.IndexHover
import io.mosavi.android.contact.newfriends.NewFriendsActivity
import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.dto.GroupMetadataDto
import io.mosavi.android.sdk.model.dto.SelectContactItem
import io.mosavi.android.sdk.model.dto.SelectConversationRoomItem
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.GROUP_MENTION_ALL_KEY
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.util.RemoteConfigUtils
import io.mosavi.android.search.SearchActivity
import io.mosavi.android.search.databinding.RecyclerItemResultSearchContactBinding
import io.mosavi.android.search.databinding.RecyclerItemResultTitleBinding
import io.mosavi.android.search.model.SearchItem
import io.mosavi.android.search.model.TitleItem
import io.mosavi.android.service_interface.contact.SelectContactService
import com.xiaojinzi.component.impl.Router
import com.xiaojinzi.component.impl.service.service

class ContactAdapter(
    type: Int,
    action: String?,
    val activity: FragmentActivity,
    recycler: RecyclerView,
    sourcePubkey: String?,
    val selectUsersListener: OnSelectUsersListener?,
    var searchListener: OnSearchListener?,
    val fromSearch: Boolean = false,
    searchActivityResult: ActivityResultLauncher<Intent>? = null,
) {

    private val paddingVel = 2.dp2px()
    private val paddingHoz = 16.dp2px()

    var groupId: String? = null

    // Binding logic for share "conversation rows" (contacts/groups/channels/recent conversations) has moved to ShareRoomBinder for reuse and a future ShareAdapter split.
    private val shareRoomBinder = ShareRoomBinder(fromSearch, selectUsersListener)

    val adapter by lazy {
        recycler.linear().setup {
            addType<TitleItem>(io.mosavi.android.search.R.layout.recycler_item_result_title)
            addType<IndexHover>(R.layout.recycler_item_contact_sticky)
            addType<ContactItemDto>(R.layout.recycler_item_contact_user)
            addType<GroupMetadataDto>(R.layout.recycler_item_contact_user)
            addType<SelectContactItem>(R.layout.recycler_item_multi_select_contact)
            addType<Divider>(R.layout.recycler_item_contact_divider)
            addType<Footer>(R.layout.recycler_item_contact_footer)
            addType<EmptyItem>(io.mosavi.android.base.R.layout.recycler_item_result_no)
            addType<SearchItem>(io.mosavi.android.search.R.layout.recycler_item_result_search_contact)
            addType<HeaderItem> {
                if (headerType == HeaderItem.SEARCH) {
                    R.layout.recycler_item_contact_header_search
                } else {
                    R.layout.recycler_item_contact_header_normal
                }
            }
            shareRoomBinder.register(this)
            onBind {
                when (val m = getModel<Any>()) {
                    is HeaderItem -> {
                        if (m.headerType == HeaderItem.SEARCH) {
                            val binding = getBinding<RecyclerItemContactHeaderSearchBinding>()
                            binding.contactSearch.setHint(R.string.universal_search)
                        } else {
                            val binding = getBinding<RecyclerItemContactHeaderNormalBinding>()
                            binding.contactHeaderItem.setText(m.name)
                            binding.contactHeaderItem.drawableStart(m.icon)
                            if (m.headerType == HeaderItem.FRIEND) {
                                binding.contactHeaderItem.badgeContact(m.count)
                            } else if (m.headerType == HeaderItem.GROUP || m.headerType == HeaderItem.CHANNEL) {
                                binding.contactHeaderItem.badgeContact(if (m.count > 0) null else 0)
                            } else {
                                binding.contactHeaderItem.badgeContact(0)
                            }
                        }
                    }

                    is IndexHover -> {
                        val binding = getBinding<RecyclerItemContactStickyBinding>()
                        binding.contactIndex.text = m.index
                    }

                    is SelectContactItem -> {
                        val binding = getBinding<RecyclerItemMultiSelectContactBinding>()
                        binding.contactItemAlias.drawableStart(0)
                        binding.root.isEnabled = m.isEnable
                        binding.root.alpha = if (m.isEnable) 1f else 0.5f
                        binding.contactItemAvatar.avatar(m.pubkey, m.picture)
                        binding.contactItemName.text =
                            Html.fromHtml(m.name ?: "", Html.FROM_HTML_MODE_LEGACY)
                        if (m.alias.isNullOrEmpty()) {
                            binding.contactItemAlias.gone()
                        } else {
                            binding.contactItemAlias.visible()
                            binding.contactItemAlias.text =
                                Html.fromHtml(
                                    getStr(
                                        io.mosavi.android.base.R.string.universal_label_value_format,
                                        getStr(io.mosavi.android.search.R.string.universal_alias),
                                        m.alias ?: ""
                                    ),
                                    Html.FROM_HTML_MODE_LEGACY
                                )
                        }
                        binding.contactItemSelected.isSelected = m.isSelect
                        if (m.isShowProfile) {
                            binding.contactItemTime.drawableEnd(io.mosavi.android.resource.R.drawable.ic_select_user_profile)
                            binding.contactItemTime.visible()
                        } else {
                            binding.contactItemTime.gone()
                        }
                    }

                    is GroupMetadataDto -> {
                        val binding = getBinding<RecyclerItemContactUserBinding>()
                        binding.contactItemUser.setGroupMetadata(m)
                    }

                    is ContactItemDto -> {
                        val binding = getBinding<RecyclerItemContactUserBinding>()
                        binding.contactItemUser.setContactItemDto(m)
                    }

                    is Divider -> {
                        val binding = getBinding<RecyclerItemContactDividerBinding>()
                        if (m.start == Divider.DIVIDER_CONTACT) {
                            binding.root.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_contact_divider)
                        } else {
                            binding.root.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_middle_divider)
                        }
                    }

                    is TitleItem -> {
                        val binding = getBinding<RecyclerItemResultTitleBinding>()
                        binding.root.text = getStr(m.title)
                        binding.root.setTextColor(context.getColor(io.mosavi.android.resource.R.color.text_color_placeholder))
                        binding.root.setPadding(paddingHoz, paddingVel, paddingHoz, paddingVel)
                    }

                    is Footer -> {
                        val binding = getBinding<RecyclerItemContactFooterBinding>()
                        binding.contactFooter.text = m.text
                    }

                    is EmptyItem -> {
                        val binding = getBinding<RecyclerItemResultNoBinding>()
                        binding.root.setTip(m.content)
                    }

                    is SearchItem -> {
                        val binding = getBinding<RecyclerItemResultSearchContactBinding>()
                        binding.root.setItem(
                            "${getStr(io.mosavi.android.search.R.string.search_no_result_search_pubkey)} \"${m.pubkey}\"",
                            "",
                            io.mosavi.android.resource.R.drawable.ic_search_contact
                        )
                    }

                    is SelectConversationRoomItem -> {
                        shareRoomBinder.onBind(this, m)
                    }
                }
            }
            onClick(R.id.contact_search) {
                when (type) {
                    RouterMap.Contact.Select.Type.SELECT_SINGLE -> {
                        when (action) {
                            RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_SHARE -> {
                                activity.startActivity(
                                    SearchActivity.intentBySelectContactShareRoom(
                                        activity, groupId, sourcePubkey
                                    )
                                )
                            }

                            RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_MENTION -> {
                                searchActivityResult?.launch(
                                    SearchActivity.intentByGroupMembersWithAction(
                                        activity, groupId, action
                                    )
                                )
                            }

                            RouterMap.Contact.Select.SelectAction.CONTACT_CARD_SHARE -> {
                                activity.startActivity(
                                    SearchActivity.intentBySelectContact(
                                        activity,
                                        sourcePubkey,
                                        if (groupId != null) groupId else null,
                                        action
                                    )
                                )
                            }

                            RouterMap.Contact.Select.SelectAction.GROUP_TRANSFER -> {
                                searchActivityResult?.launch(
                                    SearchActivity.intentByGroupMembersWithAction(
                                        activity,
                                        groupId,
                                        action
                                    )
                                )
                            }

                            else -> {
                                activity.startActivity(
                                    SearchActivity.intentBySelectContact(
                                        activity,
                                        sourcePubkey,
                                        if (groupId != null) groupId else null
                                    )
                                )
                            }
                        }
                    }

                    RouterMap.Contact.Select.Type.SELECT_MULTI -> {
                        searchListener?.onSearch(action)
                    }

                    RouterMap.Contact.Select.Type.BLOCK -> {
                        activity.startActivity(SearchActivity.intentByContactBlock(activity))
                    }

                    RouterMap.Contact.Select.Type.GROUPS -> {
                        activity.startActivity(SearchActivity.intentBySavedGroup(activity))
                    }

                    else -> {
                        activity.startActivity(SearchActivity.intent(activity))
                    }
                }
            }
            onClick(R.id.contact_header_item) {
                val m = getModel<Any>()
                if (m is HeaderItem) {
                    when (m.headerType) {
                        HeaderItem.FRIEND -> {
                            activity.startActivity(NewFriendsActivity.intent(activity))
                        }

                        HeaderItem.MENTION_ALL -> {
                            activity.setResult(
                                RESULT_OK, Intent().putExtra(
                                    RouterMap.Contact.Select.Params.SELECTED_PUBKEYS,
                                    arrayOf(GROUP_MENTION_ALL_KEY)
                                )
                            )
                            activity.onBackPressedDispatcher.onBackPressed()
                        }

                        HeaderItem.GROUP -> {
                            activity.startActivity(
                                GroupsActivity.intent(activity)
                            )
                        }

                        HeaderItem.SELECT_CONTACT -> {
                            searchListener?.onSearch(
                                action, RouterMap.Contact.Select.SelectAction.SHARE_CONTACT_ROOM
                            )//Share: select contact
                        }

                        HeaderItem.SELECT_GROUP -> {
                            searchListener?.onSearch(
                                action, RouterMap.Contact.Select.SelectAction.SHARE_GROUP_ROOM
                            )//Share: select group
                        }

                        HeaderItem.SELECT_CHANNEL -> {
                            searchListener?.onSearch(
                                action, RouterMap.Contact.Select.SelectAction.SHARE_CHANNEL_ROOM
                            )//Share: select channel
                        }

                        HeaderItem.CHANNEL -> {
                            Nav3Launcher.launch(activity, ChannelRoute.Channels)
                        }
                    }
                }
            }
            onClick(R.id.contact_item_time) {
                val m = getModel<Any>()
                if (m is SelectContactItem) {
                    Router.with(activity).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Profile.PATH)
                        .putString(RouterMap.Contact.Profile.Params.PUBKEY, m.pubkey).forward()
                }
            }
            onClick(R.id.contact_item) {
                when (val m = getModel<Any>()) {
                    is SelectContactItem -> {
                        if ((action == RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_CREATE_CALL || action == RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_ADD_CALL) && (models?.filterIsInstance<SelectContactItem>()
                                ?.filter { it.isSelect }?.size
                                ?: 0) >= RemoteConfigUtils.getCallConfig().maxCallingMemberCount - 1 && !m.isSelect
                        ) {
                            val f = AlertDialogFragment.newInstance(
                                titleRes = R.string.group_call_select_member_limit,
                                contentRes = null,
                                negativeRes = null,
                                positiveRes = R.string.universal_ok_button
                            )
                            f.show(activity.supportFragmentManager, AlertDialogFragment.TAG)
                            return@onClick
                        }
                        if ((action == RouterMap.Contact.Select.SelectAction.GROUP_ADD_ADMIN)
                            && (models?.filterIsInstance<SelectContactItem>()
                                ?.filter { it.isSelect }?.size
                                ?: 0) >= RemoteConfigUtils.getChatConfig().groupAdminMaxCount && !m.isSelect
                        ) {
                            val f = AlertDialogFragment.newInstance(
                                null,
                                getStr(
                                    R.string.group_manage_admin_count_limit_exceeded_toast,
                                    RemoteConfigUtils.getChatConfig().groupAdminMaxCount.toString()
                                ),
                                null,
                                positiveRes = R.string.universal_ok_button
                            )
                            f.show(activity.supportFragmentManager, AlertDialogFragment.TAG)
                            return@onClick
                        }
                        val maxSelect =
                            RemoteConfigUtils.getChatConfig().channelSelectMemberMaxCount
                        val selectedCount = models?.filterIsInstance<SelectContactItem>()
                            ?.filter { it.isSelect && it.isEnable }?.size
                            ?: 0
                        val channelMaxCount =
                            RemoteConfigUtils.getChatConfig().maxChannelMemberCount
                        val groupMaxCount = RemoteConfigUtils.getChatConfig().maxGroupMemberCount
                        if (action == RouterMap.Contact.Select.SelectAction.CHANNEL_ADD_MEMBER
                            && !m.isSelect
                        ) {
                            if (selectedCount >= maxSelect
                            ) {
                                ChannelMemberEditActions.showBatchMemberCountLimitDialog(
                                    activity, maxSelect
                                )
                                return@onClick
                            }
                            val currentChannelCount =
                                (ChannelMetadataRepo.instance.query(groupId)?.memberCount ?: 0)
                            if (selectedCount >= (channelMaxCount - currentChannelCount)) {
                                val hintCount =
                                    (channelMaxCount - currentChannelCount).coerceAtLeast(0)
                                AlertDialogFragment.newInstance(
                                    0,
                                    getStr(
                                        R.string.channel_invite_check_member_limit_remaining_popup_content,
                                        channelMaxCount.toString(),
                                        hintCount.toString(),
                                    ),
                                    0,
                                    R.string.universal_i_got_it_button,
                                ).show(activity.supportFragmentManager, AlertDialogFragment.TAG)
                                return@onClick
                            }
                        } else if ((action == RouterMap.Contact.Select.SelectAction.GROUP_CREATE || action == RouterMap.Contact.Select.SelectAction.GROUP_ADD_MEMBER || action == RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_ADD_MEMBER)
                            && !m.isSelect
                        ) {
                            val currentGroupCount = (GroupMemberRepo.instance.queryEffectiveCount(
                                groupId
                            ) ?: 0)
                            if (selectedCount >= (groupMaxCount - currentGroupCount)) {
                                val hintCount =
                                    (groupMaxCount - currentGroupCount).coerceAtLeast(0)
                                AlertDialogFragment.newInstance(
                                    0,
                                    getStr(
                                        R.string.group_join_request_check_member_limit_remaining_popup_content,
                                        groupMaxCount.toString(),
                                        hintCount.toString(),
                                    ),
                                    0,
                                    R.string.universal_i_got_it_button,
                                ).show(activity.supportFragmentManager, AlertDialogFragment.TAG)
                                return@onClick
                            }
                        }
                        m.toggleSelect()
                        if (m.isSelect) {
                            m.time = System.currentTimeMillis()
                        } else {
                            m.time = 0
                        }
                        notifyItemChanged(modelPosition)
                        selectUsersListener?.onSelectUser(fromSearch, m)
                    }

                    is ContactItemDto -> {
                        m.pubkey?.let {
                            if (action == RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_MENTION) {
                                activity.setResult(
                                    RESULT_OK, Intent().putExtra(
                                        RouterMap.Contact.Select.Params.SELECTED_PUBKEYS,
                                        arrayOf(m.pubkey)
                                    )
                                )
                                activity.onBackPressedDispatcher.onBackPressed()
                            } else if (type == RouterMap.Contact.Select.Type.NORMAL || type == RouterMap.Contact.Select.Type.BLOCK) {
                                val intent =
                                    if (m.type == ConversationRoomType.TEAM.value.toString()) {
                                        ProfileActivity.teamIntent(context)
                                    } else ProfileActivity.intent(activity, it)
                                activity.startActivity(intent)
                            } else if (type == RouterMap.Contact.Select.Type.SELECT_SINGLE || type == RouterMap.Contact.Select.Type.SELECT_MULTI) {
                                when (action) {
                                    RouterMap.Contact.Select.SelectAction.GROUP_TRANSFER -> {
                                        showGroupTransferDialog(m.pubkey, m.getShowName())
                                    }

                                    else -> {
                                        val s = SelectContactService::class.service()
                                        val fragment = s?.getFragment(
                                            groupId,
                                            sourcePubkey ?: "",
                                            m.pubkey ?: "",
                                            action == RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_SHARE
                                        )
                                        fragment?.show(
                                            activity.supportFragmentManager, "SelectContactService"
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is GroupMetadata -> {
                        Router.with(activity).host(RouterMap.Conversation.HOST)
                            .path(RouterMap.Conversation.Detail.PATH)
                            .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            .putString(RouterMap.Conversation.Detail.Params.PUBKEY, m.id).putInt(
                                RouterMap.Conversation.Detail.Params.TYPE,
                                RouterMap.Conversation.Detail.Type.GROUP
                            ).forward()
                    }

                    is SelectConversationRoomItem -> {
                        shareRoomBinder.onClick(this@setup, this, R.id.contact_item, m)
                    }
                }
            }

            itemDifferCallback = object : ItemDifferCallback {

                override fun areContentsTheSame(oldItem: Any, newItem: Any): Boolean {
                    if (oldItem is ContactItemDto && newItem is ContactItemDto) {
                        return oldItem.pubkey == newItem.pubkey && oldItem.getShowName() == newItem.getShowName()
                    } else if (oldItem is IndexHover && newItem is IndexHover) {
                        return oldItem.index == newItem.index
                    }
                    return super.areContentsTheSame(oldItem, newItem)
                }

                override fun areItemsTheSame(oldItem: Any, newItem: Any): Boolean {
                    if (oldItem is ContactItemDto && newItem is ContactItemDto) {
                        return oldItem.pubkey == newItem.pubkey
                    } else if (oldItem is IndexHover && newItem is IndexHover) {
                        return oldItem.index == newItem.index
                    }
                    return super.areContentsTheSame(oldItem, newItem)
                }

                override fun getChangePayload(oldItem: Any, newItem: Any): Any? {
                    return newItem
                }
            }
            onHoverAttachListener = object : OnHoverAttachListener {
                override fun attachHover(v: View) {
                    v.alpha = 0.8f
                }

                override fun detachHover(v: View) {
                    v.alpha = 1f
                }
            }
        }
    }

    private fun showGroupTransferDialog(pubkey: String?, showName: String) {
        val f = AlertDialogFragment.newInstance(
            0,
            getStr(R.string.group_transfer_invite_new_owner_popup_content, showName),
            R.string.universal_cancel_button,
            R.string.universal_ok_button
        )
        f.show(activity.supportFragmentManager, AlertDialogFragment.TAG)
        activity.supportFragmentManager.setFragmentResultListener(
            AlertDialogFragment.REQUEST_KEY, activity
        ) { _, bundle ->
            if (bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)) {
                activity.setResult(
                    RESULT_OK, Intent().putExtra(
                        RouterMap.Contact.Select.Params.SELECTED_PUBKEYS,
                        arrayOf(pubkey)
                    )
                )
                activity.onBackPressedDispatcher.onBackPressed()
            }
        }
    }

}
