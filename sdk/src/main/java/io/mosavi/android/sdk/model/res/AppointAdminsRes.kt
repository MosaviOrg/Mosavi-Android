package io.mosavi.android.sdk.model.res

/**
 * `POST /v1/channels/{channelId}/admins`: Response data for appointing admins.
 *
 * `succeeded`: pubkeys actually appointed; the server has updated the role trait, published eventList and synced via Switchboard.
 * `failed`: pubkeys not appointed, with reasons (currently only `not_in_channel`).
 */
data class AppointAdminsRes(
    val succeeded: List<String>,
    val failed: List<RemoveMemberFailedItem>,
)
