package io.mosavi.android.contact.select.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.Divider
import io.mosavi.android.base.model.EmptyItem
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.ChannelMarkDto
import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.dto.GroupContactItemDto
import io.mosavi.android.sdk.model.dto.GroupMetadataDto
import io.mosavi.android.sdk.model.dto.SelectContactItem
import io.mosavi.android.sdk.model.dto.SelectConversationRoomItem
import io.mosavi.android.sdk.model.schema.ChannelMemberRole
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.search.SearchContactRepo
import io.mosavi.android.sdk.repo.search.SearchConversationRepo
import io.mosavi.android.search.R
import io.mosavi.android.search.model.SearchItem
import io.mosavi.android.search.model.TitleItem
import io.mosavi.android.search.util.SearchFilterUtils.isNotMe
import io.mosavi.android.search.util.SearchFilterUtils.isOtherMember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class SelectContactSearchVM : BaseVM<List<Any>>() {

    private var job: Job? = null

    fun load() {
        viewModelScope.launch(Dispatchers.IO) {
            SearchConversationRepo.instance.deleteDuplicateIdData()
        }
    }

    fun search(
        groupId: String?,
        content: String,
        map: Map<String?, SelectContactItem>?,
        mapKey: Map<String, String>,
        action: String?,
    ) {
        job?.cancel()
        val result = mutableListOf<Any>()
        viewModelScope.launch(Dispatchers.IO) {
            job = viewModelScope.launch(Dispatchers.IO) {
                if (groupId.isNullOrEmpty()) {
                    val contacts = SearchContactRepo.instance.search(content, false, null)
                    if (!contacts.isNullOrEmpty()) {
                        contacts.forEach {
                            result.add(Divider(Divider.DIVIDER))
                            val s = convertSelectContactItem(it, map, mapKey)
                            result.add(s)
                        }
                    } else {
                        EncodingUtils.npubToHex(content)?.let { pk ->
                            ContactRepo.instance.querySync(pk)?.let {
                                if (it.pubkey.isNullOrEmpty()) {
                                    val item = SearchItem(EncodingUtils.hexToNpub(pk))
                                    result.add(item)
                                } else {
                                    val s = convertSelectContactItem(it, map, mapKey)
                                    result.add(s)
                                }
                            }
                        }
                    }
                } else {
                    val me = UserManager.getCurrentUserProfile()?.pubkey ?: ""
                    val contacts = SearchContactRepo.instance.searchGroup(
                        me,
                        groupId,
                        content,
                        null
                    )
                    if (!contacts.isNullOrEmpty()) {
                        contacts.forEach {
                            result.add(Divider(Divider.DIVIDER))
                            val s = convertSelectContactItem(it, map, mapKey)
                            result.add(s)
                        }
                    } else {
                        EncodingUtils.npubToHex(content)?.let { pk ->
                            ContactRepo.instance.querySync(pk)?.let {
                                if (it.pubkey.isNullOrEmpty()) {
                                    val item = SearchItem(EncodingUtils.hexToNpub(pk))
                                    result.add(item)
                                } else {
                                    val s = convertSelectContactItem(it, map, mapKey)
                                    result.add(s)
                                }
                            }
                        } ?: kotlin.run {
                            result.add(EmptyItem(R.string.search_no_result))
                        }
                    }
                }
            }
            job?.join()
            _uiSharedState.emit(UiState.Success(result))
        }
    }

    /**
     * Search dedicated to CHANNEL_ADD_MEMBER: the same local contact search as [search] (empty groupId),
     * but additionally distinguishes "blocked" members - items matching [blockedKey] are rendered disabled and **unchecked**,
     * matching how the list page handles it in ContactListVM.updateSelectUser.
     */
    fun searchChannelAddMember(
        content: String,
        map: Map<String?, SelectContactItem>?,
        mapKey: Map<String, String>,
        blockedKey: Map<String, String>,
    ) {
        job?.cancel()
        val result = mutableListOf<Any>()
        viewModelScope.launch(Dispatchers.IO) {
            job = viewModelScope.launch(Dispatchers.IO) {
                val contacts = SearchContactRepo.instance.search(content, false, null)
                if (!contacts.isNullOrEmpty()) {
                    contacts.forEach {
                        result.add(Divider(Divider.DIVIDER))
                        result.add(convertChannelAddMemberItem(it, map, mapKey, blockedKey))
                    }
                } else {
                    EncodingUtils.npubToHex(content)?.let { pk ->
                        ContactRepo.instance.querySync(pk)?.let {
                            if (it.pubkey.isNullOrEmpty()) {
                                result.add(SearchItem(EncodingUtils.hexToNpub(pk)))
                            } else {
                                result.add(convertChannelAddMemberItem(it, map, mapKey, blockedKey))
                            }
                        }
                    }
                }
            }
            job?.join()
            _uiSharedState.emit(UiState.Success(result))
        }
    }

    /**
     * Adds "blocked" handling on top of [convertSelectContactItem]: items matching [blockedKey] are disabled and unchecked.
     */
    private fun convertChannelAddMemberItem(
        it: ContactItemDto,
        map: Map<String?, SelectContactItem>?,
        mapKey: Map<String, String>,
        blockedKey: Map<String, String>,
    ): SelectContactItem {
        val s = convertSelectContactItem(it, map, mapKey)
        if (blockedKey.containsKey(s.pubkey)) {
            s.isSelect = false
            s.isEnable = false
        }
        return s
    }


    fun searchGroupMember(
        groupId: String?, content: String,
        map: Map<String?, SelectContactItem>?,
        mapKey: Map<String, String>,
        action: String?
    ) {
        job?.cancel()
        val result = mutableListOf<Any>()
        viewModelScope.launch(Dispatchers.IO) {
            job = viewModelScope.launch(Dispatchers.IO) {
                val contacts = SearchContactRepo.instance.searchGroupMember(groupId ?: "", content)
                val me = UserManager.getCurrentUserProfile()?.pubkey ?: ""
                val owner = GroupMemberRepo.instance.queryGroupOwner(groupId)?.pubkey
                val admins = if (owner == me) {
                    emptyList()
                } else {
                    GroupMemberRepo.instance.queryAdminsSync(groupId)?.mapNotNull { it.pubkey }
                }
                if (contacts?.isNotEmpty() == true) {
                    contacts.forEach {
                        if (isOtherMember(action, it.pubkey, owner, admins)
                            && isNotMe(action, it.pubkey, me)
                        ) {
                            result.add(Divider(Divider.DIVIDER))
                            val contactItemDto = it.toSelectContactItemDto()
                            contactItemDto.isSelect = map?.get(contactItemDto.pubkey) != null
                            contactItemDto.isEnable = mapKey[contactItemDto.pubkey] == null
                            if (!contactItemDto.isEnable) {
                                contactItemDto.isSelect = true
                                contactItemDto.time = System.currentTimeMillis()
                            }
                            result.add(contactItemDto)
                        }
                    }
                } else {
                    EncodingUtils.npubToHex(content)?.let { pk ->
                        GroupMemberRepo.instance.queryMember(groupId, pk)?.let {
                            if (!it.pubkey.isNullOrEmpty()) {
                                if (isOtherMember(action, it.pubkey, owner, admins)
                                    && isNotMe(action, it.pubkey, me)
                                ) {
                                    val contactItemDto = it.toSelectContactItemDto()
                                    contactItemDto.isSelect =
                                        map?.get(contactItemDto.pubkey) != null
                                    contactItemDto.isEnable = mapKey[contactItemDto.pubkey] == null
                                    if (!contactItemDto.isEnable) {
                                        contactItemDto.isSelect = true
                                        contactItemDto.time = System.currentTimeMillis()
                                    }
                                    result.add(contactItemDto)
                                }
                            }
                        }
                    }
                }
            }
            job?.join()
            if (result.isEmpty()) {
                result.add(EmptyItem(R.string.search_no_result))
            }
            _uiSharedState.emit(UiState.Success(result))
        }
    }

    fun searchShareRoom(//Search rooms to share to
        selectRooms: List<SelectConversationRoomItem>?,
        content: String,
        isBlock: Boolean = false
    ) {
        val contactResult = mutableListOf<Any>()
        val groupContactResult = mutableListOf<Any>()
        val channelResult = mutableListOf<Any>()
        val result = mutableListOf<Any>()
        if (content.isEmpty()) {
            viewModelScope.launch(Dispatchers.Main) {
                _uiSharedState.emit(UiState.Success(result))
            }
            return
        }
        viewModelScope.launch {
            EncodingUtils.npubToHex(content)?.let {
                ContactRepo.instance.querySync(it)?.let { contact ->
                    if (!contact.pubkey.isNullOrEmpty()) {
                        contactResult.add(convertSelectRoomItem(contact, selectRooms))
                    }
                }
            }
        }
        viewModelScope.launch {
            job?.cancel()
            job = viewModelScope.launch(Dispatchers.IO) {
                val contactsJob = launch(Dispatchers.IO) {
                    val contacts = SearchContactRepo.instance.search(content, isBlock, null)
                    if (!contacts.isNullOrEmpty()) {
                        contactResult.add(TitleItem(R.string.search_section_name_contacts))
                        contacts.forEach {
                            contactResult.add(Divider(Divider.DIVIDER))
                            contactResult.add(convertSelectRoomItem(it, selectRooms))
                        }
                    }
                }
                val groupJob = launch(Dispatchers.IO) {
                    val groups = SearchContactRepo.instance.searchGroupFilterInvalid(
                        UserManager.getCurrentUserProfile()?.pubkey ?: "",
                        null, content, null
                    )
                    if (!groups.isNullOrEmpty()) {
                        groupContactResult.add(Divider(Divider.DIVIDER_CONTACT))
                        groupContactResult.add(TitleItem(R.string.search_section_name_group_chat))
                        groups.forEach {
                            groupContactResult.add(Divider(Divider.DIVIDER))
                            groupContactResult.add(convertSelectRoomItem(it, selectRooms))
                        }
                    }
                }
                // Channels: same scope as "recent conversations" - search all joined channels (isSaved=false), with invisible/muted/member-count indicators
                val channelJob = launch(Dispatchers.IO) {
                    val channels = SearchContactRepo.instance.searchChannel(content, null, false)
                    if (!channels.isNullOrEmpty()) {
                        channelResult.add(Divider(Divider.DIVIDER_CONTACT))
                        channelResult.add(
                            TitleItem(io.mosavi.android.contact.R.string.channel_terms_channels_titlecase_plural)
                        )
                        buildChannelRoomItems(channels, selectRooms).forEach {
                            channelResult.add(Divider(Divider.DIVIDER))
                            channelResult.add(it)
                        }
                    }
                }
                contactsJob.join()
                groupJob.join()
                channelJob.join()
            }
            job?.join()
            if (contactResult.isNotEmpty()) {
                result.addAll(contactResult)
            }
            if (groupContactResult.isNotEmpty()) {
                result.addAll(groupContactResult)
            }
            if (channelResult.isNotEmpty()) {
                result.addAll(channelResult)
            }
            if (result.isEmpty()) {
                result.add(EmptyItem(R.string.search_no_result))
            }
            viewModelScope.launch(Dispatchers.Main) {
                _uiSharedState.emit(UiState.Success(result))
            }
        }
    }

    fun searchShareContact(//Search contacts to share to
        selectRooms: List<SelectConversationRoomItem>?,
        content: String,
        isBlock: Boolean = false
    ) {
        val contactResult = mutableListOf<Any>()
        val result = mutableListOf<Any>()
        if (content.isEmpty()) {
            viewModelScope.launch(Dispatchers.Main) {
                _uiSharedState.emit(UiState.Success(result))
            }
            return
        }
        viewModelScope.launch {
            EncodingUtils.npubToHex(content)?.let {
                ContactRepo.instance.querySync(it)?.let { contact ->
                    if (!contact.pubkey.isNullOrEmpty()) {
                        contactResult.add(convertSelectRoomItem(contact, selectRooms))
                    }
                }
            }
        }
        viewModelScope.launch {
            job?.cancel()
            job = viewModelScope.launch(Dispatchers.IO) {
                val contactsJob = launch(Dispatchers.IO) {
                    val contacts = SearchContactRepo.instance.search(content, isBlock, null)
                    if (!contacts.isNullOrEmpty()) {
                        contactResult.add(TitleItem(R.string.search_section_name_contacts))
                        contacts.forEach {
                            contactResult.add(Divider(Divider.DIVIDER))
                            contactResult.add(convertSelectRoomItem(it, selectRooms))
                        }
                    }
                }
                contactsJob.join()
            }
            job?.join()
            if (contactResult.isNotEmpty()) {
                result.addAll(contactResult)
            }
            if (result.isEmpty()) {
                result.add(EmptyItem(R.string.search_no_result))
            }
            viewModelScope.launch(Dispatchers.Main) {
                _uiSharedState.emit(UiState.Success(result))
            }
        }
    }

    fun searchShareGroup( //Search groups to share to
        selectRooms: List<SelectConversationRoomItem>?,
        content: String
    ) {
        val groupResult = mutableListOf<Any>()
        val result = mutableListOf<Any>()
        if (content.isEmpty()) {
            viewModelScope.launch(Dispatchers.Main) {
                _uiSharedState.emit(UiState.Success(result))
            }
            return
        }
        viewModelScope.launch {
            EncodingUtils.npubToHex(content)?.let {
                ContactRepo.instance.querySync(it)?.let { contact ->
                    if (!contact.pubkey.isNullOrEmpty()) {
                        groupResult.add(convertSelectRoomItem(contact, selectRooms))
                    }
                }
            }
        }
        viewModelScope.launch {
            job?.cancel()
            job = viewModelScope.launch(Dispatchers.IO) {
                val contactsJob = launch(Dispatchers.IO) {
                    val contacts = SearchContactRepo.instance.searchSavedGroupFilterInvalid(
                        content,
                        UserManager.getCurrentUserProfile()?.pubkey
                    )
                    if (!contacts.isNullOrEmpty()) {
                        contacts.forEach {
                            groupResult.add(Divider(Divider.DIVIDER))
                            groupResult.add(convertSelectRoomItem(it, selectRooms))
                        }
                    }
                }
                contactsJob.join()
            }
            job?.join()
            if (groupResult.isNotEmpty()) {
                result.addAll(groupResult)
            }
            if (result.isEmpty()) {
                result.add(EmptyItem(R.string.search_no_result))
            }
            viewModelScope.launch(Dispatchers.Main) {
                _uiSharedState.emit(UiState.Success(result))
            }
        }
    }

    /**
     * Search dedicated to SHARE_CHANNEL_ROOM (select from channels in Contacts): only searches channels "saved to Contacts" (isSaved=true),
     * with the same invisible/mute-all/member-count indicators as the list. Local DB only, no API call.
     */
    fun searchShareSavedChannel(
        selectRooms: List<SelectConversationRoomItem>?,
        content: String,
    ) {
        val result = mutableListOf<Any>()
        if (content.isEmpty()) {
            viewModelScope.launch(Dispatchers.Main) {
                _uiSharedState.emit(UiState.Success(result))
            }
            return
        }
        viewModelScope.launch {
            job?.cancel()
            job = viewModelScope.launch(Dispatchers.IO) {
                val channels = SearchContactRepo.instance.searchChannel(content, null, true)
                if (!channels.isNullOrEmpty()) {
                    buildChannelRoomItems(channels, selectRooms).forEach {
                        result.add(Divider(Divider.DIVIDER))
                        result.add(it)
                    }
                }
            }
            job?.join()
            if (result.isEmpty()) {
                result.add(EmptyItem(R.string.search_no_result))
            }
            viewModelScope.launch(Dispatchers.Main) {
                _uiSharedState.emit(UiState.Success(result))
            }
        }
    }

    /**
     * Channel hit list -> share conversation rows, adding the same indicators as "recent conversations":
     * invisible [SelectConversationRoomItem.channelHidden] / mute all [SelectConversationRoomItem.channelMuted] /
     * member count (from [ChannelMetadataRepo.queryChannelMarkByIds], same source as the list's enrichRoomItems).
     * Invisible or muted channels are automatically grayed out and unselectable via [SelectConversationRoomItem.selectable].
     */
    private fun buildChannelRoomItems(
        channels: List<ChannelMetadata>,
        selectRooms: List<SelectConversationRoomItem>?,
    ): List<SelectConversationRoomItem> {
        val mpk = UserManager.getCurrentUserProfile()?.pubkey.orEmpty()
        val marks = ChannelMetadataRepo.instance
            .queryChannelMarkByIds(mpk, channels.mapNotNull { it.id })
            ?.associateBy { it.id }
            .orEmpty()
        return channels.map { ch ->
            SelectConversationRoomItem(false).apply {
                chatType = ConversationRoomType.CHANNEL.value
                id = ch.id
                userAvatar = ch.picture
                // searchChannel: name is the highlighted display name (empty string if no hit), remark is the unhighlighted fallback name
                userName = ch.name.ifEmpty { ch.remark.orEmpty() }
                marks[ch.id]?.let { mark ->
                    channelHidden = mark.memberHidden
                    channelMuted = mark.allMuted
                    channelManageable = ChannelMemberRole.convert(mark.memberRole).isManager
                    if (mark.memberCount > 0) {
                        userName = "${userName.orEmpty()}(${mark.memberCount})"
                    }
                }
                isSelect = selectRooms?.any { it.id == ch.id } == true
            }
        }
    }

    private fun convertSelectRoomItem(
        item: Any,
        selectRooms: List<SelectConversationRoomItem>?,
    ): SelectConversationRoomItem {
        val roomItem = SelectConversationRoomItem(false).apply {
            if (item is GroupMetadataDto) {
                userName = item.name
                userAvatar = item.picture
                chatType = ConversationRoomType.PRIVATE_GROUP.value
                id = item.id
                val count = GroupMemberRepo.instance.queryEffectiveCount(item.id) ?: 0
                if (count > 0) {
                    userName += "(${count})"
                }
            } else if (item is GroupContactItemDto) {
                userName = item.name
                userAvatar = item.picture
                chatType = ConversationRoomType.PRIVATE_GROUP.value
                id = item.pubkey
                pubkey = item.pubkey
                displayName = item.displayName
                val count = GroupMemberRepo.instance.queryEffectiveCount(item.pubkey) ?: 0
                if (count > 0) {
                    userName += "(${count})"
                }
            } else if (item is ContactItemDto) {
                userName = item.name
                userAvatar = item.picture
                chatType = ConversationRoomType.PRIVATE.value
                id = item.pubkey
                pubkey = item.pubkey
                displayName = item.displayName
            }
        }
        selectRooms?.let { list ->
            roomItem.isSelect = list.any { it.id == roomItem.id }
        }
        return roomItem
    }

    private fun convertSelectContactItem(
        it: ContactItemDto,
        map: Map<String?, SelectContactItem>?,
        mapKey: Map<String, String>
    ): SelectContactItem {
        val s = SelectContactItem(false, 0).apply {
            name = it.name
            displayName = it.displayName
            alias = it.alias
            picture = it.picture
            pubkey = it.pubkey
            type = it.type
            nameLatin = it.nameLatin
        }
        s.isSelect = map?.get(s.pubkey) != null
        s.isEnable = mapKey[s.pubkey] == null
        if (!s.isEnable) {
            s.isSelect = true
            s.time = System.currentTimeMillis()
        }
        return s
    }

}