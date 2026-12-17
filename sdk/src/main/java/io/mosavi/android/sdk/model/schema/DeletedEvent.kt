package io.mosavi.android.sdk.model.schema

import com.tencent.wcdb.WCDBField
import com.tencent.wcdb.WCDBTableCoding

@WCDBTableCoding
class DeletedEvent {

    /**
     * Original event ID
     */
    @WCDBField
    var id: String? = null

    /**
     * Event time
     */
    @WCDBField(columnName = "created_at")
    var createdAt: Long? = null

    companion object {
        const val TABLE_NAME = "deleted_event"
    }
}