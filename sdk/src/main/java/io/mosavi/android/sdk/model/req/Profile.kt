package io.mosavi.android.sdk.model.req

import io.mosavi.android.sdk.nostr.model.Event

/**
 * UpdateProfileRequest: shared by `POST /api/v1/me/profile` create user (initial profile setup) and `PUT /api/v1/me/profile` update user info.
 *
 * `metadata` is a client-signed Nostr kind=0 event whose `content` is a JSON string with required `name`;
 * the server parses supported fields present in content (name/picture/about/nip05/lud16/gender/location/deleted),
 * persists them and publishes the original event to the relay, so the client does not need to publish it directly.
 * `metadata.pubkey` must equal the authenticated pubkey in the request headers (self only).
 */
data class UpdateProfileRequest(
    val metadata: Event,
)
