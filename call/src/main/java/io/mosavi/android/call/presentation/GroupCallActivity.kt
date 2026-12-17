package io.mosavi.android.call.presentation

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.manager.RouterCheckInterceptor
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.call.R
import io.mosavi.android.call.bootstrap.CallRuntime
import io.mosavi.android.call.callLog
import io.mosavi.android.call.media.MediaParticipant
import io.mosavi.android.call.presentation.vm.GroupCallVM
import io.mosavi.android.call.presentation.vm.IncomingMember
import io.mosavi.android.call.telecom.CallNotifications
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Group call page: both incoming ([GroupIncomingCallScreen]) and in-room ([GroupInCallScreen]) live in this one Activity.
 *
 * Moving between the two screens is **a state transition, not navigation**: after answering the page switches without startActivity, so it is not subject to background start
 * restrictions; the direction is one-way, back must not return to the incoming screen, and there is no back stack.
 *
 * The permission gate is on the route interceptor: only the microphone is required, and a denied camera still joins with the camera off
 * (see [io.mosavi.android.call.bootstrap.CallRouteInterceptor], shared with 1:1).
 */
@RouterAnno(
    path = RouterMap.Call.Group.PATH,
    interceptorNames = [RouterCheckInterceptor.CALL],
)
class GroupCallActivity : BaseCallActivity() {

    // Keys are explicit constants: injection matches by name, so renaming the field or the route constant would not fail compilation and would silently drop the param
    @AttrValueAutowiredAnno(RouterMap.Call.Group.Params.GROUP_ID)
    var groupId: String? = null

    /** Notification/full-screen Intents use the 1:1 keys (`address` is the group id); used as a fallback when there is no groupId. */
    @AttrValueAutowiredAnno(RouterMap.Call.Params.PUBKEY)
    var addressPubkey: String? = null

    /** Invitees carried when starting from the picker; absent when coming from a banner or notification. */
    @AttrValueAutowiredAnno(RouterMap.Call.Group.Params.PUBKEYS)
    var invitees: Array<String>? = null

    /** Carried when an invitee comes from a notification/full-screen Intent; absent for starting and joining (the call is not known yet). */
    @AttrValueAutowiredAnno(RouterMap.Call.Params.CALL_ID)
    var routeCallId: String? = null

    private val viewModel: GroupCallVM by viewModels()

    override val activeCallId: String? get() = viewModel.callId.value

    override fun abandonPendingStart() = viewModel.abandonStart()

    private val currentGroupId: String? get() = groupId ?: addressPubkey

    /** Group calls only hint about the local network: users cannot fix peers' networks, and with many people it floods with per-person callouts. */
    override val warnsPeerNetwork: Boolean get() = false

