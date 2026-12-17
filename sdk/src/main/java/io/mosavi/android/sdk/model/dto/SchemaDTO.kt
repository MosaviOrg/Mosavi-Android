package io.mosavi.android.sdk.model.dto

import io.mosavi.android.sdk.model.schema.ChannelMemberRole
import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.GroupMemberRole
import io.mosavi.android.sdk.nostr.model.RelationShipState
import io.mosavi.android.sdk.util.TimeUtils
import com.tencent.wcdb.WCDBField
import com.tencent.wcdb.WCDBTableCoding

// Tables in this file must not be initialized as entity tables; they only hold join query results (so WCDB can bind data directly)
// Property declaration order must match the field order of the select SQL


@WCDBTableCoding
class ContactRelationshipItemDto {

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
    var name: String? = null

    @WCDBField(columnName = "display_name")
    var displayName: String? = null

    @WCDBField
    var picture: String? = null

    @WCDBField
    var about: String? = null

    @WCDBField
    var alias: String? = null

    @WCDBField
    var remark: String? = null

    @WCDBField
    var deleted: Boolean = false

    @WCDBField
    var blocked: Boolean = false

    @WCDBField(columnName = "deleted_time")
    var deletedTime: Long = 0

    fun getShowName(myPubkey: String?): String {
        return if (alias.isNullOrEmpty()) {
            if (displayName.isNullOrEmpty()) {
                if (name.isNullOrEmpty()) {
                    if (sourceKey == myPubkey) {
                        EncodingUtils.pubkeyShortKey(targetKey)
                    } else {
                        EncodingUtils.pubkeyShortKey(sourceKey)
                    }
                } else {
                    name.toString()
                }
            } else {
                displayName.toString()
            }
        } else {
            alias.toString()
        }
    }

    fun isExpired(): Boolean {
        return state == RelationShipState.APPLY.value && stateTime < TimeUtils.get3DayAgo()
    }

}

@WCDBTableCoding
open class ContactItemDto {
    @WCDBField
    var pubkey: String? = null

    @WCDBField
    var name: String? = null

    @WCDBField(columnName = "display_name")
    var displayName: String? = null

    @WCDBField
    var picture: String? = null

    @WCDBField
    var type: String? = null

    @WCDBField
    var alias: String? = null

    @WCDBField(columnName = "name_latin")
    var nameLatin: String? = null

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

    fun getLetter(): String? {
        return if (nameLatin.isNullOrEmpty()) return null else nameLatin?.substring(0, 1)
            ?.uppercase()
    }

}

@WCDBTableCoding
open class GroupContactItemDto : ContactItemDto() {

    @WCDBField(columnName = "group_alias")
    var groupAlias: String? = null
}

@WCDBTableCoding
open class ConversationItemDto {

    @WCDBField
    var id: String? = null

    @WCDBField(columnName = "created_at")
    var createdAt: Long? = null

    @WCDBField(columnName = "deleted_at")
    var deletedAt: Long? = null

    @WCDBField
    var plaintext: String? = null

    @WCDBField(columnName = "parent_id")
    var parentId: String? = null

    @WCDBField
    var type: Int? = null

    @WCDBField
    var state: Int? = null

    @WCDBField(columnName = "temp_id")
    var tempId: String? = null

    @WCDBField
    var extra: String? = null

    @WCDBField(columnName = "user_avatar")
    var userAvatar: String? = null

    @WCDBField(columnName = "user_name")
    var userName: String? = null

    @WCDBField(columnName = "pubkey")
    var pubkey: String? = null

    @WCDBField(columnName = "inserted_at")
    var insertedAt: Long? = null

    @WCDBField(columnName = "is_disappearing")
    var isDisappearing: Boolean = false

    @WCDBField(columnName = "burn_at")
    var burnAt: Long? = null

    @WCDBField(columnName = "incompatible")
    var incompatible: Boolean = false

