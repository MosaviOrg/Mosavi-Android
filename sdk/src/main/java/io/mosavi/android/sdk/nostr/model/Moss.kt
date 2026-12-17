package io.mosavi.android.sdk.nostr.model

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.BurnCache
import io.mosavi.android.sdk.nostr.model.MessageType.TEXT
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

class RelationShip(
    var state: String? = null,
    var text: String? = null,
    var stateTime: Long = 0,
    var deleted: Boolean = false,
    var deletedTime: Long = 0,
    var blocked: Boolean = false,
    var blockedTime: Long = 0,
)

// Voice messages must be parsed on the first frame of the conversation list (VOICE branch of toAbridgeMsg), so they must use the generated adapter.
// Note: codegen only covers the parent's var properties; MessageExtra's 5 vals (dim / chat_call_state /
// chat_call_type / caller / callee) don't go into VoiceExtra's adapter. Voice messages don't carry these fields
// (buildVoiceExtra only fills duration + fileKey), so it's safe; re-check when adding val fields to MessageExtra.
@JsonClass(generateAdapter = true)
class VoiceExtra(var isListened: Boolean = false, override var duration: Long?) : MessageExtra() {}

enum class RelationShipState(val value: String) {
    APPLY("apply"), EXPIRED("expired"), ACCEPT("ok"), NONE("none");

    companion object {
        fun valueOf(value: String?): RelationShipState {
            value?.let { s ->
                return RelationShipState.entries.find { it.value == s } ?: kotlin.run { NONE }
            } ?: run { return NONE }
        }
    }
}

enum class FriendType(val value: String) {
    MOSS("moss"), NOSTR("nostr"), GROUP("group");

    companion object {
        fun valueOf(value: String): FriendType =
            FriendType.entries.find { it.value == value } ?: NOSTR
    }
}

class MetaDataExternalInfo(
    var alias: String = "",
    var remark: String = "",
    var tags: List<String> = listOf(),
    var isMute: Boolean = false,
    var isSticky: Boolean = false,
    var isHide: Boolean = false,
    var deletedMsgAt: Long = 0,
    var lastReadedAt: Long = 0,
    var chatting: Boolean = false,
    var type: Int = ConversationRoomType.PRIVATE.value,
    var onScreenNames: Boolean = false,
    var saveToContacts: Boolean = false,
)

enum class MessageType(val value: Int) {
    TEXT(1),
    IMAGE(2),
    VIDEO(3),
    CONTACT_CARD(4),
    GROUP_CARD(5),
    VOICE(6),
    CALL(7),
    EMOJI(8),
    RECALL(9),
    GROUP_NOTIFICATION(10),
    FILE(11),
    GROUP_CALL(12),
    CHANNEL_CARD(18),

    TEXT_TEAM(20),

    GREETING(101),
    GREETING_HINT(102),
    START_CHAT_HINT(103),
    BLOCKED_HINT(104),
    DELETED_HINT(105),
    BURN_STATE(107);

    companion object {
        fun valueOf(value: Int?): MessageType? = MessageType.entries.find { it.value == value }
    }
}

enum class PushMessageType(val value: Int) {
    APPLY(1001);

    companion object {
        fun valueOf(value: Int?): MessageType =
            MessageType.entries.find { it.value == value } ?: TEXT
    }
}

enum class MessageSendState(val value: Int) {
    PENDING(1), FAILED(2), SUCCESS(3);

    companion object {
        fun valueOf(value: Int?): MessageSendState =
            MessageSendState.entries.find { it.value == value } ?: SUCCESS
    }
}

enum class ConversationRoomType(val value: Int) {
    PRIVATE(1), PRIVATE_GROUP(2), TEAM(3), CHANNEL(12);

    companion object {
        fun valueOf(value: Int): ConversationRoomType =
            ConversationRoomType.entries.find { it.value == value } ?: PRIVATE
    }
}