    override fun onCreate(savedInstanceState: Bundle?) {
        // Injection happens inside super, so params must be read after it
        super.onCreate(savedInstanceState)
        bindCallArgs()
        bindCallDialog(viewModel.dialog, viewModel::dismissDialog)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        // Joined: from now on the page renders the real session, and leaving has a callId to dispatch
                        is UiState.Success -> viewModel.onCallStarted(it.data)

                        is UiState.Error -> {
                            Toaster.show(it.e.message)
                            // The call was not created and the page has nothing to render; wait 1s so the failure text is seen before closing
                            delay(1_000)
                            finish()
                        }

                        else -> Unit
                    }
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                // The single convergence point for ending: the whole call ending, invite timeout and leaving all end with the session removed
                viewModel.isFinished.collect {
                    if (!it) return@collect
                    // Auto-ended because nobody joined: groups do not show the failure page; a hint is shown once after closing.
                    // Collection stops with finish, so the same ending is not shown twice
                    if (viewModel.endedByNoJoinTimeout()) Toaster.show(R.string.call_timeout_retry_tip)
                    finish()
                }
            }
        }
    }

    /**
     * The page is `singleTask`: when routed to again while open it comes here, and neither `onCreate` nor KComponent
     * injection reruns, so the intent must be swapped and injected again manually. Starting is idempotent (the same command in the VM
     * is not redispatched), and coming back during a call just brings it to the foreground.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        bindCallArgs()
    }

    /** Entry point once route params are ready: invitees claim the session, others (picker start / banner join) create or enter this group call. */
    private fun bindCallArgs() {
        viewModel.bind(
            routeCallId = routeCallId,
            groupId = currentGroupId,
            invitees = invitees?.toList().orEmpty(),
        )
        // Coming from the notification's answer button: besides opening the page, actually answer. The flag is cleared after one use, otherwise recreation on configuration change
        // would dispatch again with the same Intent (the VM has another idempotency guard too)
        if (intent.getBooleanExtra(CallNotifications.EXTRA_ANSWER, false)) {
            intent.removeExtra(CallNotifications.EXTRA_ANSWER)
            callLog(routeCallId).i("[ui] notification answer")
            viewModel.accept()
        }
    }

    /**
     * Invite during the call: reuses contact's picker, and the returned pubkeys go to the coordinator to send `/invite`.
     * People already in the room and still ringing are passed as "already selected", so the picker excludes them.
     */
    private fun openInvitePicker(excluded: List<String>) {
        Router.with(this).host(RouterMap.Contact.HOST).path(RouterMap.Contact.Select.PATH)
            .putInt(RouterMap.Contact.Select.Params.TYPE, RouterMap.Contact.Select.Type.SELECT_MULTI)
            .putString(RouterMap.Contact.Select.Params.GROUP_ID, currentGroupId)
            .putStringArray(
                RouterMap.Contact.Select.Params.SELECTED_PUBKEYS,
                excluded.toTypedArray(),
            )
            .putString(
                RouterMap.Contact.Select.Params.ACTION,
                RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_ADD_CALL,
            )
            .requestCodeRandom()
            .forwardForTargetIntent { result ->
                val selected = result
                    .getStringArrayExtra(RouterMap.Contact.Select.Params.SELECTED_PUBKEYS)
                    ?.toList()
                    .orEmpty()
                viewModel.invite(selected)
            }
    }

    @Composable
    override fun CallScreen() {
        val media by viewModel.media.collectAsState()
        val roster by viewModel.roster.collectAsState()
        val session by viewModel.session.collectAsState()
        val profiles by viewModel.profiles.collectAsState()
        val incomingMembers by viewModel.incomingMembers.collectAsState()
        val groupName by viewModel.groupName.collectAsState()
        val isAccepting by viewModel.isAccepting.collectAsState()
        val isInvited by viewModel.isInvited.collectAsState()
        // Screen selection looks at **the member dimension + whether this device has joined**, not the room state: when invited the room is usually already
        // ACTIVE, and selecting by room state would skip the incoming screen.
        //
        // Invitees always stay on the incoming screen **until this device joins**: when answering from the notification the answer button should be
        // spinning right away, switching to the in-room screen only after the Stream join succeeds (criterion in rememberHasJoined, same as 1:1);
        // in the JOINING phase right after `/accept` returns media is not connected yet, so switching then would show an empty in-room screen.
        // Starting and banner joins are not invitations and go straight to the in-room screen (local avatar + "connecting").
        //
        // Whether invited is read from the VM's snapshot state, not the injected routeCallId: that is a plain field Compose does not observe,
        // and changing it in onNewIntent would not trigger recomposition.
        val isIncoming = isInvited && !rememberHasJoined(media.phase)
        if (isIncoming) {
            val inviter = session?.inviterPubkey
            GroupIncomingCallScreen(
                inviterName = profiles[inviter]?.getShowName()
                    ?: EncodingUtils.pubkeyShortKey(inviter),
                inviterAvatar = profiles[inviter]?.picture,
                // Count and list share a source: the hint describes exactly the people drawn below
                memberHint = "${incomingMembers.size} " + stringResource(
                    R.string.group_call_float_call_request_member_count_android,
                    groupName,
                ),
                members = incomingMembers.map { it.toParticipant(profiles) },
                onAccept = { viewModel.accept() },
                isAccepting = isAccepting,
                // In the incoming state this button declines; the server decides based on state and role, the client does not distinguish (`POST /calls/{id}/end`)
                onDecline = { hangUpAndFinish() },
                onEnterPictureInPicture = { enterPip() },
                isInPipMode = isInPipMode,
                modifier = Modifier.trackPipSource(),
            )
            return
        }
        ProximityScreenOffEffect(media)
        val coordinator = CallRuntime.coordinator
        // When connected the main view is **self**, with others in small tiles below (the user can tap a small avatar to swap, see GroupInCallScreen)
        val inRoom = roster.inRoom
            .map { it.toParticipant(profiles, viewModel.selfPubkey, media.isFrontCamera) }
        // Before joining Stream does not even have this device (local is null), so the main view falls back to own profile instead of an empty avatar
        val self = viewModel.selfPubkey
        val primary = inRoom.firstOrNull() ?: CallParticipant(
            id = self.orEmpty(),
            name = profiles[self]?.getShowName() ?: EncodingUtils.pubkeyShortKey(self),
            avatar = profiles[self]?.picture,
            isConnecting = true,
        )
        GroupInCallScreen(
            primaryParticipant = primary,
            // People Stream cannot see yet follow the room members: those ringing, those the server says are in the room but not yet synced right after this device joined,
            // and those carried in by the banner/picker entry (see GroupCallVM.roster).
            // Busy people are never drawn, see CallSession.Group.busyMembers
            participants = inRoom.drop(1) + roster.pending.map { it.toPendingParticipant(profiles) },
            duration = rememberCallDuration(media.remotes.isNotEmpty())
                ?: stringResource(R.string.video_call_float_waiting),
            isMuted = !media.isMicrophoneEnabled,
            isVideoEnabled = media.isCameraEnabled,
            audioDevices = media.audioDeviceIds,
            activeAudioDeviceId = media.activeAudioDeviceId,
            isInPipMode = isInPipMode,
            // Device controls do not change local state: commands go to the coordinator, and the UI only changes when Stream calls back
            onSelectAudioDevice = { coordinator.selectAudioDevice(it) },
            onToggleMute = { coordinator.setMicrophoneEnabled(!media.isMicrophoneEnabled) },
            onToggleVideo = { toggleCamera(isOn = media.isCameraEnabled) },
            onEnterPictureInPicture = { enterPip() },
            // Same path as the PiP hang-up button, so the two "leave" entries do not converge differently
            onLeave = { hangUpAndFinish() },
            // Busy people are not excluded: they are not visible on the page, and the user should be able to invite them again (see the coordinator's markRinging)
            onInvite = { openInvitePicker(inRoom.map { it.id } + roster.pending) },
            onSwitchCamera = { coordinator.switchCamera() },
            selfAvatar = profiles[self]?.picture,
            modifier = Modifier.trackPipSource(),
        )
    }
}