    @WCDBField(columnName = "chat_id")
    var chatId: String? = null

    @WCDBField(columnName = "chat_type")
    var chatType: Int = ConversationRoomType.PRIVATE.value

    /**
     * Sender's role within the group or channel
     */
    @WCDBField
    var role: Int = 0
}


@WCDBTableCoding
open class ConversationRoomItemDto : ConversationItemDto() {

    @WCDBField(columnName = "is_mute")
    var isMute: Boolean = false

    @WCDBField(columnName = "is_hide")
    var isHide: Boolean? = null

    @WCDBField(columnName = "is_sticky")
    var isSticky: Boolean? = null

    @WCDBField
    var count: Int = 0

    @WCDBField(columnName = "is_request")
    var isRequest: Boolean = false

    @WCDBField(columnName = "is_mention")
    var isMention: Boolean = false

    @WCDBField(columnName = "is_notice")
    var isNotice: Boolean = false

    @WCDBField(columnName = "sender_name")
    var senderName: String? = null

    @WCDBField(columnName = "is_upgrade")
    var isUpgrade: Boolean = false

    fun getRealName(): String {
        return if (userName.isNullOrEmpty()) {
            EncodingUtils.pubkeyShortKey(pubkey)
        } else {
            userName.toString()
        }
    }
}


@WCDBTableCoding
class ConversationRoomDto() {

    @WCDBField(columnName = "is_mute")
    var isMute: Boolean = false

    @WCDBField(columnName = "is_hide")
    var isHide: Boolean = false

    @WCDBField(columnName = "is_sticky")
    var isSticky: Boolean = false

    @WCDBField(columnName = "user_avatar")
    var userAvatar: String? = null

    @WCDBField(columnName = "user_name")
    var userName: String? = null

    @WCDBField(columnName = "pubkey")
    var pubkey: String? = null

    @WCDBField(columnName = "deleted_msg_at")
    var deletedMsgAt: Long? = null

    @WCDBField(columnName = "last_readed_at")
    var lastReadedAt: Long? = null

    @WCDBField
    var type: Int? = null

    @WCDBField(columnName = "bar_ttl")
    var barTTL: Long? = null

    @WCDBField(columnName = "bar_type")
    var barType: Int? = null
}


@WCDBTableCoding
class SearchConversionResultDto : ContactItemDto() {

    @WCDBField
    var id: String? = null

    /**
     * Total number of search results
     */
    @WCDBField
    var count: Int = 0

    @WCDBField
    var plaintext: String? = null

    @WCDBField(columnName = "msg_type")
    var msgType: Int = 0

    @WCDBField(columnName = "chat_id")
    var chatId: String? = null

    @WCDBField(columnName = "created_at")
    var createdAt: Long? = null

    @WCDBField(columnName = "room_type")
    var roomType: Int = ConversationRoomType.PRIVATE.value
}

@WCDBTableCoding
class SearchConversationDto {
    @WCDBField
    var id: String = ""

    @WCDBField
    var content: String? = null

    @WCDBField
    var chatId: String = ""

    @WCDBField
    var count: Int = 0
}

@WCDBTableCoding
class GroupMemberDto {

    @WCDBField
    var pubkey: String? = null

    @WCDBField
    var name: String? = null

    @WCDBField
    var picture: String? = null

    @WCDBField
    var role: Int = GroupMemberRole.NORMAL.value

    @WCDBField(columnName = "name_latin")
    var nameLatin: String? = null

    fun getShowName(pubkey: String?) =
        if (name.isNullOrEmpty()) EncodingUtils.pubkeyShortKey(pubkey) else name

    fun toSelectContactItemDto(isEnable: Boolean = true): SelectContactItem {
        return SelectContactItem(false, 0).apply {
            name = getShowName(this@GroupMemberDto.pubkey)
            displayName = ""
            picture = this@GroupMemberDto.picture
            pubkey = this@GroupMemberDto.pubkey
            type = ""
            alias = this@GroupMemberDto.nameLatin
            nameLatin = ""
            isShowProfile = true
            this.isEnable = isEnable
            this.isSelect = !isEnable
        }
    }

