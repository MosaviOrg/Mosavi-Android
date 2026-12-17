package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.model.schema.ConversationRoomMetadata
import io.mosavi.android.sdk.model.schema.DBConversationRoomMetadata
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.conversationroom.ConversationRoomMetadataOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.conversationroom.DBConversationRoomMetadataObserver
import com.tencent.wcdb.winq.Order

class ConversationRoomMetadataRepo
    (
    override val tableName: String,
    override val observer: DBConversationRoomMetadataObserver,
) : BaseRepo<ConversationRoomMetadata, ConversationRoomMetadataOperateCallback>() {

    companion object {
        val instance = ConversationRoomMetadataRepo(
            ConversationRoomMetadata.TABLE_NAME, DBConversationRoomMetadataObserver()
        )
    }

    fun createOrUpdate(c: ConversationRoomMetadata) {
        enqueueTask {
            val data = get(c.id)
            if (data != null) {
                if (c.barCreatedAt > data.barCreatedAt) {
                    updateBar(c)
                } else if (c.barCreatedAt == data.barCreatedAt && (c.barEventId
                        ?: "") > (data.barEventId ?: "")
                ) {
                    updateBar(c)
                }
            } else {
                create(c)
            }
        }
    }

    private fun get(id: String?): ConversationRoomMetadata? {
        return DB.getDB().getFirstObject(
            DBConversationRoomMetadata.allFields(), tableName, DBConversationRoomMetadata.id.eq(id)
        )
    }

    private fun create(c: ConversationRoomMetadata) {
        DB.getDB().insertObject(
            c, DBConversationRoomMetadata.allBindingFields(), tableName
        )
        observer.onCreate(c)
    }

    private fun updateBar(c: ConversationRoomMetadata) {
        DB.getDB().updateObject(
            c, arrayOf(
                DBConversationRoomMetadata.barType,
                DBConversationRoomMetadata.barTTL,
                DBConversationRoomMetadata.barCreatedAt,
                DBConversationRoomMetadata.barEventId
            ), tableName, DBConversationRoomMetadata.id.eq(c.id)
        )
        observer.onUpdate(c)
    }

    fun query(id: String?): ConversationRoomMetadata? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBConversationRoomMetadata.allFields(),
                tableName,
                DBConversationRoomMetadata.id.eq(id)
            )
        }
    }

    fun queryMinTTL(): ConversationRoomMetadata? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBConversationRoomMetadata.allFields(),
                tableName,
                DBConversationRoomMetadata.barTTL.gt(0),
                DBConversationRoomMetadata.barTTL.order(Order.Asc)
            )
        }
    }

    fun queryLastBurnConfig(): ConversationRoomMetadata? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBConversationRoomMetadata.allFields(),
                tableName,
                DBConversationRoomMetadata.barCreatedAt.order(Order.Desc)
            )
        }
    }

}
