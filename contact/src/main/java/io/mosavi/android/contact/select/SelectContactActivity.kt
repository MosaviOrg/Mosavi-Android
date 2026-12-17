package io.mosavi.android.contact.select

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.view.ViewGroup.LayoutParams
import androidx.annotation.StringRes
import androidx.core.graphics.Insets
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.commit
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.utils.dividerSpace
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.eventbus.ChannelMemberChangedEvent
import io.mosavi.android.base.model.eventbus.FinishSelectContactEvent
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.ToasterExt
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.avatarChannel
import io.mosavi.android.base.util.avatarGroup
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.ContactListFragment
import io.mosavi.android.contact.OnSearchListener
import io.mosavi.android.contact.OnSelectUsersListener
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.ActivitySelectContactBinding
import io.mosavi.android.contact.databinding.RecyclerItemAvatarBinding
import io.mosavi.android.contact.group.GroupInfoActivity
import io.mosavi.android.contact.select.vm.SelectContactVM
import io.mosavi.android.contact.util.ActivityUtils
import io.mosavi.android.media_preview.util.ShareFilesUploadHelper
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.SelectContactItem
import io.mosavi.android.sdk.model.dto.SelectConversationRoomItem
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.res.ChatConfig
import io.mosavi.android.sdk.model.vo.SelectConversationRoom
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.RemoteConfigUtils
import io.mosavi.android.sdk.util.toJson
import io.mosavi.android.service_interface.contact.ForwardMessageService
import io.mosavi.android.service_interface.contact.OnSelectContactDismissListener
import io.mosavi.android.service_interface.contact.SelectContactService
import io.mosavi.android.toolkit.keyboard.setWindowSoftInput
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.Router
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@RouterAnno(path = RouterMap.Contact.Select.PATH)
class SelectContactActivity : BaseVMActivity<SelectContactVM, ActivitySelectContactBinding>() {

    @AttrValueAutowiredAnno
    var sourcePubkey: String? = null

    @AttrValueAutowiredAnno
    var selectedPubkeys = arrayOf<String>()

    @AttrValueAutowiredAnno
    var groupId: String? = null

    @AttrValueAutowiredAnno
    var selectAction: String? = null

    @AttrValueAutowiredAnno
    var type: Int = RouterMap.Contact.Select.Type.NORMAL

    @AttrValueAutowiredAnno
    var shareText: String? = null

    @AttrValueAutowiredAnno
    var shareUris: ArrayList<Uri>? = null

    private var selectedUsers: ArrayList<SelectContactItem>? = null

    private var selectedRooms: ArrayList<SelectConversationRoomItem>? = null//Rooms already selected for sharing

    private val selectService = SelectContactService::class.service()

    override fun obtainViewBinding(): ActivitySelectContactBinding {
        return ActivitySelectContactBinding.inflate(layoutInflater)
    }

    override fun obtainViewModel(): SelectContactVM {
        return createViewModel<SelectContactVM>().value
    }

