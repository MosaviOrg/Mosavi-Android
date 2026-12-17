package io.mosavi.android.service_interface.conversation

import io.mosavi.android.service_interface.MenuEntry

interface ConversationCallService {

    fun addOnChangeListener(l: OnChangeListener)

    fun removeOnChangeListener(l: OnChangeListener)

    interface OnChangeListener {
        fun onCallChange(gs: List<ActiveGroupCall>)
    }

    /**
     * The user is no longer in this group (removed / left / group dissolved): tear down the group's call locally without sending `/end` to the server.
     * The server stops delivering this group's call events to the user, so without a local teardown the banner and call screen would linger.
     */
    fun onLeftGroup(groupId: String)

    /** Title and icon resources for the group call entry in the conversation action panel. */
    fun conversationGroupCallMenu(): MenuEntry

    /** Title and icon resources for the voice call entry in the conversation action panel. */
    fun conversationVoiceCallMenu(): MenuEntry

    /** Title and icon resources for the video call entry in the conversation action panel. */
    fun conversationVideoCallMenu(): MenuEntry
}

/**
 * Projection of an ongoing group call onto the conversation list/detail banner; the source of truth is the call module's session table.
 *
 * **No credentials**: `roomUrl` / `token` only live in memory for the current join;
 * tapping "Join" on the banner only needs groupId, and the call screen requests them again itself.
 */
data class ActiveGroupCall(
    val callId: String,
    /** Group id, identical to the group's conversation id. */
    val groupId: String,
    /** Pubkeys of members in the room + ringing; the banner uses them for avatars and the member count. */
    val members: List<String>,
    /** Whether this device has joined the room. If so, the banner no longer prompts to join, since the user is already in the call. */
    val joined: Boolean,
)
