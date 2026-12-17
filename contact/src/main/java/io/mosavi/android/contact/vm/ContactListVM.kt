package io.mosavi.android.contact.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UncheckApplyCountManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.ChannelOwnerTransferUnreadEvent
import io.mosavi.android.base.model.Divider
import io.mosavi.android.base.model.EmptyItem
import io.mosavi.android.base.model.Footer
import io.mosavi.android.base.model.GroupOwnerTransferUnreadEvent
import io.mosavi.android.base.model.HeaderItem
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.util.catchDBException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.contact.ContactListFragment
import io.mosavi.android.contact.R
import io.mosavi.android.contact.data.ContactRepository
import io.mosavi.android.contact.model.IndexHover
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.dto.ConversationRoomItemDto
import io.mosavi.android.sdk.model.dto.GroupMetadataDto
import io.mosavi.android.sdk.model.dto.SelectContactItem
import io.mosavi.android.sdk.model.dto.SelectConversationRoomItem
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.ContactOrder
import io.mosavi.android.sdk.model.schema.ChannelMemberRole
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.model.schema.Contact
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.model.schema.ServerMetadata
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.GroupMemberRole
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.repo.normal.ServerMetadataRepo
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.repo.normal.callback.contact.ContactOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.contactrelationship.ContactRelationshipOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.team.ServerMetadataOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.usermetadata.UserMetadataOperateCallback
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.Language
import io.mosavi.android.sdk.util.toJson
import io.mosavi.android.search.model.TitleItem
import com.hjq.toast.Toaster
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

class ContactListVM : BaseVM<List<Any>>() {

    private var type = RouterMap.Contact.Select.Type.NORMAL
    private var excludePubkey: String? = null

    private val _uiDiffSharedState = MutableSharedFlow<UiState<UserMetadata>>(1)

    val uiDiffSharedState: SharedFlow<UiState<UserMetadata>> = _uiDiffSharedState

    private var groupOwnerTransferCount: Int = 0
    private var channelNotificationCount: Int = 0

    /**
     * Includes your own pubkey
     */
    private val needApprovalPubkeys = mutableSetOf<String>()
    val approvalPubkeys: Set<String> get() = needApprovalPubkeys

