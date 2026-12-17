package io.mosavi.android.call.model.res

import androidx.annotation.Keep
import com.squareup.moshi.JsonClass

/**
 * Success payload of `POST /calls/{id}/invite`: only expresses "who wasn't invited this time".
 *
 * Everything else is still not in the response: who was invited and who joined come from Stream participant events and the next snapshot.
 * Both lists treat absence as "none", not "didn't say": the client uses them to inform the user, so if missing assume nobody;
 * better to skip a hint than to falsely claim someone is busy / on an outdated version.
 */
@Keep
@JsonClass(generateAdapter = true)
internal data class InviteResponse(
    val busyMembers: List<String>? = null,
    /** People not invited due to outdated versions (no device on ≥ 1.9.4); they never also appear in `busyMembers`. */
    val incompatibleMembers: List<String>? = null,
)

/** Domain-layer shape of [InviteResponse], with absence folded into empty lists. */
data class InviteOutcome(
    val busyMembers: List<String> = emptyList(),
    val incompatibleMembers: List<String> = emptyList(),
)
