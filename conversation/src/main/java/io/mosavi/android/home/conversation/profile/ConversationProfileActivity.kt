package io.mosavi.android.home.conversation.profile

import android.content.Context
import android.content.Intent
import androidx.core.graphics.Insets
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.ui.fragment.GroupLeaveFragment
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.home.R
import io.mosavi.android.home.adapter.ConversationProfileAdapter
import io.mosavi.android.home.conversation.profile.vm.ConversationProfileVM
import io.mosavi.android.home.databinding.ActivityConversationProfile2Binding
import io.mosavi.android.home.model.ChannelVo
import io.mosavi.android.home.model.ConversationRoomVo
import io.mosavi.android.home.model.GroupMetadataVo
import io.mosavi.android.home.model.ProfileItemAction
import io.mosavi.android.home.model.ProfileItemAvatarType
import io.mosavi.android.home.model.ProfileItemDelete
import io.mosavi.android.home.model.ProfileItemHeightDivider
import io.mosavi.android.home.model.ProfileItemNormal
import io.mosavi.android.home.model.ProfileItemNormalDivider
import io.mosavi.android.home.model.ProfileItemNotice
import io.mosavi.android.home.model.ProfileItemQrCode
import io.mosavi.android.home.model.ProfileItemSubText
import io.mosavi.android.home.model.ProfileItemSwitch
import io.mosavi.android.home.model.ProfileItemText
import io.mosavi.android.home.model.ProfileItemUser
import io.mosavi.android.home.model.ProfileItemUserMore
import io.mosavi.android.home.model.ProfileItemUsers
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.BurnCache
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.schema.ChannelMemberRole
import io.mosavi.android.sdk.nostr.model.BurnTTLConfig
import io.mosavi.android.sdk.nostr.model.BurnTTLType
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.GroupMemberRole
import io.mosavi.android.sdk.nostr.model.GroupNotice
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.RemoteConfigUtils
import io.mosavi.android.sdk.util.TimeUtils
import io.mosavi.android.sdk.util.fromJson
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.launch

