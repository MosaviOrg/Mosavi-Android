package io.mosavi.android.base.manager

import io.mosavi.android.base.bot.BotRepository
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.sdk.model.dto.TaskType
import io.mosavi.android.sdk.model.req.GroupMemberUpdateTask
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.model.res.FetchEventsRequest
import io.mosavi.android.sdk.model.schema.Conversation
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.Filter
import io.mosavi.android.sdk.nostr.model.MessageSendState
import io.mosavi.android.sdk.nostr.model.Tag
import io.mosavi.android.sdk.repo.DBHelper
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.GroupMessageExtensionRepo
import io.mosavi.android.sdk.repo.normal.TasksRepo
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.fromJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

object RepairManager {

    private var scope = CoroutineScope(Dispatchers.IO)

    fun init() {
        scope = CoroutineScope(Dispatchers.IO)
    }

    fun clear() {
        scope.cancel()
    }

    /** If not confirmed successful within this duration after sending, it's considered failed; verified with the relay when the user taps resend */
    private const val SEND_TIMEOUT_MS = 60_000L

    /** Upper bound on waiting for pre-resend verification; on timeout treat as unsent, to avoid a stuck loading state on weak networks */
    private const val RESEND_CHECK_TIMEOUT_MS = 5_000L

    /**
     * Retries messages being sent, up to 3 times at 2s intervals; if still sending 60s after sending, mark as failed
     * For one-on-one chats eventId=msgId
     * For group chats eventId=giftWrapperEventId msgId=rumorEventId
     * @param u the user to retry for
     * @param eventId the event Id to retry
     * @param msgId the message id to retry
     */
    fun retryPendingMessage(u: User, eventId: String, msgId: String) {
        retryPendingMessage(u, eventId, msgId, 0)
        scope.launch {
            delay(SEND_TIMEOUT_MS)
            ConversationRepo.instance.updateStateByFailedById(msgId)
        }
    }

    /**
     * Before resending, verifies with the relay whether the message was actually sent (OK lost or timeout misjudged); if found, marks it successful.
     * Group message rows are stored by rumorId but the relay has the giftWrapper, so query by giftWrapperId; query failures or timeouts are treated as unsent.
     * @param msgId message row id (eventId for one-on-one / channel, rumorId for group)
     * @return true if already sent successfully; the caller shouldn't resend
     */
    suspend fun isMessageSent(msgId: String): Boolean {
        val eventId = DBHelper.inQueueQuery {
            GroupMessageExtensionRepo.instance.queryAllByRumorId(listOf(msgId))
        }?.firstOrNull()?.giftWrapperId ?: msgId
        val found = withTimeoutOrNull(RESEND_CHECK_TIMEOUT_MS) {
            BotRepository.fetchEvents(FetchEventsRequest(listOf(Filter.createEventIds(listOf(eventId)))))
                .catchApiHttpException { }
                .firstOrNull()
                ?.any { it.id == eventId && it.hasValidIdAndSignature() }
        } == true
        if (found) ConversationRepo.instance.updateState(msgId, MessageSendState.SUCCESS)
        return found
    }

    private fun retryPendingMessage(u: User, eventId: String, msgId: String, count: Int) {
        if (count >= 3 || !u.isLoginSuccess) return
        scope.launch {
            delay(2000)
            ConversationRepo.instance.querySync(msgId)?.let { m ->
                if (m.state != MessageSendState.SUCCESS.value && m.deletedAt == null) {
                    RelayFetchManager.fetch(
                        listOf(Filter.createEventIds(listOf(eventId))),
                        {},
                        { events ->
                            if (events.isEmpty()) {
                                retryPendingMessage(u, eventId, msgId, count + 1)
                            } else {
                                events.forEach { ev ->
                                    if (ev.isDirectMessage()) {
                                        DBOperatorManager.saveNostrDirectMessage(ev, u)
                                    } else if (ev.isChannelMessage()) {
                                        DBOperatorManager.saveChannelMessage(
                                            u,
                                            ev,
                                            MessageSendState.SUCCESS
                                        )
                                    } else if (ev.kind == Event.Kind.GIFT_WARP) {
                                        DBOperatorManager.saveGiftWarp(ev, u)
                                    }
                                }
                            }
                        })
                }
            }
        }
    }

