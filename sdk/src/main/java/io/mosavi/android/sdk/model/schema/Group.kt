package io.mosavi.android.sdk.model.schema

import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.model.GroupMemberRole
import io.mosavi.android.sdk.nostr.model.GroupNotice
import io.mosavi.android.sdk.util.fromJson
import com.tencent.wcdb.MultiIndexes
import com.tencent.wcdb.WCDBField
import com.tencent.wcdb.WCDBTableCoding

@WCDBTableCoding
open class GroupMetadata {

    companion object {
        const val TABLE_NAME = "group_metadata"
    }

    @WCDBField(isPrimary = true)
    var id: String? = null

    @WCDBField
    var name: String? = null

    @WCDBField
    var notice: String? = null

    @WCDBField
    var remark: String? = null

    @WCDBField(columnName = "created_at")
    var createdAt: Long = 0

    @WCDBField(columnName = "save_to_contacts")
    var saveToContacts: Boolean = false

    @WCDBField(columnName = "on_screen_names")
    var onScreenNames: Boolean = false

    @WCDBField(columnName = "require_review")
    var requireReview: Boolean = false

    @WCDBField
    var picture: String? = null

    @WCDBField(columnName = "notice_time")
    var noticeTime: Long = 0

    @WCDBField(columnName = "mention_time")
    var mentionTime: Long = 0

    @WCDBField
    var disbanded: Boolean = false

    /**
     * Minimum app version supported by the group
     */
    @WCDBField
    var version: String? = null

    /**
     * Group metadata version number
     */
    @WCDBField(columnName = "metadata_ver")
    var metadataVer: Long = 0

    /**
     * Group encryption public key, used to decrypt name, picture and notice
     */
    @WCDBField(columnName = "encrypt_pubkey")
    var encryptPubkey: String? = null

    /**
     * 2D array [ [ string ] ] of encrypted group metadata JSON data
     */
    @WCDBField(columnName = "encrypted_metadata")
    var encryptedMetadata: String? = null

    fun groupNotice(): GroupNotice? {
        try {
            return if (notice.isNullOrEmpty()) null else notice?.fromJson<GroupNotice>()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    fun groupName(): String? {
        val res = if (remark.isNullOrEmpty()) name else remark
        return if (res.isNullOrEmpty()) {
            if (id.isNullOrEmpty()) {
                null
            } else {
                EncodingUtils.npubShortKey(id ?: "")
            }
        } else {
            res
        }
    }
}

@WCDBTableCoding(
    // Covers key lookup by gen pubkey (queryKey / queryNormalKeyByPubKeySync): equality lookup of a single row, only 1 row fetched from the table.
    //
    // Do not add (id, genkey_ver) again: it was tried and measured slower. queryHasMeAllGroupRecentFiveGenkeysSync needs
    // g.* across the whole table, but that index only has two columns, so SQLite swaps a sequential scan for an index scan + per-row random lookups, and the window function's
    // sort is not eliminated either (EXPLAIN still shows TEMP B-TREE). Measured on device: 64ms → 141ms.
    multiIndexes = [MultiIndexes(columns = ["pubkey"])]
)
class GroupKey {

    companion object {
        const val TABLE_NAME = "group_key"
    }

    @WCDBField
    var id: String? = null

    @WCDBField
    var pubkey: String? = null

    @WCDBField
    var privkey: String? = null

    @WCDBField(columnName = "genkey_ver")
    var genkeyVer: Long = 0
}

@WCDBTableCoding(
    multiIndexes = [MultiIndexes(columns = ["id", "pubkey"])]
)
class GroupMember {

    companion object {
        const val TABLE_NAME = "group_member"
    }

    @WCDBField
    var id: String? = null

    @WCDBField
    var pubkey: String? = null

    @WCDBField
    var alias: String? = null

    @WCDBField
    var role: Int = GroupMemberRole.NORMAL.value

    @WCDBField(columnName = "name_latin")
    var nameLatin: String? = null

    /**
     * Member sort index
     */
    @WCDBField(columnName = "order_index")
    var orderIndex: Long = 0

    /**
     * Member info version number
     */
    @WCDBField(columnName = "member_ver")
    var memberVer: Long = 0

}

@WCDBTableCoding(
    multiIndexes = [MultiIndexes(columns = ["id"])]
)
class GroupApplyInfo {
    companion object {
        const val TABLE_NAME = "group_apply_info"
    }

    @WCDBField
    var id: String? = null

    @WCDBField(columnName = "pending_count")
    var pendingCount: Int = 0

    @WCDBField(columnName = "latest_apply_at")
    var latestApplyAt: Long = 0
}

@WCDBTableCoding
class GroupMessageExtension {

    @WCDBField(columnName = "gift_wrapper_id", isPrimary = true)
    var giftWrapperId: String? = null

    @WCDBField(columnName = "rumor_id")
    var rumorId: String? = null

    @WCDBField(columnName = "wrapper_private_key")
    var wrapperPrivateKey: String? = null

    companion object {
        const val TABLE_NAME = "group_msg_ext"
    }
}