package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.model.schema.DBMomentsInteraction
import io.mosavi.android.sdk.model.schema.MomentsInteraction
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.moments.DBInteractionObserver
import io.mosavi.android.sdk.repo.normal.moments.InteractionCallback
import com.tencent.wcdb.winq.Order
import kotlinx.coroutines.flow.Flow

class MomentsInteractionRepo(
    override val tableName: String,
    override val observer: DBInteractionObserver,
) : BaseRepo<MomentsInteraction, InteractionCallback>() {

    companion object {
        val instance =
            MomentsInteractionRepo(MomentsInteraction.TABLE_NAME, DBInteractionObserver())
    }

    fun createOrUpdate(event: MomentsInteraction) {
        enqueueTask {
            val data = get(event.id)
            if (data == null && event.deletedAt != null) {
                return@enqueueTask
            }
            if (data == null) {
                create(event)
            } else {
                event.insertedAt = data.insertedAt
                update(event)
            }
        }
    }

    private fun get(id: String?): MomentsInteraction? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBMomentsInteraction.allBindingFields(), tableName, DBMomentsInteraction.id.eq(id)
            )
        }
    }

    private fun update(data: MomentsInteraction) {
        DB.getDB().updateObject(
            data,
            DBMomentsInteraction.allBindingFields(),
            tableName,
            DBMomentsInteraction.id.eq(data.id)
        )
        observer.onUpdate(data)
    }

    private fun create(event: MomentsInteraction) {
        DB.getDB().insertObject(event, DBMomentsInteraction.allBindingFields(), tableName)
        observer.onCreate(event)
    }

    fun queryAllByPage(
        time: Long,
        limit: Long = ConversationRepo.DEFAULT_PAGE_SIZE.toLong()
    ): Flow<List<MomentsInteraction>?> {
        return safeFlowCall {
            DB.getDB().getAllObjects(
                DBMomentsInteraction.allFields(),
                tableName,
                DBMomentsInteraction.insertedAt.lt(time),
                DBMomentsInteraction.insertedAt.order(Order.Desc),
                limit
            )
        }
    }

    fun queryNewByPage(
        indexTime: Long,
        readTime: Long,
        limit: Long = ConversationRepo.DEFAULT_PAGE_SIZE.toLong()
    ): Flow<List<MomentsInteraction>?> {
        return safeFlowCall {
            DB.getDB().getAllObjects(
                DBMomentsInteraction.allFields(),
                tableName,
                DBMomentsInteraction.insertedAt.gt(readTime)
                    .and(DBMomentsInteraction.insertedAt.lt(indexTime)),
                DBMomentsInteraction.insertedAt.order(Order.Desc),
                limit
            )
        }
    }

    fun queryAllUnreadNew(readTime: Long): List<MomentsInteraction>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBMomentsInteraction.allFields(),
                tableName,
                DBMomentsInteraction.insertedAt.gt(readTime),
                DBMomentsInteraction.insertedAt.order(Order.Desc),
            )
        }
    }
}