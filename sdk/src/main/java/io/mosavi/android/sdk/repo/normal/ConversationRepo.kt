package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.R
import io.mosavi.android.sdk.model.DBException
import io.mosavi.android.sdk.model.dto.ConversationItemDto
import io.mosavi.android.sdk.model.dto.DBConversationItemDto
import io.mosavi.android.sdk.model.dto.RecallMessageInfo
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.getStringByKey
import io.mosavi.android.sdk.model.res.BurnDataRes
import io.mosavi.android.sdk.model.res.BurnResStatus
import io.mosavi.android.sdk.model.schema.ChannelMember
import io.mosavi.android.sdk.model.schema.Conversation
import io.mosavi.android.sdk.model.schema.ConversationRoom
import io.mosavi.android.sdk.model.schema.DBConversation
import io.mosavi.android.sdk.model.schema.GroupMember
import io.mosavi.android.sdk.model.schema.ServerMetadata
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.MessageSendState
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.nostr.model.TagType
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.conversation.ConversationOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.conversation.DBConversationObserver
import io.mosavi.android.sdk.repo.search.SearchConversationRepo
import io.mosavi.android.sdk.util.EventUtils
import io.mosavi.android.sdk.util.Language
import io.mosavi.android.sdk.util.toJson
import com.tencent.wcdb.winq.Expression
import com.tencent.wcdb.winq.Order
import kotlinx.coroutines.flow.Flow

