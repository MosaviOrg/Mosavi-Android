package io.mosavi.android.sdk.model.res

/**
 * `POST /v1/channels/{channelId}/admins/remove`: Response data for revoking admins.
 *
 * `succeeded`: pubkeys actually revoked; the server has updated the role trait, published eventList and synced via Switchboard.
 * `failed`: pubkeys not revoked, with reasons (currently only `not_in_channel`).
 */
data class RevokeAdminsRes(
    val succeeded: List<String>,
    val failed: List<RemoveMemberFailedItem>,
)
