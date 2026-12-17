package io.mosavi.android.base.model


enum class WsCategory(val type: String) {
    MOMENTS("moments"), GROUP_CHAT("group-chat"), CHANNEL("channel-chat");
}

enum class WsMomentsType(val type: String) {
    LIKE("like"), REPLY("reply"), POST("post"),
}

enum class WsGroupChatAction(val action: String) {
    CREATE("create"),
    ADD_MEMBER("addMember"),
    REMOVE_MEMBER("removeMember"),
    ADD_ADMIN("addAdmin"),
    REMOVE_ADMIN("removeAdmin"),
    UPDATE_METADATA("updateMetadata"),
    INVITED_MEMBER("memberInviteNoReview"),
    MEMBER_QUIT("memberQuit"),
    UPDATE_ALIAS("updateAlias"),
    DISBAND_GROUP("disbandGroup"),
    CHANGE_OWNER("changeOwner"),
    APPLY_OWNER("applyOwner"),
    UPDATE_APPLY_INFO("updateApplyInfo"),
    UPDATE_APPLY_INFO_LIST("updateApplyInfoList"),
    GENKEY_UPDATE("genkeyUpdate"),
    ACCEPT_JOIN_REQUEST("acceptJoinRequest"),
    MEMBER_JOIN("memberJoin"),
    GROUP_NOTIFICATION("groupNotification");

    companion object {
        fun getAction(value: String?): WsGroupChatAction? =
            entries.find { it.action == value }
    }
}

data class WsGroupApplyItem(val latestApplyAt: Long, val pendingCount: Int)

data class GroupChatNotification(val unreadCount: Int)

enum class WsChannelChatAction(val action: String) {
    /** Channel created -> creator's devices. data: `{ metadata, memberList }` (memberList only contains the owner). */
    CREATE_CHANNEL("createChannel"),

    /** Members added -> invitee's devices (approval off). data: `{ metadata, memberList }` (owner/admin subset, to complete the channel card). */
    ADD_MEMBER("addMember"),

    /**
     * All channel members; syncs metadata changes such as `memberCount`. data: `{ metadata }`.
     * Covers: adding/removing members, joining/leaving the channel, disbanding, editing channel info, toggling mute-all.
     */
    UPDATE_METADATA("updateMetadata"),

    /** Member removed -> the removed member. data: `{ channelId }` (the removed side removes the conversation locally by channelId). */
    REMOVE_MEMBER("removeMember"),

    /**
     * All channel members; member entry changes. data: `{ memberList }`.
     * Covers: adding/removing admins, changing my channel nickname, owner change (>= 2 entries: new owner + old owner).
     */
    UPDATE_MEMBER("updateMember"),

    /** Joined channel -> joiner's devices. data: `{ metadata, memberList }` (owner/admin subset, to complete the channel card). */
    MEMBER_JOIN("memberJoin"),

    /** Left channel -> leaver's devices. data: `{ channelId }` (each device removes the conversation locally by channelId). */
    MEMBER_QUIT("memberQuit"),

    /** Blocked -> the blocked user. data: `{}` (to be completed; semantics TBD). */
    ADD_BLOCK("addBlock"),

    /**
     * Channel transfer (start/cancel/expire/accept/reject) -> recipient or channel owner.
     * data: `ChannelOwnerTransferApply` (matches the `POST /v1/channels/{channelId}/owner/change` response data). To be completed.
     */
    TRANSFER_OWNER("transferOwner"),

    /** Channel notification (Contacts tab) -> current user's devices. data: `ChannelNotificationInfo`. */
    CHANNEL_NOTIFICATION("channelNotification");

    companion object {
        fun getAction(value: String?): WsChannelChatAction? =
            entries.find { it.action == value }
    }
}
