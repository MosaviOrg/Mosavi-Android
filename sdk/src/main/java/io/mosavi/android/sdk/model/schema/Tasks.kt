package io.mosavi.android.sdk.model.schema

import com.tencent.wcdb.WCDBField
import com.tencent.wcdb.WCDBTableCoding

/**
 * Task table
 *  1. Stores data when the burn-after-reading open API fails
 */
@WCDBTableCoding
class Tasks {

    @WCDBField(isAutoIncrement = true, isPrimary = true)
    var id: Int = 0

    @WCDBField
    var uuid: String? = null

    @WCDBField
    var type: Int = 0

    @WCDBField
    var params: String? = null

    @WCDBField
    var status: Int = 0

    @WCDBField(columnName = "created_at")
    var createdAt: Long = 0L

    companion object {
        const val TABLE_NAME = "tasks"
    }
}