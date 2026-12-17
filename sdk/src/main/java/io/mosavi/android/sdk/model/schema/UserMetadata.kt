package io.mosavi.android.sdk.model.schema

import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import com.tencent.wcdb.WCDBField
import com.tencent.wcdb.WCDBTableCoding

@WCDBTableCoding
open class UserMetadata {

    @WCDBField(isPrimary = true)
    var pubkey: String? = null

    @WCDBField
    var name: String? = null

    @WCDBField(columnName = "display_name")
    var displayName: String? = null

    @WCDBField
    var picture: String? = null

    @WCDBField
    var about: String? = null

    @WCDBField
    var gender: String? = null

    @WCDBField
    var location: String? = null

    @WCDBField
    var website: String? = null

    @WCDBField
    var banner: String? = null

    @WCDBField
    var deleted: Boolean = false

    @WCDBField(columnName = "created_at")
    var createdAt: Long = 0

    @WCDBField
    var alias: String? = null

    @WCDBField
    var remark: String? = null

    @WCDBField(columnName = "last_fetch_at",)
    var lastFetchAt: Long = 0

    companion object {
        const val TABLE_NAME = "user_metadata"
    }

    fun getNpub(): String {
        return pubkey?.let { EncodingUtils.hexToNpub(it) } ?: run { "" }
    }

    fun getShowName(): String {
        return if (alias.isNullOrEmpty()) {
            getRealName()
        } else {
            alias.toString()
        }
    }

    fun getRealName(): String {
        return if (displayName.isNullOrEmpty()) {
            if (name.isNullOrEmpty()) {
                EncodingUtils.pubkeyShortKey(pubkey)
            } else {
                name.toString()
            }
        } else {
            displayName.toString()
        }
    }
}