    fun load(fragment: ContactListFragment) {
        this.excludePubkey = fragment.sourcePubkey
        type = fragment.type
        if (type == RouterMap.Contact.Select.Type.BLOCK) {
            initBlocks(fragment)
        } else if (type == RouterMap.Contact.Select.Type.SELECT_MULTI) {
            if (fragment.selectAction == RouterMap.Contact.Select.SelectAction.SHARE_ROOM
                || fragment.selectAction == RouterMap.Contact.Select.SelectAction.IN_APP_FORWARD
            ) {
                updateShareChats() //Data source for the share user list
            } else if (fragment.selectAction == RouterMap.Contact.Select.SelectAction.SHARE_CONTACT_ROOM) {
                updateShareContactChats(fragment) //Data source for the share contacts list
            } else if (fragment.selectAction == RouterMap.Contact.Select.SelectAction.SHARE_GROUP_ROOM) {
                updateShareGroupChats(fragment) //Data source for the share group list
            } else if (fragment.selectAction == RouterMap.Contact.Select.SelectAction.SHARE_CHANNEL_ROOM) {
                updateShareChannelChats(fragment) //Data source for the share channel list
            } else if (fragment.selectAction == RouterMap.Contact.Select.SelectAction.GROUP_ADD_MEMBER || fragment.selectAction == RouterMap.Contact.Select.SelectAction.GROUP_CREATE || fragment.selectAction == RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_ADD_MEMBER || fragment.groupId.isNullOrEmpty()) {
                updateSelectUser(fragment.selectedPubkeys)
            } else if (fragment.selectAction == RouterMap.Contact.Select.SelectAction.GROUP_MINUS_MEMBER) {
                updateRoomUsers(
                    fragment.groupId,
                    action = RouterMap.Contact.Select.SelectAction.GROUP_MINUS_MEMBER
                )
            } else if (fragment.selectAction == RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_CREATE_CALL) {
                updateRoomUsers(fragment.groupId)
            } else if (fragment.selectAction == RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_ADD_CALL) {
                updateRoomUsers(fragment.groupId, selectPubkeys = fragment.selectedPubkeys)
            } else if (fragment.selectAction == RouterMap.Contact.Select.SelectAction.GROUP_ADD_ADMIN) {
                updateRoomUsers(fragment.groupId, selectPubkeys = fragment.selectedPubkeys)
            } else if (fragment.selectAction == RouterMap.Contact.Select.SelectAction.CHANNEL_ADD_MEMBER) {
                needApprovalPubkeys.clear()
                fragment.preselectedPubkeys = arrayOf()
                fragment.blockedPubkeys = arrayOf()
                viewModelScope.launch {
                    _uiSharedState.emit(UiState.Loading())
                    val id = fragment.groupId ?: ""
                    if (id.isEmpty()) {
                        _uiSharedState.emit(UiState.Error(ApiError.NetworkError()))
                    } else {
                        val contacts =
                            ContactRepo.instance.querySyncAll()?.mapNotNull { it.pubkey }?.toList()
                                ?: emptyList()
                        ChannelRepository.channelContacts(id, contacts).catchApiHttpException {
                            Toaster.show(ApiError.convert(it).message)
                            updateSelectUser(fragment.selectedPubkeys)
                        }.collect {
                            val blockedPubkeys = mutableListOf<String>()
                            val pks = arrayListOf<String>()
                            it.list.forEach { i ->
                                if (i.alreadyMember) {
                                    pks.add(i.pubkey)
                                }
                                if (i.isBlocked) {
                                    blockedPubkeys.add(i.pubkey)
                                }
                                if (i.requireApproval) {
                                    needApprovalPubkeys.add(i.pubkey)
                                }
                            }
                            pks.addAll(fragment.selectedPubkeys)
                            val locked = pks.toTypedArray()
                            val blocked = blockedPubkeys.toTypedArray()
                            fragment.preselectedPubkeys = locked
                            fragment.blockedPubkeys = blocked
                            updateSelectUser(locked, blocked)
                        }
                    }
                }
            }
        } else if (fragment.selectAction == RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_MENTION) {
            updateRoomUsers(fragment.groupId, true)
        } else if (fragment.selectAction == RouterMap.Contact.Select.SelectAction.GROUP_TRANSFER) {
            updateRoomUsers(fragment.groupId, isMultiSelect = false)
        } else {
            load(fragment.selectAction)
            updateShowNameAndOrder(selectAction = fragment.selectAction)
            onContactChange(fragment)
            viewModelScope.launch {
                CoroutineEventBus.subscribeSticky(GroupOwnerTransferUnreadEvent::class)
                    .collect { event ->
                        groupOwnerTransferCount = event.unreadCount
                        load(fragment.selectAction)
                    }
            }
            viewModelScope.launch {
                CoroutineEventBus.subscribeSticky(ChannelOwnerTransferUnreadEvent::class)
                    .collect { event ->
                        channelNotificationCount = event.unreadCount
                        load(fragment.selectAction)
                    }
            }

        }
    }

    private fun updateShareChats() {
        viewModelScope.launch(Dispatchers.IO) {
            ConversationRoomRepo.instance.queryConversationRoomItemDtosForShare(UserManager.getCurrentUserProfile()?.pubkey)
                ?.let { rs ->
                    val data = mutableListOf<Any>()
                    val search = HeaderItem(
                        HeaderItem.SEARCH,
                        R.string.contacts_tab_name,
                        io.mosavi.android.resource.R.drawable.ic_avatar_default,
                        0
                    )
                    data.add(search)
                    val selectContact = HeaderItem(
                        HeaderItem.SELECT_CONTACT,
                        R.string.se_select_chats_menu_select_from_contacts,
                        io.mosavi.android.resource.R.drawable.ic_share_contact,
                        0
                    )
                    data.add(selectContact)
                    val selectGroup = HeaderItem(
                        HeaderItem.SELECT_GROUP,
                        R.string.se_select_chats_menu_select_group_chats,
                        io.mosavi.android.resource.R.drawable.ic_contact_group,
                        0
                    )
                    data.add(selectGroup)
                    val selectChannel = HeaderItem(
                        HeaderItem.SELECT_CHANNEL,
                        R.string.se_select_chats_menu_select_channel_chats,
                        io.mosavi.android.resource.R.drawable.ic_contact_channel,
                        0
                    )
                    data.add(selectChannel)
                    data.add(TitleItem(R.string.se_select_chats_recent_chats_title))
                    val roomItems = rs.map { convertSelectRoomItem(it, null) }
                    enrichRoomItems(roomItems)
                    roomItems.forEach { data.add(it) }
                    _uiSharedState.emit(UiState.Success(data))
                }
        }
    }

