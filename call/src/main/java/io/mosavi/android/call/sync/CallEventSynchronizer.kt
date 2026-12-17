package io.mosavi.android.call.sync

import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.call.R
import io.mosavi.android.call.callLog
import io.mosavi.android.call.data.CallApi
import io.mosavi.android.call.domain.CallClock
import io.mosavi.android.call.domain.CallEndReason
import io.mosavi.android.call.domain.CallServerState
import io.mosavi.android.call.domain.CallSession
import io.mosavi.android.call.domain.CallSessionCoordinator
import io.mosavi.android.call.domain.CallSessionStore
import io.mosavi.android.call.domain.ChatType
import io.mosavi.android.call.domain.MediaPhase
import io.mosavi.android.call.model.res.CallSnapshotResponse
import io.mosavi.android.call.model.res.toSessionOrNull
import io.mosavi.android.call.moduleLog
import io.mosavi.android.call.telecom.TelecomDisconnectCause
import io.mosavi.android.call.util.toastCall
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.GroupNotification
import io.mosavi.android.sdk.nostr.model.GroupNotificationInfo
import io.mosavi.android.sdk.nostr.model.GroupNotificationType
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.nostr.model.TagType
import io.mosavi.android.sdk.repo.DBHelper
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.util.EncryptUtils
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.sdk.util.toJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Downstream event convergence. WS and Push share the same entry point.
 *
 * **Ignores `stateVersion`**: the server sends two events with the same version for one state transition (observed: banner v4 arrives first, then the answered-elsewhere
 * END v4 right after; a version fence swallowed the latter as a duplicate and the ringing never stopped). Versions only tell newer from older state, not whether an action was done,
 * so deduplication here is by action (see the three tables starting with tombstones):
 *
 * - `call.group.banner` only writes display fields; it neither starts nor stops ringing.
 * - `call.end` with a terminal state always wraps up; a non-terminal one stops ringing, and is ignored if this device already answered this call.
 * - `call.incoming` rings only once per round; calls that were stopped, expired, or arrive while already in a call don't ring.
 *
 * All side effects (ringing, system incoming calls, session deletion) go through [CallSessionCoordinator]; Telecom and media are never touched directly.
 */
