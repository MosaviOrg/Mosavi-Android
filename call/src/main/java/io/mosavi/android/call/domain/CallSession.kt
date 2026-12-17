package io.mosavi.android.call.domain

/**
 * Local session state. The server is authoritative; this is only a replica:
 * the client doesn't transition business terminal states. stateVersion is only for logging: the server sends several events with the same version for one transition,
 * so it can't tell whether an action was already applied (see CallEventSynchronizer).
 *
 * **Contains no token or mediaConfig**: credentials live only in memory for the lifetime of this join,
 * and are handed from [io.mosavi.android.call.model.res.CallCredentials] straight to the media layer, never through here.
 */
sealed class CallSession {
    abstract val callId: String
    abstract val conversationId: String
    abstract val isVideo: Boolean
    abstract val state: CallServerState
    abstract val stateVersion: Long

    /** Local media phase. Orthogonal to the server state: without it, debugging can't tell "the server didn't advance" from "we didn't join". */
    abstract val mediaPhase: MediaPhase

    abstract fun withMediaPhase(phase: MediaPhase): CallSession
    abstract fun withState(state: CallServerState, stateVersion: Long): CallSession

    val chatType: ChatType
        get() = when (this) {
            is OneToOne -> ChatType.ONE_TO_ONE
            is Group -> ChatType.GROUP
        }

    data class OneToOne(
        override val callId: String,
        override val conversationId: String,
        override val isVideo: Boolean,
        override val state: CallServerState,
        override val stateVersion: Long,
        override val mediaPhase: MediaPhase = MediaPhase.NONE,
        val callerPubkey: String? = null,
        val calleePubkey: String? = null,
        /** Which deadline currently applies; the snapshot returns only one per state. */
        val deadline: CallDeadline? = null,
    ) : CallSession() {
        override fun withMediaPhase(phase: MediaPhase) = copy(mediaPhase = phase)
        override fun withState(state: CallServerState, stateVersion: Long) =
            copy(state = state, stateVersion = stateVersion)
    }

    data class Group(
        override val callId: String,
        override val conversationId: String,
        override val isVideo: Boolean,
        override val state: CallServerState,
        override val stateVersion: Long,
        override val mediaPhase: MediaPhase = MediaPhase.NONE,
        val groupId: String? = null,
        val inviterPubkey: String? = null,
        /** Invite timeout belonging only to the current user; group ringing follows this, not state. */
        val inviteDeadlineAt: Long? = null,
        val graceDeadlineAt: Long? = null,
        /**
         * Pubkeys of invited members who haven't joined yet (the snapshot entries with `status = already_ringing`).
         *
         * **null and an empty list are different**: only active snapshots carry `members`, downstream events don't. null means
         * "this payload didn't say", so keep the existing local list; only an empty list means "the server says nobody is ringing"
         * (see mergeOnto in CallEventSynchronizer).
         *
         * It is **a slice taken at issue time**: the server API has no per-member invite deadline, so the client can't remove timed-out people itself;
         * they only disappear from the list with the next snapshot or when they actually join (Stream participant events).
         */
        val ringingMembers: List<String>? = null,
        /**
         * Pubkeys of members with `status = already_in_room` or `joining` (answered, joining) in the snapshot;
         * null vs. empty list as in ringingMembers.
         *
         * **Only for the incoming screen**: in-room screens always follow Stream participant events. This is a slice at issue time, and merging it
         * after joining would only fight the SDK. But before the incoming screen joins, Stream has nobody in it,
         * so the server's list is the only source of "who is already in the call".
         */
        val roomMembers: List<String>? = null,
        /**
         * Members in the payload's `busyMembers`: they're in another call, and the server **didn't ring them**.
         * null vs. empty list as in ringingMembers.
         *
         * **A separate bucket, never drawn on the calling screen**. It exists to pull them out of the ringing bucket: merging them into ringing
         * would have the user staring at a spinning avatar, waiting for someone who will neither ring nor join.
         *
         * So this bucket goes into no list: no tile, not counted in the banner member count, and not excluded from the re-invite picker
         * (they're invisible on screen, so if the user wants to invite them again it should work; see markRinging in CallSessionCoordinator).
         */
        val busyMembers: List<String>? = null,
    ) : CallSession() {
        override fun withMediaPhase(phase: MediaPhase) = copy(mediaPhase = phase)
        override fun withState(state: CallServerState, stateVersion: Long) =
            copy(state = state, stateVersion = stateVersion)
    }
}