    /**
     * Batch-fills extra display info for share conversation rows, with one batch query per type to avoid per-row DB lookups:
     * - Channel rows: invisible / mute-all flags ([SelectConversationRoomItem.channelHidden] /
     *   [SelectConversationRoomItem.channelMuted]), from [ChannelMetadataRepo.queryChannelMarkByIds].
     * - Group rows: effective member count, appended to the name as "(n)", from [GroupMemberRepo.queryEffectiveCountByIds].
     *
     * Other row types are unaffected. Shared by the share "recent conversations" mixed list, the group list, and the channel list.
     */
    private fun enrichRoomItems(items: List<SelectConversationRoomItem>) {
        val channelItems = items.filter { it.chatType == ConversationRoomType.CHANNEL.value }
        if (channelItems.isNotEmpty()) {
            val mpk = UserManager.getCurrentUserProfile()?.pubkey.orEmpty()
            val marks = ChannelMetadataRepo.instance
                .queryChannelMarkByIds(mpk, channelItems.mapNotNull { it.id })
                ?.associateBy { it.id }
                .orEmpty()
            channelItems.forEach { item ->
                marks[item.id]?.let { mark ->
                    item.channelHidden = mark.memberHidden
                    item.channelMuted = mark.allMuted
                    item.channelManageable = ChannelMemberRole.convert(mark.memberRole).isManager
                    if (mark.memberCount > 0) {
                        item.userName = "${item.userName.orEmpty()}(${mark.memberCount})"
                    }
                }
            }
        }

        val groupItems = items.filter { it.chatType == ConversationRoomType.PRIVATE_GROUP.value }
        if (groupItems.isNotEmpty()) {
            val counts =
                GroupMemberRepo.instance.queryEffectiveCountByIds(groupItems.mapNotNull { it.id })
            groupItems.forEach { item ->
                val count = counts[item.id] ?: 0
                if (count > 0) {
                    item.userName = "${item.userName.orEmpty()}(${count})"
                }
            }
        }
    }

    private fun updateShareContactChats(fragment: ContactListFragment) {
        viewModelScope.launch(Dispatchers.IO) {
            val head = HeaderItem(
                HeaderItem.SEARCH,
                R.string.contacts_tab_name,
                io.mosavi.android.resource.R.drawable.ic_avatar_default,
                0
            )
            ContactRepo.instance.queryAll().catchDBException {
                _uiSharedState.emit(UiState.Error(UiError(it.code, it.message)))
            }.collect { cs ->
                val data = addContactByIndex(cs)
                data.add(0, head)
                val result = mutableListOf<Any>()
                data.forEach {
                    if (it is ContactItemDto) {
                        result.add(
                            convertSelectRoomItem(it, fragment.selectedShareRooms)
                        )
                    } else {
                        result.add(it)
                    }
                }
                _uiSharedState.emit(UiState.Success(result))
            }
        }
    }

    private fun updateShareGroupChats(fragment: ContactListFragment) {
        viewModelScope.launch(Dispatchers.IO) {
            val head = HeaderItem(
                HeaderItem.SEARCH,
                R.string.contacts_tab_name,
                io.mosavi.android.resource.R.drawable.ic_avatar_default,
                0
            )
            val result = mutableListOf<Any>()
            result.add(head)

            val groups = GroupMetadataRepo.instance
                .queryAllSavedDtoFilterInvalidSync(UserManager.getCurrentUserProfile()?.pubkey)
            if (!groups.isNullOrEmpty()) {
                val roomItems =
                    groups.map { convertSelectRoomItem(it, fragment.selectedShareRooms) }
                enrichRoomItems(roomItems)
                roomItems.forEach {
                    result.add(it)
                    result.add(Divider(Divider.DIVIDER))
                }
            } else {
                result.add(EmptyItem(R.string.empty_list_contact_saved_group))
            }
            _uiSharedState.emit(UiState.Success(result))
        }
    }

