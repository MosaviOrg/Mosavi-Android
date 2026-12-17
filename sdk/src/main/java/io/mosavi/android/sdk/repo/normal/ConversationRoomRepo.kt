package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.DBException
import io.mosavi.android.sdk.model.dto.ConversationRoomDto
import io.mosavi.android.sdk.model.dto.ConversationRoomItemDto
import io.mosavi.android.sdk.model.dto.DBConversationRoomDto
import io.mosavi.android.sdk.model.dto.DBConversationRoomItemDto
import io.mosavi.android.sdk.model.schema.ChannelMember
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.model.schema.Contact
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.model.schema.Conversation
import io.mosavi.android.sdk.model.schema.ConversationRoom
import io.mosavi.android.sdk.model.schema.ConversationRoomMetadata
import io.mosavi.android.sdk.model.schema.DBConversationRoom
import io.mosavi.android.sdk.model.schema.GroupApplyInfo
import io.mosavi.android.sdk.model.schema.GroupMember
import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.model.schema.SearchContact
import io.mosavi.android.sdk.model.schema.ServerMetadata
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.data.Pubkey
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver
import io.mosavi.android.sdk.repo.normal.callback.conversationroom.ConversationRoomOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.conversationroom.DBConversationRoomObserver
import io.mosavi.android.sdk.repo.search.SearchContactRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.Language
import kotlinx.coroutines.flow.Flow

