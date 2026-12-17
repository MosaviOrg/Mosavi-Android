package io.mosavi.android.home.model

import android.os.Parcelable
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.mosavi.android.home.R
import io.mosavi.android.sdk.model.dto.ChannelMemberDto
import io.mosavi.android.sdk.model.dto.ConversationRoomDto
import io.mosavi.android.sdk.model.dto.ConversationRoomItemDto
import io.mosavi.android.sdk.model.dto.GroupMemberDto
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.MessageExtra
import io.mosavi.android.sdk.nostr.model.MessageType
import com.linkedin.android.spyglass.mentions.Mentionable
import com.linkedin.android.spyglass.mentions.Mentionable.MentionDeleteStyle
import com.linkedin.android.spyglass.mentions.Mentionable.MentionDisplayMode
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.parcelize.Parcelize

enum class HomeAddItem(@DrawableRes var icon: Int, @StringRes var title: Int) {

    NEW_CHAT(
        io.mosavi.android.resource.R.drawable.ic_home_add_new_chat,
        R.string.chats_menu_new_chat
    ),
    ADD_CONTACT(
        io.mosavi.android.resource.R.drawable.ic_home_add_contact,
        R.string.chats_menu_add_contacts
    ),
    NEW_CHANNEL(
        io.mosavi.android.resource.R.drawable.ic_home_new_channel,
        R.string.channel_create_channel_menu
    ),
    SCAN(
        io.mosavi.android.resource.R.drawable.ic_home_add_scan, R.string.chats_menu_scan_qr
    )
}

data class ConversationRoomVo(
    val dto: ConversationRoomDto,
    val groupMetadataVo: GroupMetadataVo?,
    val channelVo: ChannelVo?,
)

data class ChannelVo(
    val metadata: ChannelMetadata,
    val role: Int,
    val me: ChannelMemberDto?
)

@Parcelize
data class UserNameMentionable(val name: String, var pubkey: String? = null) : Mentionable,
    Parcelable {

    override fun getSuggestibleId(): Int {
        return name.hashCode()
    }

    override fun getSuggestiblePrimaryText(): String {
        return name
    }

    override fun getTextForDisplayMode(mode: MentionDisplayMode): String {
        return when (mode) {
            MentionDisplayMode.FULL -> name
            MentionDisplayMode.PARTIAL, MentionDisplayMode.NONE -> ""
            else -> ""
        }
    }

    override fun getDeleteStyle(): MentionDeleteStyle {
        return MentionDeleteStyle.PARTIAL_NAME_DELETE
    }

}

class GroupMetadataVo(
    val me: GroupMemberDto?,
    val group: GroupMetadata?,
    val isDisbanded: Boolean,
    val memberCount: Int,
    val members: List<ProfileItemUser>
)

@JsonClass(generateAdapter = true)
data class Report(val type: String, @Json(name = "report_id") val reportId: String)

enum class ReportType {
    group, contact, channel
}

data class ForwardRoomInfo(
    val id: String?, val name: String?, val avatar: String?, val type: Int, val ttl: Long? = null
)

data class ForwardRealMessage(val type: Int, val content: String?, val extra: MessageExtra?)

enum class ForwardMessageType(val value: Int) {
    MULTI(100), LINK(101);

    companion object {
        fun valueOf(value: Int?): ForwardMessageType? =
            ForwardMessageType.entries.find { it.value == value }
    }
}

class ConversationRoomItemVO(
    val dto: ConversationRoomItemDto, val roomCallState: RoomCallState
) {

}

enum class RoomCallState {
    // No call
    NONE,

    // Call in progress
    ON_CALL,

    // Call in progress and you are in it
    ON_CALL_IN
}

class GroupCallTop() {
    var memberStatus: List<GroupMemberDto>? = null
    var chatId: String = ""
    var chatType = ConversationRoomType.PRIVATE_GROUP.value
}

open class BurnTime(
    open var ttl: Long, open var isSelected: Boolean = false
)

data class BurnTTL(
    override var ttl: Long, override var isSelected: Boolean = false
) : BurnTime(ttl, isSelected)

data class BurnCustomTTL(
    override var ttl: Long, override var isSelected: Boolean = false
) : BurnTime(ttl, isSelected)

data class UpdateBurnProgress(
    val index: Int, val burnProgress: Double
)

class HomeScroll()

data class HomeRoom(val id: String?, var hasUnread: Boolean)

data class ForwardMessage(
    val content: String,
    val msgType: MessageType,
    val msgExtra: MessageExtra? = null,
)

enum class GroupStatus(val status: Int) {
    NORMAL(0), LEAVE(1), DISBANDED(2)
}

class ProfileItemUsers(
    val users: List<ProfileItemUser>,
)

class ProfileItemUserMore

class ProfileItemDelete(
    val groupName: String,
    val title: Int,
    val isDisbanded: Boolean,
    val chatType: ConversationRoomType,
    val leftType: Int
)

data class ProfileItemUser(
    val type: ProfileItemAvatarType,
    val pubkey: String,
    val role: Int,
    val name: String,
    val avatar: String?,
    val isHidden: Boolean = false,
)

enum class ProfileItemAvatarType {
    USER, ADMIN_ADD, MINUS, SHARE, MEMBER_ADD
}

open class ProfileItemCommon(
    open val title: Int, val type: ProfileItemType, val action: ProfileItemAction
)

class ProfileItemNormalDivider

class ProfileItemHeightDivider

class ProfileItemNormal(override val title: Int, action: ProfileItemAction) :
    ProfileItemCommon(title = title, type = ProfileItemType.NORMAL, action)

class ProfileItemText(override val title: Int, val content: String, action: ProfileItemAction) :
    ProfileItemCommon(title = title, type = ProfileItemType.TEXT, action)

class ProfileItemSubText(override val title: Int, val content: String, action: ProfileItemAction) :
    ProfileItemCommon(title = title, type = ProfileItemType.TEXT, action)

class ProfileItemSwitch(
    override val title: Int, val isChecked: Boolean, action: ProfileItemAction
) : ProfileItemCommon(title = title, type = ProfileItemType.SWITCH, action)

enum class ProfileItemType {
    NORMAL, TEXT, SWITCH,
}

class ProfileItemNotice(val title: Int, val content: String)

class ProfileItemQrCode(val title: Int)

enum class ProfileItemAction {

    MEMBER, INFO, QR_CODE, NOTICE, MANAGE, REMARK,

    SEARCH_HISTORY,

    BURN, BURN_DETAIL, MUTE, STICKY, SAVE_CONTACT,

    GROUP_ALIAS, SHOW_GROUP_ALIAS,

    CLEAR_HISTORY,

    REPORT,

}