    private fun updateShareChannelChats(fragment: ContactListFragment) {
        viewModelScope.launch(Dispatchers.IO) {
            val head = HeaderItem(
                HeaderItem.SEARCH,
                R.string.contacts_tab_name,
                io.mosavi.android.resource.R.drawable.ic_avatar_default,
                0
            )
            val result = mutableListOf<Any>()
            result.add(head)

            val channels = ChannelMetadataRepo.instance.querySaveContactAll()
            if (!channels.isNullOrEmpty()) {
                val roomItems =
                    channels.map { convertSelectRoomItem(it, fragment.selectedShareRooms) }
                enrichRoomItems(roomItems)
                roomItems.forEach {
                    result.add(it)
                    result.add(Divider(Divider.DIVIDER))
                }
            } else {
                result.add(EmptyItem(R.string.empty_list_contact_saved_channel))
            }
            _uiSharedState.emit(UiState.Success(result))
        }
    }

    private fun convertSelectRoomItem(
        item: Any,
        selectRooms: List<SelectConversationRoomItem>?,
    ): SelectConversationRoomItem {
        val roomItem = SelectConversationRoomItem(false).apply {
            if (item is GroupMetadataDto) {
                userName = if (item.remark?.isNotEmpty() == true) item.remark else item.name
                userAvatar = item.picture
                chatType = ConversationRoomType.PRIVATE_GROUP.value
                id = item.id
            } else if (item is ChannelMetadata) {
                userName = item.name
                userAvatar = item.picture
                chatType = ConversationRoomType.CHANNEL.value
                id = item.id
            } else if (item is ContactItemDto) {
                userName = item.name
                userAvatar = item.picture
                chatType = ConversationRoomType.PRIVATE.value
                id = item.pubkey
                pubkey = item.pubkey
            } else if (item is ConversationRoomItemDto) {
                userAvatar = item.userAvatar
                userName = item.userName
                chatType = item.chatType
                isSticky = item.isSticky
                id = item.id
                pubkey = item.pubkey
                burnAt = item.burnAt
            }
        }
        selectRooms?.let { list ->
            roomItem.isSelect = list.any { it.id == roomItem.id }
        }
        return roomItem
    }

    private fun initBlocks(fragment: ContactListFragment) {
        MossDBObservable.addObservable(
            fragment,
            ContactRelationshipRepo.instance,
            object : ContactRelationshipOperateCallback {

                override fun onCreate(data: ContactRelationship) {

                }

                override fun onUpdate(data: ContactRelationship) {
                    updateBlocks()
                }


                override fun onDelete(data: ContactRelationship) {

                }
            })
        updateBlocks()
    }

    private fun updateBlocks() {
        val head = HeaderItem(
            HeaderItem.SEARCH,
            R.string.contacts_tab_name,
            io.mosavi.android.resource.R.drawable.ic_avatar_default,
            0
        )
        viewModelScope.launch(Dispatchers.IO) {
            ContactRelationshipRepo.instance.queryAllBlocks(UserManager.getCurrentUserProfile()?.pubkey)
                .catchDBException {
                    _uiSharedState.emit(UiState.Error(UiError(it.code, it.message)))
                }.collect { cs ->
                    val nls = mutableListOf<Map<String, String>>()
                    cs.forEach { c ->
                        val map = mutableMapOf<String, String>()
                        c.pubkey?.let { p -> map[p] = c.getShowName() }
                        nls.add(map)
                    }
                    if (cs.isEmpty()) {
                        val data = mutableListOf<Any>()
                        data.add(head)
                        data.add(EmptyItem(R.string.empty_list_blocklist))
                        _uiSharedState.emit(UiState.Success(data))
                    } else {
                        if (cs.none { it.nameLatin.isNullOrEmpty() }) {
                            emitContacts(cs, listOf(head))
                        } else {
                            ContactRepository.contactOrder(
                                Language.getCurrentLanguage().value, ContactOrder(nls)
                            ).catchApiHttpException { e ->
                                L.e(e)
                                emitContacts(cs, listOf(head))
                            }.collect { result ->
                                cs.filter { it.nameLatin.isNullOrEmpty() }.forEach { i ->
                                    result.contacts?.forEach { j ->
                                        if (j.keys.contains(i.pubkey)) {
                                            i.nameLatin = j[i.pubkey]
                                        }
                                    }
                                }
                                emitContacts(cs, listOf(head))
                            }
                        }
                    }
                }
        }
    }