class CallEventSynchronizer(
    private val scope: CoroutineScope,
    private val api: CallApi,
    private val store: CallSessionStore,
    private val coordinator: CallSessionCoordinator,
) {

    /** See `onEvent`: event consumption (dedup + store + present) is fully serialized, which is what makes it both atomic and ordered. */
    private val eventLock = Any()

    /**
     * The three action-dedup tables, **read and written only inside eventLock**. A few dozen bytes per call, never cleaned up.
     *
     * - tombstones: calls that received a terminal END. Terminal states are irreversible, so every later event for the call (including snapshot entries) is dropped.
     * - presentedRound: the last incoming call round presented per call (deadline + version; see isNewRound for comparison).
     *   Incoming events not newer than it are WS + Push double delivery or late old invites, and don't ring again.
     *   A stop-ringing END needs no separate record: it stops exactly this round, which is already in the table.
     * - unknownStop: a stop-ringing END arrived but this device hasn't presented any round yet (the incoming call is still on its way via Push).
     *   Since we don't know which round was stopped, later incoming calls ring only if the member list still shows the user ringing; see onIncoming.
     */
    private val tombstones = HashSet<String>()
    private val presentedRound = HashMap<String, PresentedRound>()
    private val unknownStop = HashSet<String>()

    /** In-flight flag for snapshot fetching; see `syncActiveSnapshot` for why. Not shared with eventLock, which only guards the store. */
    private val snapshotSyncing = AtomicBoolean(false)

    /**
     * Entry point for raw WS messages. Non-call events are passed through untouched, without parsing or logging.
     *
     * The outermost layer received is the Switchboard forwarding envelope, with the event envelope in its `data`;
     * skipping this layer yields an empty event whose `cmd` is always null.
     *
     * Unwrapping uses [io.mosavi.android.sdk.util.EncryptUtils.wsDecryptData], the same as HomeApp /
     * MomentsUtils do for other categories: when the outer layer has `encrypt_key`, `data` is a ciphertext **string**.
     * Skipping this layer, Gson would just parse the whole event to null and silently drop it, losing both incoming calls and hang-ups.
     */
    fun onDownstreamMessage(raw: String) {
        if (!raw.contains(SWITCHBOARD_CATEGORY)) return
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return
        if (root.optString("category") != SWITCHBOARD_CATEGORY) return
        val envelope = runCatching {
            EncryptUtils.wsDecryptData(root.optString("encrypt_key", ""), root)
        }.getOrElse {
            moduleLog.e("[ws] drop undecryptable message: ${it.message}")
            return
        }
        val envelopeStr = envelope.toString()
        // call.toast's data isn't a snapshot, so it's routed before unwrapping. Going through CallServerEvent would, first, parse it for nothing
        // (its data is parsed as a snapshot, losing code/params), and second, if toast data ever had a field with the same name as a snapshot field
        // but a different type, that parse would fail entirely and return null, dropping the toast before it reached its branch
        if (envelope.optString("cmd") == CMD_TOAST) {
            onToast(envelopeStr)
            return
        }
        val event = envelopeStr.fromJson<CallServerEvent>() ?: run {
            moduleLog.e("[ws] drop unreadable envelope")
            return
        }
        if (event.type == CallEventType.UNKNOWN) {
            moduleLog.i("[ws] ignore unknown cmd=${event.cmd}")
            return
        }
        onEvent(event)
    }

    /**
     * `call.toast`: not part of dedup and doesn't affect any session state.
     * Takes the whole envelope string (routing happens before parsing, see onDownstreamMessage) and parses it with its own model.
     *
     * Unrecognized ones are only logged, not shown (logging the server's `toastText` so we know which text to add).
     * Group busy additionally writes a local gray-text notice into the group chat; see saveGroupCallNotJoined.
     */
    private fun onToast(raw: String) {
        val event = raw.fromJson<CallToastEvent>()
        val payload = event?.data ?: run {
            moduleLog.e("[ws] drop unreadable call.toast")
            return
        }
        val text = toastTextOf(payload)
        callLog(payload.callId).i(
            "[ws] toast code=${payload.code} shown=${text != null}" +
                " server=${payload.toastText}",
        )
        text?.let { toastCall(it) }
        if (payload.code == TOAST_CODE_GROUP_INVITE_BUSY) {
            saveGroupCallNotJoined(payload, event.occurredAt)
        }
    }

    /**
     * Group busy received = the user didn't join this group call: write a "Didn't join this group call" notice into the group chat (requirement 2.1.2, callee side).
     * Local only, with the user as sender (not counted as unread). The id derives from callId, so repeated re-invites or duplicate arrivals write only one.
     *
     * ponytail: toast delivery is best-effort; with WS offline there's no gray-text notice and other devices don't see it either. Making it complete would require using the call log's joined.
     */
    private fun saveGroupCallNotJoined(payload: CallToastPayload, occurredAt: Long?) {
        val callId = payload.callId ?: return
        val groupId = payload.params?.groupId ?: return
        val user = UserManager.getCurrentUserProfile() ?: return
        val id = groupCallNotJoinedHintId(callId)
        val ev = Event(
            id,
            user.pubkey,
            // +1s: the backend pushes the toast only after publishing the created record, and both may fall in the same second, sorted by inserted_at, which would put the notice before "started"
            (occurredAt?.div(1000) ?: MossSDK.getTimestamp()) + 1,
            Event.Kind.MOSS_GROUP_MESSAGE,
            listOf(
                listOf(TagType.ID.value, groupId),
                listOf(TagType.MESSAGE_TYPE.value, MessageType.GROUP_NOTIFICATION.value.toString()),
            ),
            GroupNotification(
                GroupNotificationType.GROUP_CALL_NOT_JOINED.value, GroupNotificationInfo()
            ).toJson(),
        )
        DBHelper.runInQueue {
            if (ConversationRepo.instance.safeQuery(groupId, id) != null) return@runInQueue
            DBOperatorManager.saveGroupMessage(ev, groupId, user, false, false, false)
        }
    }

    /**
     * Text to show, dispatched by `code`. The server's `toastText`, rendered in the user's language,
     * takes priority with `@@` filled in by a nickname; if absent (CMS missing the entry), the local text for the same code is used.
     * Plain-text codes show `toastText` as-is; unrecognized codes return null and show nothing, since we wouldn't know what fills `@@`.
     *
     * Queries the DB (see peerName / memberName); **call only outside the lock**, same constraint as displayNameOf.
     */
    private fun toastTextOf(payload: CallToastPayload): String? {
        val serverText = payload.toastText?.takeIf { it.isNotBlank() }
        if (payload.code == TOAST_CODE_PLAIN) return serverText
        // Texts with placeholders aren't shown when arguments are missing: without a name it would show a fragment like " is requesting a voice call"
        val params = payload.params ?: return null
        val (localRes, name) = when (payload.code) {
            TOAST_CODE_GROUP_INVITE_BUSY ->
                R.string.call_group_call_invite_busy_tip to
                    memberName(params.groupId, params.inviterPubkey)

            TOAST_CODE_CALLEE_VOICE_REQUEST ->
                R.string.call_callee_voice_request_message to peerName(params.callerPubkey)

            TOAST_CODE_CALLEE_VIDEO_REQUEST ->
                R.string.call_callee_video_request_message to peerName(params.callerPubkey)

            else -> return null
        }
        return serverText?.replace(TOAST_PLACEHOLDER, name) ?: getStr(localRes, name)
    }

    /** Contact name (remark > profile name), falling back to a short pubkey, same fallback as the incoming call screen. */
    private fun peerName(pubkey: String?): String =
        contactName(pubkey.orEmpty()).ifBlank { EncodingUtils.pubkeyShortKey(pubkey) }

    /**
     * Group nickname (group remark > group card > profile name), falling back to peerName,
     * same criteria as displayNameOf in CallSessionCoordinator.
     */
    private fun memberName(groupId: String?, pubkey: String?): String =
        runCatching { GroupMemberRepo.instance.queryMember(groupId, pubkey)?.name }
            .getOrNull()?.takeIf { it.isNotBlank() } ?: peerName(pubkey)

    /**
     * Push payload entry point. The push `extra` is the single-call snapshot ([CallSnapshotResponse]) itself, without WS's
     * forwarding envelope and `cmd`; see [asPushEvent] for how cmd is assigned and isPushRinging for the criterion.
     *
     * Two rules, each preventing a different incident:
     *
     * - **If the call exists locally, consume it in any state**. On a device woken by FCM with WS not yet connected, the caller's
     *   terminal hang-up push is the callee's only way to learn the call was cancelled; dropping it would keep the banner ringing until timeout, and tapping
     *   decline on the notification would hit `hangUp`'s "session no longer exists" branch.
     * - **If the call doesn't exist locally, create it only if it's actually ringing**. The most common `call.end` values aren't terminal
     *   (`ANSWERED`, group `ACTIVE` / `EMPTY_GRACE`), and pushes for the same call share the `call:{callId}`
     *   collapse key, so a close event replaces the incoming event still queued. Without this check, a call already answered
     *   elsewhere would suddenly ring.
     *
     * `store` is read outside the lock and races with the following [onEvent], harmlessly in both directions: if it was present but deleted before the lock, the END branch
     * just does one extra cleanup for a missing session (exactly the fallback wanted here); if it was absent but immediately created by WS, that WS event
     * presents itself.
     *
     * **Missed call notification**: the one without `voipData` ([hasVoipData] is false) whose snapshot isn't ringing.
     * Besides stopping the ringing per the two rules above, it returns the peer's display name (1v1 caller / group initiator), which the caller passes to the regular
     * message notification as a "Missed call"; other pushes return null. Groups return the group nickname (base can't find the initiator from the payload);
     * 1v1 returns only a short pubkey, and base looks up the contact name itself.
     */
    fun onPushPayload(json: String, hasVoipData: Boolean): String? {
        val payload = json.fromJson<CallSnapshotResponse>() ?: run {
            moduleLog.e("[push] drop unreadable payload")
            return null
        }
        // `extra` is a field shared by all pushes, and old shapes (PushCallExtra etc.) can also loosely parse into a payload with every field null.
        // Without blocking it here, onEvent would just return silently, leaving not a single diagnostic line for a newly integrated channel
        val callId = payload.callId ?: run {
            moduleLog.e("[push] drop payload without callId")
            return null
        }
        val ringing = payload.isPushRinging()
        if (ringing || store[callId] != null) {
            onEvent(payload.asPushEvent(ringing))
        } else {
            // Include chatType: unrecognized ones also take this branch, and logging only state would start the investigation in the wrong direction
            callLog(callId).i(
                "[push] ignore non-ringing payload for an unknown call" +
                    " chatType=${payload.chatType} state=${payload.state}",
            )
        }
        if (ringing || hasVoipData) return null
        callLog(callId).i("[push] missed-call notice chatType=${payload.chatType} state=${payload.state}")
        return when (ChatType.ofWire(payload.chatType)) {
            ChatType.GROUP -> memberName(payload.groupId, payload.callerPubkey)
            // No DB lookup for 1v1: base looks up the contact name by chatId (= caller) and overrides this; this is only the fallback when not found
            else -> EncodingUtils.pubkeyShortKey(payload.callerPubkey)
        }
    }

    /**
     * Dedup → store → present must be atomic. Commands run on `Dispatchers.Default`; when WS and Push double delivery arrive almost
     * simultaneously with no local session yet, both coroutines would read "this round hasn't been presented" and both proceed,
     * running `telecom.register` twice: the second `addCall` is rejected by Telecom, and a working incoming call gets marked degraded.
     *
     * **Storing and presenting belong to one critical section; locking only the store isn't enough**: event consumption must be fully serialized. Locking only dedup,
     * concurrent `incoming` and `end` could run out of order outside the lock: END wraps up the call, then the incoming event registers it back with
     * Telecom and starts ringing, and the user sees an already-ended call ringing.
     *
     * The cost is the tens to hundreds of milliseconds of Telecom registration binder round trips inside the lock. Acceptable: concurrent call events
     * number in "a few state changes per call", and they must be serialized anyway.
     *
     * Payload parsing and display name lookup stay outside the lock: the former is a pure function, the latter queries the DB, and pulling disk reads into the critical section would be the real waste.
     * Display names are only looked up in the incoming branch: duplicate arrivals (WS + Push double delivery) are normal, and an event destined to be deduplicated
     * shouldn't cost a disk read. There are no suspension points in the lock, so `synchronized` suffices and `Mutex` isn't needed.
     */
    internal fun onEvent(event: CallServerEvent) {
        val callId = event.callId ?: return
        scope.launch {
            // Re-check the stop-ringing deadline on any downstream event: deep sleep can stretch local timers
            coordinator.recheckRingDeadlines()
            // Unrecognized payloads are dropped entirely: without a session there's nothing to present
            val payload = event.data?.toSessionOrNull() ?: run {
                callLog(callId).e("[ws] drop unreadable ${event.cmd}")
                return@launch
            }
            // Only the incoming branch needs the display name and the DB lookup: END and banners skip it, and so do duplicate arrivals
            val displayName =
                if (event.type == CallEventType.INCOMING) displayNameOf(payload) else ""
            synchronized(eventLock) {
                if (callId in tombstones) {
                    callLog(callId).i("[ws] ignore ${event.cmd}: call already ended")
                    return@synchronized
                }
                callLog(callId).i(
                    "[ws] consume ${event.cmd} v=${payload.stateVersion} state=${payload.state}",
                )
                when (event.type) {
                    CallEventType.INCOMING -> onIncomingEvent(payload, displayName)
                    CallEventType.END -> onEnd(payload)
                    // A banner only hints "the group has a call to join"; it's not a ringing call: no Telecom registration, no ringing
                    CallEventType.GROUP_BANNER -> onBanner(payload)
                    CallEventType.UNKNOWN -> Unit
                }
                // Regardless of cmd: show it if the payload carries it
                val endReason = event.data?.endReason
                if (!endReason.isNullOrBlank()) toastCall(endReason)
            }
        }
    }

    /** Two gates before an incoming event is stored; the remaining decisions are shared with the snapshot path, see onIncoming. **Call only inside eventLock.** */
    private fun onIncomingEvent(payload: CallSession, displayName: String) {
        val callId = payload.callId
        val local = store[callId]
        // An incoming event with a terminal state is a malformed server event: nobody would clean it up after storing, so ringing would be for a nonexistent call
        if (payload.state.isTerminal) {
            callLog(callId).e("[ws] drop terminal incoming")
            return
        }
        // Not present locally and the state is unrecognized: storing would only leave an UNKNOWN zombie that's never cleaned up
        if (local == null && payload.state == CallServerState.UNKNOWN) {
            callLog(callId).e("[ws] drop unknown-state incoming for an unknown call")
            return
        }
        // After decline / stop ringing / timeout, the local session no longer carries a deadline
        onIncoming(payload.mergeOnto(local), displayName, localRinging = local?.ringRound() != null)
    }

    /**
     * `call.group.banner`: **display only**. Writes only the member lists and grace period, not state, invite fields or media phase,
     * and neither starts nor stops ringing; actions are driven only by incoming and END (in one transition the banner and END arrive in turn with the same version).
     * Banners with a terminal state are ignored; END wraps up. **Call only inside eventLock.**
     */
    private fun onBanner(payload: CallSession) {
        if (payload !is CallSession.Group || payload.state.isTerminal) return
        showBanner(payload)
    }

    /**
     * Writes display fields locally; if the call isn't present, creates a banner-only session with invite fields stripped, since keeping them would make it look ringing
     * (see ringDeadlineAt in CallSessionCoordinator). A null list means "didn't say", so the local one is kept.
     */
    private fun showBanner(payload: CallSession.Group) {
        val updated = store.update(payload.callId) { local ->
            if (local !is CallSession.Group) return@update local
            local.copy(
                ringingMembers = payload.ringingMembers ?: local.ringingMembers,
                roomMembers = payload.roomMembers ?: local.roomMembers,
                busyMembers = payload.busyMembers ?: local.busyMembers,
                graceDeadlineAt = payload.graceDeadlineAt ?: local.graceDeadlineAt,
            )
        }
        if (updated || payload.state == CallServerState.UNKNOWN) return
        store.put(payload.copy(inviterPubkey = null, inviteDeadlineAt = null))
    }

    /**
     * Fetches the active snapshot and restores presentation (on login, cold start and returning to the foreground).
     *
     * The only trigger is after local group metadata and members are stored
     * ([io.mosavi.android.base.observer.SubscribeLifecycleListener.onGroupDataSynced],
     * hooked up in [io.mosavi.android.call.CallApp]): group call presentation needs the local group name,
     * and the chat WS connects long before group data is fetched.
     *
     * **Later requests are dropped while one is in flight** (see snapshotSyncing): group data sync has three non-exclusive entry points (login, cold start/foreground,
     * manual retry), so snapshot requests really do run concurrently. And [CallSessionStore.replaceWithSnapshot]
     * is an authoritative replacement that "deletes anything local not in the snapshot", so an older snapshot arriving late would wrongly delete sessions created meanwhile.
     * Dropping is safe: whatever the dropped request would restore, the in-flight one brings back too.
     *
     * The flag is set **inside the coroutine**: if set before launch and the scope is already cancelled, the body doesn't run and `finally` doesn't reset it,
     * leaving the flag stuck at true and silently skipping every later fetch, with only an info line that's nearly invisible when debugging.
     */
    fun syncActiveSnapshot() {
        scope.launch {
            if (!snapshotSyncing.compareAndSet(false, true)) {
                moduleLog.i("[api] snapshot skipped: already syncing")
                return@launch
            }
            try {
                val snapshot = api.activeSnapshot().first()
                moduleLog.i("[api] snapshot calls=${snapshot.calls.map { it.callId }}")
                // Groups need our own pubkey to tell whether we're ringing; read it once and pass it down instead of per entry inside the lock
                val self = selfPubkey()
                // Display names need DB queries, so prepare them outside the lock first: the lock only guards store read-modify-write, not disk reads.
                // Only the entries that will keep ringing need them; don't query the whole snapshot, as that cost is most sensitive on cold start/reconnect
                val names = snapshot.calls
                    .filter { it.isSnapshotRinging(self) }
                    .associate { it.callId to displayNameOf(it) }
                // Same lock as downstream events, and **replacement and presentation belong to one critical section** (see onEvent for why):
                // a WS event arriving during restore would not only overwrite sessions on both sides but also fight over Telecom.
                // The snapshot is authoritative: local sessions not in it are all closed and deleted (except the one this device is in,
                // see CallSessionStore.replaceWithSnapshot). Calls that received a terminal END are excluded: terminal states are irreversible,
                // and a snapshot still containing one can only mean the server's two views are out of sync
                synchronized(eventLock) {
                    val live = snapshot.calls.filterNot { it.callId in tombstones }
                    // Record before replacing: afterwards the store holds only snapshot sessions, and we couldn't tell whether this device's round already ended (see isNewRound)
                    val ringingLocally = live
                        .filter { store[it.callId]?.ringRound() != null }
                        .mapTo(HashSet()) { it.callId }
                    store.replaceWithSnapshot(live)
                    coordinator.recheckRingDeadlines()
                    ringSnapshotIncoming(live, names, self, ringingLocally)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                moduleLog.e("[api] snapshot failed", e)
            } finally {
                snapshotSyncing.set(false)
            }
        }
    }

    /**
     * Incoming calls restored from the snapshot must keep ringing. **`replaceWithSnapshot` only writes the store** and touches neither Telecom nor
     * the ringtone: on cold start or WS reconnect, if an incoming call is only in the snapshot (the process wasn't up when that `call.incoming` was delivered,
     * or it happened while disconnected), the user would only have a silent local session, with no ringing and no incoming call UI.
     *
     * See [isSnapshotRinging] for which entries are picked. Sessions are taken back from the store rather than the snapshot entries: `replaceWithSnapshot`
     * has already carried over the local MediaPhase, and using snapshot entries directly would reset "joined" back to NONE.
     *
     * Reuses onIncoming rather than writing another set: the expired, already-in-a-call and round-already-presented checks live there,
     * shared with the event path.
     */
    private fun ringSnapshotIncoming(
        entries: List<CallSession>,
        names: Map<String, String>,
        self: String?,
        ringingLocally: Set<String>,
    ) {
        entries.filter { it.isSnapshotRinging(self) }.forEach { entry ->
            // Take the session from the store: snapshot entries lack the local MediaPhase
            val session = store[entry.callId] ?: return@forEach
            onIncoming(session, names[entry.callId].orEmpty(), entry.callId in ringingLocally)
        }
    }

    /**
     * Incoming calls and group invites (`call.incoming`); both the event and snapshot paths call here inside eventLock. 1v1 uses `ringDeadlineAt`,
     * groups use the user's own `inviteDeadlineAt` to start the local stop-ringing timer. If any of the following holds, it neither rings nor is stored:
     *
     * - Expired.
     * - **This device already answered or is in the room**: between accepting and the server moving us into the in-room tier there's a window during which incoming events / snapshots
     *   still show us as already_ringing. Telecom's idempotency assumes the registration is still active, so degraded ROMs would ring again mid-call.
     * - This round was already presented (WS + Push double delivery, late old invites), see presentedRound; equal deadlines are compared by version,
     *   see isNewRound. localRinging is whether this call was still ringing locally before storing, taken by the caller before writing the store.
     * - Stop-ringing arrived before the incoming call (see unknownStop), and the user is no longer ringing in the member list.
     *
     * ponytail: after unknownStop, a re-invite whose payload and local state both lack the member list (downstream events usually don't carry it) misses one ring
     * until the next snapshot corrects it; a real fix needs the backend to issue an id per invite round.
     */
    private fun onIncoming(session: CallSession, displayName: String, localRinging: Boolean) {
        val callId = session.callId
        val round = session.ringRound()
        val presented = presentedRound[callId]
        val skip = when {
            session.isExpiredIncoming() -> "expired"
            coordinator.isTakingPart(session) -> "already taking part"
            presented != null && !session.isNewRound(presented, localRinging) -> "round already presented"
            callId in unknownStop && !session.stillRingsFor(selfPubkey()) -> "stopped before presented"
            else -> null
        }
        if (skip != null) {
            callLog(callId).i("[ws] skip incoming round=$round: $skip")
            return
        }
        presentedRound[callId] = PresentedRound(round, session.stateVersion)
        unknownStop -= callId
        // The system incoming call address always uses conversationId: the peer pubkey for 1v1, groupId for groups
        coordinator.onIncomingSession(session, displayName, session.conversationId)
    }

    /** Queries the DB, **call only outside the lock**: contact name for 1v1, group name for groups. */
    private fun displayNameOf(session: CallSession): String = when (session) {
        is CallSession.OneToOne -> contactName(session.conversationId)
        is CallSession.Group -> groupName(session.groupId.orEmpty())
    }

    /**
     * End (`call.end`), **looks only at the payload state, not the version**. Everything is claimed by `callId` (stop-ringing timer, Telecom,
     * Stream, session), so another concurrently running call is never affected. **Call only inside eventLock.**
     *
     * - Unrecognized state: keep the current presentation.
     * - **Terminal**: always wrap up (leave the room if in it, delete the session) and record in tombstones. Even without a local session
     *   onDismissed is still called: it's the only automatic cleanup chance when "the session is gone but the ringtone or notification remains".
     * - **Non-terminal = stop ringing**: the user is no longer invited (group `ACTIVE` / `EMPTY_GRACE`: declined / answered elsewhere / left the group)
     *   or a 1v1 answered elsewhere (`ANSWERED`). **Ignored when this device answered this call**: the server sends it to the answering device too,
     *   and consuming it would disconnect our own Telecom. Otherwise stop ringing: groups downgrade to a banner; 1v1 still wraps up, since keeping the session while in the room
     *   would make it impossible to leave the room or close the call screen. After leaving a group the server stops delivering this call's events, and the banner is wrapped up via
     *   base's group member change through CallSessionCoordinator.onLeftGroup.
     */
    private fun onEnd(payload: CallSession) {
        val callId = payload.callId
        val state = payload.state
        if (state == CallServerState.UNKNOWN) return
        val keepSession = !state.isTerminal && payload is CallSession.Group &&
            (state == CallServerState.ACTIVE || state == CallServerState.EMPTY_GRACE)
        if (state.isTerminal) {
            tombstones += callId
        } else {
            if (coordinator.isTakingPart(payload)) {
                callLog(callId).i("[ws] ignore stop-ringing end: taking part on this device")
                return
            }
            if (callId !in presentedRound) unknownStop += callId
            if (keepSession && payload is CallSession.Group) showBanner(payload)
        }
        coordinator.onDismissed(
            callId = callId,
            cause = state.toDisconnectCause(payload.chatType),
            keepSession = keepSession,
            reason = state.toEndReason(),
        )
    }

    private fun contactName(pubkey: String): String =
        runCatching { ContactRepo.instance.querySync(pubkey)?.getShowName() }.getOrNull().orEmpty()

    private fun groupName(groupId: String): String =
        runCatching { GroupMetadataRepo.instance.querySync(groupId)?.groupName() }.getOrNull()
            .orEmpty()
}

/**
 * Rules for applying an incoming payload onto the local session (banners only write display fields, see showBanner in CallEventSynchronizer).
 *
 * - **The local MediaPhase is carried over from local state**: it isn't in the payload, and overwriting it with NONE would turn "joined" back into not joined,
 *   sending the subsequent hangUp down the wrong route.
 * - **An unrecognized state doesn't overwrite local**: keep the current presentation phase.
 * - **Only snapshots carry group member lists**: downstream events omit the whole field (null), in which case all three tiers keep the local lists;
 *   only an explicit empty list from the server truly means nobody.
 */
private fun CallSession.mergeOnto(local: CallSession?): CallSession {
    val landed = if (state == CallServerState.UNKNOWN && local != null) {
        withState(local.state, stateVersion)
    } else {
        this
    }
    val withMembers = if (landed is CallSession.Group) {
        val previous = local as? CallSession.Group
        landed.copy(
            ringingMembers = landed.ringingMembers ?: previous?.ringingMembers,
            roomMembers = landed.roomMembers ?: previous?.roomMembers,
            busyMembers = landed.busyMembers ?: previous?.busyMembers,
        )
    } else {
        landed
    }
    return withMembers.withMediaPhase(local?.mediaPhase ?: MediaPhase.NONE)
}

/**
 * The member list still shows the user ringing (on re-invite the user is `already_ringing`). 1v1 has no member list and is always false.
 * False when our own pubkey can't be read, for the same reason as [isSnapshotRinging].
 */
internal fun CallSession.stillRingsFor(self: String?): Boolean =
    this is CallSession.Group && self != null && ringingMembers?.contains(self) == true

/** Only read in the rare unknownStop branch; don't do it for every event. */
private fun selfPubkey(): String? =
    runCatching { UserManager.getCurrentUserProfile()?.pubkey }.getOrNull()

/**
 * The user's ring deadline: `ringDeadlineAt` for 1v1, the user's own `inviteDeadlineAt` for groups.
 * A re-invite's deadline isn't necessarily later (the server clamps it to the overall no-one-joined limit), so it alone can't tell rounds apart; see isNewRound.
 */
internal fun CallSession.ringRound(): Long? = when (this) {
    is CallSession.OneToOne -> deadline?.atMillis
    is CallSession.Group -> inviteDeadlineAt
}

/** An incoming call without a deadline can't be identified by round and is treated as not new: once presented, it won't ring again. */
internal fun Long?.isNewerThan(presented: Long?): Boolean =
    this != null && (presented == null || this > presented)

/** The last presented round: deadline and the `stateVersion` at that time. */
internal data class PresentedRound(val deadline: Long?, val version: Long)

/**
 * Whether this is a new invite round. A later deadline always is; a re-invite's deadline may equal the previous round's, so once the previous round has
 * ended locally ([localRinging] is false), a higher version also counts. WS + Push double delivery of the same event has the same version
 * and is still a duplicate; a higher-version event within a round still ringing doesn't restart ringing. No deadline still doesn't count: the stop-ringing timer can't start.
 */
internal fun CallSession.isNewRound(presented: PresentedRound, localRinging: Boolean): Boolean {
    val round = ringRound()
    return round.isNewerThan(presented.deadline) ||
        (round != null && !localRinging && stateVersion > presented.version)
}

/**
 * The snapshot entry that "should keep ringing".
 *
 * 1v1 checks `RINGING`. Groups **don't check the room state**: the room is long `ACTIVE`, and whether the user is ringing is a per-member fact
 *: it counts only if the user's own `members` entry is `already_ringing`. The criterion uses `members` rather than
 * "`inviteDeadlineAt` is non-null" because the former is an explicit fact, while the latter relies on the server's trimming convention of "only delivering
 * the user's own invite"; `inviteDeadlineAt` is reserved for the stop-ringing timer (see ringDeadlineAt in CallSessionCoordinator).
 *
 * **`inviteDeadlineAt` is a hard requirement**, not an optional nicety: it's this device's only basis for stopping the ringing
 * (see ringDeadlineAt in CallSessionCoordinator). If a malformed event omits it and we ring anyway,
 * `onIncoming` can't start the stop-ringing timer, resulting in a system incoming call that never times out and only the user can dismiss.
 *
 * Groups never ring when our own pubkey can't be read: better to miss a ring than register an incoming call for every in-room member.
 */
internal fun CallSession.isSnapshotRinging(self: String?): Boolean = when (this) {
    is CallSession.OneToOne -> state == CallServerState.RINGING
    is CallSession.Group ->
        self != null && inviteDeadlineAt != null && ringingMembers?.contains(self) == true
}

/**
 * The push entry that "should ring": decides whether this payload is consumed as `call.incoming` or `call.end` (see [asPushEvent]),
 * and whether to create the session when it isn't present locally.
 *
 * 1v1 checks `RINGING`. Groups don't check the room state (the room is usually already `ACTIVE` when invited), only
 * `inviteDeadlineAt`: the server trims per recipient and includes the callee's own copy only while still ringing;
 * banners pushed to in-room members don't carry it. There's no second criterion here: only active snapshots have `members`, push payloads don't,
 * so we can't tell "whether we're already_ringing" (compare isSnapshotRinging).
 *
 * Terminal states never count as ringing: the call has already ended, and if a malformed event left `inviteDeadlineAt` in the payload, ringing would be
 * for a nonexistent call.
 */
private fun CallSnapshotResponse.isPushRinging(): Boolean {
    val serverState = CallServerState.of(state.orEmpty())
    return when (ChatType.ofWire(chatType)) {
        ChatType.ONE_TO_ONE -> serverState == CallServerState.RINGING
        ChatType.GROUP -> !serverState.isTerminal && inviteDeadlineAt != null
        null -> false
    }
}

/** 1v1 uses `ringDeadlineAt`, groups use the user's own `inviteDeadlineAt`. */
private fun CallSession.isExpiredIncoming(): Boolean = CallClock.isExpired(ringRound())

/**
 * `state` is only used to map the system call's `DisconnectCause`; the client doesn't branch business logic on it.
 *
 * Group non-terminal states (`ACTIVE` / `EMPTY_GRACE`) mean "no longer invited", which for the system call is a local wrap-up.
 */
private fun CallServerState.toDisconnectCause(chatType: ChatType): TelecomDisconnectCause =
    when (this) {
        CallServerState.ANSWERED -> TelecomDisconnectCause.ANSWERED_ELSEWHERE
        CallServerState.MISSED -> TelecomDisconnectCause.MISSED
        CallServerState.REJECTED, CallServerState.CANCELED -> TelecomDisconnectCause.LOCAL
        CallServerState.ACTIVE, CallServerState.EMPTY_GRACE ->
            if (chatType == ChatType.GROUP) {
                TelecomDisconnectCause.LOCAL
            } else {
                TelecomDisconnectCause.REMOTE
            }

        else -> TelecomDisconnectCause.REMOTE
    }

/**
 * Downstream `state` → end reason for presentation, used only by the screen to decide between closing and the failure screen (see
 * [io.mosavi.android.call.domain.CallEndReason]); no business logic branches on it.
 */
private fun CallServerState.toEndReason(): CallEndReason = when (this) {
    CallServerState.MISSED -> CallEndReason.TIMEOUT
    CallServerState.REJECTED -> CallEndReason.REJECTED
    CallServerState.CANCELED -> CallEndReason.CANCELED
    CallServerState.FAILED -> CallEndReason.FAILED
    CallServerState.ANSWERED -> CallEndReason.ANSWERED_ELSEWHERE
    else -> CallEndReason.REMOTE_ENDED
}
