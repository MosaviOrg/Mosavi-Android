package io.mosavi.android.sdk.model.req

/**
 * `POST /v1/channels/{channelId}/blacklist/remove`: Request body for removing from the blocklist.
 *
 * The client only sends the pubkeys to unblock (batch supported, `minItems=1`, elements are 64-char hex);
 * Unblocking is a state transition: blocked -> non-member; membership and deleted history are not restored; handled transactionally by the server.
 */
data class RemoveBlacklistRequest(
    val pubkeys: List<String>,
)