    private fun updateRoomUsers(
        groupId: String?,
        isMention: Boolean = false,
        selectPubkeys: Array<String>? = null,
        isMultiSelect: Boolean = true,
        action: String? = null
    ) {
        val head = HeaderItem(
            HeaderItem.SEARCH,
            R.string.contacts_tab_name,
            io.mosavi.android.resource.R.drawable.ic_avatar_default,
            0
        )
        viewModelScope.launch(Dispatchers.IO) {
            var mentionAll = true
            val mpk = UserManager.getCurrentUserProfile()?.pubkey
            val owner = GroupMemberRepo.instance.queryGroupOwner(groupId)?.pubkey
            if (GroupMemberRepo.instance.querySync(groupId, mpk)?.role
                == GroupMemberRole.NORMAL.value
            ) { //Only the owner and admins can @everyone
                mentionAll = false
            }
            GroupMemberRepo.instance.queryAsync(groupId).catchDBException {
                _uiSharedState.emit(UiState.Error(UiError(it.code, it.message)))
            }.collect { gms ->
                val cs = gms.filter { it.pubkey != mpk }.toMutableList()
                if (action == RouterMap.Contact.Select.SelectAction.GROUP_MINUS_MEMBER) {
                    cs.removeIf {
                        it.pubkey == owner
                    }
                    if (owner != mpk) {
                        GroupMemberRepo.instance.queryAdminsSync(groupId)?.mapNotNull { it.pubkey }
                            ?.toSet()?.let { ads ->
                                cs.removeIf {
                                    ads.contains(it.pubkey)
                                }
                            }
                    }
                }
                val res = cs.map {
                    if (isMention) {
                        it.toContactItemDto()
                    } else if (isMultiSelect) {
                        it.toSelectContactItemDto(
                            selectPubkeys?.find { k -> k == it.pubkey } == null)
                    } else {
                        it.toContactItemDto()
                    }
                }
                val result = mutableListOf<Any>()
                result.add(0, head)
                if (mentionAll && isMention) {
                    val mention = HeaderItem(
                        HeaderItem.MENTION_ALL,
                        R.string.group_select_mention_all_member,
                        io.mosavi.android.resource.R.drawable.ic_contact_group,
                        0
                    )
                    result.add(1, mention)
                }
                result.addAll(res)
                _uiSharedState.emit(UiState.Success(result))
            }
        }
    }

    private fun updateSelectUser(
        selectedPubkeys: Array<String>,
        blockedPubkeys: Array<String>? = null
    ) {
        val head = HeaderItem(
            HeaderItem.SEARCH,
            R.string.contacts_tab_name,
            io.mosavi.android.resource.R.drawable.ic_avatar_default,
            0
        )
        val map = selectedPubkeys.associateBy { it }
        val blockedMap = blockedPubkeys?.associateBy { it }
        viewModelScope.launch(Dispatchers.IO) {
            ContactRepo.instance.queryAll().catchDBException {
                _uiSharedState.emit(UiState.Error(UiError(it.code, it.message)))
            }.collect { cs ->
                val mpk = UserManager.getCurrentUserProfile()?.pubkey
                val data = addContactByIndex(cs)
                data.add(0, head)
                val result = mutableListOf<Any>()
                data.forEach {
                    if (it is ContactItemDto) {
                        val s = SelectContactItem(false, 0).apply {
                            name = it.name
                            displayName = it.displayName
                            alias = it.alias
                            picture = it.picture
                            pubkey = it.pubkey
                            type = it.type
                            nameLatin = it.nameLatin
                        }
                        s.isEnable = map[s.pubkey] == null
                        if (!s.isEnable) {
                            s.isSelect = true
                            s.time = System.currentTimeMillis()
                        }
                        if (blockedMap?.containsKey(s.pubkey) == true) {
                            s.isSelect = false
                            s.isEnable = false
                        }
                        if (mpk == it.pubkey) {
                            s.isEnable = false
                            s.isSelect = true
                        }
                        result.add(s)
                    } else {
                        result.add(it)
                    }
                }
                _uiSharedState.emit(UiState.Success(result))
            }
        }
    }

