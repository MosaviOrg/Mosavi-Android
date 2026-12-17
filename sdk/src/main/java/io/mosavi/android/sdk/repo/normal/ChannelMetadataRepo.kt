package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.model.dto.ChannelMarkDto
import io.mosavi.android.sdk.model.dto.DBChannelMarkDto
import io.mosavi.android.sdk.model.schema.ChannelMember
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.model.schema.DBChannelMetadata
import io.mosavi.android.sdk.model.schema.SearchContact
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver
import io.mosavi.android.sdk.repo.normal.callback.channel.ChannelMetadataObserver
import io.mosavi.android.sdk.repo.normal.callback.channel.ChannelMetadataOperateCallback
import io.mosavi.android.sdk.repo.search.SearchContactRepo

class ChannelMetadataRepo(
    override val tableName: String,
    override val observer: DBBaseObserver<ChannelMetadata, ChannelMetadataOperateCallback>
) : BaseRepo<ChannelMetadata, ChannelMetadataOperateCallback>() {

    companion object {
        val instance = ChannelMetadataRepo(
            tableName = ChannelMetadata.TABLE_NAME, observer = ChannelMetadataObserver()
        )
    }

    fun createOrUpdate(metadata: ChannelMetadata) {
        enqueueTask {
            val old = get(metadata.id)
            if (old == null) {
                metadata.saveToContacts = false
                metadata.onScreenNames = true
                create(metadata)
            } else {
                // update overwrites everything via allFields(), so the following data must be carried over explicitly or each metadata sync would reset it.
                metadata.saveToContacts = old.saveToContacts
                metadata.onScreenNames = old.onScreenNames
                metadata.remark = old.remark
                metadata.mentionTime = old.mentionTime
                // lastReadNoticeAt is "when the user viewed the notice"; it is written only when opening the notice details and must not be overwritten by metadata sync.
                metadata.lastReadNoticeAt = old.lastReadNoticeAt
                update(metadata)
            }
        }
    }

    fun markDisbanded(id: String?) {
        enqueueTask {
            val old = get(id)
            if (old != null) {
                old.disbanded = true
                DB.getDB().updateObject(
                    old,
                    DBChannelMetadata.allFields(),
                    tableName,
                    DBChannelMetadata.id.eq(old.id)
                )
                observer.onDelete(old)
            }
        }
    }

    private fun create(metadata: ChannelMetadata) {
        DB.getDB().insertObject(metadata, DBChannelMetadata.allFields(), tableName)
        observer.onCreate(metadata)
    }

    private fun update(metadata: ChannelMetadata) {
        DB.getDB().updateObject(
            metadata, DBChannelMetadata.allFields(), tableName, DBChannelMetadata.id.eq(metadata.id)
        )
        observer.onUpdate(metadata)
    }

    fun createSearch(groupId: String?, groupName: String?, remark: String?) {
        val s = SearchContact().apply {
            id = groupId
            this.groupId = groupId
            name = groupName
            alias = remark
            this.groupAlias = ""
            type = SearchContact.TYPE_CHANNEL
        }
        SearchContactRepo.instance.createOrUpdate(s)
    }

    private fun get(id: String?): ChannelMetadata? {
        return DB.getDB()
            .getFirstObject(DBChannelMetadata.allFields(), tableName, DBChannelMetadata.id.eq(id))
    }

    fun query(id: String?): ChannelMetadata? {
        return safeCall { get(id) }
    }

    fun querySaveContactAll(): List<ChannelMetadata>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBChannelMetadata.allFields(), tableName, DBChannelMetadata.saveToContacts.eq(true)
            )
        }
    }

    fun updateByMetaExtraInfo(
        channelId: String, remark: String, saveToContacts: Boolean, onScreenNames: Boolean
    ) {
        enqueueTask {
            val g = get(channelId)
            if (g != null) {
                g.apply {
                    id = channelId
                    this.saveToContacts = saveToContacts
                    this.onScreenNames = onScreenNames
                    this.remark = remark
                }
                DB.getDB().updateObject(
                    g, arrayOf(
                        DBChannelMetadata.saveToContacts,
                        DBChannelMetadata.onScreenNames,
                        DBChannelMetadata.remark
                    ), tableName, DBChannelMetadata.id.eq(channelId)
                )
                observer.onUpdate(g)
                ConversationRoomRepo.instance.safeQuery(channelId)?.chatting.let { chatting ->
                    if (chatting == true) {
                        createSearch(g.id, g.name, g.remark)
                    }
                }
            }
        }
    }

    /**
     * Queries the list of channel marker info
     * @param mpk current user's public key
     * @param ids list of channel IDs
     */
    fun queryChannelMarkByIds(mpk: String, ids: List<String?>): List<ChannelMarkDto>? {
        if (ids.isEmpty()) return emptyList()
        return safeCall {
            getAllObjects(
                "SELECT cm.id,cmm.is_hidden AS member_hidden,cmm.role AS member_role,cm.all_muted,cm.member_count FROM $tableName AS cm "
                        + "LEFT JOIN ${ChannelMember.TABLE_NAME} AS cmm ON cm.id = cmm.id AND cmm.pubkey = '$mpk' "
                        + "WHERE cm.id IN (${ids.joinToString(",") { "'$it'" }})",
                DBChannelMarkDto.allFields()
            )
        }
    }

    fun updateNoticeCheck(channelId: String?, time: Long) {
        enqueueTask {
            channelId ?: return@enqueueTask
            val data = ChannelMetadata().apply {
                id = channelId
                lastReadNoticeAt = time
            }
            DB.getDB().updateObject(
                data, arrayOf(
                    DBChannelMetadata.lastReadNoticeAt,
                ), tableName, DBChannelMetadata.id.eq(channelId)
            )
            observer.onUpdate(data)
        }
    }

    fun updateMentionCheck(channelId: String?, time: Long) {
        enqueueTask {
            channelId ?: return@enqueueTask
            val data = ChannelMetadata().apply {
                id = channelId
                mentionTime = time
            }
            DB.getDB().updateObject(
                data, arrayOf(
                    DBChannelMetadata.mentionTime,
                ), tableName, DBChannelMetadata.id.eq(channelId)
            )
        }
    }

    fun updateMarkWhenConversationInQueue(channelId: String?, callback: (() -> Unit)? = null) {
        enqueueTask {
            updateMarkWhenConversation(channelId, callback)
        }
    }

    private fun updateMarkWhenConversation(
        channelId: String?, callback: (() -> Unit)? = null
    ) {
        channelId ?: return
        val meta = query(channelId)
        // Leaving the conversation marks the current channel notice as read (records that the current notice has been viewed).
        // Mentions are not handled here: mentionTime is always the @ message's createdAt and is cleared naturally when entering the chat advances last_readed_at;
        // writing ct here would make mention_time > last_readed_at always true and cause false @ notifications.
        val noticeAt = meta?.channelNotice()?.createdAt ?: 0
        val noticeUnread = noticeAt > (meta?.lastReadNoticeAt ?: 0)
        if (noticeUnread) {
            val data = ChannelMetadata().apply {
                id = channelId
                lastReadNoticeAt = noticeAt
            }
            DB.getDB().updateObject(
                data, arrayOf(
                    DBChannelMetadata.lastReadNoticeAt,
                ), tableName, DBChannelMetadata.id.eq(channelId)
            )
            observer.onUpdate(data)
        } else {
            callback?.invoke()
        }
    }

}