    /**
     * Retries data from passive group genkey upgrades; must be called at an appropriate time
     */
    fun retryGroupUpdateGenkey(me: User) {
        scope.launch {
            TasksRepo.instance.queryAll(TaskType.GROUP_GENKEY_UPGRADE)?.let { tasks ->
                tasks.forEach { i ->
                    i.params?.fromJson<GroupMemberUpdateTask>()?.let { t ->
                        GroupOperateManager.groupGenkeyUpgrade(me, t.groupId, t.req, {
                            // Specific error codes mean delete local data
                            if (it.code > 0) {
                                TasksRepo.instance.delete(i.id)
                            }
                            L.e("retryGroupUpdateGenkey retry failed ${t.groupId} ${it.code} ${it.message}")
                        }) {
                            TasksRepo.instance.delete(i.id)
                            L.i("retryGroupUpdateGenkey retry succeeded ${t.groupId}")
                        }
                    }
                }
            }
        }
    }

    /**
     * Retries fetching all unsuccessful conversation messages from the relay, updating state on success
     */
    fun retryConversationPendingMessages() {
        scope.launch {
            DBHelper.inQueueQuery { ConversationRepo.instance.queryDMConversationsByPending() }
                ?.let { repairPendingByEventId(it) { ConversationRepo.instance.updateDMStateByFailed() } }
            // A channel message row id is the relay event id, so it's re-queried the same way as one-on-one; the in-process re-check is lost when the process is killed, so this is the only cleanup
            DBHelper.inQueueQuery { ConversationRepo.instance.queryChannelConversationsByPending() }
                ?.let { repairPendingByEventId(it) { ConversationRepo.instance.updateChannelStateByFailed() } }

            DBHelper.inQueueQuery { ConversationRepo.instance.queryGroupConversationsByPending() }
                ?.mapNotNull { it.id }?.let { cs ->
                    if (cs.isNotEmpty()) {
                        DBHelper.inQueueQuery {
                            GroupMessageExtensionRepo.instance.queryAllByRumorId(cs)
                        }?.let { gmes ->
                            val eventIds = gmes.mapNotNull { it.giftWrapperId }
                            if (eventIds.isNotEmpty()) {
                                RelayFetchManager.fetch(listOf(Filter.createEventIds(eventIds)), {

                                }, { events ->
                                    events.forEach { ev ->
                                        gmes.find { it.giftWrapperId == ev.id }?.rumorId?.let { id ->
                                            ConversationRepo.instance.updateState(
                                                id, MessageSendState.SUCCESS
                                            )
                                        }
                                    }
                                    ConversationRepo.instance.updateGroupStateByFailed()
                                })
                            }
                        }
                    }
                }

            ConversationRepo.instance.updateTempConversationStatusFailed()
        }
    }

    /**
     * Verifies with the relay by message row id (i.e. relay event id): found ones are marked successful, and the rest still sending are marked failed by markRestFailed.
     * On query failure nothing is done; it's re-checked next time the main screen is entered.
     */
    private fun repairPendingByEventId(pending: List<Conversation>, markRestFailed: () -> Unit) {
        val ids = pending.mapNotNull { it.id }
        if (ids.isEmpty()) return
        RelayFetchManager.fetch(listOf(Filter.createEventIds(ids)), {}, { events ->
            events.forEach { ev ->
                ConversationRepo.instance.updateState(ev.id, MessageSendState.SUCCESS)
            }
            markRestFailed()
        })
    }

    fun fixInvalidUserMetadata() {
        UserMetadataRepo.instance.deleteInvalidUserMetadata()
    }

    fun fixIncompatibleConversation(user: User) {
        scope.launch {
            val ds = DBHelper.inQueueQuery { ConversationRepo.instance.queryDMAllByIncompatible() }
            generateIncompatibleEvent(ds).forEach { ev ->
                DBOperatorManager.saveNostrDirectMessage(ev, user, isRepair = true)
            }
            val gs =
                DBHelper.inQueueQuery { ConversationRepo.instance.queryGroupAllByIncompatible() }
            generateIncompatibleEvent(gs).forEach { ev ->
                val roomId = ev.getTagId()
                DBOperatorManager.saveGroupMessage(
                    ev, roomId, user, false,
                    isFetchRoomHistory = false, isRepair = true
                )
            }
            val cs =
                DBHelper.inQueueQuery { ConversationRepo.instance.queryChannelAllByIncompatible() }
            generateIncompatibleEvent(cs).forEach { ev ->
                DBOperatorManager.saveChannelMessage(
                    user, ev, MessageSendState.SUCCESS, isRepair = true
                )
            }
        }
    }

    private fun generateIncompatibleEvent(ds: List<Conversation>?): MutableList<Event> {
        val events = mutableListOf<Event>()
        ds?.forEach { c ->
            val tags = c.tags?.fromJson<List<Tag>>()
            if (c.kind != null && tags != null) {
                val ev = Event(
                    c.id ?: "",
                    c.pubkey ?: "",
                    c.createdAt ?: 0,
                    c.kind ?: 0,
                    tags,
                    c.content ?: "",
                    ""
                )
                events.add(ev)
            }
        }
        return events
    }

}