class ConversationRepo(
    override val tableName: String,
    override val observer: DBConversationObserver,
) : BaseRepo<Conversation, ConversationOperateCallback>() {

    companion object {
        const val DEFAULT_PAGE_SIZE = 20

        /** WHERE clause selecting only image/video messages, reused by queryItems for the full-screen preview pager. */
        private val MEDIA_TYPE_FILTER =
            "AND c.type IN (${MessageType.IMAGE.value},${MessageType.VIDEO.value})"
        val instance = ConversationRepo(Conversation.TABLE_NAME, DBConversationObserver())
        private val placeHolderText =
            getStr(R.string.chat_upgrade_required_to_view_message_placeholder)
    }

    fun createOrUpdate(
        c: Conversation,
        isFetchRoomHistory: Boolean = false,
        onUpdate: ((conv: Conversation) -> Unit)? = null
    ) {
        enqueueTask {
            val data = if (c.tempId != null) getByTempId(c.tempId) else get(c.id)
            c.incompatible = EventUtils.getIncompatible(c.tags)
            if (c.incompatible) {
                val fallbackKey = EventUtils.getTagKeyValue(c.tags, TagType.FALLBACK.value)
                if (fallbackKey.isNotBlank()) {
                    c.plaintext = getStringByKey(fallbackKey, placeHolderText)
                } else {
                    c.plaintext = placeHolderText
                }
            }
            if (data != null) {
                c.createdAt?.let { n ->
                    data.createdAt?.let { o ->
                        c.tempId = data.tempId
                        if (n > o) {
                            update(c, onUpdate)
                        } else if (c.state != data.state) {
                            update(c, onUpdate)
                        }
                    }
                }
            } else {
                create(c, isFetchRoomHistory)
            }
        }
    }

    fun foreUpdate(c: Conversation) {
        enqueueTask {
            c.incompatible = EventUtils.getIncompatible(c.tags)
            if (!c.incompatible) {
                DB.getDB().updateObject(
                    c, DBConversation.allBindingFields(), tableName, DBConversation.id.eq(c.id)
                )
            }
        }
    }

    fun createTemp(c: Conversation) {
        enqueueTask {
            create(c)
        }
    }

    fun updateState(
        id: String?,
        state: MessageSendState,
        onUpdate: ((conv: Conversation) -> Unit)? = null,
    ) {
        enqueueTask {
            val data = get(id)
            if (data != null) {
                data.state = state.value
                update(data, onUpdate)
            }
        }
    }

    fun updateRecall(id: String?, cb: (Conversation) -> Unit) {
        enqueueTask {
            var data = get(id)
            if (data == null) {
                data = getByTempId(id)
            }
            if (data != null) {
                cb.invoke(data)
                data.type = MessageType.RECALL.value
                data.state = MessageSendState.SUCCESS.value
                update(data)
            }
        }
    }

    fun updateStateByFailedById(id: String) {
        enqueueTask {
            val cs = DB.getDB().getFirstObject(
                DBConversation.allBindingFields(),
                tableName,
                DBConversation.id.eq(id),
            )
            if (cs?.state == MessageSendState.PENDING.value) {
                cs.state = MessageSendState.FAILED.value
                update(cs)
            }
        }
    }

    fun updateStateByFailed() {
        enqueueTask {
            val cs = DB.getDB().getAllObjects(
                DBConversation.allBindingFields(),
                tableName,
                DBConversation.state.eq(MessageSendState.PENDING.value)
            )
            cs.forEach {
                it.state = MessageSendState.FAILED.value
                update(it)
            }
        }
    }

    fun updateDMStateByFailed() {
        enqueueTask {
            val cs = DB.getDB().getAllObjects(
                DBConversation.allBindingFields(),
                tableName,
                DBConversation.state.eq(MessageSendState.PENDING.value).and(isDirectMessage())
            )
            cs.forEach {
                it.state = MessageSendState.FAILED.value
                update(it)
            }
        }
    }

    fun updateChannelStateByFailed() {
        enqueueTask {
            val cs = DB.getDB().getAllObjects(
                DBConversation.allBindingFields(),
                tableName,
                DBConversation.state.eq(MessageSendState.PENDING.value).and(isChannelMessage())
            )
            cs.forEach {
                it.state = MessageSendState.FAILED.value
                update(it)
            }
        }
    }

    fun updateGroupStateByFailed() {
        enqueueTask {
            val cs = DB.getDB().getAllObjects(
                DBConversation.allBindingFields(),
                tableName,
                DBConversation.state.eq(MessageSendState.PENDING.value).and(isGroupMessage())
            )
            cs.forEach {
                it.state = MessageSendState.FAILED.value
                update(it)
            }
        }
    }

    private fun update(c: Conversation, onUpdate: ((conv: Conversation) -> Unit)? = null) {
        val tempEventId = c.tempId
        if (tempEventId != null) {
            DB.getDB().updateObject(
                c,
                DBConversation.allBindingFields(),
                tableName,
                DBConversation.tempId.eq(tempEventId)
            )
        } else {
            DB.getDB().updateObject(
                c, DBConversation.allBindingFields(), tableName, DBConversation.id.eq(c.id)
            )
        }
        if (onUpdate == null) {
            observer.onUpdate(c)
        } else {
            onUpdate.invoke(c)
        }
    }

    fun updateExtra(id: String?, extras: String) {
        enqueueTask {
            val c = Conversation()
            c.id = id
            get(id)?.let {
                c.chatId = it.chatId
            }
            c.extra = extras
            DB.getDB().updateObject(
                c, DBConversation.extra, tableName, DBConversation.id.eq(c.id)
            )
            observer.onExtraUpdate(c, extras)
        }
    }

    fun updateByStartChatHintType(roomId: String, plaintext: String) {
        enqueueTask {
            val c = Conversation()
            c.plaintext = plaintext
            DB.getDB().updateObject(
                c,
                DBConversation.plaintext,
                tableName,
                DBConversation.type.eq(MessageType.START_CHAT_HINT.value).and(
                    DBConversation.chatId.eq(roomId)
                )
            )
            DB.getDB().getFirstObject(
                DBConversation.allFields(),
                tableName,
                DBConversation.type.eq(MessageType.START_CHAT_HINT.value).and(
                    DBConversation.chatId.eq(roomId)
                )
            )?.let {
                SearchConversationRepo.instance.update(
                    it.id, plaintext
                )
            }
        }
    }

    fun updateVoiceExtra(id: String?, extras: String) {
        enqueueTask {
            val c = Conversation()
            c.id = id
            c.extra = extras
            DB.getDB().updateObject(
                c, DBConversation.extra, tableName, DBConversation.id.eq(c.id)
            )
        }
    }

    private fun create(c: Conversation, isFetchRoomHistory: Boolean = false) {
        c.insertedAt = System.currentTimeMillis()
        DB.getDB().insertObject(c, DBConversation.allBindingFields(), tableName)
        if (!isFetchRoomHistory) {
            observer.onCreate(c)
        }
        if (c.kind != Event.Kind.MOSS_SERVER_MESSAGE && c.deletedAt == null) {
            if (c.type == MessageType.TEXT.value || c.type == MessageType.CONTACT_CARD.value || c.type == MessageType.GREETING.value || c.type == MessageType.START_CHAT_HINT.value) {
                SearchConversationRepo.instance.create(c.chatId, c.id, c.plaintext, c.createdAt)
            }
        }
    }

    private fun get(id: String?): Conversation? {
        val data = DB.getDB().getFirstObject(
            DBConversation.allFields(), tableName, DBConversation.id.eq(id)
        )
        return data
    }

    fun safeQuery(roomId: String, id: String): Conversation? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBConversation.allFields(),
                tableName,
                DBConversation.id.eq(id).and(DBConversation.chatId.eq(roomId))
            )
        }
    }

    fun querySync(id: String?): Conversation? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBConversation.allFields(), tableName, DBConversation.id.eq(id)
            )
        }
    }

    fun safeQueryByMessageType(roomId: String, type: Int): Conversation? {
        return safeCall {
            val data = getObject(
                "SELECT c.* FROM ${Conversation.TABLE_NAME} AS c " + "JOIN ${ConversationRoom.TABLE_NAME} AS cr ON c.chat_id = cr.id AND cr.deleted_msg_at < c.created_at " + "WHERE c.type = $type AND c.chat_id = '$roomId'",
                DBConversation.allFields()
            )
            return@safeCall if (data?.id.isNullOrEmpty()) null else data
        }
    }

    private fun getByTempId(tempId: String?): Conversation? {
        val data = DB.getDB().getFirstObject(
            DBConversation.allFields(), tableName, DBConversation.tempId.eq(tempId)
        )
        return data
    }

    /**
     * Hard delete; do not use unless necessary
     */
    fun delete(id: String?) {
        enqueueTask {
            var c = Conversation()
            c.id = id
            get(id)?.let { c = it }
            DB.getDB().deleteObjects(tableName, DBConversation.id.eq(id))
            observer.onDelete(c)
            SearchConversationRepo.instance.delete(id)
        }
    }


    fun deleteByRoomId(id: String?) {
        enqueueTask {
            DB.getDB().deleteObjects(tableName, DBConversation.chatId.eq(id))
            SearchConversationRepo.instance.deleteByRoom(id)
        }
    }

    /** Deletes messages and indexes in the room with createdAt <= time, matching the semantics that messages before deletedMsgAt are invisible after clearing history */
    fun deleteByRoomBefore(roomId: String?, time: Long) {
        enqueueTask {
            DB.getDB().deleteObjects(
                tableName, DBConversation.chatId.eq(roomId).and(DBConversation.createdAt.le(time))
            )
            SearchConversationRepo.instance.deleteByRoomBefore(roomId, time)
        }
    }

    fun deleteByParent(parentId: String?, type: Int) {
        enqueueTask {
            val c = DB.getDB().getFirstObject(
                DBConversation.allFields(),
                tableName,
                DBConversation.parentId.eq(parentId).and(DBConversation.type.eq(type))
            )
            c?.let {
                DB.getDB().deleteObjects(
                    tableName,
                    DBConversation.parentId.eq(parentId).and(DBConversation.type.eq(type))
                )
                observer.onDelete(it)
                SearchConversationRepo.instance.delete(c.id)
            }
        }
    }

    fun deleteBySoft(id: String?) {
        enqueueTask {
            deleteBySoftSync(id)
        }
    }

    private fun deleteBySoftSync(id: String?) {
        val c = get(id) ?: Conversation()
        c.id = id
        c.deletedAt = MossSDK.getTimestamp()
        c.plaintext = ""
        c.content = ""
        DB.getDB().updateObject(
            c,
            arrayOf(DBConversation.deletedAt, DBConversation.plaintext, DBConversation.content),
            tableName,
            DBConversation.id.eq(c.id)
        )
        observer.onDelete(c)
        SearchConversationRepo.instance.delete(id)
    }

    fun deleteAllBySoft(roomId: String?) {
        enqueueTask {
            val c = Conversation()
            val time = MossSDK.getTimestamp()
            c.deletedAt = time
            c.plaintext = ""
            c.content = ""
            DB.getDB().updateObject(
                c, arrayOf(
                    DBConversation.deletedAt, DBConversation.plaintext, DBConversation.content
                ), tableName, DBConversation.chatId.eq(roomId)
            )
            SearchConversationRepo.instance.deleteByRoom(roomId)
            observer.onDelete(c)
        }
    }

    fun recall(id: String?) {
        id?.let {
            enqueueTask {
                get(id)?.let {
                    val c = Conversation()
                    c.id = id
                    c.type = MessageType.RECALL.value
                    c.content = ""
                    c.plaintext = RecallMessageInfo(
                        System.currentTimeMillis(), it.type
                    ).toJson()
                    DB.getDB().updateObject(
                        c,
                        arrayOf(DBConversation.type, DBConversation.plaintext),
                        tableName,
                        DBConversation.id.eq(c.id)
                    )
                    it.type = c.type
                    observer.onUpdate(it)
                    SearchConversationRepo.instance.delete(id)
                }
            }
        }
    }

    fun getLastMsg(roomId: String): Flow<Conversation?> {
        return safeFlowCall {
            val data = DB.getDB().getFirstObject(
                DBConversation.allBindingFields(),
                tableName,
                DBConversation.chatId.eq(roomId),
                DBConversation.createdAt.order(Order.Desc)
            )
            data
        }
    }

    fun queryConversationItemDtosByFlow(
        roomId: String,
        createdAt: Long,
        size: Int,
        isLoadMore: Boolean,
    ): Flow<List<ConversationItemDto>> {
        return safeFlowCall {
            queryItems(roomId, createdAt, size, isLoadMore)
        }
    }

    fun queryConversationItemDtos(
        roomId: String,
        createdAt: Long,
        size: Int,
        isLoadMore: Boolean,
    ): List<ConversationItemDto>? {
        return safeCall {
            queryItems(roomId, createdAt, size, isLoadMore)
        }
    }


    fun queryConversationItemDtos(
        roomId: String,
        createdAt: Long,
        size: Int,
        isLoadMore: Boolean,
        cb: (List<ConversationItemDto>?) -> Unit,
    ) {
        enqueueTask {
            cb.invoke(queryItems(roomId, createdAt, size, isLoadMore))
        }
    }

    /**
     * Queries image/video messages in the room, used to load conversation history when swiping in the full-screen preview.
     *
     * @param createdAt creation time of the anchor message; the anchor itself is excluded.
     * @param isLoadMore true fetches messages before (older than) [createdAt], returned in descending time order;
     *                   false fetches messages after (newer), returned in ascending time order.
     */
    fun queryMediaItemDtos(
        roomId: String,
        createdAt: Long,
        size: Int,
        isLoadMore: Boolean,
    ): List<ConversationItemDto>? {
        return safeCall {
            queryItems(roomId, createdAt, size, isLoadMore, mediaOnly = true)
        }
    }

    private fun queryItems(
        roomId: String,
        createdAt: Long,
        size: Int,
        isLoadMore: Boolean,
        mediaOnly: Boolean = false,
    ): List<ConversationItemDto> {
        val typeFilter = if (mediaOnly) MEDIA_TYPE_FILTER else ""
        val more =
            if (isLoadMore) "AND c.type != ${MessageType.GREETING.value} AND c.type != ${MessageType.GREETING_HINT.value} AND c.type != ${MessageType.START_CHAT_HINT.value}" else ""
        val items = mutableListOf<ConversationItemDto>()
        val items20 = getAllObjects(
            "SELECT c.id,c.created_at,c.deleted_at,c.plaintext,c.parent_id,c.type,c.state,c.temp_id,c.extra,um.picture AS user_avatar,${ConversationRoomRepo.instance.prepareGroupOrChannelShowNameWithAs()},c.pubkey,c.inserted_at,c.is_disappearing,c.burn_at,c.incompatible,c.chat_id,cr.type AS chat_type,COALESCE(gmr.role, cm.role, 0) AS role FROM ${Conversation.TABLE_NAME} AS c "
                    + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = c.pubkey "
                    + "JOIN ${ConversationRoom.TABLE_NAME} AS cr ON cr.id = '$roomId' "
                    + "LEFT JOIN ${GroupMember.TABLE_NAME} AS gmr ON gmr.pubkey = um.pubkey AND gmr.id = cr.id "
                    + "LEFT JOIN ${ChannelMember.TABLE_NAME} AS cm ON cm.id = cr.id AND cm.pubkey = c.pubkey "
                    + "WHERE c.chat_id = '$roomId' AND c.created_at ${if (isLoadMore) "<" else ">"} $createdAt AND (c.created_at > cr.deleted_msg_at OR cr.deleted_msg_at IS NULL) AND c.deleted_at IS NULL $more $typeFilter "
                    + "ORDER BY c.created_at ${if (isLoadMore) "DESC" else "ASC"},c.inserted_at ${if (isLoadMore) "DESC" else "ASC"} "
                    + "LIMIT $size",
            DBConversationItemDto.allFields()
        )
        val itemsEqualTime = queryItemsByEqualCreatedAt(
            roomId, items20.lastOrNull()?.createdAt ?: 0, isLoadMore, mediaOnly
        )
        items.addAll(items20)
        items.addAll(itemsEqualTime)
        val data = items.distinctBy { it.id }
        return data
    }

    fun queryTeamConversationItemDtos(
        roomId: String,
        createdAt: Long,
        size: Int,
        isLoadMore: Boolean,
    ): List<ConversationItemDto>? {
        return safeCall {
            queryTeamItems(roomId, createdAt, size, isLoadMore)
        }
    }

    fun queryTeamConversation(
        msgId: String,
    ): Conversation? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBConversation.allFields(), tableName,
                DBConversation.id.eq(msgId)
                    .and(DBConversation.type.eq(MessageType.TEXT_TEAM.value)),
            )
        }
    }

    private fun queryTeamItems(
        roomId: String,
        createdAt: Long,
        size: Int,
        isLoadMore: Boolean,
    ): List<ConversationItemDto> {
        return getAllObjects(
            "SELECT c.id,c.created_at,c.deleted_at,c.plaintext,c.parent_id,c.type,c.state,c.temp_id,c.extra,sm.avatar_url AS user_avatar,sm.name AS user_name,c.pubkey,c.inserted_at,c.is_disappearing,c.burn_at,c.incompatible,c.chat_id,cr.type AS chat_type,0 AS role FROM ${Conversation.TABLE_NAME} AS c "
                    + "LEFT JOIN ${ServerMetadata.TABLE_NAME} AS sm ON sm.id = c.pubkey AND sm.lang = '${Language.getExportLanguage()}' "
                    + "JOIN ${ConversationRoom.TABLE_NAME} AS cr ON cr.id = '$roomId' "
                    + "WHERE c.chat_id = '$roomId' AND c.created_at ${if (isLoadMore) "<" else ">"} $createdAt AND c.created_at > cr.deleted_msg_at AND c.deleted_at IS NULL "
                    + "ORDER BY c.created_at ${if (isLoadMore) "DESC" else "ASC"} "
                    + "LIMIT $size",
            DBConversationItemDto.allFields()
        )
    }

    fun queryTeamConversationItemDtosContainsDeleted(
        roomId: String,
        createdAt: Long,
        size: Int,
        isLoadMore: Boolean,
    ): List<ConversationItemDto>? {
        return safeCall {
            queryTeamItemsContainsDeleted(roomId, createdAt, size, isLoadMore)
        }
    }

    private fun queryTeamItemsContainsDeleted(
        roomId: String,
        createdAt: Long,
        size: Int,
        isLoadMore: Boolean,
    ): List<ConversationItemDto> {
        return getAllObjects(
            "SELECT c.id,c.created_at,c.deleted_at,c.plaintext,c.parent_id,c.type,c.state,c.temp_id,c.extra,sm.avatar_url AS user_avatar,sm.name AS user_name,c.pubkey,c.inserted_at,c.is_disappearing,c.burn_at,c.incompatible,c.chat_id,cr.type AS chat_type,0 AS role FROM ${Conversation.TABLE_NAME} AS c "
                    + "LEFT JOIN ${ServerMetadata.TABLE_NAME} AS sm ON sm.id = c.pubkey AND sm.lang = '${Language.getExportLanguage()}' "
                    + "JOIN ${ConversationRoom.TABLE_NAME} AS cr ON cr.id = '$roomId' "
                    + "WHERE c.chat_id = '$roomId' AND c.created_at ${if (isLoadMore) "<" else ">"} $createdAt AND c.created_at > cr.deleted_msg_at "
                    + "ORDER BY c.created_at ${if (isLoadMore) "DESC" else "ASC"} "
                    + "LIMIT $size",
            DBConversationItemDto.allFields()
        )
    }

    private fun queryItemsByEqualCreatedAt(
        roomId: String,
        createdAt: Long,
        isLoadMore: Boolean,
        mediaOnly: Boolean = false,
    ): List<ConversationItemDto> {
        val typeFilter = if (mediaOnly) MEDIA_TYPE_FILTER else ""
        val more =
            if (isLoadMore) "AND c.type != ${MessageType.GREETING.value} AND c.type != ${MessageType.GREETING_HINT.value} AND c.type != ${MessageType.START_CHAT_HINT.value}" else ""
        val items = getAllObjects(
            "SELECT c.id,c.created_at,c.deleted_at,c.plaintext,c.parent_id,c.type,c.state,c.temp_id,c.extra,um.picture AS user_avatar,${ConversationRoomRepo.instance.prepareGroupOrChannelShowNameWithAs()},c.pubkey,c.inserted_at,c.is_disappearing,c.burn_at,c.incompatible,c.chat_id,cr.type AS chat_type,COALESCE(gmr.role, cm.role, 0) AS role FROM ${Conversation.TABLE_NAME} AS c "
                    + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = c.pubkey "
                    + "JOIN ${ConversationRoom.TABLE_NAME} AS cr ON cr.id = '$roomId' "
                    + "LEFT JOIN ${GroupMember.TABLE_NAME} AS gmr ON gmr.pubkey = um.pubkey AND gmr.id = cr.id "
                    + "LEFT JOIN ${ChannelMember.TABLE_NAME} AS cm ON cm.id = cr.id AND cm.pubkey = c.pubkey "
                    + "WHERE c.chat_id = '$roomId' AND c.created_at = $createdAt AND (c.created_at > cr.deleted_msg_at OR cr.deleted_msg_at IS NULL) AND c.deleted_at IS NULL $more $typeFilter "
                    + "ORDER BY c.created_at ${if (isLoadMore) "DESC" else "ASC"},c.inserted_at ${if (isLoadMore) "DESC" else "ASC"} ",
            DBConversationItemDto.allFields()
        )
        return items
    }

    fun queryConversationItemDtoByHints(
        roomId: String,
    ): List<ConversationItemDto>? {
        return safeCall {
            val more =
                "AND (c.type = ${MessageType.GREETING.value} OR c.type = ${MessageType.GREETING_HINT.value} OR c.type = ${MessageType.START_CHAT_HINT.value})"
            getAllObjects(
                "SELECT c.id,c.created_at,c.deleted_at,c.plaintext,c.parent_id,c.type,c.state,c.temp_id,c.extra,um.picture AS user_avatar,${ConversationRoomRepo.instance.prepareShowNameWithAs()},c.pubkey,c.inserted_at,c.is_disappearing,c.burn_at,c.incompatible,c.chat_id,cr.type AS chat_type,0 AS role FROM ${UserMetadata.TABLE_NAME} AS um " + "JOIN ${Conversation.TABLE_NAME} AS c ON um.pubkey = c.pubkey " + "JOIN ${ConversationRoom.TABLE_NAME} AS cr ON cr.id = '$roomId' " + "WHERE c.chat_id = '$roomId' AND (c.created_at > cr.deleted_msg_at OR cr.deleted_msg_at IS NULL) AND c.deleted_at IS NULL $more " + "GROUP BY c.type HAVING Max(c.created_at) " + "ORDER BY c.created_at DESC,c.inserted_at DESC",
                DBConversationItemDto.allFields()
            )
        }
    }

    fun queryConversationItemDtosByFlow(
        roomId: String,
        id: String?,
    ): Flow<List<ConversationItemDto>> {
        return safeFlowCall {
            getAllObjects(
                "WITH OrderedTable AS (SELECT c.id,c.created_at,c.deleted_at,c.plaintext,c.parent_id,c.type,c.state,c.temp_id,c.extra,um.picture AS user_avatar,${ConversationRoomRepo.instance.prepareGroupOrChannelShowNameWithAs()},c.pubkey,c.inserted_at,c.is_disappearing,c.burn_at,c.incompatible,c.chat_id,cr.type AS chat_type,COALESCE(gmr.role, cm.role, 0) AS role, ROW_NUMBER() OVER (ORDER BY c.created_at DESC,c.inserted_at DESC) AS row_num FROM ${Conversation.TABLE_NAME} AS c "
                        + "JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = c.pubkey "
                        + "JOIN ${ConversationRoom.TABLE_NAME} AS cr ON cr.id = '$roomId' "
                        + "LEFT JOIN ${GroupMember.TABLE_NAME} AS gmr ON gmr.id = '$roomId' AND gmr.pubkey = um.pubkey "
                        + "LEFT JOIN ${ChannelMember.TABLE_NAME} AS cm ON cm.id = cr.id AND cm.pubkey = c.pubkey "
                        + "WHERE c.chat_id='$roomId' AND c.created_at > cr.deleted_msg_at AND c.deleted_at IS NULL),"
                        + "TargetRow AS ( SELECT row_num FROM OrderedTable WHERE id = '$id' )"
                        + "SELECT * FROM OrderedTable WHERE row_num < (SELECT row_num FROM TargetRow) + 20 "
                        + "ORDER BY row_num",
                DBConversationItemDto.allFields()
            )
        }
    }

    fun queryConversationItemDtoByFlow(id: String?): Flow<ConversationItemDto> {
        return safeFlowCall {
            queryConversationItemDto(id) ?: throw DBException(false, -1, "data is null")
        }
    }

    fun queryConversationItemDtoSync(id: String?): ConversationItemDto? {
        return safeCall {
            queryConversationItemDto(id)
        }
    }

    private fun queryConversationItemDto(id: String?): ConversationItemDto? {
        return getObject(
            "SELECT c.id,c.created_at,c.deleted_at,c.plaintext,c.parent_id,c.type,c.state,c.temp_id,c.extra,um.picture AS user_avatar,${ConversationRoomRepo.instance.prepareGroupOrChannelShowNameWithAs()},c.pubkey,c.inserted_at,c.is_disappearing,c.burn_at,c.incompatible,c.chat_id,cr.type AS chat_type,COALESCE(gmr.role, cm.role, 0) AS role FROM ${Conversation.TABLE_NAME} AS c "
                    + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = c.pubkey "
                    + "LEFT JOIN ${GroupMember.TABLE_NAME} AS gmr ON gmr.id = c.chat_id AND gmr.pubkey = um.pubkey "
                    + "LEFT JOIN ${ChannelMember.TABLE_NAME} AS cm ON cm.id = c.chat_id AND cm.pubkey = c.pubkey "
                    + "LEFT JOIN ${ConversationRoom.TABLE_NAME} AS cr ON cr.id = c.chat_id "
                    + "WHERE c.id = '$id' ",
            DBConversationItemDto.allFields()
        )
    }

    fun queryConversationTeamItemDtoByFlow(id: String?): Flow<ConversationItemDto> {
        return safeFlowCall {
            queryConversationTeamItemDto(id) ?: throw DBException(false, -1, "data is null")
        }
    }

    private fun queryConversationTeamItemDto(id: String?): ConversationItemDto? {
        return getObject(
            "SELECT c.id,c.created_at,c.deleted_at,c.plaintext,c.parent_id,c.type,c.state,c.temp_id,c.extra,sm.avatar_url AS user_avatar,sm.name AS user_name,c.pubkey,c.inserted_at,c.is_disappearing,c.burn_at,c.incompatible,c.chat_id,cr.type AS chat_type,0 AS role FROM ${Conversation.TABLE_NAME} AS c "
                    + "LEFT JOIN ${ServerMetadata.TABLE_NAME} AS sm ON sm.id = c.pubkey AND sm.lang = '${Language.getExportLanguage()}' "
                    + "LEFT JOIN ${ConversationRoom.TABLE_NAME} AS cr ON cr.id = c.chat_id "
                    + "WHERE c.id = '$id' ",
            DBConversationItemDto.allFields()
        )
    }

    fun safeQueryConversationItemDto(id: String?): ConversationItemDto? {
        return safeCall { queryConversationItemDto(id) }
    }

    fun queryConversation(id: String?): Flow<Conversation?> {
        return safeFlowCall {
            get(id)
        }
    }

    fun queryConversationSync(id: String?): Conversation? {
        return safeCall {
            get(id)
        }
    }

    fun queryConversationByContactCardSync(): List<Conversation>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBConversation.allBindingFields(),
                tableName,
                DBConversation.type.eq(MessageType.CONTACT_CARD.value)
            )
        }
    }

    fun queryConversationByContactCard(
        roomId: String?,
        pubkey: String?,
    ): Flow<ConversationItemDto?> {
        return safeFlowCall {
            val data = getObject(
                "SELECT c.id,c.created_at,c.deleted_at,c.plaintext,c.parent_id,c.type,c.state,c.temp_id,c.extra,um.picture AS user_avatar,${ConversationRoomRepo.instance.prepareShowNameWithAs()},c.pubkey,c.inserted_at,c.is_disappearing,c.burn_at,c.incompatible,c.chat_id,cr.type AS chat_type,0 AS role FROM ${UserMetadata.TABLE_NAME} AS um "
                        + "JOIN ${Conversation.TABLE_NAME} AS c ON c.chat_id = '$roomId' AND c.type = ${MessageType.CONTACT_CARD.value} AND c.plaintext = '${
                    EncodingUtils.npubToNostrUri(
                        pubkey
                    )
                }' " + "LEFT JOIN ${ConversationRoom.TABLE_NAME} AS cr ON cr.id = c.chat_id ",
                DBConversationItemDto.allFields()
            )
            data
        }
    }

    private fun isDirectMessage(): Expression {
        return DBConversation.kind.`in`(
            listOf(
                Event.Kind.DIRECT_MESSAGE, Event.Kind.DIRECT_BURN_MESSAGE
            )
        )
    }

    private fun isChannelMessage(): Expression {
        return DBConversation.kind.eq(Event.Kind.CHANNEL_MESSAGE)
    }

    private fun isGroupMessage(): Expression {
        return DBConversation.kind.`in`(
            listOf(
                Event.Kind.MOSS_GROUP_MESSAGE,
                Event.Kind.MOSS_GROUP_BURN_MESSAGE
            )
        )
    }

    fun queryByTempId(chatId: String?, tempId: String?): Conversation? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBConversation.allBindingFields(),
                tableName,
                DBConversation.chatId.eq(chatId).and(DBConversation.tempId.eq(tempId))
                    .and(DBConversation.type.notEq(MessageType.RECALL.value))
            )
        }
    }

    fun updateByBatchBurnAt(burns: List<BurnDataRes>) {
        enqueueTask {
            executeTransition { h ->
                burns.forEach { b ->
                    val c = Conversation()
                    c.id = b.id
                    if (b.state == BurnResStatus.READ.value) {
                        c.burnAt = b.burnAt
                        h.updateObject(
                            c, DBConversation.burnAt, tableName, DBConversation.id.eq(c.id)
                        )
                    } else if (b.state == BurnResStatus.EXPIRED.value) {
                        deleteBySoft(b.id)
                    }
                }
                return@executeTransition true
            }
        }
    }

    /**
     * Scans for and soft-deletes expired disappearing messages.
     *
     * Note: messages whose extra is invalid JSON are skipped (ttl unknown), so they are never burned automatically.
     */
    fun updateBurnMessagesState() {
        enqueueTask {
            // Condition order must not change: SQLite short-circuits AND in written order without reordering, so json_valid(extra) must come
            // before json_extract(extra,...); otherwise invalid JSON throws malformed JSON, which getAllObjects
            // swallows and returns an empty list, so polling silently stops working, disappearing messages are never cleaned up, and nothing is logged.
            //
            // Query only id: the result is only used for soft deletion, avoiding reading plaintext/content/tags rows to build objects.
            // Note only id is valid in the returned Conversation; other fields are defaults, so don't read them in the loop below.
            val cs = getAllObjects(
                "SELECT id FROM $tableName WHERE is_disappearing = 1 AND deleted_at IS NULL AND json_valid(extra) = 1 AND burn_at BETWEEN (json_extract(extra, '$.ttl') + 1) AND ${MossSDK.getTimestamp()}",
                arrayOf(DBConversation.id)
            )
            cs.forEach { c ->
                deleteBySoftSync(c.id)
            }
        }
    }

    fun queryDMConversationsByPending(): List<Conversation>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBConversation.allBindingFields(),
                tableName,
                DBConversation.state.notEq(MessageSendState.SUCCESS.value).and(isDirectMessage())
            )
        }
    }


    fun queryChannelConversationsByPending(): List<Conversation>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBConversation.allBindingFields(),
                tableName,
                DBConversation.state.notEq(MessageSendState.SUCCESS.value).and(isChannelMessage())
            )
        }
    }

    fun queryGroupConversationsByPending(): List<Conversation>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBConversation.allBindingFields(),
                tableName,
                DBConversation.state.notEq(MessageSendState.SUCCESS.value).and(isGroupMessage())
            )
        }
    }

    fun updateTempConversationStatusFailed() {
        enqueueTask {
            val c = Conversation()
            c.state = MessageSendState.FAILED.value
            DB.getDB().updateObject(
                c,
                arrayOf(DBConversation.state),
                tableName,
                DBConversation.state.eq(MessageSendState.PENDING.value)
                    .and(DBConversation.kind.isNull)
            )
        }
    }

    fun queryDMAllByIncompatible(): List<Conversation>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBConversation.allBindingFields(),
                tableName,
                DBConversation.incompatible.eq(true).and(isDirectMessage())
            )
        }
    }

    fun queryGroupAllByIncompatible(): List<Conversation>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBConversation.allBindingFields(),
                tableName,
                DBConversation.incompatible.eq(true).and(isGroupMessage())
            )
        }
    }

    fun queryChannelAllByIncompatible(): List<Conversation>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBConversation.allBindingFields(),
                tableName,
                DBConversation.incompatible.eq(true)
                    .and(DBConversation.kind.eq(Event.Kind.CHANNEL_MESSAGE))
            )
        }
    }

    fun queryConversationRoomLatestMessage(roomId: String?, mpk: String?): Conversation? {
        roomId ?: return null
        mpk ?: return null
        return safeCall {
            DB.getDB().getFirstObject(
                DBConversation.allFields(),
                tableName,
                DBConversation.chatId.eq(roomId)
                    .and(DBConversation.pubkey.notEq(mpk)),
                DBConversation.createdAt.order(Order.Desc)
            )
        }
    }

}