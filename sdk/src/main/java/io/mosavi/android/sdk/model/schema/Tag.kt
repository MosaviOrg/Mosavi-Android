package io.mosavi.android.sdk.model.schema

import com.tencent.wcdb.WCDBField
import com.tencent.wcdb.WCDBTableCoding

@WCDBTableCoding
class ContactTag {
    @WCDBField
    var pubkey: String? = null

    @WCDBField
    var tag: String? = null

    companion object {
        const val TABLE_NAME = "contact_tag"
    }
}