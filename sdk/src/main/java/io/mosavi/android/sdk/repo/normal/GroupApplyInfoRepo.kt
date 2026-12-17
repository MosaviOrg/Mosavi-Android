package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.model.schema.DBGroupApplyInfo
import io.mosavi.android.sdk.model.schema.GroupApplyInfo
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.group.DBGroupApplyInfoObserver
import io.mosavi.android.sdk.repo.normal.callback.group.GroupApplyInfoOperateCallback

class GroupApplyInfoRepo(
    override val tableName: String,
    override val observer: DBGroupApplyInfoObserver,
) : BaseRepo<GroupApplyInfo, GroupApplyInfoOperateCallback>() {

    companion object {
        val instance = GroupApplyInfoRepo(GroupApplyInfo.TABLE_NAME, DBGroupApplyInfoObserver())
    }

    fun createOrUpdate(event: GroupApplyInfo) {
        enqueueTask {
            val data = get(event)
            if (data == null) {
                create(event)
            } else {
                update(event)
            }
        }
    }

    private fun get(ga: GroupApplyInfo): GroupApplyInfo? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBGroupApplyInfo.allBindingFields(),
                tableName,
                DBGroupApplyInfo.id.eq(ga.id)
            )
        }
    }

    private fun create(event: GroupApplyInfo) {
        DB.getDB().insertObject(event, DBGroupApplyInfo.allBindingFields(), tableName)
        observer.onCreate(event)
    }

    private fun update(data: GroupApplyInfo) {
        DB.getDB().updateObject(
            data,
            DBGroupApplyInfo.allBindingFields(),
            tableName,
            DBGroupApplyInfo.id.eq(data.id)
        )
        observer.onUpdate(data)
    }


    fun safeQuery(groupId: String): GroupApplyInfo? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBGroupApplyInfo.allFields(),
                tableName,
                DBGroupApplyInfo.id.eq(groupId)
            )
        }
    }

    fun safeQueryPendingCount(groupId: String): Int {
        return safeCall {
            val readAt = ConversationRoomRepo.instance.safeQuery(groupId)?.lastReadedAt ?: 0
            DB.getDB().getFirstObject(
                DBGroupApplyInfo.allFields(),
                tableName,
                DBGroupApplyInfo.id.eq(groupId).and(DBGroupApplyInfo.latestApplyAt.gt(readAt))
            )
        }?.pendingCount ?: 0
    }

    fun clearAll() {
        return enqueueTask {
            DB.getDB().deleteObjects(tableName)
        }
    }

}