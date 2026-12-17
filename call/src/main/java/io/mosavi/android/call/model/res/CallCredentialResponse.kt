package io.mosavi.android.call.model.res

import androidx.annotation.Keep
import io.mosavi.android.call.domain.CallDeadline
import io.mosavi.android.call.domain.CallServerState
import io.mosavi.android.call.domain.ChatType
import io.mosavi.android.call.media.MediaConfig
import com.squareup.moshi.JsonClass

/**
 * Common fields of credential responses, shared by `POST /calls` and `POST /calls/{id}/accept`.
 *
 * **No `conversationId`**: neither endpoint returns it; the caller fills it in from the request params or the local session.
 *
 * **`members` is parsed, but only as "the first list"**: group `POST /calls` includes in-room/ringing members.
 * It's the only list the caller gets during the whole dialing phase: the active snapshot is fetched only once on WS `onOpen`, and the caller never receives
 * the `ACTIVE` pushed to invitees. Without parsing it, the ringing members under the dialing screen would stay empty.
 *
 * Applied exactly like the snapshot, with no new branches: the in-room tier still only feeds the incoming call screen (the in-room screen trusts only Stream), the ringing tier goes to the UI,
 * and **it's never used to re-invite**. Its staleness is inherited too: people who declined/timed out disappear only with the next snapshot; no polling is added for it.
 */
@Keep
@JsonClass(generateAdapter = true)
internal data class CallCredentialResponse(
    val callId: String? = null,
    /** `1` = 1v1, `2` = group chat; same shape as the request body's `chatType` (`POST /calls`). */
    val chatType: Int? = null,
    val state: String? = null,
    val stateVersion: Long? = null,
    val isVideo: Boolean? = null,
    /** Room coordinates (`roomUrl` is also returned but carries no apiKey, so it isn't read). */
    val mediaConfig: MediaConfigResponse? = null,
    val token: String? = null,
    /**
     * Join deadline, 1v1 only: on create it's "creation + 25s" (`POST /calls`), on accept it's "accept time + 25s" (`POST /calls/{id}/accept`),
     * both meaning "must join within this time". For groups it's only returned on create while still `CREATING`.
     */
    val joinDeadlineAt: Long? = null,
    /** Group only: member slice at issuance, same shape as `GET /calls/active`'s `members`. */
    val members: List<CallMemberResponse>? = null,
    /** Group only: pubkeys of busy members, same shape as `GET /calls/active`'s `busyMembers`; absence means the same as for `members`. */
    val busyMembers: List<String>? = null,
    /** New group calls only: members not invited this time due to outdated versions; absent means empty (`CreateCallData.incompatibleMembers`). */
    val incompatibleMembers: List<String>? = null,
)

@Keep
@JsonClass(generateAdapter = true)
internal data class MediaConfigResponse(
    val apiKey: String? = null,
    val callType: String? = null,
    val callId: String? = null,
)

/**
 * Credentials from a successful write response. `mediaConfig` / `token` are only for this join;
 * never persisted, never written into [io.mosavi.android.call.domain.CallSession], never logged.
 */
data class CallCredentials(
    val callId: String,
    val chatType: ChatType,
    val conversationId: String,
    val state: CallServerState,
    val stateVersion: Long,
    /** The response is authoritative and may be the opposite of the button the user tapped (group hit an existing call). */
    val isVideo: Boolean,
    val mediaConfig: MediaConfig,
    /** Stream user JWT; `call_cids` contains only this call, so a different call needs a different token. */
    val token: String?,
    val deadline: CallDeadline? = null,
    /**
     * Group ringing members (`status = already_ringing`); null vs. empty list means the same as in
     * [io.mosavi.android.call.domain.CallSession.Group.ringingMembers];
     * null means "this response didn't say", so keep the local list. Always null for 1v1.
     */
    val ringingMembers: List<String>? = null,
    /** Group in-room members (`status = already_in_room`); null vs. empty list as in ringingMembers. */
    val roomMembers: List<String>? = null,
    /** Group busy members (payload `busyMembers`); null vs. empty list as in ringingMembers. */
    val busyMembers: List<String>? = null,
    /**
     * Members not invited due to outdated versions when starting a group call, used only to show "Some members can't join the call" right away; not stored in the session.
     * Absence is folded into an empty list: it isn't a list tier, so there's no "keep local" for it.
     */
    val incompatibleMembers: List<String> = emptyList(),
)
