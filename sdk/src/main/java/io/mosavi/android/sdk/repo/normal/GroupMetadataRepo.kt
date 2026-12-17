package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.model.dto.DBGroupMetadataDto
import io.mosavi.android.sdk.model.dto.GroupMetadataDto
import io.mosavi.android.sdk.model.req.VersionNumberReq
import io.mosavi.android.sdk.model.schema.DBGroupMetadata
import io.mosavi.android.sdk.model.schema.GroupMember
import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.model.schema.SearchContact
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.group.DBGroupMetadataObserver
import io.mosavi.android.sdk.repo.normal.callback.group.GroupMetadataOperateCallback
import io.mosavi.android.sdk.repo.search.SearchContactRepo
import com.tencent.wcdb.core.Handle

class GroupMetadataRepo(
    override val tableName: String,
    override val observer: DBGroupMetadataObserver,
) : BaseRepo<GroupMetadata, GroupMetadataOperateCallback>() {

    companion object {
        val instance = GroupMetadataRepo(GroupMetadata.TABLE_NAME, DBGroupMetadataObserver())
    }

    fun createOrUpdate(gm: GroupMetadata) {
        enqueueTask {
            val data = get(gm.id)
            if (data == null) {
                create(gm)
                createSearch(gm.id, gm.name, gm.remark)
            } else if (gm.metadataVer > data.metadataVer) {
                update(gm)
                createSearch(gm.id, gm.name, gm.remark)
            }
        }
    }

    private fun createSearch(groupId: String?, groupName: String?, remark: String?) {
        val s = SearchContact().apply {
            id = groupId
            this.groupId = groupId
            name = groupName
            alias = remark
            this.groupAlias = ""
            type = SearchContact.TYPE_GROUP
        }
        SearchContactRepo.instance.createOrUpdate(s)
    }

    private fun update(data: GroupMetadata) {
        DB.getDB().updateObject(
            data, DBGroupMetadata.allBindingFields(), tableName, DBGroupMetadata.id.eq(data.id)
        )
        observer.onUpdate(data)
    }

    private fun create(event: GroupMetadata) {
        DB.getDB().insertObject(event, DBGroupMetadata.allBindingFields(), tableName)
        observer.onCreate(event)
    }

    private fun get(id: String?): GroupMetadata? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBGroupMetadata.allBindingFields(), tableName, DBGroupMetadata.id.eq(id)
            )
        }
    }

    fun queryDtoSync(id: String?): GroupMetadataDto? {
        return safeCall {
            getObject(
                "SELECT (SELECT COUNT(*) FROM ${GroupMember.TABLE_NAME} WHERE id = '$id') AS count,* FROM $tableName WHERE id = '$id'",
                DBGroupMetadataDto.allFields()
            )
        }
    }

    fun querySync(id: String?): GroupMetadata? {
        return get(id)
    }

    fun queryAllSavedDtoSync(): List<GroupMetadataDto>? {
        return safeCall {
            getAllObjects(
                "SELECT (SELECT COUNT(*) FROM ${GroupMember.TABLE_NAME} WHERE id = gmd.id) AS count,* FROM $tableName AS gmd " + "WHERE gmd.save_to_contacts = 1 AND gmd.created_at > 0 " + "ORDER BY gmd.created_at DESC",
                DBGroupMetadataDto.allBindingFields()
            )
        }
    }

    fun queryAllSavedDtoFilterInvalidSync(pubkey: String?): List<GroupMetadataDto>? {
        return safeCall {
            getAllObjects(
                "SELECT (SELECT COUNT(*) FROM ${GroupMember.TABLE_NAME} WHERE id = gmd.id) AS count,* FROM $tableName AS gmd " + "LEFT JOIN ${GroupMember.TABLE_NAME} AS gmr ON gmr.id = gmd.id AND gmr.pubkey = '${pubkey}' " + "WHERE gmd.save_to_contacts = 1 AND gmd.disbanded = 0 AND gmr.pubkey IS NOT NULL " + "ORDER BY gmd.created_at DESC",
                DBGroupMetadataDto.allBindingFields()
            )
        }
    }

    fun updateByMetaExtraInfo(
        groupId: String, remark: String, saveToContacts: Boolean, onScreenNames: Boolean
    ) {
        enqueueTask {
            val g = get(groupId)
            if (g != null) {
                g.apply {
                    id = groupId
                    this.saveToContacts = saveToContacts
                    this.onScreenNames = onScreenNames
                    this.remark = remark
                }
                DB.getDB().updateObject(
                    g, arrayOf(
                        DBGroupMetadata.saveToContacts,
                        DBGroupMetadata.onScreenNames,
                        DBGroupMetadata.remark
                    ), tableName, DBGroupMetadata.id.eq(groupId)
                )
                observer.onUpdate(g)
                createSearch(g.id, g.name, g.remark)
            }
        }
    }

    fun updateNoticeCheck(groupId: String?, time: Long) {
        enqueueTask {
            val data = GroupMetadata().apply {
                id = groupId
                noticeTime = time
            }
            DB.getDB().updateObject(
                data, arrayOf(
                    DBGroupMetadata.noticeTime,
                ), tableName, DBGroupMetadata.id.eq(groupId)
            )
            observer.onUpdate(data)
        }
    }

    fun updateMentionCheck(groupId: String?, time: Long) {
        enqueueTask {
            val data = GroupMetadata().apply {
                id = groupId
                mentionTime = time
            }
            DB.getDB().updateObject(
                data, arrayOf(
                    DBGroupMetadata.mentionTime,
                ), tableName, DBGroupMetadata.id.eq(groupId)
            )
        }
    }

    fun updateMarkWhenConversationInQueue(groupId: String?, callback: (() -> Unit)? = null) {
        enqueueTask {
            updateMarkWhenConversation(groupId, callback)
        }
    }

    private fun updateMarkWhenConversation(
        groupId: String?, callback: (() -> Unit)? = null
    ) {
        val meta = querySync(groupId)
        // Leaving the conversation marks the current group notice as read (records that the current notice has been viewed).
        // Mentions are not handled here: mentionTime is always the @ message's createdAt and is cleared naturally when entering the chat advances last_readed_at;
        // writing ct here would make mention_time > last_readed_at always true and cause false @ notifications.
        val noticeAt = meta?.groupNotice()?.createdAt ?: 0
        val noticeUnread = noticeAt > (meta?.noticeTime ?: 0)
        if (noticeUnread) {
            val data = GroupMetadata().apply {
                id = groupId
                noticeTime = noticeAt
            }
            DB.getDB().updateObject(
                data, arrayOf(
                    DBGroupMetadata.noticeTime,
                ), tableName, DBGroupMetadata.id.eq(groupId)
            )
            observer.onUpdate(data)
        } else {
            callback?.invoke()
        }
    }

    fun queryVersions(groupId: String?): VersionNumberReq {
        return safeCall {
            val metaVer = DB.getDB().getFirstObject(
                DBGroupMetadata.allBindingFields(), tableName, DBGroupMetadata.id.eq(groupId)
            )?.metadataVer ?: 0
            val genKeyVer = GroupKeyRepo.instance.queryGroupGenkeyVer(groupId) ?: 0
            val memberVer = GroupMemberRepo.instance.queryGroupMemberVer(groupId) ?: 0
            VersionNumberReq(genKeyVer, metaVer, memberVer)
        } ?: VersionNumberReq(0, 0, 0)
    }

    fun updateGroupDisband(groupId: String, metadataVer: Long, h: Handle? = null): GroupMetadata {
        val gm = GroupMetadata()
        gm.id = groupId
        gm.disbanded = true
        gm.metadataVer = metadataVer
        withHandle(h) { r ->
            r.updateObject(
                gm,
                arrayOf(DBGroupMetadata.disbanded, DBGroupMetadata.metadataVer),
                tableName,
                DBGroupMetadata.id.eq(groupId)
            )
            if (h == null) {
                observer.onDelete(gm)
            }
        }
        return gm
    }

    fun notifyOnDelete(gmd: GroupMetadata?) {
        gmd ?: return
        observer.onDelete(gmd)
    }

    fun updateGroupMetadataVer(groupId: String, metadataVer: Long) {
        enqueueTask {
            val gm = GroupMetadata()
            gm.id = groupId
            gm.metadataVer = metadataVer
            DB.getDB().updateObject(
                gm, DBGroupMetadata.metadataVer, tableName,
                DBGroupMetadata.id.eq(groupId)
            )
        }
    }
}