class ConversationProfileActivity :
    BaseVMActivity<ConversationProfileVM, ActivityConversationProfile2Binding>() {

    @AttrValueAutowiredAnno
    var pubkey: String? = null

    @AttrValueAutowiredAnno
    var chatType: Int? = ConversationRoomType.PRIVATE_GROUP.value

    var conversationRoomVo: ConversationRoomVo? = null

    companion object {
        fun intent(
            context: Context, pubkey: String?, chatType: Int = ConversationRoomType.PRIVATE.value
        ): Intent {
            return Intents.Builder().setClass(context, ConversationProfileActivity::class.java)
                .add("pubkey", pubkey).add("chatType", chatType).toIntent()
        }
    }

    override fun obtainViewModel(): ConversationProfileVM {
        return createViewModel<ConversationProfileVM>().value
    }

    override fun obtainViewBinding(): ActivityConversationProfile2Binding {
        return ActivityConversationProfile2Binding.inflate(layoutInflater)
    }

    override fun loadData() {
        val adapter = ConversationProfileAdapter(
            pubkey ?: "", this, binding.conversationProfileRecycler
        ) { action, isChecked ->
            val pk = pubkey ?: return@ConversationProfileAdapter false
            when (action) {
                ProfileItemAction.MUTE -> {
                    handleMute(isChecked, pk)
                }

                ProfileItemAction.STICKY -> {
                    handleSticky(isChecked, pk)
                }

                ProfileItemAction.SAVE_CONTACT -> {
                    handleSaveContact(isChecked, pk)
                }

                ProfileItemAction.SHOW_GROUP_ALIAS -> {
                    handleShowAliasName(isChecked, pk)
                }

                ProfileItemAction.BURN -> {
                    return@ConversationProfileAdapter handleBurn(isChecked)
                }

                else -> {}
            }
            return@ConversationProfileAdapter true
        }
        pubkey?.let { pk ->
            viewModel.load(this, pk)
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.CREATED) {
                    viewModel.uiSharedState.collect {
                        when (it) {
                            is UiState.Loading -> {
                            }

                            is UiState.Success -> {
                                conversationRoomVo = it.data
                                dismissLoadingDialog()
                                val items = mutableListOf<Any>()
                                val group = it.data.groupMetadataVo
                                if (isChannel()) {
                                    val channel = it.data.channelVo
                                    // Channel
                                    generateChannelData(adapter, channel, items, it.data)
                                } else if (isGroup()) {
                                    // Group
                                    generateGroupData(group, adapter, items, it.data)
                                } else {
                                    // Private chat
                                    generateDmData(adapter, items, it.data)
                                }
                                adapter.setData(items)
                            }

                            is UiState.Error -> {
                                dismissLoadingDialog()
                            }

                            else -> {}
                        }
                    }
                }
            }
        } ?: run {
            finish()
        }
    }

    private fun generateDmData(
        adapter: ConversationProfileAdapter, items: MutableList<Any>, data: ConversationRoomVo
    ) {
        binding.conversationProfileToolbar.initToolbar(R.string.chat_details_title, false) {
            finish()
        }
        items.add(
            ProfileItemUsers(
                listOf(
                    ProfileItemUser(
                        ProfileItemAvatarType.USER,
                        data.dto.pubkey ?: "",
                        0,
                        data.dto.userName ?: "",
                        data.dto.userAvatar
                    ), ProfileItemUser(
                        ProfileItemAvatarType.ADMIN_ADD, "", 0, "", ""
                    )
                )
            )
        )
        items.add(ProfileItemHeightDivider())
        items.add(
            ProfileItemText(
                R.string.chat_details_history, "", ProfileItemAction.SEARCH_HISTORY
            )
        )
        items.add(ProfileItemHeightDivider())

        val isBurn = (data.dto.barTTL ?: 0) > 0
        items.add(
            ProfileItemSwitch(
                R.string.chat_disappear_msg_generic_name, isBurn, ProfileItemAction.BURN
            )
        )
        if (isBurn) {
            val ttl = data.dto.barTTL ?: BurnCache.DEFAULT_BURN_TTL
            val configTTL = TimeUtils.parseTTL(ttl)
            items.add(ProfileItemNormalDivider())
            items.add(
                ProfileItemSubText(
                    R.string.chat_disappear_msg_time_disappear_settings,
                    configTTL.third,
                    ProfileItemAction.BURN_DETAIL
                )
            )
        }
        items.add(ProfileItemNormalDivider())
        items.add(
            ProfileItemSwitch(
                R.string.chat_details_mute, data.dto.isMute, ProfileItemAction.MUTE
            )
        )
        items.add(ProfileItemNormalDivider())
        items.add(
            ProfileItemSwitch(
                R.string.chat_details_top, data.dto.isSticky, ProfileItemAction.STICKY
            )
        )
        items.add(ProfileItemHeightDivider())
        items.add(
            ProfileItemNormal(
                R.string.chat_details_clear_history, ProfileItemAction.CLEAR_HISTORY
            )
        )
        items.add(ProfileItemHeightDivider())
        items.add(
            ProfileItemNormal(
                R.string.chat_details_report_spam_menu, ProfileItemAction.REPORT
            )
        )
    }

    private fun handleBurn(isChecked: Boolean): Boolean {
        val isBurn = (conversationRoomVo?.dto?.barTTL ?: 0) > 0
        if (isBurn != isChecked) {
            if (isGroup()) {
                if (canNotBurnSetting()) {
                    showBurnSettingAlertDialog()
                    return false
                }
            } else if (isDM()) {
                val ship = ContactRelationshipRepo.instance.queryRelationshipOnlySync(
                    pubkey, UserManager.getCurrentUserProfile()?.pubkey
                )
                if (ship != null && (ship.blocked || ship.deleted)) {
                    AlertDialogFragment.newInstance(
                        null,
                        R.string.chat_disappear_msg_relationship_error_popup_content,
                        null,
                        io.mosavi.android.base.R.string.universal_i_got_it_button,
                    ).show(supportFragmentManager, AlertDialogFragment.TAG)
                    return false
                }
            } else if (isChannel()) {
                // Channels don't support disappearing messages
            }
            if (isChecked) {
                openBurnSetting()
                return false
            } else {
                showLoadingDialog()
                viewModel.publishTTL(
                    pubkey, BurnTTLConfig(
                        BurnTTLType.DEFAULT.value, 0L
                    ), isGroup(), {
                        dismissLoadingDialog()
                        Toaster.show(it.message)
                    }, {
                        dismissLoadingDialog()
                    })
            }
        }
        return true
    }

    private fun handleShowAliasName(isChecked: Boolean, pubkey: String) {
        if (conversationRoomVo?.groupMetadataVo?.group?.onScreenNames != isChecked) {
            if (isGroup()) {
                showLoadingDialog()
                viewModel.updateGroupConversationRoom(
                    pubkey,
                    conversationRoomVo?.dto?.isMute ?: false,
                    conversationRoomVo?.dto?.isSticky ?: false,
                    conversationRoomVo?.groupMetadataVo?.group?.saveToContacts ?: false,
                    isChecked
                )
            } else if (isChannel()) {
                showLoadingDialog()
                viewModel.updateGroupConversationRoom(
                    pubkey,
                    conversationRoomVo?.dto?.isMute ?: false,
                    conversationRoomVo?.dto?.isSticky ?: false,
                    conversationRoomVo?.channelVo?.metadata?.saveToContacts ?: false,
                    isChecked
                )
            }
        }
    }

    private fun handleSaveContact(isChecked: Boolean, pubkey: String) {
        if (conversationRoomVo?.groupMetadataVo?.group?.saveToContacts != isChecked) {
            if (isGroup()) {
                showLoadingDialog()
                viewModel.updateGroupConversationRoom(
                    pubkey,
                    conversationRoomVo?.dto?.isMute ?: false,
                    conversationRoomVo?.dto?.isSticky ?: false,
                    isChecked,
                    conversationRoomVo?.groupMetadataVo?.group?.onScreenNames ?: false
                )
            } else if (isChannel()) {
                showLoadingDialog()
                viewModel.updateGroupConversationRoom(
                    pubkey,
                    conversationRoomVo?.dto?.isMute ?: false,
                    conversationRoomVo?.dto?.isSticky ?: false,
                    isChecked,
                    conversationRoomVo?.channelVo?.metadata?.onScreenNames ?: false
                )
            }
        }
    }

    private fun handleSticky(isChecked: Boolean, pubkey: String) {
        if (conversationRoomVo?.dto?.isSticky != isChecked) {
            if (isGroup()) {
                showLoadingDialog()
                viewModel.updateGroupConversationRoom(
                    pubkey,
                    conversationRoomVo?.dto?.isMute ?: false,
                    isChecked,
                    conversationRoomVo?.groupMetadataVo?.group?.saveToContacts ?: false,
                    conversationRoomVo?.groupMetadataVo?.group?.onScreenNames ?: false
                )
            } else if (isDM()) {
                showLoadingDialog()
                viewModel.updateConversationRoom(
                    pubkey, conversationRoomVo?.dto?.isMute ?: false, isChecked
                )
            } else if (isChannel()) {
                showLoadingDialog()
                viewModel.updateGroupConversationRoom(
                    pubkey,
                    conversationRoomVo?.dto?.isMute ?: false,
                    isChecked,
                    conversationRoomVo?.channelVo?.metadata?.saveToContacts ?: false,
                    conversationRoomVo?.channelVo?.metadata?.onScreenNames ?: false
                )
            }
        }
    }

    private fun handleMute(isChecked: Boolean, pk: String) {
        if (conversationRoomVo?.dto?.isMute != isChecked) {
            if (isGroup()) {
                showLoadingDialog()
                viewModel.updateFirebaseMute(
                    pk,
                    ConversationRoomType.PRIVATE_GROUP.value,
                    isChecked,
                )
                viewModel.updateGroupConversationRoom(
                    pk,
                    isChecked,
                    conversationRoomVo?.dto?.isSticky ?: false,
                    conversationRoomVo?.groupMetadataVo?.group?.saveToContacts ?: false,
                    conversationRoomVo?.groupMetadataVo?.group?.onScreenNames ?: false
                )
            } else if (isDM()) {
                showLoadingDialog()
                viewModel.updateFirebaseMute(
                    pk,
                    ConversationRoomType.PRIVATE.value,
                    isChecked,
                )
                viewModel.updateConversationRoom(
                    pk, isChecked, conversationRoomVo?.dto?.isSticky ?: false
                )
            } else if (isChannel()) {
                showLoadingDialog()
                viewModel.updateFirebaseMute(
                    pk,
                    ConversationRoomType.CHANNEL.value,
                    isChecked,
                )
                viewModel.updateConversationRoom(
                    pk, isChecked, conversationRoomVo?.dto?.isSticky ?: false
                )
            }
        }
    }


    fun openBurnSetting() {
        val barTTL = conversationRoomVo?.dto?.barTTL ?: 0L
        val ttl = if (barTTL > 0L) barTTL else BurnCache.DEFAULT_BURN_TTL
        val ttlType = conversationRoomVo?.dto?.barType ?: BurnTTLType.DEFAULT.value
        startActivity(
            BurnTTLSettingActivity.intent(
                this, pubkey, isGroup(), ttlType, ttl
            )
        )
    }

    fun showBurnSettingAlertDialog() {
        AlertDialogFragment.newInstance(
            0,
            R.string.chat_disappear_msg_group_toggle_no_permission_popup_content,
            0,
            R.string.universal_i_got_it_button
        ).show(supportFragmentManager, AlertDialogFragment.TAG)
    }


    private fun canNotBurnSetting(): Boolean {
        return GroupMemberRepo.instance.querySync(
            pubkey, UserManager.getCurrentUserProfile()?.pubkey
        )?.role == GroupMemberRole.NORMAL.value
    }

    private fun generateChannelData(
        adapter: ConversationProfileAdapter,
        channel: ChannelVo?,
        items: MutableList<Any>,
        conversationRoomVo: ConversationRoomVo
    ) {
        val isExit = channel?.me == null
        binding.conversationProfileToolbar.initToolbar(R.string.channel_profile_info_entry_label) {
            finish()
        }
        val metadata = channel?.metadata
        if (isExit) {
            items.add(ProfileItemHeightDivider())
        } else {
            binding.conversationProfileToolbar.setRightMenu(io.mosavi.android.resource.R.drawable.ic_toolbar_share) {
                val mpk = UserManager.getCurrentUserProfile()?.pubkey ?: return@setRightMenu
                val channelId = pubkey ?: return@setRightMenu
                val isHidden = ChannelMemberRepo.instance.query(channelId, mpk)?.isHidden ?: false
                if (isHidden) {
                    Toaster.show(R.string.channel_invisible_restricted_action_toast)
                } else {
                    val domain = RemoteConfigUtils.getChatConfig().shareLinkDomains.randomOrNull()
                    val url = if (domain.isNullOrEmpty()) {
                        MossSDK.BASE_URL
                    } else {
                        domain
                    }
                    val content = getStr(
                        R.string.channel_share_link_invite_desc,
                        UserManager.getCurrentUserProfile()?.name ?: "",
                        channel.metadata.name
                    )
                    share("$url/channel/${channel.metadata.shareShortLink ?: ""}\n$content")
                }
            }
            adapter.setMeRole(channel.role)
            items.add(
                ProfileItemText(
                    R.string.channel_profile_info_entry_label,
                    metadata?.name ?: "",
                    ProfileItemAction.INFO
                )
            )
            items.add(ProfileItemNormalDivider())
            items.add(
                ProfileItemText(
                    R.string.channel_profile_member_avatars_label,
                    getStr(
                        R.string.channel_member_count_titlecase,
                        metadata?.memberCount?.toString() ?: ""
                    ),
                    ProfileItemAction.MEMBER
                )
            )
            items.add(ProfileItemNormalDivider())
            items.add(ProfileItemQrCode(R.string.channel_profile_qr_code_entry_label))
            items.add(ProfileItemNormalDivider())
            items.add(
                ProfileItemNotice(
                    R.string.channel_profile_announcement_entry_label,
                    metadata?.notice?.fromJson<GroupNotice>()?.content ?: "",
                )
            )
            items.add(ProfileItemNormalDivider())
            if (ChannelMemberRole.convert(channel.role).isManager) {
                items.add(
                    ProfileItemText(
                        R.string.channel_profile_manage_page_title, "", ProfileItemAction.MANAGE
                    )
                )
            }
            items.add(ProfileItemNormalDivider())
        }
        items.add(
            ProfileItemText(
                R.string.group_detail_remark, metadata?.remark ?: "", ProfileItemAction.REMARK
            )
        )
        items.add(ProfileItemHeightDivider())
        items.add(
            ProfileItemText(
                R.string.chat_details_history, "", ProfileItemAction.SEARCH_HISTORY
            )
        )
        items.add(ProfileItemHeightDivider())
        items.add(
            ProfileItemSwitch(
                R.string.chat_details_mute, conversationRoomVo.dto.isMute, ProfileItemAction.MUTE
            )
        )
        items.add(ProfileItemNormalDivider())
        items.add(
            ProfileItemSwitch(
                R.string.chat_details_top, conversationRoomVo.dto.isSticky, ProfileItemAction.STICKY
            )
        )
        items.add(ProfileItemNormalDivider())
        items.add(
            ProfileItemSwitch(
                R.string.group_detail_save_to_contact,
                metadata?.saveToContacts ?: false,
                ProfileItemAction.SAVE_CONTACT
            )
        )
        items.add(ProfileItemHeightDivider())
        items.add(
            ProfileItemText(
                R.string.channel_profile_my_nickname_entry_label,
                conversationRoomVo.channelVo?.me?.name ?: "",
                ProfileItemAction.GROUP_ALIAS
            )
        )
        items.add(ProfileItemNormalDivider())
        items.add(
            ProfileItemSwitch(
                R.string.channel_profile_show_member_nickname_switch_label,
                metadata?.onScreenNames ?: false,
                ProfileItemAction.SHOW_GROUP_ALIAS
            )
        )
        items.add(ProfileItemHeightDivider())
        items.add(
            ProfileItemNormal(
                R.string.chat_details_clear_history, ProfileItemAction.CLEAR_HISTORY
            )
        )
        items.add(ProfileItemHeightDivider())
        items.add(
            ProfileItemNormal(
                R.string.chat_details_report_spam_menu, ProfileItemAction.REPORT
            )
        )
        if (channel?.me?.role != ChannelMemberRole.OWNER.value) {
            items.add(ProfileItemHeightDivider())
            var type = GroupLeaveFragment.TYPE_LEAVE
            val deleteStr = if (channel?.metadata?.disbanded == true || channel?.me == null) {
                type = GroupLeaveFragment.TYPE_DELETE
                R.string.channel_profile_delete_channel_btn
            } else {
                R.string.channel_profile_leave_channel_label
            }
            items.add(
                ProfileItemDelete(
                    channel?.metadata?.name ?: "",
                    deleteStr,
                    channel?.metadata?.disbanded ?: true,
                    ConversationRoomType.CHANNEL,
                    type
                )
            )
        }
        items.add(ProfileItemHeightDivider())
        items.add(ProfileItemHeightDivider())
        items.add(ProfileItemHeightDivider())
        items.add(ProfileItemHeightDivider())
    }

    private fun share(content: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, content)
        }
        try {
            startActivity(Intent.createChooser(intent, null))
        } catch (e: Exception) {
            L.e("share channel error ${e.stackTraceToString()}")
        }
    }

    private fun generateGroupData(
        group: GroupMetadataVo?,
        adapter: ConversationProfileAdapter,
        items: MutableList<Any>,
        conversationRoomVo: ConversationRoomVo
    ) {
        val isDisband = conversationRoomVo.groupMetadataVo?.isDisbanded == true
        binding.conversationProfileToolbar.initToolbar(
            "${getString(R.string.group_detail_title)}(${
                group?.memberCount
            })", false
        ) {
            finish()
        }
        adapter.setMeRole(group?.me?.role ?: 0)
        if (isDisband) {
            items.add(ProfileItemHeightDivider())
        } else {
            val users = group?.members ?: emptyList()
            if (users.isNotEmpty()) {
                users.chunked(5).forEach { i ->
                    items.add(ProfileItemUsers(i))
                }
            }
            if (users.size == 20) {
                items.add(ProfileItemUserMore())
            }
            items.add(ProfileItemHeightDivider())
            items.add(
                ProfileItemText(
                    R.string.group_detail_group_info,
                    group?.group?.name ?: "",
                    ProfileItemAction.INFO
                )
            )
            items.add(ProfileItemNormalDivider())
            items.add(ProfileItemQrCode(R.string.group_detail_QR_code))
            items.add(ProfileItemNormalDivider())
            group?.group?.groupNotice()?.content?.let { n ->
                if (n.isNotEmpty()) {
                    items.add(
                        ProfileItemNotice(
                            R.string.group_detail_group_notice, n
                        )
                    )
                } else {
                    items.add(
                        ProfileItemNotice(
                            R.string.group_detail_group_notice, ""
                        )
                    )
                }
            } ?: run {
                items.add(
                    ProfileItemNotice(
                        R.string.group_detail_group_notice, ""
                    )
                )
            }
            if (group?.me?.role == GroupMemberRole.OWNER.value || group?.me?.role == GroupMemberRole.ADMIN.value) {
                items.add(ProfileItemNormalDivider())
                items.add(
                    ProfileItemText(
                        R.string.group_detail_manage_group, "", ProfileItemAction.MANAGE
                    )
                )
            }
            items.add(ProfileItemNormalDivider())
        }

        items.add(
            ProfileItemText(
                R.string.group_detail_remark, group?.group?.remark ?: "", ProfileItemAction.REMARK
            )
        )
        items.add(ProfileItemHeightDivider())
        items.add(
            ProfileItemText(
                R.string.chat_details_history, "", ProfileItemAction.SEARCH_HISTORY
            )
        )
        items.add(ProfileItemHeightDivider())
        if (!isDisband) {
            val isBurn = (conversationRoomVo.dto.barTTL ?: 0) > 0
            items.add(
                ProfileItemSwitch(
                    R.string.chat_disappear_msg_generic_name, isBurn, ProfileItemAction.BURN
                )
            )
            if (isBurn) {
                val ttl = conversationRoomVo.dto.barTTL ?: BurnCache.DEFAULT_BURN_TTL
                val configTTL = TimeUtils.parseTTL(ttl)
                items.add(ProfileItemNormalDivider())
                items.add(
                    ProfileItemSubText(
                        R.string.chat_disappear_msg_time_disappear_settings,
                        configTTL.third,
                        ProfileItemAction.BURN_DETAIL
                    )
                )
            }
            items.add(ProfileItemNormalDivider())
        }
        items.add(
            ProfileItemSwitch(
                R.string.chat_details_mute, conversationRoomVo.dto.isMute, ProfileItemAction.MUTE
            )
        )
        items.add(ProfileItemNormalDivider())
        items.add(
            ProfileItemSwitch(
                R.string.chat_details_top, conversationRoomVo.dto.isSticky, ProfileItemAction.STICKY
            )
        )
        items.add(ProfileItemNormalDivider())
        items.add(
            ProfileItemSwitch(
                R.string.group_detail_save_to_contact,
                group?.group?.saveToContacts ?: false,
                ProfileItemAction.SAVE_CONTACT
            )
        )
        items.add(ProfileItemHeightDivider())
        items.add(
            ProfileItemText(
                R.string.group_detail_alias_in_group,
                conversationRoomVo.groupMetadataVo?.me?.name ?: "",
                ProfileItemAction.GROUP_ALIAS
            )
        )
        items.add(ProfileItemNormalDivider())
        items.add(
            ProfileItemSwitch(
                R.string.group_detail_on_screen_name,
                group?.group?.onScreenNames ?: false,
                ProfileItemAction.SHOW_GROUP_ALIAS
            )
        )
        items.add(ProfileItemHeightDivider())
        items.add(
            ProfileItemNormal(
                R.string.chat_details_clear_history, ProfileItemAction.CLEAR_HISTORY
            )
        )
        if (!isDisband) {
            items.add(ProfileItemHeightDivider())
            items.add(
                ProfileItemNormal(
                    R.string.chat_details_report_spam_menu, ProfileItemAction.REPORT
                )
            )
        }
        if (group?.me?.role != GroupMemberRole.OWNER.value) {
            items.add(ProfileItemHeightDivider())
            var type = GroupLeaveFragment.TYPE_LEAVE
            val deleteStr = if (conversationRoomVo.groupMetadataVo?.isDisbanded == true) {
                type = GroupLeaveFragment.TYPE_DELETE
                R.string.group_detail_delete_chat
            } else {
                R.string.group_detail_leave
            }
            items.add(
                ProfileItemDelete(
                    conversationRoomVo.groupMetadataVo?.group?.name ?: "",
                    deleteStr,
                    conversationRoomVo.groupMetadataVo?.isDisbanded == true,
                    ConversationRoomType.PRIVATE_GROUP,
                    type
                )
            )
        }
        items.add(ProfileItemHeightDivider())
        items.add(ProfileItemHeightDivider())
        items.add(ProfileItemHeightDivider())
        items.add(ProfileItemHeightDivider())
    }

    fun getChatType(): Int {
        return chatType ?: ConversationRoomType.PRIVATE.value
    }

    override fun getEdge(systemBars: Insets): Insets {
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }

    fun isDM(): Boolean {
        return chatType == ConversationRoomType.PRIVATE.value
    }

    fun isGroup(): Boolean {
        return chatType == ConversationRoomType.PRIVATE_GROUP.value
    }

    fun isChannel(): Boolean {
        return chatType == ConversationRoomType.CHANNEL.value
    }

    fun clearChatHistory(type: ConversationRoomType) {
        DBOperatorManager.clearChatHistory(pubkey, type == ConversationRoomType.CHANNEL)
    }

    fun leaveGroup(isClearChat: Boolean) {
        viewModel.leaveGroup(pubkey, {
            dismissLoadingDialog()
            Toaster.show(it.message)
        }, {
            if (isClearChat) {
                DBOperatorManager.clearChatHistory(pubkey)
            }
            Router.with(this).addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .host(RouterMap.App.HOST).path(RouterMap.App.PATH).forward()
        })
    }

    fun leaveChannel(isClearChat: Boolean) {
        viewModel.leaveChannel(pubkey, {
            dismissLoadingDialog()
            Toaster.show(it.message)
        }, {
            if (isClearChat) {
                DBOperatorManager.clearChatHistory(pubkey, true)
            }
            Router.with(this).addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .host(RouterMap.App.HOST).path(RouterMap.App.PATH).forward()
        })
    }

}