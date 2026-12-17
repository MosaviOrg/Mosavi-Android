package io.mosavi.android.sdk.model.schema

import com.tencent.wcdb.WCDBField
import com.tencent.wcdb.WCDBTableCoding

@WCDBTableCoding
class MomentsInteraction {

    companion object {
        const val TABLE_NAME = "moments_interaction"
    }

    @WCDBField
    var id: String? = null

    @WCDBField(columnName = "author_pubkey")
    var authorPubkey: String? = null

    @WCDBField(columnName = "post_id")
    var postId: String? = null

    /**
     * `reply` or `like`
     */
    @WCDBField
    var type: String? = null

    @WCDBField
    var post: String? = null

    /**
     * Optional JSON string
     */
    @WCDBField
    var likes: String? = null

    /**
     * Optional JSON string
     */
    @WCDBField
    var reply: String? = null

    /**
     * Time the data was stored, in milliseconds; used for sorting and paginated queries
     */
    @WCDBField(columnName = "inserted_at")
    var insertedAt: Long = 0

    var deletedAt: Long? = null
}