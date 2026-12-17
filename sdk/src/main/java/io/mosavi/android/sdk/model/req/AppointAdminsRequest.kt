package io.mosavi.android.sdk.model.req

/**
 * `POST /v1/channels/{channelId}/admins`: Request body for appointing admins.
 *
 * `pubkeys`: member pubkeys to appoint as admins (already-admin users should be filtered out).
 * `eventList`: client-prebuilt system notice Nostr events; length should be `pubkeys.size * 3`.
 * Not built yet and left empty; to be filled once Nostr event signing is integrated.
 */
data class AppointAdminsRequest(
    val pubkeys: List<String>,
    val eventList: List<Any> = emptyList(),
)
