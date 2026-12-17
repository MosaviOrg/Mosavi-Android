package io.mosavi.android.sdk.model.res

/**
 * `POST /v1/channels/{channelId}/members/remove`: Response data for removing members.
 *
 * `metadata`: latest channel metadata after the operation (member count etc. updated).
 * `succeeded`: pubkeys actually removed; the server has published eventList + targeted relay events.
 * `failed`: pubkeys not removed, with reasons; callers may give differentiated feedback as needed.
 */
data class RemoveMembersRes(
    val metadata: ChannelMetadataRes,
    val succeeded: List<String>,
    val failed: List<RemoveMemberFailedItem>,
)

data class RemoveMemberFailedItem(
    val pubkey: String,
    /** See [Reason] for values; if the server adds new enum values, the client treats them as an unknown reason. */
    val reason: String,
) {
    object Reason {
        /** No longer in the channel (left / already removed / already blocked); silently ignored. */
        const val NOT_IN_CHANNEL = "not_in_channel"

        /** Cannot remove self. */
        const val SELF = "self"

        /** The current role has no permission to remove this target (e.g. an admin removing an admin). */
        const val INSUFFICIENT_PERMISSION = "insufficient_permission"
    }
}
