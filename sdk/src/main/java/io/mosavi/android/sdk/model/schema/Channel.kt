package io.mosavi.android.sdk.model.schema

import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.model.GroupNotice
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.fromJson
import com.tencent.wcdb.MultiIndexes
import com.tencent.wcdb.MultiPrimary
import com.tencent.wcdb.WCDBField
import com.tencent.wcdb.WCDBTableCoding

@WCDBTableCoding
class ChannelMetadata {

    companion object {
        const val TABLE_NAME = "channel_metadata"
    }

    /**
     * Channel ID
     */
    @WCDBField(isPrimary = true)
    var id: String = ""

    /**
     * Channel name
     */
    @WCDBField
    var name: String = ""

    /**
     * Channel member count
     */
    @WCDBField(columnName = "member_count")
    var memberCount: Int = 0

    /**
     * Whether disbanded
     */
    @WCDBField
    var disbanded: Boolean = false

    /**
     * Channel metadata version number
     */
    @WCDBField
    var ver: Long = 0

    /**
     * Channel avatar URL
     */
    @WCDBField
    var picture: String? = null

    /**
     * Short share link
     */
    @WCDBField(columnName = "share_short_link")
    var shareShortLink: String? = null

    /**
     * Channel remark
     */
    @WCDBField
    var remark: String? = null

    /**
     * Channel notice JSON string
     */
    @WCDBField
    var notice: String? = null

    /**
     * Channel description
     */
    @WCDBField
    var introduction: String? = null

    /**
     * Channel creation time
     */
    @WCDBField(columnName = "created_at")
    var createdAt: Long = 0

    /**
     * Whether saved to contacts
     */
    @WCDBField(columnName = "save_to_contacts")
    var saveToContacts: Boolean = false

    /**
     * Whether to show member nicknames in the chat page
     */
    @WCDBField(columnName = "on_screen_names")
    var onScreenNames: Boolean = false

    /**
     * Whether the channel is searchable in the plaza (default false)
     */
    @WCDBField(columnName = "public_search_enabled")
    var publicSearchEnabled: Boolean = false

    /**
     * Whether all members are muted, default false
     */
    @WCDBField(columnName = "all_muted")
    var allMuted: Boolean = false

    /**
     * Timestamp of the last notice read
     */
    @WCDBField(columnName = "last_read_notice_at")
    var lastReadNoticeAt: Long = 0

    /**
     * Timestamp of the last mention read
     */

    @WCDBField(columnName = "mention_time")
    var mentionTime: Long = 0

    fun channelNotice(): GroupNotice? {
        try {
            return if (notice.isNullOrEmpty()) null else notice?.fromJson<GroupNotice>()
        } catch (e: Exception) {
            L.e(e)
        }
        return null
    }

    fun channelName(): String {
        return if (remark.isNullOrEmpty()) {
            name.ifEmpty {
                EncodingUtils.pubkeyShortKey(id)
            }
        } else {
            remark ?: name
        }
    }
}

@WCDBTableCoding(
    multiPrimaries = [MultiPrimary(columns = ["id", "pubkey"])],
    multiIndexes = [MultiIndexes(columns = ["id"])]
)
class ChannelMember {

    companion object {
        const val TABLE_NAME = "channel_member"
    }

    /**
     * Channel ID (composite primary key)
     */
    @WCDBField
    var id: String = ""

    /**
     * Member pubkey (composite primary key)
     */
    @WCDBField
    var pubkey: String = ""

    /**
     * Member role
     */
    @WCDBField
    var role: Int = ChannelMemberRole.NORMAL.value

    /**
     * Member alias
     */
    @WCDBField
    var alias: String? = null

    /**
     * Whether the member is anonymous
     */
    @WCDBField(columnName = "is_hidden")
    var isHidden: Boolean = false
}

enum class ChannelMemberRole(val value: Int) {
    /**
     * Regular member
     */
    NORMAL(0),

    /**
     * Admin
     */
    ADMIN(1),

    /**
     * Channel owner
     */
    OWNER(2);

    val isManager: Boolean get() = this == ADMIN || this == OWNER

    companion object {
        fun convert(value: Int?): ChannelMemberRole =
            ChannelMemberRole.entries.find { it.value == value } ?: NORMAL
    }
}
