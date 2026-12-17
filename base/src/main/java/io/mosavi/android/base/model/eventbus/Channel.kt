package io.mosavi.android.base.model.eventbus

/**
 * Sent after channel member changes (removal / future additions, etc.) to tell the member list page for [channelId] to refresh the current tab.
 */
data class ChannelMemberChangedEvent(val channelId: String)

/**
 * Sent when an @ selection in a channel chat completes; received by the chat page for [channelId], which inserts the mention.
 *
 * Uses an event instead of `setResult`: lets the mention picker (edit) and its search page (search) close in the same frame when the [channelId] session ends,
 * avoiding a second close animation from edit resuming via onActivityResult (same as the remove-members flow).
 *
 * @property pubkeys selected members' pubkeys; when "@everyone" is chosen it's the single element `[GROUP_MENTION_ALL_KEY]`.
 * @property names display names matching [pubkeys] one-to-one (empty string for "@everyone"; the chat page builds the name from a string resource).
 */
data class ChannelMentionSelectedEvent(
    val channelId: String?,
    val pubkeys: Array<String>,
    val names: Array<String>,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ChannelMentionSelectedEvent) return false
        return channelId == other.channelId &&
            pubkeys.contentEquals(other.pubkeys) &&
            names.contentEquals(other.names)
    }

    override fun hashCode(): Int {
        var result = channelId?.hashCode() ?: 0
        result = 31 * result + pubkeys.contentHashCode()
        result = 31 * result + names.contentHashCode()
        return result
    }
}