    fun load(selectAction: String? = null) {
        val headers = mutableListOf<HeaderItem>()
        val search = HeaderItem(
            HeaderItem.SEARCH,
            R.string.contacts_tab_name,
            io.mosavi.android.resource.R.drawable.ic_avatar_default,
            0
        )
        headers.add(search)
        if (type == RouterMap.Contact.Select.Type.NORMAL) {
            val friend = HeaderItem(
                HeaderItem.FRIEND,
                R.string.new_friends_title,
                io.mosavi.android.resource.R.drawable.ic_contact_apply_friend,
                UncheckApplyCountManager.getCount()
            )
            val group = HeaderItem(
                HeaderItem.GROUP,
                R.string.contacts_group_chats_title,
                io.mosavi.android.resource.R.drawable.ic_contact_group,
                groupOwnerTransferCount
            )
            val channel = HeaderItem(
                HeaderItem.CHANNEL,
                R.string.channel_terms_channels_titlecase_plural,
                io.mosavi.android.resource.R.drawable.ic_contact_channel,
                channelNotificationCount
            )
            headers.add(friend)
            headers.add(group)
            headers.add(channel)
        }

        viewModelScope.launch(Dispatchers.IO) {
            ContactRepo.instance.queryAll().catchDBException {
                _uiSharedState.emit(UiState.Error(UiError(it.code, it.message)))
            }.collect { cs ->
                val all = cs.toMutableList()
                all.filterNot { excludePubkey == it.pubkey }
                if (ignoreTeam(selectAction)) {
                    all.addAll(queryServerMetadataList())
                }
                emitContacts(all, headers)
            }
        }
    }

    private fun queryServerMetadataList(): List<ContactItemDto> {
        val lang = Language.getExportLanguage()
        val sms = ServerMetadataRepo.instance.queryTeamAllSync(lang)
        val allMutable = mutableListOf<ContactItemDto>()
        sms?.forEach { i ->
            val displayName =
                if (i.nameColor.isNullOrEmpty()) i.name ?: ""
                else "<font color='${i.nameColor}'>${i.name}</font>"
            val c = ContactItemDto()
            c.pubkey = i.id
            c.name = i.name
            c.displayName = displayName
            c.picture = i.avatarUrl
            c.nameLatin = i.nameLatin
            c.type = ConversationRoomType.TEAM.value.toString()
            allMutable.add(c)
        }
        return allMutable
    }

    private suspend fun emitContacts(
        it: List<ContactItemDto>,
        headers: List<HeaderItem>,
    ) {
        val data = addContactByIndex(it)
        data.addAll(0, headers)
        data.add(Divider(Divider.DIVIDER))
        data.add(Footer("${it.size} ${getStr(R.string.contacts_counts_friends)}"))
        _uiSharedState.emit(UiState.Success(data))
    }

    private fun addContactByIndex(cs: List<ContactItemDto>): MutableList<Any> {
        val data = mutableListOf<Any>()

        // Sort first (items with an empty name_latin go last and are grouped once transliteration is backfilled)
        val sortedContacts = cs.sortedWith(compareBy(nullsLast()) { it.nameLatin })

        // Add indexes and contacts
        sortedContacts.forEachIndexed { index, contact ->
            val currentLetter = contact.getLetter()?.uppercase()
            val previousLetter = sortedContacts.getOrNull(index - 1)?.getLetter()?.uppercase()

            if (index == 0 || currentLetter != previousLetter) {
                currentLetter?.let { data.add(IndexHover(it)) }
            }

            data.add(contact)
        }

        // Move indexes and contacts starting with "#" to the end
        val marks = data.filter {
            (it is IndexHover && it.index.startsWith("#")) || (it is ContactItemDto && it.nameLatin?.startsWith(
                "#"
            ) == true)
        }
        data.removeAll(marks)
        data.addAll(marks)

        // Add separators
        val result = mutableListOf<Any>()
        data.forEachIndexed { index, item ->
            result.add(item)
            if (item is ContactItemDto && index < data.size - 1) {
                val nextItem = data[index + 1]
                val dividerType =
                    if (nextItem is ContactItemDto) Divider.DIVIDER_CONTACT else Divider.DIVIDER
                result.add(Divider(dividerType))
            }
        }
        L.d(result.toJson())
        return result
    }

