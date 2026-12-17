package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.model.schema.DBDeletedEvent
import io.mosavi.android.sdk.model.schema.DeletedEvent
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.deletedevent.DBDeletedEventObserver
import io.mosavi.android.sdk.repo.normal.callback.deletedevent.DeletedEventOperateCallback
import com.tencent.wcdb.winq.Order

class DeletedEventRepo(
    override val tableName: String,
    override val observer: DBDeletedEventObserver,
) : BaseRepo<DeletedEvent, DeletedEventOperateCallback>() {

    companion object {
        val instance = DeletedEventRepo(DeletedEvent.TABLE_NAME, DBDeletedEventObserver())
    }

    fun createOrUpdate(event: DeletedEvent, isDelete: Boolean = false) {
        enqueueTask {
            val data = get(event.id)
            if (data == null) {
                create(event)
                if (isDelete) {
                    ConversationRepo.instance.deleteBySoft(event.id)
                } else {
                    ConversationRepo.instance.recall(event.id)
                }
                observer.onCreate(event)
            }
        }
    }

    fun get(id: String?): DeletedEvent? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBDeletedEvent.allFields(), tableName, DBDeletedEvent.id.eq(id)
            )
        }
    }

    private fun create(event: DeletedEvent) {
        DB.getDB().insertObject(event, DBDeletedEvent.allBindingFields(), tableName)
    }

    fun queryLast(): DeletedEvent? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBDeletedEvent.allFields(), tableName, DBDeletedEvent.createdAt.order(Order.Desc)
            )
        }
    }
}