    fun toContactItemDto(): ContactItemDto {
        return ContactItemDto().apply {
            name = getShowName(this@GroupMemberDto.pubkey)
            displayName = this@GroupMemberDto.name
            picture = this@GroupMemberDto.picture
            pubkey = this@GroupMemberDto.pubkey
            type = ""
            alias = ""
            nameLatin = ""
        }
    }
}

@WCDBTableCoding
class GroupMetadataDto : GroupMetadata() {

    @WCDBField
    var count: Int = 0
}

data class SelectContactItem(var isSelect: Boolean, var time: Long) : ContactItemDto() {

    var isEnable: Boolean = false

    var isShowProfile: Boolean = false

    fun toggleSelect() {
        isSelect = !isSelect
    }
}

data class SelectConversationRoomItem(var isSelect: Boolean) :
    ConversationRoomItemDto() { // Unified model for choosing contacts when sharing a group

    var time = 0L
    var displayName: String? = null

    /** Only meaningful for channel rows: whether the current user is anonymous in this channel. Filled from ChannelMarkDto.memberHidden. */
    var channelHidden: Boolean = false

    /** Only meaningful for channel rows: whether the channel has all members muted. Filled from ChannelMarkDto.allMuted. */
    var channelMuted: Boolean = false

    /**
     * Only meaningful for channel rows: whether the current user is the channel owner/admin (can bypass mute-all).
     * Filled from ChannelMarkDto.memberRole via [ChannelMemberRole.isManager].
     */
    var channelManageable: Boolean = false

    /**
     * Anonymous channels are never selectable; with mute-all only owner/admin ([channelManageable]) can select; non-channel conversations are always selectable.
     */
    val selectable: Boolean
        get() = !channelHidden && (!channelMuted || channelManageable)

    fun toggleSelect() {
        isSelect = !isSelect
    }
}

data class RecallMessageInfo(
    /**
     * Message recall time
     */
    var recallAt: Long,
    /**
     * Message type before recall
     */
    var recallType: Int?
)

@WCDBTableCoding
class GroupMetadataVersionDto() {

    @WCDBField
    var id: String? = null

    @WCDBField(columnName = "metadata_ver")
    var metadataVer: Long = 0
}

@WCDBTableCoding
class GroupVersionDto() {

    @WCDBField
    var id: String? = null

    @WCDBField(columnName = "genkey_ver")
    var genkeyVer: Long = 0

    @WCDBField(columnName = "metadata_ver")
    var metadataVer: Long = 0

    @WCDBField(columnName = "member_ver")
    var memberVer: Long = 0

}

@WCDBTableCoding
class ChannelMemberDto {

    @WCDBField
    var pubkey: String? = null

    @WCDBField
    var name: String? = null

    @WCDBField
    var picture: String? = null

    @WCDBField
    var role: Int = ChannelMemberRole.NORMAL.value

    @WCDBField(columnName = "is_hidden")
    var isHidden: Boolean = false

    fun getShowName(pubkey: String?) =
        if (name.isNullOrEmpty()) EncodingUtils.pubkeyShortKey(pubkey) else name
}

@WCDBTableCoding
class ChannelMarkDto {

    @WCDBField
    var id: String? = null

    @WCDBField(columnName = "member_hidden")
    var memberHidden: Boolean = false

    /** Current user's role in this channel, from the LEFT JOINed member row (no match / non-member → 0 NORMAL). */
    @WCDBField(columnName = "member_role")
    var memberRole: Int = ChannelMemberRole.NORMAL.value

    @WCDBField(columnName = "all_muted")
    var allMuted: Boolean = false

    @WCDBField(columnName = "member_count")
    var memberCount: Int = 0

}
