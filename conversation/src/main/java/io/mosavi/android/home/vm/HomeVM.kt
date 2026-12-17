package io.mosavi.android.home.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.bot.BotRepository
import io.mosavi.android.base.firebase.FirebaseManager
import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.HeaderItem
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.util.catchDBException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.home.HomeFragment
import io.mosavi.android.home.R
import io.mosavi.android.home.model.ConversationRoomItemVO
import io.mosavi.android.home.model.HomeRoom
import io.mosavi.android.home.model.RoomCallState
import io.mosavi.android.home.util.DraftManager
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.model.schema.Conversation
import io.mosavi.android.sdk.model.schema.ConversationRoom
import io.mosavi.android.sdk.model.schema.GroupApplyInfo
import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomRepo
import io.mosavi.android.sdk.repo.normal.GroupApplyInfoRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.repo.normal.callback.contactrelationship.ContactRelationshipOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.conversation.ConversationOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.conversationroom.ConversationRoomOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.group.GroupApplyInfoOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.group.GroupMetadataOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.usermetadata.UserMetadataOperateCallback
import io.mosavi.android.sdk.util.L
import io.mosavi.android.service_interface.MainPageService
import io.mosavi.android.service_interface.conversation.ActiveGroupCall
import io.mosavi.android.service_interface.conversation.ConversationCallService
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentLinkedDeque

class HomeVM : BaseVM<List<Any>>() {

    private val _uiUnreadCountState = MutableStateFlow<UiState<Int>>(UiState.Default)

    val uiUnreadCountState: StateFlow<UiState<Int>> = _uiUnreadCountState

    private val rooms = ConcurrentLinkedDeque<HomeRoom>()

    // Written by the call module's projection coroutine, read by updateConversationRoom's IO coroutine
    @Volatile
    private var groupState = listOf<ActiveGroupCall>()

    private var currentCursorRoomId: String? = null

    private val onChangeListener = object : ConversationCallService.OnChangeListener {
        override fun onCallChange(gs: List<ActiveGroupCall>) {
            groupState = gs
            updateConversationRoom()
        }
    }

    fun load(fragment: HomeFragment) {
        ConversationCallService::class.service()?.addOnChangeListener(onChangeListener)
        MossDBObservable.addObservable(
            fragment, ConversationRepo.instance, object : ConversationOperateCallback {
                override fun onExtraUpdate(data: Conversation, extra: String) {

                }

                override fun onCreate(data: Conversation) {
                    if (data.deletedAt == null) {
                        updateConversationRoom(100)
                    }
                }

                override fun onUpdate(data: Conversation) {
                    if (data.deletedAt == null) {
                        updateConversationRoom()
                    }
                }

                override fun onDelete(data: Conversation) {
                    updateConversationRoom()
                }

            })
        MossDBObservable.addObservable(
            fragment, ConversationRoomRepo.instance, object : ConversationRoomOperateCallback {

                override fun onCreate(data: ConversationRoom) {
                    updateConversationRoom()
                }

                override fun onUpdate(data: ConversationRoom) {
                    updateConversationRoom()
                }

                override fun onDelete(data: ConversationRoom) {
                }
            })
        MossDBObservable.addObservable(
            fragment,
            ContactRelationshipRepo.instance,
            object : ContactRelationshipOperateCallback {
                override fun onCreate(data: ContactRelationship) {
                }

                override fun onUpdate(data: ContactRelationship) {
                    updateConversationRoom()
                }

                override fun onDelete(data: ContactRelationship) {
                }
            })
        MossDBObservable.addObservable(
            fragment, UserMetadataRepo.instance, object : UserMetadataOperateCallback {
                override fun onContactShowNameChanged(data: ContactItemDto) {
                }

                override fun onCreate(data: UserMetadata) {
                }

                override fun onUpdate(data: UserMetadata) {
                    if (rooms.find { it.id == data.pubkey } != null) {
                        updateConversationRoom()
                    }
                }

                override fun onDelete(data: UserMetadata) {
                }
            })
        MossDBObservable.addObservable(
            fragment, GroupMetadataRepo.instance, object : GroupMetadataOperateCallback {
                override fun onCreate(data: GroupMetadata) {
                    updateConversationRoom()
                }

                override fun onUpdate(data: GroupMetadata) {
                    updateConversationRoom()
                }

                override fun onDelete(data: GroupMetadata) {
                }
            })
        MossDBObservable.addObservable(
            fragment, GroupApplyInfoRepo.instance, object : GroupApplyInfoOperateCallback {
                override fun onCreate(data: GroupApplyInfo) {
                    updateConversationRoom()
                }

                override fun onUpdate(data: GroupApplyInfo) {
                    updateConversationRoom()
                }

                override fun onDelete(data: GroupApplyInfo) {
                }
            })
        updateConversationRoom(0)
        FirebaseManager.updateFirebaseToken()
        viewModelScope.launch {
            BotRepository.getBotProfile().catchApiHttpException {
                L.e(it)
            }.collect { bot ->
                L.i("getBotProfile:${bot.nostrPubkey}")
                UserManager.getCurrentUserProfile()?.let {
                    it.setBotKey(bot.nostrPubkey)
                    UserManager.saveCurrentUser(it)
                }
            }
        }
    }

    private var debounceJob: Job? = null
    private val fetchedSenderPks = mutableSetOf<String>()