    override fun loadData() {
        viewModel.load(shareUris, this)
        ActivityUtils.add(this)
        val fragment = ContactListFragment.newInstance(
            type,
            sourcePubkey,
            groupId,
            selectAction,
            shareText = shareText,
            shareUris = shareUris
        )
        fragment.selectedPubkeys = selectedPubkeys
        var searchFragment: SelectSearchContactFragment? = null
        var groupsFragment: ContactListFragment? = null
        var contactFragment: ContactListFragment? = null
        var channelsFragment: ContactListFragment? = null
        lifecycleScope.launch { //Event to close the select contact page
            CoroutineEventBus.subscribe(FinishSelectContactEvent::class).collect { event ->
                finish()
            }
        }
        val adapter =
            binding.selectedContactsRecycler.dividerSpace(4.dp2px()).linear(RecyclerView.HORIZONTAL)
                .setup {
                    addType<SelectContactItem>(R.layout.recycler_item_avatar)
                    addType<SelectConversationRoomItem>(R.layout.recycler_item_avatar)
                    onBind {
                        when (val m = getModel<Any>()) {
                            is SelectContactItem -> {
                                getBinding<RecyclerItemAvatarBinding>().contactItemAvatar.avatar(
                                    m.pubkey, m.picture
                                )
                            }

                            is SelectConversationRoomItem -> {
                                val iv = getBinding<RecyclerItemAvatarBinding>().contactItemAvatar
                                when (m.chatType) {
                                    ConversationRoomType.PRIVATE.value ->
                                        iv.avatar(m.pubkey, m.userAvatar)

                                    ConversationRoomType.CHANNEL.value ->
                                        iv.avatarChannel(m.userAvatar)

                                    else ->
                                        iv.avatarGroup(m.userAvatar)
                                }
                            }
                        }
                    }
                    onClick(R.id.contact_item_avatar) {
                        when (val m = getModel<Any>()) {
                            is SelectContactItem -> {
                                fragment.removeSelectUser(m)
                                m.isSelect = false
                                searchFragment?.updateSelectUser(m)
                                val res = models?.toMutableList()
                                res?.remove(m)
                                models = res
                                notifyItemRemoved(modelPosition)
                                val items = models?.filterIsInstance<SelectContactItem>()
                                selectedUsers = if (items.isNullOrEmpty()) {
                                    null
                                } else {
                                    ArrayList(items)
                                }
                                changeSelectDone(models?.size)
                            }

                            is SelectConversationRoomItem -> {//Selected items at the bottom
                                m.isSelect = false
                                fragment.updateSelectRoom(m)
                                contactFragment?.updateSelectRoom(m)
                                groupsFragment?.updateSelectRoom(m)
                                channelsFragment?.updateSelectRoom(m)
                                searchFragment?.updateSelectRoom(m)
                                val res = models?.toMutableList()
                                res?.remove(m)
                                models = res
                                val roomItems = res?.filterIsInstance<SelectConversationRoomItem>()
                                selectedRooms = if (roomItems.isNullOrEmpty()) {
                                    null
                                } else {
                                    ArrayList(roomItems)
                                }
                                notifyItemRemoved(modelPosition)
                                changeSelectDone(models?.size)
                            }
                        }
                    }
                }
        val listener = object : OnSelectUsersListener {
            override fun onSelectUser(fromSearch: Boolean, user: SelectContactItem) {
                val users = adapter.models?.toMutableList() ?: mutableListOf()
                if (user.isSelect) {
                    users.add(user)
                } else {
                    users.removeAll { it is SelectContactItem && it.pubkey == user.pubkey }
                }
                searchFragment?.updateSelectUser(user)
                users.sortBy { if (it is SelectContactItem) it.time else 0 }
                adapter.models = users
                binding.selectedContactsRecycler.scrollToPosition(users.size - 1)
                selectedUsers = ArrayList(users.filterIsInstance<SelectContactItem>())
                changeSelectDone(users.size)
                if (fromSearch) {
                    fragment.syncSelectUser(selectedUsers, selectedPubkeys)
                }
            }

            override fun onSelectAllUser(fromSearch: Boolean, users: List<SelectContactItem>) {
                adapter.models = users
                selectedUsers = ArrayList(users)
                binding.selectedContactsRecycler.scrollToPosition(users.size - 1)
                changeSelectDone(users.size)
                if (fromSearch) {
                    fragment.syncSelectUser(selectedUsers, selectedPubkeys)
                }
            }

            override fun onSelectRoom(fromSearch: Boolean, room: SelectConversationRoomItem) {
                val rooms = adapter.models?.toMutableList() ?: mutableListOf()
                if (room.isSelect) {
                    rooms.add(room)
                } else {
                    rooms.removeAll { it is SelectConversationRoomItem && it.id == room.id }
                }
                rooms.sortBy { if (it is SelectConversationRoomItem) it.time else 0 }
                adapter.models = rooms
                selectedRooms = ArrayList(rooms.filterIsInstance<SelectConversationRoomItem>())
                changeSelectDone(rooms.size)
                binding.selectedContactsRecycler.scrollToPosition(rooms.size - 1)
                if (fromSearch) {
                    groupsFragment?.updateSelectRoom(room)
                    contactFragment?.updateSelectRoom(room)
                    channelsFragment?.updateSelectRoom(room)
                    searchFragment?.updateSelectRoom(room)
                    fragment.updateSelectRoom(room)
                }
            }

            override fun getSelectRooms() = selectedRooms?.size ?: 0

            override fun onSelectRoomsUpToLimit() {
                LimitAlertFragment.newInstance(
                    isShowTitle = false,
                    isShowCancel = false,
                    hintContent = getString(
                        io.mosavi.android.base.R.string.se_recipient_limit_alert_android,
                        RemoteConfigUtils.getChatConfig().maxNumberOfSharedChats.toString()
                    ),
                    confirmText = getString(R.string.universal_ok_button),
                    contentColorId = io.mosavi.android.resource.R.color.text_color_primary
                ).show(supportFragmentManager, LimitAlertFragment.TAG)
            }
        }
        fragment.selectUsersListener = listener
        fragment.searchListener = object : OnSearchListener {
            override fun onSearch(action: String?, searchAction: String?) {
                if (searchAction == RouterMap.Contact.Select.SelectAction.SHARE_GROUP_ROOM) {
                    groupsFragment = getContactListFragment(
                        listener, this, RouterMap.Contact.Select.SelectAction.SHARE_GROUP_ROOM
                    )
                } else if (searchAction == RouterMap.Contact.Select.SelectAction.SHARE_CHANNEL_ROOM) {
                    channelsFragment = getContactListFragment(
                        listener, this, RouterMap.Contact.Select.SelectAction.SHARE_CHANNEL_ROOM
                    )
                } else if (searchAction == RouterMap.Contact.Select.SelectAction.SHARE_CONTACT_ROOM) {
                    contactFragment = getContactListFragment(
                        listener, this, RouterMap.Contact.Select.SelectAction.SHARE_CONTACT_ROOM
                    )
                } else {
                    searchFragment = SelectSearchContactFragment().apply {
                        this.groupId = this@SelectContactActivity.groupId
                        selectedUsers = this@SelectContactActivity.selectedUsers ?: ArrayList()
                        selectUsersListener = listener
                        // Intent preselection (group, etc.) ∪ the selected locked set computed by the VM (existing channel members)
                        selectedPubkeys =
                            this@SelectContactActivity.selectedPubkeys + fragment.preselectedPubkeys
                        // Channel blocked set: the search page renders these disabled but unchecked
                        blockedPubkeys = fragment.blockedPubkeys
                        selectedRooms = this@SelectContactActivity.selectedRooms ?: ArrayList()
                        this.action = action
                    }
                    searchFragment.let {
                        supportFragmentManager.commit(true) {
                            add(
                                R.id.select_contact_root, it
                            )
                            addToBackStack(null)
                        }
                    }
                }
            }
        }
        setWindowSoftInput(
            float = binding.selectedContactsLayout,
            setPadding = true,
        )
        supportFragmentManager.commit(true) {
            replace(
                R.id.select_contact_root, fragment
            )
        }
        changeSelectDone(selectedUsers?.size)
        binding.selectedContactsLayout.visible(type == RouterMap.Contact.Select.Type.SELECT_MULTI)
        binding.selectDone.setOnSingleClickListener {
            var keys = selectedUsers?.mapNotNull { it.pubkey }?.toTypedArray() ?: arrayOf()
            val selectKeys = keys
            keys = keys.plus(selectedPubkeys)
            when (selectAction) {
                RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_MENTION -> {
                    setResult(
                        RESULT_OK,
                        Intent().putExtra(RouterMap.Contact.Select.Params.SELECTED_PUBKEYS, keys)
                    )
                    onBackPressedDispatcher.onBackPressed()
                }

                RouterMap.Contact.Select.SelectAction.GROUP_CREATE -> {
                    if (checkGroupMemberLimit(keys, true)) {
                        startActivity(GroupInfoActivity.intentByCreate(this, keys))
                    }
                }

                RouterMap.Contact.Select.SelectAction.GROUP_ADD_MEMBER -> {
                    if (checkGroupMemberLimit(keys)) {
                        showLoadingDialog()
                        viewModel.addMembers(groupId, selectKeys, {
                            dismissLoadingDialog()
                        }, {
                            finish()
                        })
                    }
                }

                RouterMap.Contact.Select.SelectAction.GROUP_MINUS_MEMBER -> {
                    RemoveAlertFragment.newInstance()
                        .show(supportFragmentManager, RemoveAlertFragment.TAG)
                    supportFragmentManager.setFragmentResultListener(
                        RemoveAlertFragment.REQUEST_KEY, this
                    ) { _, bundle ->
                        if (bundle.getBoolean(RemoveAlertFragment.IS_DONE)) {
                            showLoadingDialog()
                            viewModel.removeMembers(groupId, selectKeys, {
                                dismissLoadingDialog()
                            }, {
                                finish()
                            })
                        }
                    }
                }

                RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_ADD_MEMBER -> {
                    if (checkGroupMemberLimit(keys)) {
                        showLoadingDialog()
                        viewModel.memberAddMember(
                            groupId,
                            selectKeys,
                            { runOnUiThread { dismissLoadingDialog() } },
                            {
                                finish()
                            })
                    }
                }

                RouterMap.Contact.Select.SelectAction.SHARE_ROOM, RouterMap.Contact.Select.SelectAction.IN_APP_FORWARD -> {
                    val shareService = ForwardMessageService::class.service()
                    val rooms = arrayListOf<SelectConversationRoom>()
                    selectedRooms?.forEach { room ->
                        rooms.add(SelectConversationRoom(room.id, room.chatType))
                    }
                    if (rooms.isNotEmpty()) {
                        shareService?.getFragment(
                            shareText,
                            shareUris,
                            rooms,
                            selectAction
                        )?.show(
                            supportFragmentManager, "ConversationShareService"
                        )
                        val requestKey = "shareRequestKey"
                        supportFragmentManager.setFragmentResultListener(
                            requestKey, this
                        ) { _, bundle ->
                            if (bundle.getBoolean("isSend")) {
                                ToasterExt.sent()
                                finish()
                            }
                        }
                    }
                }

                RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_CREATE_CALL -> {
                    Router.with(this@SelectContactActivity).host(RouterMap.Call.HOST)
                        .path(RouterMap.Call.Group.PATH)
                        .putString(RouterMap.Call.Group.Params.GROUP_ID, groupId)
                        .putBoolean(RouterMap.Call.Group.Params.IS_OUTGOING, true)
                        .putStringArray(RouterMap.Call.Group.Params.PUBKEYS, selectKeys).forward {
                            finish()
                        }
                }

                RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_ADD_CALL -> {
                    L.d(selectKeys.toJson())
                    setResult(RESULT_OK, Intent().apply {
                        putExtra(RouterMap.Contact.Select.Params.SELECTED_PUBKEYS, selectKeys)
                    })
                    finish()
                }

                RouterMap.Contact.Select.SelectAction.GROUP_ADD_ADMIN -> {
                    viewModel.addGroupAdmins(groupId, selectKeys)
                }

                RouterMap.Contact.Select.SelectAction.CHANNEL_ADD_MEMBER -> {
                    if (checkSelectMemberLimit(keys) && checkChannelMemberLimit(keys)) {
                        showLoadingDialog(titleRes = R.string.channel_add_channel_members_loading_desc_toast)
                        val loadingStartAt = SystemClock.elapsedRealtime()   // Loading start time, to show it for at least 3s
                        val needPukbeys = fragment.getNeedApprovalPubkeys()
                        val pks = selectKeys.filter { it in needPukbeys }
                        viewModel.channelAddMembers(groupId, selectKeys, pks, {
                            lifecycleScope.launch {
                                val remaining =
                                    3000L - (SystemClock.elapsedRealtime() - loadingStartAt)
                                if (remaining > 0) delay(remaining)        // Pad up to 3s; close immediately if already longer
                                CoroutineEventBus.tryPost(ChannelMemberChangedEvent(groupId ?: ""))
                                finish()
                            }
                        }, {
                            dismissLoadingDialog()
                            Toaster.show(it.message)
                        })
                    }
                }
            }
        }
        selectService?.addOnDismissListener(object : OnSelectContactDismissListener {
            override fun onDismiss(isSend: Boolean) {
                if (isSend) {
                    //Clear the uploaded file URL map after a successful send
                    ShareFilesUploadHelper.uploadedFileUrls.clear()
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        lifecycleScope.launch {
            viewModel.addGroupAdminsState.collect {
                when (it) {
                    is UiState.Loading -> {
                        showLoadingDialog()
                    }

                    is UiState.Success -> {
                        dismissLoadingDialog()
                        finish()
                    }

                    is UiState.Error -> {
                        dismissLoadingDialog()
                    }

                    else -> {}
                }
            }
        }
    }

    private val chatMessageConfig: ChatConfig by lazy {
        RemoteConfigUtils.getChatConfig()
    }

    private fun checkMemberLimit(
        pubkeys: Array<String>,
        isCreate: Boolean,
        totalSize: Int,
        currentMemberCount: () -> Int,
        @StringRes contentRes: Int,
    ): Boolean {
        val alreadyCount = currentMemberCount()
        val newSize = pubkeys.size + (if (isCreate) 1 else 0) + alreadyCount
        if (newSize <= totalSize) return true

        val diffSize = if (isCreate) 0
        else (totalSize - alreadyCount).coerceAtLeast(0)
        AlertDialogFragment.newInstance(
            0,
            getStr(contentRes, totalSize.toString(), diffSize.toString()),
            0,
            R.string.universal_i_got_it_button,
        ).show(supportFragmentManager, AlertDialogFragment.TAG)
        return false
    }

    private fun checkGroupMemberLimit(
        pubkeys: Array<String>,
        isCreate: Boolean = false,
    ): Boolean = checkMemberLimit(
        pubkeys = pubkeys,
        isCreate = isCreate,
        totalSize = chatMessageConfig.maxGroupMemberCount,
        currentMemberCount = { GroupMemberRepo.instance.queryEffectiveCount(groupId) ?: 0 },
        contentRes = R.string.group_join_request_check_member_limit_remaining_popup_content,
    )

    private fun checkChannelMemberLimit(
        pubkeys: Array<String>,
        isCreate: Boolean = false,
    ): Boolean = checkMemberLimit(
        pubkeys = pubkeys,
        isCreate = isCreate,
        totalSize = chatMessageConfig.maxChannelMemberCount,
        currentMemberCount = { ChannelMetadataRepo.instance.query(groupId)?.memberCount ?: 0 },
        contentRes = R.string.channel_invite_check_member_limit_remaining_popup_content,
    )

    private fun checkSelectMemberLimit(
        pubkeys: Array<String>,
    ): Boolean {
        val size = pubkeys.size
        val max = RemoteConfigUtils.getChatConfig().channelSelectMemberMaxCount
        if (size <= max) return true
        AlertDialogFragment.newInstance(
            0,
            getStr(
                R.string.universal_batch_member_count_limit_popup_content,
                max.toString()
            ),
            0,
            R.string.universal_i_got_it_button,
        ).show(supportFragmentManager, AlertDialogFragment.TAG)
        return false
    }

    private fun getContactListFragment(
        selectUsersListener: OnSelectUsersListener,
        searchListener: OnSearchListener,
        selectAction: String?
    ): ContactListFragment {
        val contactFragment = ContactListFragment.newInstance(
            type,
            sourcePubkey,
            groupId,
            selectAction,
            shareText = shareText,
            shareUris = shareUris,
            fromSearch = true
        )
        contactFragment.selectedShareUsers = selectedUsers
        contactFragment.selectedShareRooms = selectedRooms
        contactFragment.selectUsersListener = selectUsersListener
        contactFragment.searchListener = searchListener
        contactFragment.let {
            supportFragmentManager.commit(true) {
                add(
                    R.id.select_contact_root, it
                )
                addToBackStack(null)
            }
        }
        return contactFragment
    }

    override fun onDestroy() {
        super.onDestroy()
        selectService?.onDestroy()
        ActivityUtils.remove(this)
    }

    fun changeSelectDone(selectSize: Int?) {
        val size = (selectSize ?: 0)
        binding.selectDone.isEnabled = when (selectAction) {
            RouterMap.Contact.Select.SelectAction.GROUP_CREATE -> {
                (selectedPubkeys.size == 1 && selectedPubkeys[0] != UserManager.getCurrentUserProfile()?.pubkey) || size > 0
            }

            RouterMap.Contact.Select.SelectAction.SHARE_ROOM, RouterMap.Contact.Select.SelectAction.IN_APP_FORWARD -> {
                size > 0
            }

            else -> {
                size > 0
            }
        }
        val txt = if (selectAction == RouterMap.Contact.Select.SelectAction.CHANNEL_ADD_MEMBER) {
            getStr(R.string.universal_done_button)
        } else {
            getString(R.string.sign_up_next_button)
        }
        binding.selectDone.text = txt + (if (size > 0) "($size)" else "")
    }

    override fun getEdge(systemBars: Insets): Insets {
        binding.selectedContactsLayout.setPadding(0, 0, 0, systemBars.bottom)
        binding.selectedContactsLayout.updateLayoutParams<LayoutParams> {
            height = systemBars.bottom + 54.dp2px()
        }
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }

}