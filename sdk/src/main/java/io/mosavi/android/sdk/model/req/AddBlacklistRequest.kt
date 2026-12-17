package io.mosavi.android.sdk.model.req

/**
 * `POST /v1/channels/{channelId}/blacklist`: Request body for adding to the blocklist.
 *
 * The client only sends the pubkeys to block (batch supported, `minItems=1`, elements are 64-char hex);
 * permission decisions and state transitions (member -> blocked, deleting messages from the last 24h) are handled transactionally by the server, not the client.
 */
data class AddBlacklistRequest(
    val pubkeys: List<String>,
)
