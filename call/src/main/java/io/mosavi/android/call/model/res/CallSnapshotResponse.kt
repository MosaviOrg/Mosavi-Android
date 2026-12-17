package io.mosavi.android.call.model.res

import androidx.annotation.Keep
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.call.domain.CallDeadline
import io.mosavi.android.call.domain.CallServerState
import io.mosavi.android.call.domain.CallSession
import io.mosavi.android.call.domain.ChatType
import io.mosavi.android.call.moduleLog
import com.squareup.moshi.JsonClass

/** Envelope of `GET /calls/active`. */
@Keep
@JsonClass(generateAdapter = true)
internal data class ActiveSnapshotResponse(
    val calls: List<CallSnapshotResponse>? = null,
)

/**
 * Full client view of a single call, **one structure shared by three places**: active snapshot entries, `data` of Switchboard downstream events,
 * and push wake-up payloads. So there's only one way to parse and apply state, with no per-source branches.
 *
 * The only difference from the active snapshot is the range of `state`: snapshots by definition contain no terminal states, while `call.end` carries exactly those.
 * The field set is identical.
 *
 * **No `mediaConfig` / `token`**: credentials are only delivered via successful HTTP responses.
 *
 * `roomExpAt` is sent by the server but has no client consumer yet, so it isn't parsed; extra fields don't bother Moshi.
 */
@Keep
@JsonClass(generateAdapter = true)
internal data class CallSnapshotResponse(
    val callId: String? = null,
    /** `1` = 1v1, `2` = group chat; same shape as the credential response and request body. */
    val chatType: Int? = null,
    val conversationId: String? = null,
    val state: String? = null,
    val stateVersion: Long? = null,
    val isVideo: Boolean? = null,
    val callerPubkey: String? = null,
    val calleePubkey: String? = null,
    val creatingDeadlineAt: Long? = null,
    val ringDeadlineAt: Long? = null,
    val groupId: String? = null,
    val inviterPubkey: String? = null,
    val inviteDeadlineAt: Long? = null,
    val graceDeadlineAt: Long? = null,
    /** Only the active snapshot has it; downstream events don't, in which case the whole field is absent (see null semantics in toSessionOrNull). */
    val members: List<CallMemberResponse>? = null,
    /**
     * Pubkeys of busy members: they're in another call and the server didn't ring them. Delivered alongside `members`,
     * absence means the same as for `members`: null is "this payload didn't say", and only an empty list means "the server says nobody is busy".
     */
    val busyMembers: List<String>? = null,
    /** End reason from the server, shown verbatim as toast text; shown whenever non-empty, see onEvent in CallEventSynchronizer. */
    val endReason: String? = null,
)

/** Group call room participant entry (`GET /calls/active`'s `ActiveCallMember`), reused by the create response (`POST /calls`). */
@Keep
@JsonClass(generateAdapter = true)
internal data class CallMemberResponse(
    val userPubkey: String? = null,
    /**
     * `already_in_room` = currently in the room; `already_ringing` = invite still valid but not yet joined.
     * Busy isn't here; it goes through the sibling `busyMembers`.
     *
     * `joining` = accepted and joining the room. In snapshots and downstream events it's merged into the in-room tier (see toSessionOrNull);
     * in the create response that entry is the caller themselves and goes into neither tier, since the caller is shown as Stream's local participant.
     * Unrecognized values are dropped.
     */
    val status: String? = null,
)

/** `status` values from the server that go to the UI; shared by the create response (see CallCredentialResponse). */
internal const val MEMBER_STATUS_RINGING = "already_ringing"
internal const val MEMBER_STATUS_IN_ROOM = "already_in_room"
internal const val MEMBER_STATUS_JOINING = "joining"

/**
 * Active call snapshot (`GET /calls/active`). **Contains no server time**: whether a deadline has passed is decided by the client using
 * [io.mosavi.android.call.domain.CallClock].
 */
data class ActiveSnapshot(val calls: List<CallSession>)

/**
 * The snapshot is the authoritative recovery channel, and a single bad entry shouldn't invalidate it: unrecognized entries are skipped and logged, the rest recover normally.
 *
 * The server does not send `serverTime`, so there are no required fields here and the snapshot is never invalidated by missing fields.
 */
internal fun ActiveSnapshotResponse.toSnapshot() = ActiveSnapshot(
    calls = calls.orEmpty().mapNotNull { entry ->
        entry.toSessionOrNull().also {
            if (it == null) moduleLog.e("[api] snapshot drops entry callId=${entry.callId}")
        }
    },
)

