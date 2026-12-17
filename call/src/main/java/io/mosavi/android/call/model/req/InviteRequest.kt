package io.mosavi.android.call.model.req

import androidx.annotation.Keep
import com.squareup.moshi.JsonClass

/**
 * Request body of `POST /calls/{id}/invite`.
 *
 * [invitees] has at least 1 and at most 50 people. Those already in the room or with an unexpired invite are skipped by the server and not rung again,
 * so re-inviting the same people is naturally idempotent and the client sends no idempotency key.
 */
@Keep
@JsonClass(generateAdapter = true)
internal data class InviteRequest(val invitees: List<String>)
