package io.mosavi.android.call.presentation.vm

import androidx.annotation.VisibleForTesting
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.call.R
import io.mosavi.android.call.bootstrap.CallCommandHost
import io.mosavi.android.call.bootstrap.CallHostCommand
import io.mosavi.android.call.bootstrap.CallRuntime
import io.mosavi.android.call.callLog
import io.mosavi.android.call.domain.CallDialog
import io.mosavi.android.call.domain.CallEndReason
import io.mosavi.android.call.domain.CallSession
import io.mosavi.android.call.domain.MediaPhase
import io.mosavi.android.call.domain.newCommandId
import io.mosavi.android.call.media.CallMediaState
import io.mosavi.android.call.media.MediaParticipant
import io.mosavi.android.call.moduleLog
import io.mosavi.android.call.util.failureDialog
import io.mosavi.android.call.util.toCallFailureMessage
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Session side of the group call screen, shaped like [OneToOneCallVM]: it only dispatches commands and awaits results; it does not check permissions,
 * touch Stream, or send HTTP.
 *
 * **Dispatch depends only on whether there is a `callId`**: entries from a notification/incoming call carry one, so we claim that session and wait for the user to answer. Starting from the picker and
 * joining from the banner have no callId and always go through `startOrJoinGroup`; the server resolves "the group already has a call" to the existing call
 *, so the client never decides "create or join" itself.
 */
class GroupCallVM : BaseVM<String>() {

    private var starting: Job? = null

    /** The command dispatched by this start and the call it created (only after joining), so abandonStart can tear it down on the spot. */
    private var startCommandId: String? = null
    private var startedCallId: String? = null
    private var startAbandoned = false

    /**
     * An accept has already been dispatched. The notification's answer button and the incoming screen's answer button are two entry points, and recreating the page replays the notification one;
     * a second accept would be judged "busy" by the coordinator and kill the whole answer.
     */
    private var accepted = false

    private val _callId = MutableStateFlow<String?>(null)

    /** The call this page is presenting; null until the start succeeds. The page uses it to dispatch hang-up and render the session. */
    val callId: StateFlow<String?> = _callId.asStateFlow()

    /** Local media snapshot. Room members, tracks and devices always come from Stream. */
    val media: StateFlow<CallMediaState> = CallRuntime.mediaGateway.state

    /** Target group to start/join. During dialing there is no callId yet, so the session can only be claimed by group (see session). */
    private val _pendingGroupId = MutableStateFlow<String?>(null)

