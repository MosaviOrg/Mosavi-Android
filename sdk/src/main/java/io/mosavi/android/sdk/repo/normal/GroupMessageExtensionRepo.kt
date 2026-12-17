package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.model.schema.DBGroupMessageExtension
import io.mosavi.android.sdk.model.schema.GroupMessageExtension
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.group.DBGroupMessageExtensionObserver
import io.mosavi.android.sdk.repo.normal.callback.group.GroupMessageExtensionOperateCallback

class GroupMessageExtensionRepo(
    override val tableName: String,
    override val observer: DBGroupMessageExtensionObserver,
) : BaseRepo<GroupMessageExtension, GroupMessageExtensionOperateCallback>() {

    companion object {
        val instance = GroupMessageExtensionRepo(
            GroupMessageExtension.TABLE_NAME, DBGroupMessageExtensionObserver()
        )
    }

    fun create(msg: GroupMessageExtension) {
        enqueueTask {
            val data = get(msg.rumorId)
            if (data == null) {
                DB.getDB().insertObject(
                    msg, DBGroupMessageExtension.allBindingFields(), tableName
                )
                observer.onCreate(msg)
            }
        }
    }

    private fun get(rumorId: String?): GroupMessageExtension? {
        return DB.getDB().getFirstObject(
            DBGroupMessageExtension.allFields(),
            tableName,
            DBGroupMessageExtension.rumorId.eq(rumorId)
        )
    }

    fun query(rumorId: String): GroupMessageExtension? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBGroupMessageExtension.allFields(),
                tableName,
                DBGroupMessageExtension.rumorId.eq(rumorId)
            )
        }
    }

    fun queryAllByRumorId(rumorIds: List<String>): List<GroupMessageExtension>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBGroupMessageExtension.allFields(),
                tableName,
                DBGroupMessageExtension.rumorId.`in`(rumorIds)
            )
        }
    }

    fun queryAllByGiftWrapperId(giftWrapperIds: List<String>): List<GroupMessageExtension>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBGroupMessageExtension.allFields(),
                tableName,
                DBGroupMessageExtension.giftWrapperId.`in`(giftWrapperIds)
            )
        }
    }

    fun queryByGiftWrapperId(giftWrapperId: String): GroupMessageExtension? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBGroupMessageExtension.allFields(),
                tableName,
                DBGroupMessageExtension.giftWrapperId.eq(giftWrapperId)
            )
        }
    }

}