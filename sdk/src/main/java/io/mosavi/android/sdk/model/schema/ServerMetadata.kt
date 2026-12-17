package io.mosavi.android.sdk.model.schema

import com.tencent.wcdb.MultiIndexes
import com.tencent.wcdb.WCDBField
import com.tencent.wcdb.WCDBTableCoding

@WCDBTableCoding(
    multiIndexes = [MultiIndexes(columns = ["id", "lang"])]
)
class ServerMetadata {

    @WCDBField
    var id: String? = null

    @WCDBField
    var lang: String? = null

    @WCDBField
    var name: String? = null

    @WCDBField
    var description: String? = null

    @WCDBField(columnName = "avatar_url")
    var avatarUrl: String? = null

    @WCDBField
    var type: String? = null

    @WCDBField(columnName = "name_latin")
    var nameLatin: String? = null

    @WCDBField(columnName = "name_color")
    var nameColor: String? = null

    @WCDBField(columnName = "created_at")
    var createdAt: Long = 0

    @WCDBField(columnName = "updated_at")
    var updatedAt: Long = 0

    companion object {
        const val TABLE_NAME = "server_metadata"
    }
}