@JsonClass(generateAdapter = true)
open class MessageExtra(
    open var duration: Long? = null,
    val dim: String? = null,
    @Json(name = "chat_call_state") val chatCallState: String? = null,
    @Json(name = "chat_call_type") val chatCallType: String? = null,
    val caller: String? = null,
    val callee: String? = null,
    var mentions: List<String>? = null,
    @Json(name = "mention_all") var mentionAll: Boolean? = null,
    var previews: MutableList<TextPreview>? = null,
    @Json(name = "file_name") var fileName: String? = null,
    @Json(name = "file_size") var fileSize: Long? = null,
    var localUri: String? = null,
    /**
     * Thumbnail URL of a video message
     */
    var cover: String? = null,
    var ttl: Long? = null,
    /**
     * File key
     */
    @Json(name = "file_key")
    var fileKey: String? = null,
    /**
     * Thumbnail filePath of an encrypted uploaded video/image
     */
    var thumbnail: String? = null,
)

// Element type of MessageExtra.previews. Without the annotation, constructing MessageExtraJsonAdapter asks Moshi for
// a List<TextPreview> adapter, which falls through to the reflective factory and pulls in all of kotlin-reflect.
@JsonClass(generateAdapter = true)
class TextPreview(
    val icon: String?, val title: String?, val description: String?, val url: String?
)

enum class CallType(val value: String) {
    VOICE("voice"), VIDEO("video"), GROUP("group");
}

enum class ChatCallState {
    // Callee declined the caller
    Declined,

    //Caller cancelled
    Canceled,

    // Call ended
    Ended,

    // Call timed out
    Timeout,

    // Group call created
    Created,

    // Line busy
    Busy
}

enum class GroupMemberRole(val value: Int) {
    NORMAL(0), ADMIN(1), OWNER(2);

    companion object {
        fun valueOf(value: Int?): GroupMemberRole =
            GroupMemberRole.entries.find { it.value == value } ?: NORMAL
    }
}

class CreateGroup(
    var name: String,
    @Json(name = "requires_review") var requiresReview: Boolean = false,
    var picture: String? = null,
    var notice: String? = null,
    var members: List<String>,
    var roles: List<List<String>>,
    @Json(name = "roles_sig") var rolesSig: String,
    @Json(name = "admin_sig") val adminSig: String,
    val disbanded: Boolean = false,
)

class GroupNotice(val author: String, val content: String, val createdAt: Long)

class ShareGroup(
    val name: String?,
    val groupId: String?,
    val picture: String?,
    val createdAt: Long,
    val sharedPubkey: String,
    val sig: String?,
    val version: String?
)

class ChannelShare(
    val channelId: String,
    val name: String?,
    val picture: String?,
)

enum class GroupMemberChangeType(val value: String) {
    APPLICATION("application"), LEAVE("leave"), INVITE("invite");

    companion object {
        fun valueOfType(value: String?): GroupMemberChangeType =
            GroupMemberChangeType.entries.find { it.value == value } ?: APPLICATION
    }
}

@JsonClass(generateAdapter = true)
data class GroupNotification(val type: String, val info: GroupNotificationInfo)

@JsonClass(generateAdapter = true)
data class GroupNotificationInfo(
    val username: String? = null,
    val pubkeys: List<String>? = null,
    val founder: String? = null,
    val number: Int? = (pubkeys?.size ?: 1) - 1,
    val groupName: String? = null,
    val pubkey: String? = null,
    /**
     * Group owner name
     */
    val ownerName: String? = null,
    /**
     * Pubkeys of the changed admins
     */
    val adminPubkeys: List<String>? = null,
    /**
     * Names of the changed admins
     */
    val adminNames: List<String>? = null,
    /**
     * Pubkey of the new group owner (transfer)
     */
    val newOwnerPubkey: String? = null,
    /**
     * Name of the new group owner (transfer)
     */
    val newOwnerName: String? = null,
    /**
     * Channel: name of the inviting/removing operator
     */
    val operatorUsername: String? = null,

    /**
     * Channel: pubkey of the inviting/removing operator
     */
    val operatorPubkey: String? = null,
    /**
     * Channel: channel name / new channel name
     */
    val channelName: String? = null,
    /**
     * Channel: whether, on invite, there are invitees pending the current user's approval
     */
    val hasPending: Boolean? = null,
    /**
     * Channel: whether all removed members are anonymous
     */
    val allAnonymous: Boolean? = null,
    /**
     * Channel: channel owner's public key (sent when admins are added/removed)
     */
    val ownerPubkey: String? = null,
    /**
     * Channel: public keys of added admins
     */
    val admins: List<ChannelAdmin>? = null,
    /**
     * Channel: public keys of removed admins
     */
    val removedAdminPubkey: String? = null,
)