/** `wireValue` is the `chatType` of `POST /calls`; don't write raw numbers at call sites. */
enum class ChatType(val wireValue: Int) {
    ONE_TO_ONE(1),
    GROUP(2);

    companion object {
        /** Credential responses and snapshot entries use this same number for `chatType`; unrecognized values return null and the caller decides how to handle it. */
        fun ofWire(wireValue: Int?): ChatType? = entries.firstOrNull { it.wireValue == wireValue }
    }
}

/**
 * Server state enum. Unknown values all map to [UNKNOWN]: keep the current presentation phase,
 * don't judge failure, don't close the UI, don't send HTTP; version and deadline advance as usual.
 */
enum class CallServerState {
    // 1v1
    CREATING, CALLER_JOINING, RINGING, ANSWERED, CONNECTED,

    // Group
    ACTIVE, EMPTY_GRACE,

    // Terminal (shared by both)
    REJECTED, CANCELED, MISSED, FAILED, ENDED,

    UNKNOWN;

    val isTerminal: Boolean
        get() = this == REJECTED || this == CANCELED || this == MISSED ||
            this == FAILED || this == ENDED

    companion object {
        fun of(raw: String): CallServerState =
            entries.firstOrNull { it != UNKNOWN && it.name == raw } ?: UNKNOWN
    }
}

/** Local media phase; Stream SDK is the source of truth. */
enum class MediaPhase { NONE, JOINING, JOINED, LEAVING }

/**
 * Why the local session ended. **For presentation only**, not a business terminal state: the server rules on terminal states,
 * and the client derives this from the downstream `state` and the local cleanup path, so the screen still knows what to draw after the session is deleted.
 *
 * A 1v1 caller hitting TIMEOUT / REJECTED / FAILED / CANCELED / ERROR before connecting stays on the failure page;
 * everything else closes the screen directly. Groups only recognize GROUP_NO_JOIN_TIMEOUT (one prompt after closing).
 */
enum class CallEndReason {
    /** Ring timeout: server `MISSED` or the local ring deadline expired. */
    TIMEOUT,

    /** The peer declined (`REJECTED`). */
    REJECTED,

    /** The server ruled failure (`FAILED`): room creation failed, callee unreachable, first join timed out, etc.; the client doesn't distinguish. */
    FAILED,

    /** Server `CANCELED`: the caller cancelled (callee's view). */
    CANCELED,

    /** Answered on another device (`ANSWERED`). */
    ANSWERED_ELSEWHERE,

    /** The peer ended normally (`ENDED` and other terminal states not listed above). */
    REMOTE_ENDED,

    /** The local user hung up / declined / left. */
    LOCAL,

    /** Local media failure: join failed or timed out, foreground service unavailable, kicked from the room before connecting. */
    ERROR,

    /** A group voice call where nobody joined after creation, ended automatically at the local threshold. */
    GROUP_NO_JOIN_TIMEOUT,
}

/** Deadline values always come from the server; the client hardcodes no seconds. */
data class CallDeadline(val kind: Kind, val atMillis: Long) {
    enum class Kind { CREATING, FIRST_JOIN, RING }
}

/**
 * Group calls belonging to the group [groupId]. The group id comes from [CallSession.Group.groupId] first; on sessions created from credentials or pushes
 * it may still be null, in which case conversationId is the group id (see CallSnapshotResponse.toSessionOrNull).
 */
internal fun Collection<CallSession>.groupCallsOf(groupId: String): List<CallSession.Group> =
    filterIsInstance<CallSession.Group>().filter { (it.groupId ?: it.conversationId) == groupId }