    /**
     * The call this page is presenting. **While dialing it is claimed by group**: the coordinator writes the session into the store after `POST /calls` returns and before `mediaGateway.join`,
     * but callId only gets a value at `MediaJoined`. Claiming only by callId would leave
     * the caller staring at an empty page with only themselves for the whole join, before seeing the callees' avatars.
     *
     * The claiming criterion is in [mediaGroup]; once callId is known it always wins and the claiming branch steps aside.
     */
    val session: StateFlow<CallSession.Group?> =
        combine(_callId, _pendingGroupId, CallRuntime.coordinator.sessions) { id, pending, sessions ->
            sessions[id] as? CallSession.Group ?: sessions.mediaGroup(pending)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * Whether this device has joined the room in this call. **Leaving does not necessarily remove the session**: "I left" in a group call does not end the call; while the room is open
     * the session is downgraded to a banner and stays in the table (see keepsBanner in CallSessionCoordinator), so "time to close the page"
     * cannot rely on session presence alone; it must distinguish "not in yet" (incoming screen, before joining) from "already out".
     *
     * **Must be updated in the same computation as isFinished, not as a second flow derived from `mediaGateway.state`** (refactoring this away
     * brings back "the callee's page closes itself right after connecting"):
     * when a derived flow is combined with its source, on the tick combine receives the derived value the other side still uses the previously consumed value
     * which produces a moment where "this call is recorded but media is still in the pre-join empty state", so the page closes as soon as the callee joins.
     *
     * It stores the callId rather than a boolean: the page is singleTask, so one VM may host two calls in turn.
     */
    @Volatile
    private var joinedCallId: String? = null

    /**
     * This call is over: callId is known but the coordinator has no session for it (invite timed out, call ended),
     * or this device joined and then left (after leaving a group call the session stays as a banner, but the page must still close).
     * A cold flow rather than a StateFlow, for the same reason as [OneToOneCallVM.isFinished].
     */
    val isFinished: Flow<Boolean> =
        combine(
            _callId,
            CallRuntime.coordinator.sessions,
            CallRuntime.mediaGateway.state,
        ) { id, sessions, media ->
            if (media.phase != MediaPhase.NONE) joinedCallId = media.callId
            if (id == null) return@combine false
            val sessionGone = sessions[id] == null
            val leftRoom = joinedCallId == id && media.callId != id
            // Incoming screen not answered and this user is no longer ringing (answered on another device / declined; the session became a banner). Group ringing
            // requires inviteDeadlineAt, so it is never null while ringing. Accepted calls are not closed here: the accept result wraps up itself,
            // and closing the page first would leave a call without a page
            val dismissed = _isInvited.value && !accepted && joinedCallId != id &&
                (sessions[id] as? CallSession.Group)?.inviteDeadlineAt == null
            if (sessionGone || leftRoom || dismissed) {
                callLog(id).i(
                    "[ui] finish sessionGone=$sessionGone leftRoom=$leftRoom dismissed=$dismissed" +
                        " mediaCallId=${media.callId} phase=${media.phase} joined=$joinedCallId",
                )
            }
            sessionGone || leftRoom || dismissed
        }

    /**
     * Whether this call was auto-ended by this device because nobody joined after creation: groups do not show the failure page;
     * a one-time hint is shown after the page closes. Read on the tick isFinished becomes true; the coordinator records the reason before removing the session.
     */
    fun endedByNoJoinTimeout(): Boolean =
        _callId.value?.let { CallRuntime.coordinator.endedCalls.value[it] } ==
            CallEndReason.GROUP_NO_JOIN_TIMEOUT

    private val _isInvited = MutableStateFlow(false)

    /**
     * This page was opened by an invitation (the route carries a callId). Starting and banner joins have no callId and are not invitees.
     *
     * The page uses it to pick the incoming screen or the in-room screen, so it must be observable state: the injected `routeCallId` on the Activity
     * is a plain field, and Compose is not notified when `onNewIntent` changes it.
     */
    val isInvited: StateFlow<Boolean> = _isInvited.asStateFlow()

    private val _isAccepting = MutableStateFlow(false)

    /** Accept tapped and the command is in flight: the answer button spins so the user does not tap again thinking it missed. */
    val isAccepting: StateFlow<Boolean> = _isAccepting.asStateFlow()

    private val _groupName = MutableStateFlow("")

    /** Group name, used for the incoming screen's member count hint and the system caller name; empty if not found. */
    val groupName: StateFlow<String> = _groupName.asStateFlow()

    /** Own pubkey: identifies which room member is this device (mirroring, ordering). */
    val selfPubkey: String? =
        runCatching { UserManager.getCurrentUserProfile()?.pubkey }.getOrNull()

    /**
     * People already seen in the room. **Once in the room, never back to the ringing tier**: the server's ringing list is a snapshot from issue time
     * and does not shrink after members answer. Filtering only by "currently in room" would make a member jump from a room tile back to
     * a spinning ringing avatar when they hang up, looking as if the call were dialing them again.
     */
    private val seenInRoom = MutableStateFlow(RoomWitness())

    /** Member list carried in by the entry point (route params), see roster. This property is intentionally declared before it. */
    private val _entryMembers = MutableStateFlow<List<String>>(emptyList())

    /**
     * Everyone the in-room screen draws: those in the room ([RoomRoster.inRoom]) and those not yet seen by Stream
     * ([RoomRoster.pending]).
     *
     * **Both lists must come from the same computation** (same lesson as the joinedCallId comment): split into two flows each derived from
     * `media` and collected separately by the page, they get out of sync on the tick someone joins: the in-room list already has them
     * while the pending list still has them from the previous tick, so the same pubkey appears twice in one frame; the page keys its list by pubkey
     * and crashes in measure (`IllegalArgumentException: Key ... was already used`).
     */
    val roster: StateFlow<RoomRoster> =
        combine(media, session, seenInRoom, _entryMembers) { snapshot, group, witness, entry ->
            buildRoster(snapshot, group, witness.members, entry, selfPubkey)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, RoomRoster())

    /** Member list frozen at the moment of answering; null before answering, in which case the list follows the snapshot. */
    private val frozenMembers = MutableStateFlow<List<IncomingMember>?>(null)

    /**
     * Members the incoming screen draws: **draw exactly as many as the snapshot's `members`**, in-room first, still ringing after.
     *
     * **Includes self** (self is in the `already_ringing` tier): this list must truthfully show "who is in this call right now";
     * drawing one fewer person would not match the API response and would confuse the user's count.
     *
     * **Cannot reuse ringingMembers**: by design it only has the ringing tier and filters out self and joined members; and before this device
     * joins there is nobody in Stream yet, so dropping in-room members would show a group call where 5 people are already talking
     * as "0 people" on the incoming screen. The in-room screen still only trusts Stream; see CallSession.Group.roomMembers.
     *
     * The in-room and ringing tiers should not overlap; if they do, in-room wins.
     *
     * **Frozen once accept is tapped** (frozenMembers): during the few hundred ms of joining the server moves self from ringing to in-room,
     * so the list reorders, avatars switch from spinning to static and the count hint flickers. At that moment the user only wants the answer button spinning;
     * anything else moving is noise. The page then switches to the in-room screen and this frozen list is discarded.
     *
     * **An empty list is not frozen**; see freezeMembers.
     */
    val incomingMembers: StateFlow<List<IncomingMember>> =
        combine(session, frozenMembers) { group, frozen ->
            frozen?.takeIf { it.isNotEmpty() } ?: group.toIncomingMembers()
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _profiles = MutableStateFlow<Map<String, UserMetadata>>(emptyMap())

    /** pubkey -> profile. Shared by room and ringing members, cached on lookup, not re-queried during the call. */
    val profiles: StateFlow<Map<String, UserMetadata>> = _profiles.asStateFlow()

    private val _dialog = MutableStateFlow<CallDialog?>(null)

    /**
     * Pending dialog to confirm (version compatibility): dialogs from the coordinator (some members on outdated versions / all re-invitees incompatible) stay on the page;
     * 8616 on start closes the page after confirmation (see CallDialog.closesPage). null means none.
     */
    val dialog: StateFlow<CallDialog?> = _dialog.asStateFlow()

    fun dismissDialog() {
        _dialog.value = null
    }

    init {
        viewModelScope.launch {
            CallRuntime.coordinator.dialogs.collect { _dialog.value = it }
        }
        viewModelScope.launch {
            media.collect { snapshot ->
                val inRoom = snapshot.remotes.mapNotNull { it.userPubkey }.toSet()
                seenInRoom.update { it.seeing(snapshot.callId, inRoom) }
            }
        }
        // Look up names and avatars by pubkey: room members come from Stream userIds, pending members from the snapshot and entry list
        viewModelScope.launch {
            combine(roster, session) { roster, group ->
                roster.inRoom.mapNotNull { it.userPubkey } + roster.pending +
                        group?.roomMembers.orEmpty() +
                        listOfNotNull(selfPubkey, group?.inviterPubkey)
            }.collectLatest { pubkeys -> loadProfiles(pubkeys) }
        }
    }

    /**
     * Entry point once route params are ready. A [routeCallId] means an invitee (brought in by a notification/full-screen Intent),
     * which only claims the session; otherwise it is a start or join that creates/enters this group call directly.
     */
    fun bind(routeCallId: String?, groupId: String?, invitees: List<String>) {
        loadGroupName(groupId)
        _isInvited.value = routeCallId != null
        if (routeCallId != null) {
            // Reset only for a different call: replays of the same call (page recreation, tapping the notification again) must still block a second accept
            if (_callId.value != routeCallId) accepted = false
            _callId.value = routeCallId
            // Different call: the previous call's entry list is stale, for the same reason RoomWitness is scoped by callId; the page is
            // singleTask, so one VM hosts calls in turn, and keeping it would draw the previous call's people in this one
            _entryMembers.value = emptyList()
            return
        }
        // The entry point already knows who is in this call (invitees picked when starting, the people on the banner when joining): draw the list immediately
        // (see roster) and fetch profiles now instead of waiting for POST /calls; otherwise the first frame draws
        // short pubkeys + default avatars and jumps to real names/avatars a few hundred ms later, i.e. a "flash".
        // An empty list does not overwrite an existing one: the page is singleTask and may be routed to again without this param
        if (invitees.isNotEmpty()) _entryMembers.value = invitees
        viewModelScope.launch { loadProfiles(invitees) }
        startOrJoin(groupId, invitees)
    }

    /**
     * Accept (join). **Dispatched only once per page**: the notification's answer button and the incoming screen's answer button are two entry points, and recreating the page replays
     * the notification one. No retry on failure: the result goes to the Error branch, and the host shows a hint and closes the page.
     */
    fun accept() {
        val callId = _callId.value ?: return
        if (accepted) return
        accepted = true
        _isAccepting.value = true
        freezeMembers()
        viewModelScope.launch {
            val commandId = newCommandId()
            try {
                awaitMediaJoined(CallRuntime.coordinator.commandResults, commandId) {
                    CallCommandHost.dispatch(
                        MossSDK.getContext(),
                        CallHostCommand.Accept(callId, commandId),
                    )
                }
                _uiSharedState.tryEmit(UiState.Success(callId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiSharedState.tryEmit(UiState.Error(UiError(e.toCallFailureMessage())))
            } finally {
                _isAccepting.value = false
            }
        }
    }

    /**
     * Invite during the call (`POST /calls/{id}/invite`). **The page does not await the result**: whether invitees join is shown by Stream participant events and the next
     * snapshot. Hints for busy members and failures are shown by the coordinator itself (see toastBusyInvitees);
     * handling the result here too would just say the same thing twice.
     */
    fun invite(pubkeys: List<String>) {
        val callId = _callId.value ?: return
        if (pubkeys.isEmpty()) return
        CallRuntime.coordinator.invite(callId, pubkeys)
    }

    /** Callback for a successful start/join (this device has joined), called by the page when it receives `UiState.Success`. */
    fun onCallStarted(callId: String?) {
        _callId.value = callId
        // The page now owns this call; later hang-ups go through callId and no longer count as "abandoning the start"
        startCommandId = null
    }

    /**
     * Hang-up tapped before the page has a callId: abandon this start on the spot (see BaseCallActivity.abandonPendingStart for why).
     * If already joined but the page has not been filled in, hang up directly; if not yet joined, hand it to the coordinator's abort. The gap between the two (command just finished,
     * start coroutine not yet resumed) is covered by the start coroutine, which sees startAbandoned after awaitMediaJoined returns and hangs up.
     */
    fun abandonStart() {
        val commandId = startCommandId ?: return
        if (startAbandoned) return
        startAbandoned = true
        moduleLog.i("[ui] group call start abandoned on hang up commandId=$commandId callId=$startedCallId")
        startedCallId?.let { CallCommandHost.hangUp(MossSDK.getContext(), it) }
            ?: CallCommandHost.abort(commandId)
    }

    /**
     * Create a group call or join the existing one. **Idempotent**: page recreation (configuration change, re-entering `singleTask`) does not resend.
     *
     * Destroying the page before joining means abandoning this start: a call already created on the server is hung up immediately, one not yet created is handed to the coordinator
     * (same cleanup as [OneToOneCallVM]; see there for why).
     */
    private fun startOrJoin(groupId: String?, invitees: List<String>) {
        if (starting != null) return
        if (groupId.isNullOrBlank()) {
            // Group routes always carry groupId; missing means the entry point passed bad params, so do not silently sit on an empty page
            moduleLog.e("[ui] group call page without group id")
            _uiSharedState.tryEmit(UiState.Error(UiError(getStr(R.string.call_start_failed_toast))))
            return
        }
        _pendingGroupId.value = groupId
        val commandId = newCommandId()
        startCommandId = commandId
        startedCallId = null
        startAbandoned = false
        starting = viewModelScope.launch {
            try {
                val callId = awaitMediaJoined(
                    commandResults = CallRuntime.coordinator.commandResults,
                    commandId = commandId,
                ) {
                    CallCommandHost.dispatch(
                        MossSDK.getContext(),
                        CallHostCommand.StartGroup(
                            conversationId = groupId,
                            // Group calls default to no video: join with the camera off; permission is requested and video
                            // published only when the user turns the camera on in the call
                            videoRequested = false,
                            invitees = invitees,
                            displayName = _groupName.value,
                            commandId = commandId,
                        ),
                    )
                }
                startedCallId = callId
                if (startAbandoned) {
                    // abort landed after the command finished but before this coroutine resumed: the coordinator can no longer abandon it, so hang up here
                    CallCommandHost.hangUp(MossSDK.getContext(), callId)
                    return@launch
                }
                _uiSharedState.tryEmit(UiState.Success(callId))
            } catch (e: CancellationException) {
                if (!startAbandoned) {
                    moduleLog.i("[ui] group call start abandoned commandId=$commandId callId=$startedCallId")
                    startedCallId?.let { CallCommandHost.hangUp(MossSDK.getContext(), it) }
                        ?: CallCommandHost.abort(commandId)
                }
                throw e
            } catch (e: Exception) {
                // All selected members are on outdated versions (8616) and no room was created: close the page after the dialog is confirmed; other failures show a hint and close
                e.failureDialog(closesPage = true)?.let { _dialog.value = it }
                    ?: _uiSharedState.tryEmit(UiState.Error(UiError(e.toCallFailureMessage())))
            }
        }
    }

    /**
     * Freeze the member list and count hint at the moment accept is tapped; see incomingMembers for why.
     *
     * **An empty list does not count as frozen**: push payloads carry no `members` (see CallSession.Group.ringingMembers), so on the callee side
     * a session built from a push has all three tiers null; and the notification banner's answer button "creates the page" and "accepts" on the same tick, when the list
     * is necessarily still empty. Freezing it would leave the incoming screen stuck on "0 people + no avatars" for the whole accept until switching to the room
     * which is exactly what users saw. So an empty list keeps following the snapshot, and the first non-empty one gets frozen.
     */
    private fun freezeMembers() {
        val now = session.value.toIncomingMembers()
        frozenMembers.value = now
        if (now.isNotEmpty()) return
        viewModelScope.launch {
            frozenMembers.value = session.map { it.toIncomingMembers() }.first { it.isNotEmpty() }
        }
    }

    /** Only look up what has not been looked up; leave it empty if not found, and the page falls back to a short pubkey + default avatar. */
    private suspend fun loadProfiles(pubkeys: List<String>) {
        val missing = pubkeys.distinct().filterNot { it.isBlank() || it in _profiles.value }
        if (missing.isEmpty()) return
        val loaded = withContext(Dispatchers.IO) {
            missing.mapNotNull { pubkey ->
                runCatching { UserMetadataRepo.instance.safeQuery(pubkey) }
                    .onFailure { moduleLog.e("[ui] load member profile failed: ${it.message}") }
                    .getOrNull()
                    ?.let { pubkey to it }
            }
        }
        if (loaded.isEmpty()) return
        _profiles.value = _profiles.value + loaded
    }

    private fun loadGroupName(groupId: String?) {
        if (groupId.isNullOrBlank() || _groupName.value.isNotEmpty()) return
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) {
                runCatching {
                    GroupMetadataRepo.instance.querySync(groupId)?.groupName()
                }.onFailure { moduleLog.e("[ui] load group name failed: ${it.message}") }
                    .getOrNull()
            }
            _groupName.value = name.orEmpty()
        }
    }
}

/**
 * Incoming screen member entry. `isInRoom` distinguishes "already in the call" from "being called like me": the former draws a static avatar,
 * the latter a waiting animation, so the user can see at a glance that people are already talking.
 */
data class IncomingMember(val pubkey: String, val isInRoom: Boolean)

/**
 * Members of this call seen in Stream (see GroupCallVM.seenInRoom).
 *
 * Scoped by callId: the page is singleTask and one VM may host two calls in turn; the previous call's list must not hide this call's
 * ringing avatars (same reason as GroupCallVM.joinedCallId).
 */
internal data class RoomWitness(
    val callId: String? = null,
    val members: Set<String> = emptySet(),
) {
    /** Start over when the call changes (Stream's callId changes); within one call it only grows, people who left are kept. */
    fun seeing(callId: String?, inRoom: Set<String>): RoomWitness =
        if (this.callId != callId) RoomWitness(callId, inRoom)
        else copy(members = members + inRoom)
}

/**
 * People the page draws on this tick. [inRoom] are known to Stream (self first); [pending] are pubkeys "the server/entry says are in this call
 * but Stream has not seen yet". The two do not overlap because they come from the same computation; see GroupCallVM.roster.
 */
data class RoomRoster(
    val inRoom: List<MediaParticipant> = emptyList(),
    val pending: List<String> = emptyList(),
)

/**
 * Computes the full list for this tick from one media snapshot.
 *
 * [RoomRoster.inRoom] **one tile per person**: when one account joins from several devices Stream has several participants with the same
 * `userPubkey`; the dedup key matches CallParticipant.id. Participants without a recognizable pubkey (old clients that did not put a userId
 * in the token) fall back to Stream participant ids, one tile each, which beats merging them into one person.
 *
 * [RoomRoster.pending] merges three sources; missing any of them drops people from the page:
 * - `ringingMembers`: invited and still ringing
 * - `roomMembers`: the server says they are in the room. In the first few hundred ms after joining Stream has no remote participants; without this tier
 *   someone joining from the banner would face a page with only themselves (the in-room screen still only trusts Stream; this just draws people
 *   before Stream sees them, see CallSession.Group.roomMembers)
 * - [entry]: carried in by the route (invitees picked when starting, the people on the banner when joining). It arrives before the server snapshot,
 *   so the page has people as soon as it opens without waiting for `POST /calls`. **It yields as soon as the server reports a list** (see below)
 *
 * **Once the server reports anyone, its list wins entirely**: the `members` from `POST /calls` and `call.group.banner` are
 * full lists; declined / timed out / removed people no longer appear. The entry list is by design just a placeholder "until the server responds";
 * it only adds people and never shrinks. Keep merging it and the people the server removed stay spinning in the pending tier forever,
 * while banners with `members` are the only way to converge the invite list.
 *
 * **The criterion is "the two server tiers combined are non-empty", not "non-null"**: in the `POST /calls` response the caller is in the `joining`
 * tier and in neither list (see CallSnapshotResponse.CallMemberResponse); if invitees are not yet marked
 * `already_ringing`, both tiers are empty lists. Checking for non-null would clear the entry list while dialing, leaving the caller
 * facing a page with only themselves. Better to draw a bit longer than to empty the page. The cost: a "server says only I am left" state
 * cannot be corrected until the next non-empty list.
 */
@VisibleForTesting
internal fun buildRoster(
    snapshot: CallMediaState,
    group: CallSession.Group?,
    seen: Set<String>,
    entry: List<String>,
    self: String?,
): RoomRoster {
    val inRoom = (listOfNotNull(snapshot.local) + snapshot.remotes)
        .distinctBy { it.userPubkey ?: it.id }
    // Drop the entry list once the server reports anyone (see KDoc): it only adds people and never shrinks
    val fromServer = group?.roomMembers.orEmpty() + group?.ringingMembers.orEmpty()
    return RoomRoster(
        inRoom = inRoom,
        pending = pendingToShow(
            pending = fromServer + if (fromServer.isEmpty()) entry else emptyList(),
            // This device also counts as in the room: it is filtered here as well as by self
            inRoom = inRoom.mapNotNull { it.userPubkey }.toSet(),
            seen = seen,
            busy = group?.busyMembers.orEmpty().toSet(),
            self = self,
        ),
    )
}

/**
 * People in the pending tier that should still be drawn. Four filters: currently in the room (visible to Stream, shown in the participant list instead),
 * joined then left ([RoomWitness]), busy (not actually ringing; never drawn on the dialing page), and self.
 *
 * The three sources overlap (the two server tiers and the entry list describe the same people), so a final `distinct`:
 * the page keys its list by pubkey, and duplicates crash in measure.
 *
 * Busy and pending should not overlap; if they do, **busy wins**: better to draw one tile fewer than to make the user wait for someone
 * who will not come.
 *
 * **There is no fifth filter**: the server does not send per-member invite deadlines, so the client cannot tell who has timed out; a ringing callee declining
 * also has no downstream event and must wait for the next snapshot. Adding polling for it is explicitly out of scope.
 */
@VisibleForTesting
internal fun pendingToShow(
    pending: List<String>,
    inRoom: Set<String>,
    seen: Set<String>,
    busy: Set<String>,
    self: String?,
): List<String> = pending
    .filterNot { it in inRoom || it in seen || it in busy || it == self }
    .distinct()

/**
 * Claim the session by group while dialing: the one whose media this device is currently using counts (see GroupCallVM.session for why).
 *
 * **The criterion is "media phase is not `NONE`", not `== JOINING`**: the coordinator moves the session to `JOINED` on the tick the join completes,
 * while callId only reaches the VM after `MediaJoined` loops back to the page via UiState. Matching only `JOINING`
 * would lose the session in between, and the callee avatars would disappear and come back, the "flash" users saw.
 * An older banner-state session in the same group is `NONE` and is not matched.
 *
 * Under the single-call constraint at most one session uses media at a time; if several match, take the first. That would already be a coordinator bug
 * and is not for this code to cover.
 */
@VisibleForTesting
internal fun Map<String, CallSession>.mediaGroup(groupId: String?): CallSession.Group? {
    if (groupId.isNullOrBlank()) return null
    return values.firstOrNull {
        it is CallSession.Group &&
            it.conversationId == groupId &&
            it.mediaPhase != MediaPhase.NONE
    } as? CallSession.Group
}

/** Builds the incoming screen list from the two snapshot tiers: in-room first, still ringing after, nobody left out (including self). */
private fun CallSession.Group?.toIncomingMembers(): List<IncomingMember> {
    val inRoom = this?.roomMembers.orEmpty()
    val ringing = this?.ringingMembers.orEmpty().filterNot { it in inRoom }
    return inRoom.map { IncomingMember(it, isInRoom = true) } +
            ringing.map { IncomingMember(it, isInRoom = false) }
}
