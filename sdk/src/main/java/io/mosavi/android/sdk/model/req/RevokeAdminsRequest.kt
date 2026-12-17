package io.mosavi.android.sdk.model.req

/**
 * `POST /v1/channels/{channelId}/admins/remove`: Request body for revoking admins.
 *
 * `pubkeys`: member pubkeys whose admin role should be revoked.
 * `eventList`: client-prebuilt system notice Nostr events; length should be `pubkeys.size * 3`.
 * Not built yet and left empty; to be filled once Nostr event signing is integrated.
 */
data class RevokeAdminsRequest(
    val pubkeys: List<String>,
    val eventList: List<Any> = emptyList(),
)