    private fun onContactChange(fragment: ContactListFragment, delayTime: Long = 200L) {
        MossDBObservable.addObservable(
            fragment,
            UserMetadataRepo.instance,
            object : UserMetadataOperateCallback {

                override fun onContactShowNameChanged(data: ContactItemDto) {
                    updateShowNameAndOrder(delayTime, fragment.selectAction)
                }

                override fun onCreate(data: UserMetadata) {

                }

                override fun onUpdate(data: UserMetadata) {
                    viewModelScope.launch {
                        _uiDiffSharedState.emit(UiState.Success(data))
                    }
                }

                override fun onDelete(data: UserMetadata) {

                }
            })
        MossDBObservable.addObservable(
            fragment,
            ContactRepo.instance,
            object : ContactOperateCallback {
                override fun onCreate(data: Contact) {
                    updateShowNameAndOrder(delayTime, fragment.selectAction)
                }

                override fun onUpdate(data: Contact) {
                    updateShowNameAndOrder(delayTime, fragment.selectAction)
                }

                override fun onDelete(data: Contact) {
                    load(fragment.selectAction)
                }
            })
        MossDBObservable.addObservable(
            fragment,
            ContactRelationshipRepo.instance,
            object : ContactRelationshipOperateCallback {
                override fun onCreate(data: ContactRelationship) {

                }

                override fun onUpdate(data: ContactRelationship) {
                    if (data.sourceKey == UserManager.getCurrentUserProfile()?.pubkey) {
                        updateShowNameAndOrder(300, fragment.selectAction)
                    }
                }

                override fun onDelete(data: ContactRelationship) {
                }

            })
        MossDBObservable.addObservable(
            fragment,
            ServerMetadataRepo.instance,
            object : ServerMetadataOperateCallback {
                override fun onCreate(data: ServerMetadata) {
                    updateShowNameAndOrder(300, fragment.selectAction)
                }

                override fun onUpdate(data: ServerMetadata) {

                }

                override fun onDelete(data: ServerMetadata) {

                }
            })
    }

    private var debounceJob: Job? = null

    private fun updateShowNameAndOrder(delayTime: Long = 0, selectAction: String? = null) {
        debounceJob?.cancel()
        debounceJob = viewModelScope.launch(Dispatchers.IO) {
            if (delayTime != 0L) {
                delay(delayTime)
            }
            ContactRepo.instance.queryAll().catchDBException {
                _uiSharedState.emit(UiState.Error(UiError(it.code, it.message)))
            }.collect {
                L.d(it.toJson())
                val nls = mutableListOf<Map<String, String>>()
                it.forEach { c ->
                    val map = mutableMapOf<String, String>()
                    c.pubkey?.let { p -> map[p] = c.getShowName() }
                    nls.add(map)
                }
                if (ignoreTeam(selectAction)) {
                    ServerMetadataRepo.instance.queryTeamAllSync(Language.getExportLanguage())
                        ?.forEach { i ->
                            val map = mutableMapOf<String, String>()
                            i.id?.let { id ->
                                i.name?.let { name ->
                                    map[id] = name
                                }
                            }
                            nls.add(map)
                        }
                }
                ContactRepository.contactOrder(
                    Language.getCurrentLanguage().value, ContactOrder(nls)
                ).catchApiHttpException { e ->
                    L.e(e)
                    load(selectAction)
                }.collect { result ->
                    result.contacts?.let { cs ->
                        ContactRepo.instance.updateAllNameLatin(cs) {
                            if (ignoreTeam(selectAction)) {
                                ServerMetadataRepo.instance.updateAllNameLatin(cs)
                            }
                            load(selectAction)
                        }
                    }
                }
            }
        }
    }

}

private fun ignoreTeam(selectAction: String?): Boolean =
    (selectAction != RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_SHARE
            && selectAction != RouterMap.Contact.Select.SelectAction.CONTACT_CARD_SHARE)