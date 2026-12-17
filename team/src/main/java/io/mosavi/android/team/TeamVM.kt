package io.mosavi.android.team

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.util.catchDBException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.home.util.ConversationUtils
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.DBError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.ConversationItemDto
import io.mosavi.android.sdk.model.res.TeamMessage
import io.mosavi.android.sdk.model.schema.Conversation
import io.mosavi.android.sdk.model.schema.ServerMetadata
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.MessageSendState
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomRepo
import io.mosavi.android.sdk.repo.normal.ServerMetadataRepo
import io.mosavi.android.sdk.repo.normal.callback.conversation.ConversationOperateCallback
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.Language
import io.mosavi.android.team.data.TeamRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

class TeamVM : BaseVM<Triple<Int, List<Any>, Int>>() {

    companion object {
        const val REFRESH_MESSAGE = 1
        const val LOADMORE_MESSAGE = 2
        const val UPDATE_MESSAGE = 3
        const val DELETE_MESSAGE = 4
        const val CREATE_MESSAGE = 5
        const val ROOM_INFO = 7
        const val CREATE_POSITION_MESSAGE = 8
        const val LOCATED_MESSAGE = 9
        const val LOOP_MORE_MESSAGE = 10
    }

    private val _teamSharedState =
        MutableSharedFlow<UiState<ServerMetadata>>(1)

    val teamSharedState: SharedFlow<UiState<ServerMetadata>> =
        _teamSharedState

    private var recentlyMsg: ConversationItemDto? = null
    private var oldestMsg: ConversationItemDto? = null
    var deletedMsgAt: Long? = 0L
    private var networkTeamMessages: MutableList<TeamMessage>? = null
    private var currentDbMessages: List<ConversationItemDto>? = null
    private var currentSessionId: String = "" // Current sessionId
    private var currentAction: Int = 0
    private var teamProfile: ServerMetadata? = null
    fun load(fragment: TeamConversationFragment) {
        MossDBObservable.addObservable(
            fragment, ConversationRepo.instance,
            object : ConversationOperateCallback {
                override fun onExtraUpdate(data: Conversation, extra: String) {}
                override fun onDelete(data: Conversation) {
                    val ids = mutableListOf<String>()
                    data.id?.let {
                        ids.add(it)
                    }
                    data.parentId?.let {
                        ids.add(it)
                    }
                    viewModelScope.launch {
                        _uiSharedState.emit(
                            UiState.Success(Triple(DELETE_MESSAGE, ids, 1))
                        )
                    }
                }

                override fun onUpdate(data: Conversation) {}

                override fun onCreate(data: Conversation) {
                    if (data.tags == "loop_message" && data.type == MessageType.TEXT_TEAM.value) {
                        // Polling found new data; show it on the page directly
                        viewModelScope.launch {
                            ConversationRepo.instance.queryConversationTeamItemDtoByFlow(data.id)
                                .catchDBException { L.e(it) }.collect { message ->
                                    emmitResult(
                                        listOf(message).toMutableList(),
                                        LOOP_MORE_MESSAGE,
                                    )
                                    // Update the read time
                                    ConversationRoomRepo.instance.updateReadTime(
                                        currentSessionId, MossSDK.getTimestamp(), true
                                    )
                                }
                        }
                    } else {
                        dbFinish(data)
                    }
                }
            })
        viewModelScope.launch {
            teamProfile = ServerMetadataRepo.instance.queryByType(
                ConversationRoomType.TEAM.value.toString(), Language.getExportLanguage()
            )
            teamProfile?.let {
                _teamSharedState.emit(UiState.Success(it))
            }
            val room = ConversationRoomRepo.instance.safeQuery(teamProfile?.id)
            deletedMsgAt = room?.deletedMsgAt
            ConversationRoomRepo.instance.queryConversationRoomUnreadCount(
                UserManager.getCurrentUserProfile()?.pubkey, teamProfile?.id ?: ""
            ).catchDBException {
                L.d(it)
            }.collect {
                L.d("unread count: ${it.first} ${it.second}")
                _uiSharedState.emit(
                    UiState.Success(
                        Triple(
                            ROOM_INFO, listOf(it, room?.useVoice ?: false), 1
                        )
                    )
                )
            }
            loadConversations(true, REFRESH_MESSAGE, MossSDK.getTimestamp() + 1)
        }
    }

    fun loadRefresh() {
        loadConversations(false, REFRESH_MESSAGE, recentlyMsg?.createdAt ?: 0)
    }

    fun loadMore() {
        oldestMsg?.createdAt?.let {
            loadConversations(false, LOADMORE_MESSAGE, it)
        }
    }

