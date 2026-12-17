package io.mosavi.android.team.data

import io.mosavi.android.base.firebase.NotificationManager
import io.mosavi.android.base.firebase.model.NotificationData
import io.mosavi.android.base.observer.SubscribeLifecycleListener
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.dto.ConversationItemDto
import io.mosavi.android.sdk.model.schema.Conversation
import io.mosavi.android.sdk.model.schema.ConversationRoom
import io.mosavi.android.sdk.model.schema.ServerMetadata
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.MessageSendState
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomRepo
import io.mosavi.android.sdk.repo.normal.ServerMetadataRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.Language
import io.mosavi.android.sdk.util.RemoteConfigUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.Timer
import java.util.TimerTask

object TeamManager : SubscribeLifecycleListener {

    private var timer: Timer? = null

    override fun onSubscribeOpen(scope: CoroutineScope) = startLoopTeamProfile(scope)

    override fun onSubscribeClear() = stopLoopTeamProfile()

    private fun startLoopTeamProfile(appSubscribeScope: CoroutineScope) {
        if (timer == null) {
            val teamConfig = RemoteConfigUtils.getChatConfig()
            timer = Timer()
            timer?.schedule(object : TimerTask() {
                override fun run() {
                    appSubscribeScope.launch {
                        TeamRepository.teamProfile().catchApiHttpException {
                            L.e(it)
                        }.collect {
                            if (it.info.isNotEmpty()) {
                                for (teamProfile in it.info) {
                                    val smd = ServerMetadata().apply {
                                        lang = teamProfile.lang
                                        id = it.sessionId
                                        name = teamProfile.name
                                        avatarUrl = teamProfile.avatarUrl
                                        type = ConversationRoomType.TEAM.value.toString()
                                        description = teamProfile.description
                                        nameColor = teamProfile.nameColor
                                        createdAt = it.createdAt
                                        updatedAt = it.updatedAt
                                    }
                                    ServerMetadataRepo.instance.createOrUpdate(smd)
                                    if (teamProfile.lang == Language.getExportLanguage()) { // Current language
                                        val room =
                                            ConversationRoomRepo.instance.safeQuery(it.sessionId)
                                        if (room == null || it.createdAt > (room.createdAt ?: 0)) {
                                            ConversationRoomRepo.instance.createOrUpdate(
                                                ConversationRoom().apply {
                                                    id = smd.id
                                                    type = ConversationRoomType.TEAM.value
                                                    createdAt = it.createdAt
                                                    chatting = true
                                                    isMute = false
                                                    isSticky = false
                                                    isHide = false
                                                    hideAt = 0
                                                    lastReadedAt = MossSDK.getTimestamp()
                                                    isRead = true
                                                    deletedMsgAt = 0
                                                })
                                        }
                                        val teamMessages =
                                            ConversationRepo.instance.queryTeamConversationItemDtosContainsDeleted(
                                                it.sessionId,
                                                MossSDK.getTimestamp() + 1,
                                                ConversationRepo.DEFAULT_PAGE_SIZE,
                                                true
                                            )
                                        requestTeamMessages(
                                            it.sessionId, teamMessages ?: listOf(), smd
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }, 0L, teamConfig.teamMsgPollingFrequency * 60 * 1000L)// Polling interval from remote config
        }
    }

    private fun stopLoopTeamProfile() {
        timer?.cancel() // Cancel the scheduled task
        timer = null
    }

    suspend fun requestTeamMessages(
        sessionId: String,
        dbMessages: List<ConversationItemDto>,
        serverMetadata: ServerMetadata,
        size: Int = ConversationRepo.DEFAULT_PAGE_SIZE,
        since: String? = null,
        order: String? = null
    ) {
        TeamRepository.teamMessages(
            sessionId, since, size, order
        ).catchApiHttpException {
            L.e(it)
        }.collect { result ->
            val messages = result.messages
            if (messages.isNotEmpty()) {
                if (dbMessages.isNotEmpty() && dbMessages.first().id == messages.first().seq) {
                    // Local data is already up to date; no update needed
                } else {
                    val room = ConversationRoomRepo.instance.safeQuery(sessionId)
                    val deletedMsgAt = room?.deletedMsgAt ?: 0
                    val finalMessages = if (deletedMsgAt > 0) {// Filter out messages from before the team account room was deleted
                        messages.filter { it.event.createdAt > deletedMsgAt }.toMutableList()
                    } else messages
                    if (finalMessages.isNotEmpty()) {
                        if (deletedMsgAt > 0 && dbMessages.isEmpty()) { // The team account room was deleted; on new messages it needs to be shown again
                            ConversationRoomRepo.instance.updateChattingAndHide(sessionId, true)
                        }
                        for (message in finalMessages) {
                            if (message.event.messageType == MessageType.TEXT_TEAM.value) {
                                // Whether the message already exists locally
                                val isExisting =
                                    ConversationRepo.instance.queryTeamConversation(message.seq) != null
                                if (!isExisting) {// If not, send a notification and save it to the database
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
                                        tags = "loop_message"
                                    })
                                    // On new messages, unhide the hidden room
                                    ConversationRoomRepo.instance.updateHide(sessionId, false)
                                    if (room?.isMute == false) {
                                        // There are messages newer than local and the room isn't muted, so send a notification
                                        val d = NotificationData(
                                            message.event.messageType,
                                            ConversationRoomType.TEAM.value,
                                            result.sessionId,
                                            message.event.title ?: serverMetadata.name ?: "",
                                            message.event.content,
                                            message.seq,
                                            extra = null,
                                            groupName = null,
                                            mentions = null,
                                            pubkey = null,
                                            genPubkey = null,
                                        )
                                        NotificationManager.listener?.onSend(d)
                                    }
                                }
                            }
                        }
                        if (dbMessages.isNotEmpty() && messages.size == finalMessages.size) {
                            val find = messages.find { it.seq == dbMessages.first().id }
                            if (find == null) {
                                // Not all notifications between the local records and the latest notification have been fetched yet
                                requestTeamMessages(
                                    sessionId,
                                    dbMessages,
                                    serverMetadata,
                                    since = messages.last().seq,
                                    order = "DESC"
                                )
                            }
                        }
                    }
                }
            }
        }
    }

}