class ConversationRoomRepo(
    override val tableName: String,
    override val observer: DBBaseObserver<ConversationRoom, ConversationRoomOperateCallback>,
) : BaseRepo<ConversationRoom, ConversationRoomOperateCallback>() {

    companion object {
        val instance =
            ConversationRoomRepo(ConversationRoom.TABLE_NAME, DBConversationRoomObserver())
    }

    fun createOrUpdate(
        c: ConversationRoom,
        onCreated: ((ConversationRoom) -> Unit)? = null,
        onHad: ((ConversationRoom) -> Unit)? = null
    ) {
        enqueueTask {
            val data = get(c.id)
            if (data != null) {
                c.createdAt?.let { n ->
                    data.createdAt?.let { o ->
                        if (n >= o) {
                            c.useVoice = data.useVoice
                            c.unreadCount = data.unreadCount
                            if ((data.lastReadedAt ?: 0) > (c.lastReadedAt ?: 0)) {
                                c.lastReadedAt = data.lastReadedAt
                            }
                            update(c)
                        }
                    }
                }
                onHad?.invoke(data)
            } else {
                create(c)
                onCreated?.invoke(c)
            }
        }
    }

    fun createSync(id: String, c: ConversationRoom) {
        enqueueTask {
            val data = get(id)
            if (data == null) {
                create(c)
            }
        }
    }

    private fun update(c: ConversationRoom) {
        DB.getDB().updateObject(
            c, DBConversationRoom.allBindingFields(), tableName, DBConversationRoom.id.eq(c.id)
        )
        observer.onUpdate(c)
    }

    fun updateAsync(c: ConversationRoom) {
        enqueueTask {
            val data = get(c.id)
            if (data != null) {
                // Use the local time if the local last-read time is later
                if ((data.lastReadedAt ?: 0) > (c.lastReadedAt ?: 0)) {
                    c.lastReadedAt = data.lastReadedAt
                }
                c.createdAt?.let { n ->
                    data.createdAt?.let { o ->
                        if (n >= o) {
                            c.unreadCount = data.unreadCount
                            c.useVoice = data.useVoice
                            update(c)
                        }
                    }
                }
            }
        }
    }

    private fun create(c: ConversationRoom) {
        DB.getDB().insertObject(c, DBConversationRoom.allBindingFields(), tableName)
        observer.onCreate(c)
    }

    private fun get(id: String?): ConversationRoom? {
        val data = DB.getDB().getFirstObject(
            DBConversationRoom.allFields(), tableName, DBConversationRoom.id.eq(id)
        )
        return data
    }

    fun safeQuery(id: String?): ConversationRoom? {
        return safeCall { get(id) }
    }

    fun updateReadTime(
        roomId: String,
        time: Long,
        isRead: Boolean,
        needUpdateSearch: Boolean = true
    ) {
        enqueueTask {
            val room = get(roomId) ?: ConversationRoom()
            room.lastReadedAt = if (isRead) maxOf(time, room.lastReadedAt ?: 0) else time
            room.id = roomId
            room.isRead = isRead
            if (isRead) {
                room.unreadCount = 0
            } else {
                room.unreadCount = 1
            }
            DB.getDB().updateObject(
                room,
                arrayOf(
                    DBConversationRoom.lastReadedAt,
                    DBConversationRoom.isRead,
                    DBConversationRoom.unreadCount
                ),
                tableName,
                DBConversationRoom.id.eq(roomId)
            )
            if (needUpdateSearch) {
                observer.onUpdate(room)
            }
        }
    }

    fun updateUseVoice(roomId: String, used: Boolean) {
        enqueueTask {
            val room = ConversationRoom()
            room.useVoice = used
            room.id = roomId
            DB.getDB().updateObject(
                room, DBConversationRoom.useVoice, tableName, DBConversationRoom.id.eq(roomId)
            )
        }
    }

    fun updateHide(roomId: String?, isHide: Boolean = true) {
        enqueueTask {
            val room = ConversationRoom()
            room.isHide = isHide
            room.id = roomId
            room.hideAt = if (isHide) MossSDK.getTimestamp() else 0
            if (!isHide) {
                val r = get(roomId)
                if (r?.isHide == false) {
                    return@enqueueTask
                }
            }
            DB.getDB().updateObject(
                room,
                arrayOf(DBConversationRoom.isHide, DBConversationRoom.hideAt),
                tableName,
                DBConversationRoom.id.eq(roomId)
            )
            observer.onUpdate(room)
        }
    }

    fun updateChatting(
        roomId: String?,
        isChatting: Boolean,
        needObserver: Boolean = false
    ) {
        L.d { "updateChatting roomId=$roomId isChatting=$isChatting needObserver=$needObserver" }
        enqueueTask {
            val room = ConversationRoom()
            if (isChatting) {
                room.isHide = false
                room.hideAt = 0
            } else {
                room.isHide = true
                room.hideAt = MossSDK.getTimestamp()
            }
            room.chatting = isChatting
            room.id = roomId
            DB.getDB().updateObject(
                room,
                arrayOf(
                    DBConversationRoom.chatting,
                    DBConversationRoom.isHide,
                    DBConversationRoom.hideAt
                ),
                tableName,
                DBConversationRoom.id.eq(roomId)
            )
            if (needObserver) {
                observer.onUpdate(room)
            }
            if (!room.chatting) {
                deleteSearch(roomId)
            }
        }
    }

    private fun deleteSearch(groupId: String?) {
        SearchContactRepo.instance.delete(SearchContact.TYPE_GROUP, groupId, groupId)
        SearchContactRepo.instance.delete(SearchContact.TYPE_CHANNEL, groupId)
    }

    fun updateChattingAndHide(roomId: String?, isChatting: Boolean) {
        L.d { "updateChattingAndHide roomId=$roomId isChatting=$isChatting" }
        updateChatting(roomId, isChatting)
    }

    fun updateChattingAndDeleteMsgAt(roomId: String?, isChatting: Boolean, deletedMsgAt: Long) {
        L.d { "updateChattingAndDeleteMsgAt roomId=$roomId isChatting=$isChatting deletedMsgAt=$deletedMsgAt" }
        enqueueTask {
            val room = ConversationRoom()
            room.chatting = isChatting
            room.deletedMsgAt = deletedMsgAt
            room.id = roomId
            DB.getDB().updateObject(
                room,
                arrayOf(DBConversationRoom.chatting, DBConversationRoom.deletedMsgAt),
                tableName,
                DBConversationRoom.id.eq(roomId)
            )
            if (!room.chatting) {
                deleteSearch(roomId)
            }
        }
    }

    fun queryConversationRoomItemDtosForHome(myPubkey: Pubkey?): List<ConversationRoomItemDto>? {
        return safeCall {
            getAllObjects(
                lastedMessageCte()
                        + "message_count AS (SELECT m.chat_id,m.pubkey,COUNT(*) AS msg_count FROM ${Conversation.TABLE_NAME} AS m JOIN ${ConversationRoom.TABLE_NAME} c ON m.chat_id = c.id WHERE m.created_at > c.last_readed_at AND m.deleted_at IS NULL AND m.pubkey != '${myPubkey}' AND m.type != ${MessageType.GREETING_HINT.value} AND m.type != ${MessageType.RECALL.value} AND m.type != ${MessageType.GROUP_CALL.value} GROUP BY m.chat_id, m.pubkey) "
                        + "SELECT cr.is_mute,cr.is_hide,cr.is_sticky,CASE WHEN cr.type = ${ConversationRoomType.CHANNEL.value} THEN MAX(COALESCE(SUM(mc.msg_count), 0), COALESCE(cr.unread_count, 0)) WHEN mc.msg_count IS NULL THEN CASE WHEN cr.is_read = 0 THEN 1 ELSE 0 END ELSE SUM(mc.msg_count) END AS count,(gai.latest_apply_at > cr.last_readed_at AND gai.pending_count > 0) AS is_request,CASE WHEN gm.id IS NOT NULL THEN gm.mention_time > cr.last_readed_at WHEN chm.id IS NOT NULL THEN chm.mention_time > cr.last_readed_at ELSE 0 END AS is_mention,CASE WHEN gm.id IS NOT NULL THEN ((CASE WHEN json_valid(gm.notice) = 1 THEN json_extract(gm.notice,'$.createdAt') ELSE 0 END) > gm.notice_time) WHEN chm.id IS NOT NULL THEN ((CASE WHEN json_valid(chm.notice) = 1 THEN json_extract(chm.notice,'$.createdAt') ELSE 0 END) > chm.last_read_notice_at) ELSE 0 END AS is_notice,${
                    prepareGroupShowName(
                        includeChannelMember = true
                    )
                } AS sender_name,cr.type = ${ConversationRoomType.PRIVATE_GROUP.value} AND gm.version IS NULL AS is_upgrade,cr.id,${queryHomeTimeOrder()},lm.deleted_at,CASE WHEN lm.created_at < cr.deleted_msg_at THEN '' ELSE lm.plaintext END AS plaintext,lm.parent_id,lm.type,lm.state,lm.temp_id,lm.extra,CASE WHEN cr.type = ${ConversationRoomType.PRIVATE_GROUP.value} THEN gm.picture WHEN cr.type = ${ConversationRoomType.TEAM.value} THEN sm.avatar_url WHEN cr.type = ${ConversationRoomType.CHANNEL.value} THEN chm.picture ELSE um.picture END AS user_avatar,CASE  WHEN cr.type = ${ConversationRoomType.PRIVATE_GROUP.value} AND gm.remark != '' THEN gm.remark WHEN cr.type = ${ConversationRoomType.TEAM.value} THEN CASE WHEN sm.name_color IS NOT NULL AND sm.name_color != '' THEN '<font color=\"' || sm.name_color || '\">' || sm.name || '</font>' ELSE sm.name END WHEN cr.type = ${ConversationRoomType.PRIVATE_GROUP.value} THEN gm.name WHEN cr.type = ${ConversationRoomType.CHANNEL.value} THEN CASE WHEN chm.remark IS NOT NULL AND chm.remark != '' THEN chm.remark ELSE chm.name END ELSE ${prepareShowName()} END AS user_name,lm.pubkey,lm.inserted_at,lm.is_disappearing,lm.burn_at,lm.incompatible,lm.chat_id,cr.type AS chat_type,COALESCE(gmr.role, cm.role, 0) AS role "
                        + "FROM ${ConversationRoom.TABLE_NAME} AS cr "
                        + "LEFT JOIN lasted_message AS lm ON lm.chat_id = cr.id AND (cr.deleted_msg_at IS NULL OR lm.created_at > cr.deleted_msg_at) "
                        + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = cr.id OR (um.pubkey = lm.pubkey AND lm.pubkey != '${myPubkey}') "
                        + "LEFT JOIN ${Contact.TABLE_NAME} AS c ON um.pubkey = c.pubkey "
                        + "LEFT JOIN ${ContactRelationship.TABLE_NAME} AS crs ON crs.target_key = cr.id AND crs.blocked = ${false} AND crs.deleted = ${false} AND crs.source_key = '${myPubkey}' "
                        + "LEFT JOIN message_count AS mc ON lm.chat_id = mc.chat_id "
                        + "LEFT JOIN ${GroupMetadata.TABLE_NAME} AS gm ON gm.id = cr.id "
                        + "LEFT JOIN ${GroupApplyInfo.TABLE_NAME} AS gai ON gai.id = cr.id "
                        + "LEFT JOIN ${GroupMember.TABLE_NAME} AS gmr ON gmr.id = cr.id AND gmr.pubkey = um.pubkey "
                        + "LEFT JOIN ${ServerMetadata.TABLE_NAME} AS sm ON sm.id = cr.id AND sm.lang = '${Language.getExportLanguage()}' "
                        + "LEFT JOIN ${ChannelMetadata.TABLE_NAME} AS chm ON chm.id = cr.id "
                        + "LEFT JOIN ${ChannelMember.TABLE_NAME} AS cm ON cm.id = cr.id AND cm.pubkey = um.pubkey "
                        + "WHERE cr.is_hide = ${false} AND (c.pubkey IS NOT NULL OR gm.id IS NOT NULL OR sm.id IS NOT NULL OR chm.id IS NOT NULL) AND cr.chatting = ${true} "
                        + "GROUP BY cr.id "
                        + "ORDER BY cr.is_sticky DESC,created_at DESC",
                DBConversationRoomItemDto.allFields()
            )
        }
    }

    fun queryConversationRoomItemDtosForShare(myPubkey: Pubkey?): List<ConversationRoomItemDto>? {
        return safeCall {
            getAllObjects(
                lastedMessageCte()
                        + "message_count AS (SELECT m.chat_id,m.pubkey,COUNT(*) AS msg_count FROM ${Conversation.TABLE_NAME} AS m JOIN ${ConversationRoom.TABLE_NAME} c ON m.chat_id = c.id WHERE m.created_at > c.last_readed_at AND m.deleted_at IS NULL AND m.pubkey != '${myPubkey}' AND m.type != ${MessageType.GREETING_HINT.value} AND m.type != ${MessageType.RECALL.value} AND m.type != ${MessageType.GROUP_CALL.value} GROUP BY m.chat_id, m.pubkey) "
                        + "SELECT cr.is_mute,cr.is_hide,cr.is_sticky,CASE WHEN cr.type = ${ConversationRoomType.CHANNEL.value} THEN MAX(COALESCE(SUM(mc.msg_count), 0), COALESCE(cr.unread_count, 0)) WHEN mc.msg_count IS NULL THEN CASE WHEN cr.is_read = 0 THEN 1 ELSE 0 END ELSE SUM(mc.msg_count) END AS count,(gai.latest_apply_at > cr.last_readed_at AND gai.pending_count > 0) AS is_request,CASE WHEN gm.id IS NOT NULL THEN gm.mention_time > cr.last_readed_at WHEN chm.id IS NOT NULL THEN chm.mention_time > cr.last_readed_at ELSE 0 END AS is_mention,CASE WHEN gm.id IS NOT NULL THEN ((CASE WHEN json_valid(gm.notice) = 1 THEN json_extract(gm.notice,'$.createdAt') ELSE 0 END) > gm.notice_time) WHEN chm.id IS NOT NULL THEN ((CASE WHEN json_valid(chm.notice) = 1 THEN json_extract(chm.notice,'$.createdAt') ELSE 0 END) > chm.last_read_notice_at) ELSE 0 END AS is_notice,${
                    prepareGroupShowName(
                        includeChannelMember = true
                    )
                } AS sender_name,false,cr.id,${queryHomeTimeOrder()},lm.deleted_at,CASE WHEN lm.created_at < cr.deleted_msg_at THEN '' ELSE lm.plaintext END AS plaintext,lm.parent_id,lm.type,lm.state,lm.temp_id,lm.extra,CASE WHEN cr.type = ${ConversationRoomType.PRIVATE_GROUP.value} THEN gm.picture WHEN cr.type = ${ConversationRoomType.CHANNEL.value} THEN chm.picture ELSE um.picture END AS user_avatar,CASE WHEN cr.type = ${ConversationRoomType.PRIVATE_GROUP.value} THEN CASE WHEN gm.remark != '' THEN gm.remark ELSE gm.name END WHEN cr.type = ${ConversationRoomType.CHANNEL.value} THEN CASE WHEN chm.remark IS NOT NULL AND chm.remark != '' THEN chm.remark ELSE chm.name END ELSE ${prepareShowName()} END AS user_name,lm.pubkey,lm.inserted_at,lm.is_disappearing,crm.bar_ttl AS burn_at,lm.incompatible,lm.chat_id,cr.type AS chat_type,COALESCE(gmr.role, cm.role, 0) AS role "
                        + "FROM ${ConversationRoom.TABLE_NAME} AS cr "
                        + "LEFT JOIN lasted_message AS lm ON lm.chat_id = cr.id AND (cr.deleted_msg_at IS NULL OR lm.created_at > cr.deleted_msg_at) "
                        + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = cr.id "
                        + "LEFT JOIN ${ConversationRoomMetadata.TABLE_NAME} AS crm ON crm.id = cr.id "
                        + "LEFT JOIN ${Contact.TABLE_NAME} AS c ON um.pubkey = c.pubkey "
                        + "LEFT JOIN ${ContactRelationship.TABLE_NAME} AS crs ON crs.target_key = cr.id AND crs.blocked = ${false} AND crs.deleted = ${false} AND crs.source_key = '${myPubkey}' "
                        + "LEFT JOIN message_count AS mc ON lm.chat_id = mc.chat_id "
                        + "LEFT JOIN ${GroupMetadata.TABLE_NAME} AS gm ON gm.id = cr.id AND gm.disbanded = 0 "
                        + "LEFT JOIN ${GroupApplyInfo.TABLE_NAME} AS gai ON gai.id = cr.id "
                        + "LEFT JOIN ${GroupMember.TABLE_NAME} AS gmr ON gmr.id = cr.id AND gmr.pubkey = '${myPubkey}' "
                        + "LEFT JOIN ${ChannelMetadata.TABLE_NAME} AS chm ON chm.id = cr.id "
                        + "LEFT JOIN ${ChannelMember.TABLE_NAME} AS cm ON cm.id = cr.id AND cm.pubkey = '${myPubkey}' "
                        + "WHERE cr.is_hide = ${false} AND cr.chatting = ${true} AND ((gm.id IS NOT NULL AND gmr.pubkey IS NOT NULL) OR c.pubkey IS NOT NULL OR chm.id IS NOT NULL) "
                        + "GROUP BY cr.id "
                        + "ORDER BY cr.is_sticky DESC,created_at DESC",
                DBConversationRoomItemDto.allFields()
            )
        }
    }

    /**
     * CTE shared by the home and share lists that takes "the latest message per chat".
     * The window subquery only sorts by rowid and then joins back for full rows, avoiding SQLITE_NOMEM from materializing SELECT m.* over the whole table.
     * Joining back by rowid (not id): rowid is inherently unique, guaranteeing one row per chat even if dirty data has duplicate ids.
     */
    private fun lastedMessageCte(): String =
        "WITH lasted_message AS ( SELECT msg.* FROM ${Conversation.TABLE_NAME} AS msg JOIN (SELECT rowid FROM (SELECT m.rowid AS rowid,ROW_NUMBER() OVER (PARTITION BY m.chat_id ORDER BY m.created_at DESC,m.inserted_at DESC) AS rn FROM ${Conversation.TABLE_NAME} AS m WHERE m.deleted_at IS NULL) WHERE rn = 1) AS latest ON latest.rowid = msg.rowid ), "

    private fun queryHomeTimeOrder(): String {
        return "CASE WHEN lm.created_at IS NULL THEN CASE WHEN cr.type = ${ConversationRoomType.CHANNEL.value} THEN chm.created_at WHEN gai.latest_apply_at > gm.created_at THEN gai.latest_apply_at ELSE gm.created_at END ELSE  CASE WHEN gai.latest_apply_at IS NULL THEN lm.created_at WHEN gai.latest_apply_at > lm.created_at THEN gai.latest_apply_at ELSE lm.created_at END END AS created_at"
    }

    fun prepareGroupOrChannelShowNameWithAs(): String {
        return "${prepareGroupShowName(true)} AS user_name "
    }

    fun prepareGroupShowName(includeChannelMember: Boolean = false): String {
        val channelAlias = if (includeChannelMember) {
            "WHEN cm.alias IS NOT NULL AND cm.alias != '' THEN cm.alias "
        } else {
            ""
        }
        return "CASE WHEN um.alias IS NULL OR um.alias = '' THEN CASE WHEN gmr.alias IS NOT NULL AND gmr.alias != '' THEN gmr.alias ${channelAlias}ELSE CASE WHEN um.display_name IS NULL OR um.display_name = '' THEN um.name ELSE um.display_name END END ELSE um.alias END"
    }

    fun prepareShowNameWithAs(): String {
        return "${prepareShowName()} AS user_name"
    }

    private fun prepareShowName(): String {
        return "CASE WHEN um.alias IS NULL OR um.alias = '' THEN CASE WHEN um.display_name IS NULL OR um.display_name = '' THEN um.name ELSE um.display_name END ELSE um.alias END "
    }

    fun queryConversationRoomDtoAsync(pubkey: String?): Flow<ConversationRoomDto> {
        return safeFlowCall {
            queryConversationRoomDto(pubkey) ?: throw DBException(false, -1, "data is null")
        }
    }

    private fun queryConversationRoomDto(pubkey: String?): ConversationRoomDto? {
        return getObject(
            "SELECT cr.is_mute,cr.is_hide,cr.is_sticky,um.picture AS user_avatar,${prepareShowNameWithAs()},um.pubkey,cr.deleted_msg_at,cr.last_readed_at,cr.type,crm.bar_ttl,crm.bar_type FROM ${ConversationRoom.TABLE_NAME} AS cr "
                    + "LEFT JOIN ${UserMetadata.TABLE_NAME} um ON um.pubkey = cr.id "
                    + "LEFT JOIN ${ConversationRoomMetadata.TABLE_NAME} crm ON cr.id = crm.id "
                    + "WHERE cr.id = '$pubkey'",
            DBConversationRoomDto.allFields()
        )
    }

    fun queryConversationRoomUnreadCount(pubkey: String?, roomId: String): Flow<Pair<Int, String>> {
        return safeFlowCall {
            val h = DB.getDB().handle
            try {
                val st =
                    h.getOrCreatePreparedStatement(
                        "SELECT c.id FROM ${Conversation.TABLE_NAME} AS c " +
                                "JOIN ${ConversationRoom.TABLE_NAME} AS cr ON cr.id = '$roomId' " +
                                "WHERE c.pubkey!='${pubkey}' AND c.created_at > cr.last_readed_at AND c.created_at > cr.deleted_msg_at AND c.deleted_at IS NULL AND c.chat_id ='${roomId}' "
                                + "AND c.type != ${MessageType.GREETING_HINT.value} AND c.type != ${MessageType.RECALL.value} AND c.type != ${MessageType.GROUP_CALL.value} "
                                + "ORDER BY c.created_at ASC,c.inserted_at ASC"
                    )
                st.step()
                val id = st.getText(0)
                val count = st.multiRows.size + 1
                st.finalizeStatement()
                Pair(count, id)
            } finally {
                h.invalidate()
            }
        }
    }

    fun queryAllByActiveChannel(mpk: String): List<ConversationRoom>? {
        return safeCall {
            getAllObjects(
                "SELECT c.* FROM $tableName AS c "
                        + "JOIN ${ChannelMember.TABLE_NAME} AS cm ON cm.pubkey = '$mpk' AND cm.id = c.id "
                        + "WHERE c.type = ${ConversationRoomType.CHANNEL.value}",
                DBConversationRoom.allFields()
            )
        }
    }

    fun updateUnreadCount(chatId: String, i: Long) {
        enqueueTask {
            val room = ConversationRoom()
            room.id = chatId
            room.unreadCount = i
            DB.getDB().updateObject(
                room,
                arrayOf(DBConversationRoom.unreadCount),
                tableName,
                DBConversationRoom.id.eq(chatId)
            )
            observer.onUpdate(room)
        }
    }

    /**
     * Resets unread counts for all channels whose "local messages have caught up with the server unread_count"
     *
     */
    fun resetCaughtUpChannelUnread(mpk: String) {
        enqueueTask {
            DB.getDB().execute(
                "UPDATE ${ConversationRoom.TABLE_NAME} SET unread_count = 0 "
                        + "WHERE type = ${ConversationRoomType.CHANNEL.value} AND unread_count > 0 "
                        + "AND unread_count <= (SELECT COUNT(*) FROM ${Conversation.TABLE_NAME} m "
                        + "WHERE m.chat_id = ${ConversationRoom.TABLE_NAME}.id "
                        + "AND m.created_at > ${ConversationRoom.TABLE_NAME}.last_readed_at "
                        + "AND m.deleted_at IS NULL AND m.pubkey != '${mpk}' "
                        + "AND m.type != ${MessageType.GREETING_HINT.value} "
                        + "AND m.type != ${MessageType.RECALL.value} "
                        + "AND m.type != ${MessageType.GROUP_CALL.value})"
            )
        }
    }

}