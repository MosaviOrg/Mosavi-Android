package io.mosavi.android.sdk.model.schema

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.nostr.model.RelationShipState
import com.tencent.wcdb.MultiIndexes
import com.tencent.wcdb.WCDBField
import com.tencent.wcdb.WCDBTableCoding

@WCDBTableCoding(
    multiIndexes = [MultiIndexes(columns = ["pubkey"])]
)
class Contact {

    @WCDBField
    var pubkey: String? = null

    @WCDBField
    var type: String? = null

    @WCDBField(columnName = "name_latin")
    var nameLatin: String? = null

    companion object {
        const val TABLE_NAME = "contact"
    }

}

@WCDBTableCoding(
    multiIndexes = [MultiIndexes(columns = ["target_key", "source_key"])]
)
open class ContactRelationship {

    @WCDBField(columnName = "source_key")
    var sourceKey: String? = null

    @WCDBField(columnName = "target_key")
    var targetKey: String? = null

    @WCDBField
    var type: String? = null

    @WCDBField
    var state: String? = null

    @WCDBField
    var text: String? = null

    @WCDBField(columnName = "state_time")
    var stateTime: Long = 0

    @WCDBField
    var deleted: Boolean = false

    @WCDBField(columnName = "deleted_time")
    var deletedTime: Long = 0

    @WCDBField
    var blocked: Boolean = false

    @WCDBField(columnName = "blocked_time")
    var blockedTime: Long = 0

    /** created_at of the 39301 event that wrote this row, used to discard older events arriving later; 0 for legacy data */
    @WCDBField(columnName = "event_created_at")
    var eventCreatedAt: Long = 0

    companion object {
        const val TABLE_NAME = "contact_relation_ship"
    }

    fun isExpired(): Boolean {
        return state == RelationShipState.APPLY.value && stateTime < MossSDK.getTimestamp() - 60 * 60 * 24 * 3
    }
}