/**
 * An entry is given up only when "we can't tell which call it is" (callId / chatType / conversationId, plus groupId for groups);
 * other missing fields take safe defaults: recovering a slightly incomplete session beats having the whole call vanish for the user.
 *
 * The local media phase isn't in the payload; the caller carries it over from the local session.
 */
internal fun CallSnapshotResponse.toSessionOrNull(): CallSession? {
    val type = ChatType.ofWire(chatType) ?: return null
    val id = callId ?: return null
    val conversation = conversationId ?: return null
    val serverState = CallServerState.of(state.orEmpty())
    val version = stateVersion ?: 0
    val video = isVideo ?: false
    return when (type) {
        ChatType.ONE_TO_ONE -> CallSession.OneToOne(
            callId = id,
            conversationId = peerPubkey(conversation),
            isVideo = video,
            state = serverState,
            stateVersion = version,
            callerPubkey = callerPubkey,
            calleePubkey = calleePubkey,
            deadline = deadline(),
        )

        ChatType.GROUP -> {
            // For groups, groupId is, like callId, a prerequisite for "recognizing which call this is"
            val group = groupId ?: return null
            CallSession.Group(
                callId = id,
                conversationId = conversation,
                isVideo = video,
                state = serverState,
                stateVersion = version,
                groupId = group,
                inviterPubkey = inviterPubkey,
                inviteDeadlineAt = inviteDeadlineAt,
                graceDeadlineAt = graceDeadlineAt,
                // Without members in the payload both tiers stay null: "didn't say" keeps the local lists, only "said nobody" is an empty list
                ringingMembers = members.pubkeysWith(MEMBER_STATUS_RINGING),
                // The in-room tier only feeds the incoming call screen: Stream has nobody yet at that point, so this is the only source
                // (the in-room screen still trusts only the SDK, see CallSession.Group.roomMembers)
                // `joining` counts too: after a member accepts, the server first pushes a full list with joining, and Stream reports participant-joined about 1s
                // later. Dropping it would leave them in neither tier meanwhile, and their avatar on the dialing screen would disappear and reappear
                roomMembers = members.pubkeysWith(MEMBER_STATUS_IN_ROOM, MEMBER_STATUS_JOINING),
                // Busy: the dialing screen doesn't draw them; it's parsed precisely to remove them from the ringing tier (see CallSession.Group.busyMembers)
                busyMembers = busyMembers,
            )
        }
    }
}

/** Takes the pubkeys of one `members` tier by `status`; returns null when the whole field is absent (semantics in CallSession.Group). */
internal fun List<CallMemberResponse>?.pubkeysWith(vararg statuses: String): List<String>? =
    this?.filter { it.status in statuses }?.mapNotNull { it.userPubkey }

/**
 * 1v1 sessions are identified locally by the **peer's** pubkey, so `conversationId` must be converted by role.
 *
 * The server sends the value the caller filled in when creating (the peer from the caller's view) to both sides verbatim, **which for the callee is themselves**.
 * Using it directly would make the callee's screen load their own avatar and name, and the system incoming call address and notification Intent pubkey would all be wrong.
 * Fixing it once at the mapping is safer than having four callers each check it.
 *
 * If we can't tell which side we are (missing caller/callee, or current user unreadable), fall back to the payload value, which is already correct for the caller.
 *
 * Reading the current user **is always fault-tolerant**: it lives in MMKV, and a push may start the process before KV is initialized
 * (same for `CallClock`). If unreadable, fall back to the original value; reading the user must never crash parsing of the whole snapshot.
 */
private fun CallSnapshotResponse.peerPubkey(fallback: String): String {
    val self = runCatching { UserManager.getCurrentUserProfile()?.pubkey }.getOrNull()
        ?: return fallback
    return when (self) {
        callerPubkey -> calleePubkey
        calleePubkey -> callerPubkey
        else -> null
    } ?: fallback
}

/**
 * The payload carries only one deadline per state: `ringDeadlineAt` for 1v1, `creatingDeadlineAt` for group `CREATING`.
 *
 * Two present isn't an error either: take the earliest one by state progression order, which is the one expiring first and actually constraining this device.
 */
private fun CallSnapshotResponse.deadline(): CallDeadline? = listOfNotNull(
    creatingDeadlineAt?.let { CallDeadline(CallDeadline.Kind.CREATING, it) },
    ringDeadlineAt?.let { CallDeadline(CallDeadline.Kind.RING, it) },
).firstOrNull()
