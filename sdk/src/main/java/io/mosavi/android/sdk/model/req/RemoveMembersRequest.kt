package io.mosavi.android.sdk.model.req

/**
 * `POST /v1/channels/{channelId}/members/remove`: Request body for removing members.
 *
 * The client only sends the pubkeys to remove; `eventList` is generated and published by the server from the removal system notice table, not by the client.
 */
data class RemoveMembersRequest(
    val pubkeys: List<String>,
)