// Element type of GroupNotificationInfo.admins; parsed with group notifications on the first frame of the conversation list, so it must use the generated adapter
@JsonClass(generateAdapter = true)
data class ChannelAdmin(val pubkey: String, val username: String)

enum class GroupNotificationType(val value: String) {
    ADD("add"),
    REMOVE("remove"),
    LEAVE("leave"),
    CREATE("create"),
    RENAME("rename"),
    DISBANDED("disbanded"),
    JOIN("join"),
    ADD_ADMIN("addAdmin"),
    REMOVE_ADMIN("removeAdmin"),
    CHANGE_OWNER("changeOwner"),

    /** This device didn't join a group call because it was busy; a group busy call.toast is only stored locally, not sent to the relay */
    GROUP_CALL_NOT_JOINED("groupCallNotJoined"),

    /** Call creation failed because the app version is too old; kept only on the caller's device. */
    GROUP_CALL_VERSION_INCOMPATIBLE("groupCallVersionIncompatible"),
    VOICE_CALL_VERSION_INCOMPATIBLE("voiceCallVersionIncompatible"),
    VIDEO_CALL_VERSION_INCOMPATIBLE("videoCallVersionIncompatible"),

    // ---- Channel notifications ----
    CHANNEL_CREATED("channelCreated"),
    CHANNEL_INVITEES_JOINED("channelInviteesJoined"),
    CHANNEL_PREVIEW_JOINED("channelPreviewJoined"),
    CHANNEL_PREVIEW_JOINED_ANON("channelPreviewJoinedAnon"),
    CHANNEL_PREVIEW_JOINED_ANON_SELF("channelPreviewJoinedAnonymouslySelf"),
    CHANNEL_MEMBER_REMOVED("channelMemberRemoved"),
    CHANNEL_MEMBER_REMOVED_SELF("channelMemberRemovedSelf"),
    CHANNEL_NAME_CHANGED("channelNameChanged"),
    CHANNEL_DESC_CHANGED("channelDescChanged"),
    CHANNEL_MEMBER_LEFT("channelMemberLeft"),
    CHANNEL_ADMIN_ADDED("channelAdminAdded"),
    CHANNEL_ADMIN_REMOVED("channelAdminRemoved"),
    CHANNEL_OWNER_TRANSFERRED("channelOwnerTransferred"),
    CHANNEL_MUTE_ALL_ENABLED("channelMuteAllEnabled"),
    CHANNEL_MUTE_ALL_DISABLED("channelMuteAllDisabled"),
    CHANNEL_DISSOLVED("channelDissolved");

    companion object {
        fun valueOfType(value: String?): GroupNotificationType? =
            GroupNotificationType.entries.find { it.value == value }
    }
}

const val GROUP_MENTION_ALL_KEY = "all"
const val MESSAGE_FILE_LOADING = "loading"

/**
 * Self-destructing messages
 */
data class BurnData(
    /**
     * Expiry time of a self-destructing message
     */
    val ttl: Long,
    /**
     * State of a self-destructing message
     * open
     * close
     */
    val burnState: String? = null
) {
    /**
     * Self-destructing message tag
     */
    val l = TagType.DISAPPEARING.value

    /**
     * Time the self-destructing message is deleted from the relay
     */
    val expiration = ttl + BurnCache.burnConfig.maxTime + MossSDK.getTimestamp()
}

data class BurnTTLConfig(var type: Int, val ttl: Long)

enum class BurnTTLType(val value: Int) {
    CUSTOM(0), DEFAULT(1);

    companion object {
        fun valueOfType(value: Int?): BurnTTLType =
            BurnTTLType.entries.find { it.value == value } ?: CUSTOM
    }
}

enum class BurnState(val value: String) {
    OPEN("open"), CLOSE("close");
}

open class MomentsMedia<T>(
    open val content: T,
    open val type: Int,
)

open class MomentsMediaContent(
    open var url: String,
    open val width: Int,
    open val height: Int,
    val duration: Long,
    var thumbnail: String?,
    var cover: String?
)

enum class MomentsMediaType(val type: Int) {
    ADD(0), IMAGE(1), VIDEO(2)
}

data class MomentsPost(
    val content: String,
    var mediaList: List<MomentsMedia<MomentsMediaContent>>
)

data class MomentsInteractions(val content: String)

enum class GroupAdminsModifyType(val value: Int) {
    ADD(1), REMOVE(2)
}