    /**
     * Updates the conversation list data
     * @param debounceTime debounce time
     */
    private fun updateConversationRoom(debounceTime: Long = 200L) {
        debounceJob?.cancel()
        debounceJob = viewModelScope.launch(Dispatchers.IO) {
            if (debounceTime > 0) {
                delay(debounceTime)
            }
            val u = UserManager.getCurrentUserProfile()
            u ?: return@launch
            resetUnreadRoomId()
            rooms.clear()
            val mpk = u.pubkey
            val pks = mutableSetOf<String>()
            ConversationRoomRepo.instance.queryConversationRoomItemDtosForHome(mpk)?.let { rs ->
                rs.forEach { i ->
                    val pk = i.pubkey
                    if (i.senderName.isNullOrEmpty() && pk != null && fetchedSenderPks.add(pk)) {
                        pks.add(pk)
                    }
                }
                val data = mutableListOf<Any>()
                data.add(
                    HeaderItem(
                        HeaderItem.SEARCH,
                        R.string.universal_search,
                        io.mosavi.android.resource.R.drawable.bg_search_hint,
                        0
                    )
                )
                var count = 0
                val draftMap =
                    DraftManager.getDraftAll().toMutableList().associateBy { it.roomId }
                val map = hashMapOf<String, Int>()
                rs.forEach { r ->
                    if (!r.isMute) {
                        count += r.count
                        r.id?.let { id ->
                            map[id] = r.count
                        }
                    }
                    val draft = draftMap[r.id]
                    if (draft?.content?.isNotEmpty() == true || draft?.quoteId?.isNotEmpty() == true) {
                        val dAt = draft.createdAt
                        if (dAt > (r.createdAt ?: 0)) {
                            r.createdAt = dAt
                        }
                    }
                    rooms.add(HomeRoom(r.id, r.count > 0))
                }
                currentCursorRoomId = rs.firstOrNull { it.count > 0 }?.id
                L.d { "count $count" }
                MainPageService::class.service(RouterMap.Tab.TAB_HOME)?.setBadge(map)
                val sorted = rs.sortedByDescending { it.createdAt }
                sorted.forEach { r ->
                    val state = groupState.find { it.groupId == r.id }
                    val rcs = when {
                        state == null -> RoomCallState.NONE
                        state.joined -> RoomCallState.ON_CALL_IN
                        else -> RoomCallState.ON_CALL
                    }
                    data.add(ConversationRoomItemVO(r, rcs))
                }
                _uiUnreadCountState.update { UiState.Success(count) }
                _uiSharedState.emit(UiState.Success(data))
                DBOperatorManager.fetchUserProfiles(pks.toList(), {

                }, {
                    updateConversationRoom()
                })
            }
        }
    }

    fun read(roomId: String) {
        ConversationRoomRepo.instance.updateReadTime(roomId, MossSDK.getTimestamp(), true)
    }

    fun unread(roomId: String) {
        viewModelScope.launch {
            ConversationRepo.instance.getLastMsg(roomId).catchDBException {
                L.e(it)
            }.collect {
                val createdAt = it?.createdAt ?: 0
                ConversationRoomRepo.instance.updateReadTime(roomId, createdAt - 1, false)
            }
        }
    }

    fun hide(roomId: String) {
        ConversationRoomRepo.instance.updateHide(roomId)
    }

    fun delete(roomId: String) {
        viewModelScope.launch {
            ConversationRepo.instance.deleteAllBySoft(roomId)
        }
    }

    fun updateRoomExtraInfo(
        roomId: String?, isHide: Boolean? = null, isDelete: Boolean? = null, isRead: Boolean? = null
    ) {
        roomId?.let {
            ConversationRoomRepo.instance.safeQuery(roomId)?.let { room ->
                isHide?.let {
                    room.isHide = isHide
                }
                isDelete?.let {
                    room.chatting = false
                    room.deletedMsgAt = MossSDK.getTimestamp()
                    if (room.type == ConversationRoomType.TEAM.value) {
                        ConversationRoomRepo.instance.updateChattingAndDeleteMsgAt(
                            room.id, room.chatting, room.deletedMsgAt ?: 0
                        )
                    }
                    ConversationRepo.instance.deleteByRoomId(room.id)
                }
                isRead?.let {
                    room.lastReadedAt = MossSDK.getTimestamp()
                }
                DBOperatorManager.updateMetadataExtraInfo(room, roomId)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        ConversationCallService::class.service()?.removeOnChangeListener(onChangeListener)
    }

    fun getCurrentUnreadRoomId(): String? {
        val currentId = currentCursorRoomId
        calNextUnreadRoomId()
        return currentId
    }

    fun calNextUnreadRoomId() {
        val currentId = currentCursorRoomId

        var foundCurrent = false
        var firstUnread: HomeRoom? = null

        for (room in rooms) {
            if (room.hasUnread && firstUnread == null) {
                firstUnread = room
            }

            // Once the current room is found, the next unread one encountered is the target
            if (foundCurrent && room.hasUnread) {
                currentCursorRoomId = room.id
                return
            }

            if (room.id == currentId) {
                foundCurrent = true
            }
        }

        // If no next unread is found, wrap around to the first unread from the top
        if (firstUnread != null) {
            currentCursorRoomId = firstUnread.id
            return
        }
    }

    fun resetUnreadRoomId() {
        currentCursorRoomId = null
    }
}