/**
 * Room member. **Only local + front camera is mirrored** (selfie view); rear is not flipped, and remotes are never flipped
 * (matching legacy `CalleeView.setMirror` / `OutgoingGroupCalleeAdapter.updateMirror`).
 *
 * Local is determined by Stream's `isLocal`, double-checked against the pubkey.
 */
private fun MediaParticipant.toParticipant(
    profiles: Map<String, UserMetadata>,
    selfPubkey: String? = null,
    isFrontCamera: Boolean = true,
) = CallParticipant(
    id = userPubkey ?: id,
    name = profiles[userPubkey]?.getShowName() ?: EncodingUtils.pubkeyShortKey(userPubkey),
    isMuted = isMicrophoneMuted,
    avatar = profiles[userPubkey]?.picture,
    videoTrack = videoTrack,
    // A dropped stream shares the "not joined yet" presentation (dimmed + waiting animation): to the user both mean "this person cannot connect right now"
    isConnecting = isStreamInterrupted,
    isMirrored = isFrontCamera && (isLocal || (userPubkey != null && userPubkey == selfPubkey)),
)

/** Members Stream does not have yet: draw the avatar + waiting animation ([CallParticipant.isConnecting]). */
private fun String.toPendingParticipant(profiles: Map<String, UserMetadata>) = CallParticipant(
    id = this,
    name = profiles[this]?.getShowName() ?: EncodingUtils.pubkeyShortKey(this),
    avatar = profiles[this]?.picture,
    isConnecting = true,
)

/** Incoming screen members: those in the room get a static avatar, those still being called get the waiting animation like [toPendingParticipant]. */
private fun IncomingMember.toParticipant(profiles: Map<String, UserMetadata>) =
    pubkey.toPendingParticipant(profiles).copy(isConnecting = !isInRoom)