    fun loadLocatedConversations(id: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            ConversationRepo.instance.queryConversationItemDtosByFlow(currentSessionId, id)
                .catchDBException {
                    _uiSharedState.emit(UiState.Error(DBError.DBError()))
                }.collect {
                    val res = it.toMutableList().asReversed()
                    recentlyMsg = null
                    oldestMsg = null
                    emmitResult(res, LOCATED_MESSAGE)
                }
        }
    }

    private fun loadConversations(
        isFirstLoad: Boolean = false,
        action: Int,
        msgCreatedAt: Long,
        size: Int = ConversationRepo.DEFAULT_PAGE_SIZE,
    ) {
        viewModelScope.launch {
            if (teamProfile == null) {
                _uiSharedState.emit(UiState.Error(ApiError.NetworkError()))
            } else {
                val teamMessages =
                    ConversationRepo.instance.queryTeamConversationItemDtosContainsDeleted(
                        teamProfile?.id ?: "", msgCreatedAt, size, true
                    )
                if (isFirstLoad) {
                    if (teamMessages?.isNotEmpty() == true) {
                        emmitResult(teamMessages.asReversed().toMutableList(), action)
                    }
                    requestTeamMessages(
                        teamProfile?.id ?: "", isFirstLoad, action, size, teamMessages
                    )
                } else {
                    if (teamMessages.isNullOrEmpty()) { // No data in the database; fetch from the API
                        requestTeamMessages(
                            teamProfile?.id ?: "", isFirstLoad, action, size
                        )
                    } else
                        emmitResult(teamMessages.asReversed().toMutableList(), action)
                }
            }
        }
    }

    private suspend fun requestTeamMessages(
        sessionId: String,
        isFirstLoad: Boolean,
        action: Int,
        size: Int,
        dbMessages: List<ConversationItemDto>? = null
    ) {
        currentDbMessages = dbMessages
        currentSessionId = sessionId
        currentAction = action
        val since: String?
        val order: String?
        if (isFirstLoad) {
            since = null
            order = null
        } else {
            since = oldestMsg?.id
            order = "DESC"
        }
        TeamRepository.teamMessages(
            sessionId, since, size, order
        ).catchApiHttpException {
            _uiSharedState.emit(UiState.Error(ApiError.NetworkError()))
        }.collect { result ->
            result.messages.toMutableList().let { messages ->
                if (isFirstLoad) {
                    ConversationRoomRepo.instance.updateReadTime(
                        sessionId, MossSDK.getTimestamp(), true
                    )
                }
                if (messages.isNotEmpty()) {
                    if (!dbMessages.isNullOrEmpty() && dbMessages.first().id == messages.first().seq) {
                        if (!isFirstLoad) // The latest 20 database messages are shown immediately on first entry, so don't show them again
                            emmitResult(dbMessages.asReversed().toMutableList(), action)// The local database is already up to date
                    } else {
                        val deleteTime = deletedMsgAt ?: 0
                        // If the room was deleted, only handle messages after the deletion
                        val afterDeletedMessages = if (deleteTime > 0) {
                            messages.filter { it.event.createdAt > deleteTime }
                        } else
                            messages
                        if (afterDeletedMessages.isNotEmpty()) {
                            val finalMessages = if (!dbMessages.isNullOrEmpty()) {
                                val dbIds = dbMessages.map { it.id }
                                afterDeletedMessages.filter { it.seq !in dbIds }
                            } else {
                                afterDeletedMessages
                            }
                            if (finalMessages.isNotEmpty()) {
                                networkTeamMessages = finalMessages.toMutableList()
                                for (message in finalMessages) {
                                    if (message.event.messageType == MessageType.TEXT_TEAM.value)
                                        ConversationRepo.instance.createOrUpdate(Conversation().apply {
                                            id = message.seq
                                            pubkey = result.sessionId
                                            plaintext = message.event.content
                                            createdAt = message.event.createdAt
                                            kind = Event.Kind.MOSS_SERVER_MESSAGE
                                            type = MessageType.TEXT_TEAM.value
                                            chatId = result.sessionId
                                            state = MessageSendState.SUCCESS.value
                                            insertedAt = System.currentTimeMillis()
                                        })
                                }
                            } else
                                emmitResult(mutableListOf(), action)
                        } else
                            emmitResult(mutableListOf(), action)
                    }
                } else
                    emmitResult(mutableListOf(), action)
            }
        }
    }


    private suspend fun emmitResult(
        result: MutableList<ConversationItemDto>,
        action: Int,
        dbResultSize: Int? = null,
    ) {
        val lastTimeCreatedAt = recentlyMsg?.createdAt
        val dataList = result.filter {// Filter out deleted messages
            it.deletedAt == null
        }
        dataList.lastOrNull()?.let { t ->
            recentlyMsg = if (recentlyMsg == null) {
                t
            } else {
                if ((t.createdAt ?: 0) > (recentlyMsg?.createdAt ?: 0)) t else recentlyMsg
            }
        }
        dataList.firstOrNull()?.let { t ->
            oldestMsg = if (oldestMsg == null) {
                t
            } else {
                if ((t.createdAt ?: 0) < (oldestMsg?.createdAt ?: 0)) t else oldestMsg
            }
        }
        val size: Int = dbResultSize ?: dataList.size
        ConversationUtils.convertMessage(dataList, lastTimeCreatedAt)?.let { d ->
            _uiSharedState.emit(UiState.Success(Triple(action, d, size)))
        }
    }

    private fun dbFinish(data: Conversation) {
        networkTeamMessages?.let { messages ->
            viewModelScope.launch {
                if (data.id == messages.last().seq) {// The last one has been inserted
                    // Query the latest 20 messages
                    ConversationRepo.instance.queryTeamConversationItemDtos(
                        currentSessionId,
                        messages.first().event.createdAt.plus(1),
                        ConversationRepo.DEFAULT_PAGE_SIZE,
                        true
                    )?.let { list ->
                        emmitResult(
                            list.asReversed().toMutableList(),
                            currentAction,
                            list.size
                        )
                        if (currentDbMessages?.isNotEmpty() == true) {
                            val find = messages.find { it.seq == currentDbMessages?.first()?.id }
                            if (find == null) {
                                // Not all notifications between the local records and the latest notification have been fetched yet
                                requestTeamMessages(
                                    currentSessionId,
                                    false,
                                    LOADMORE_MESSAGE,
                                    ConversationRepo.DEFAULT_PAGE_SIZE,
                                    currentDbMessages
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}