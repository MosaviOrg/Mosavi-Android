package io.mosavi.android.base.manager

import io.mosavi.android.sdk.model.req.ChatHistoryDirection
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.nostr.data.utils.Sha256Utils
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.Filter
import io.mosavi.android.sdk.repo.normal.GroupKeyRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toHexString


interface RoomMessageHistoryTask {
    val limit: Int
        get() = 100
    val user: User?
        get() = UserManager.getCurrentUserProfile()

    suspend fun execute(roomId: String, since: Long, until: Long, onFinish: () -> Unit)
}

class DirectMessageRoomHistoryTask : RoomMessageHistoryTask {

    override suspend fun execute(
        roomId: String, since: Long, until: Long, onFinish: () -> Unit
    ) {
        user?.let { u ->
            RelayFetchManager.fetch(
                listOf(
                    Filter.createSingleDirectMessageFilter(
                        u.pubkey, roomId, limit, since, until
                    ),
                    Filter.createSingleDirectMessageFilter(roomId, u.pubkey, limit, since, until),
                ), {
                    onFinish.invoke()
                }, { events ->
                    val ns = saveEvents(events, u)
                    val result = if (u.pubkey > roomId) {
                        "$roomId${u.pubkey}"
                    } else {
                        "${u.pubkey}$roomId"
                    }
                    val sha256 = Sha256Utils.digest(result.toByteArray()).toHexString()
                    val oldest = ns.lastOrNull()?.createdAt ?: since
                    RelayFetchManager.fetch(
                        listOf(
                            Filter.createRoomServerMsg(sha256, oldest, until, null),
                        ), {
                            onFinish.invoke()
                        }, { serverEvents ->
                            saveEvents(serverEvents, u)
                            onFinish.invoke()
                        })
                })
        }
    }

    private fun saveEvents(
        events: MutableList<Event>,
        u: User,
    ): List<Event> {
        val ns = events.sortedByDescending { it.createdAt }.take(limit)
        ns.forEach { ev ->
            when (ev.kind) {
                Event.Kind.DIRECT_CALL_MESSAGE -> {
                    DBOperatorManager.saveCallMessage(u, ev, true)
                }

                Event.Kind.DIRECT_MESSAGE, Event.Kind.DIRECT_BURN_MESSAGE -> {
                    DBOperatorManager.saveNostrDirectMessage(ev, u, false, true)
                }
            }
        }
        return ns
    }
}

class GroupMessageRoomHistoryTask : RoomMessageHistoryTask {

    override suspend fun execute(roomId: String, since: Long, until: Long, onFinish: () -> Unit) {
        val gks = GroupKeyRepo.instance.queryAllGroupNormalKeySync(roomId)
        if (!gks.isNullOrEmpty()) {
            val ks = gks.mapNotNull { it.pubkey }
            user?.let {
                fetchSingleRoomMessages(it, roomId, ks, since, until, limit, true, {
                    onFinish.invoke()
                })
            }
        } else {
            onFinish.invoke()
        }
    }

    /**
     * Fetches group chat history messages
     * @param isFetchRoomHistory whether this is a history fetch; true means don't notify the UI to refresh, false means notify it
     * @param onFinish completion callback; argument: when the number of fetched messages equals limit, the time of the oldest message, usable as until for the next fetch
     */
    fun fetchSingleRoomMessages(
        user: User,
        roomId: String,
        ks: List<String>,
        since: Long,
        until: Long,
        limit: Int?,
        isFetchRoomHistory: Boolean,
        onFinish: (Long?) -> Unit
    ) {
        if (ks.isNotEmpty()) {
            val msgFilter = Filter.createGiftWarpFilter(
                user.pubkey,
                listOf(
                    Event.Kind.MOSS_GROUP_MESSAGE.toString(),
                    Event.Kind.MOSS_GROUP_BURN_MESSAGE.toString(),
                ),
                since,
                until,
                listOf(roomId),
                ks,
                limit,
            )
            val serverMsgFilter = Filter.createGroupServerMsg(ks, since, until)
            RelayFetchManager.fetch(listOf(msgFilter, serverMsgFilter), {
                onFinish.invoke(null)
            }, { events ->
                var evs = events.sortedByDescending { it.createdAt }
                var time: Long? = null
                evs = if (limit != null) {
                    val new = evs.take(limit)
                    if (evs.size == limit) {
                        time = new.lastOrNull()?.createdAt
                    }
                    new
                } else {
                    evs
                }
                evs.forEach { ev ->
                    DBOperatorManager.saveCallMessage(user, ev, isFetchRoomHistory)
                    DBOperatorManager.saveGiftWarp(ev, user, false, isFetchRoomHistory)
                }
                onFinish.invoke(time)
            })
        } else {
            onFinish.invoke(null)
        }
    }

}

class ChannelMessageRoomHistoryTask : RoomMessageHistoryTask {

    override suspend fun execute(
        roomId: String,
        since: Long,
        until: Long,
        onFinish: () -> Unit
    ) {
        user?.let { u ->
            ChannelManager.loadChannelHistory(
                u,
                roomId,
                until,
                ChatHistoryDirection.BEFORE,
                limit,
                {
                    onFinish.invoke()
                },
                {
                    onFinish.invoke()
                    L.e("Failed to fetch channel history messages, roomId: $roomId, error: $it")
                })
        }
    }
}