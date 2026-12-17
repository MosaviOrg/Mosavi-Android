package io.mosavi.android.call.presentation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.call.media.AudioDeviceId
import io.getstream.video.android.core.CameraManager
import io.getstream.video.android.core.ParticipantState
import kotlinx.coroutines.delay
import io.mosavi.android.resource.R as ResourceR

/**
 * 1:1 call screen: remote video fills the screen with a local preview in the top-right; the bottom buttons switch by [isIncoming] between
 * "decline + answer" and "single hang-up"; in [isInPipMode] only video remains and all controls are hidden.
 *
 * Only renders the state passed in and calls back user intents; it does not end sessions, release media, or send HTTP.
 */
@Composable
fun OneToOneCallScreen(
    peerName: String,
    /** Call duration after connecting; null when not connected. */
    duration: String? = null,
    /**
     * The peer has joined the room (that is what "connected" means).
     *
     * Things that only belong to an active call (local preview, swapping) follow this, **not whether [duration] is null**: that is
     * display text, and the group screen already fills in a placeholder before connecting; following it would give the dialing page a local preview too.
     */
    isConnected: Boolean = false,
    peerAvatar: String? = null,
    /** Own avatar: drawn in the top-right local preview when it has no video, and as the (blurred) background when swapped to the main view. */
    localAvatar: String? = null,
    /** Own display name, drawn with [localAvatar] in the local preview. */
    localName: String = "",
    remoteVideoTrack: ParticipantState.Video? = null,
    localVideoTrack: ParticipantState.Video? = null,
    /**
     * Whether the local camera is front-facing. **Only local + front is mirrored** (selfie view): rear is not flipped,
     * and remote video is never flipped (matching legacy `CalleeView.setMirror`).
     */
    isFrontCamera: Boolean = true,
    isMuted: Boolean,
    isVideoEnabled: Boolean,
    /** Available audio output devices, values from [AudioDeviceId], the union of the SDK device list and the system's. */
    audioDevices: List<String> = emptyList(),
    activeAudioDeviceId: String? = null,
    /** Callee ringing: the bottom has decline + answer, collapsing into a single hang-up after connecting. */
    isIncoming: Boolean = false,
    /** Accept tapped, join not finished: the answer button spins. */
    isAccepting: Boolean = false,
    /** PiP window: only video and the shrunken local view remain, all controls hidden (matching legacy). */
    isInPipMode: Boolean = false,
    /** SDK local preview after the credential returns; on join the picture is kept until participant tracks are ready. */
    showCameraPreview: Boolean = false,
    /** SDK camera used for preview, from media.previewCamera. */
    previewCamera: CameraManager? = null,
    /**
     * While the callee is ringing, CameraX previews self (Stream has no Call yet, see RingingCameraPreview).
     * The caller sets this to false as soon as accept is tapped, handing the camera to Stream for the upcoming join.
     */
    showRingingPreview: Boolean = false,
    /** callId of this call, only used to correlate logs when the CameraX preview fails. */
    callId: String? = null,
    onToggleMute: () -> Unit,
    onToggleVideo: () -> Unit,
    onSelectAudioDevice: (String) -> Unit = {},
    onAccept: () -> Unit = {},
    onEndCall: () -> Unit,
    onEnterPictureInPicture: () -> Unit,
    onSwitchCamera: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isPickingAudioDevice by remember { mutableStateOf(false) }
    // Same as GroupInCallScreen: with only earpiece + speaker a tap switches directly; otherwise the device sheet opens
    val onSpeakerClick = {
        val next = nextAudioDevice(audioDevices, activeAudioDeviceId)
        if (next != null) onSelectAudioDevice(next) else isPickingAudioDevice = true
    }
    if (isPickingAudioDevice) {
        AudioDeviceSheet(
            devices = audioDevices,
            activeDeviceId = activeAudioDeviceId,
            onSelect = {
                onSelectAudioDevice(it)
                isPickingAudioDevice = false
            },
            onDismiss = { isPickingAudioDevice = false },
        )
    }
    // Tap to swap the local preview and the main view (same gesture as tap-to-swap in the group GroupInCallScreen).
    // Swapping does not require video on either side: a side without video falls back to the avatar, so voice calls can swap too
    var localIsMain by remember { mutableStateOf(false) }
    // No peer video before connecting: if the local camera is on, show self full screen (caller ringback, callee between joining and the peer joining).
    // Only the video changes; the name and avatar are still the peer's, since the dialing page must show who is being called
    val previewLocal = !isConnected && localVideoTrack != null
    val mainIsLocal = localIsMain || previewLocal
    val isPreviewing = previewLocal || showCameraPreview || showRingingPreview
    val mainTrack = if (mainIsLocal) localVideoTrack else remoteVideoTrack
    val canRetainPreview = canRetainCameraPreview(isVideoEnabled, isConnected, mainTrack != null)
    var retainCameraPreview by remember { mutableStateOf(false) }
    LaunchedEffect(showCameraPreview, canRetainPreview) {
        if (showCameraPreview) retainCameraPreview = true
        if (!canRetainPreview) retainCameraPreview = false
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { retainCameraPreview = false }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (showCameraPreview) retainCameraPreview = true
    }
    val cornerTrack = if (localIsMain) remoteVideoTrack else localVideoTrack
    val mainName = if (localIsMain) localName else peerName
    val mainAvatar = if (localIsMain) localAvatar else peerAvatar

    // Controls auto-hide (after connecting a video call, fade out after 5 seconds without interaction; tap anywhere on the video to bring them back).
    //
    // Enablement only looks at the stream in the main view: non-null means "there really is video worth making room for", and it follows swaps.
    // Voice calls, calling, incoming state, and a main-view side with the camera off have nothing to watch;
    // hiding controls would only trap the user on a black screen, so it is never enabled there and controls stay visible.
    // isConnected must be explicit: if the peer drops after a swap localIsMain is not reset and the main view is still local video;
    // looking only at mainTrack would hide the hang-up button while not connected.
    val autoHideEnabled = isConnected && !isIncoming && !isInPipMode && mainTrack != null
    var controlsVisible by remember { mutableStateOf(true) }
    // Only used as a key to restart the timer: nobody reads the value; incrementing guarantees each interaction is a new value
    var interactionCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(autoHideEnabled, controlsVisible, interactionCount) {
        // Force back to visible when disabled: otherwise if the peer turns off the camera while hidden, the controls never get a chance to come back
        if (!autoHideEnabled) {
            controlsVisible = true
            return@LaunchedEffect
        }
        if (!controlsVisible) return@LaunchedEffect
        delay(CONTROLS_AUTO_HIDE_MILLIS)
        controlsVisible = false
    }
    // An "interaction": controls come back and the timer restarts
    val onInteract: () -> Unit = {
        controlsVisible = true
        interactionCount++
    }
    // Wraps the action button callbacks: tapping an action button should not hide the row before the finger lifts
    fun interacting(action: () -> Unit): () -> Unit = {
        onInteract()
        action()
    }
    // Background shows the (blurred) avatar of whoever is in the main view, following swaps
    CallBackground(backgroundUrl = mainAvatar) {
        Box(modifier.fillMaxSize()) {
            // Mirroring only depends on "is this the local front camera", not on whether it is in the large or small view
            mainTrack?.let {
                StreamVideoView(
                    it,
                    Modifier.fillMaxSize(),
                    mirrorHorizontally = mainIsLocal && isFrontCamera,
                    onFirstFrame = { retainCameraPreview = false },
                )
            }
            if (showCameraPreview || (retainCameraPreview && canRetainPreview)) {
                CameraPreview(previewCamera, Modifier.fillMaxSize())
            }
            if (showRingingPreview) {
                RingingCameraPreview(isFront = isFrontCamera, callId = callId, modifier = Modifier.fillMaxSize())
            }

            // Tap layer for the non-control area: brings back controls when hidden, and counts as an interaction (timer restart) when shown.
            // It sits above the video and below the controls, so button taps are consumed first and never reach here
            if (autoHideEnabled) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onInteract,
                        ),
                )
            }

            // The control layer fades in and out as a whole. PiP is still a hard cut: the frame the system captures for PiP should not show a half-faded control layer
            if (!isInPipMode) {
                AnimatedVisibility(
                    visible = controlsVisible,
                    modifier = Modifier.fillMaxSize(),
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            CallControl(
                                ResourceR.drawable.ic_conversation_call_pip,
                                interacting(onEnterPictureInPicture),
                                56.dp,
                                contentScale = ContentScale.None,
                            )
                            // With the camera off, front/rear switching is a button that does nothing
                            if (isVideoEnabled) {
                                CallControl(
                                    ResourceR.drawable.ic_conversation_call_camera,
                                    interacting(onSwitchCamera),
                                    56.dp,
                                    contentScale = ContentScale.None,
                                )
                            }
                        }
                        duration?.let {
                            Text(
                                text = it,
                                color = MossColors.white1,
                                fontSize = 16.sp,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .statusBarsPadding()
                                    .height(56.dp)
                                    .wrapContentHeight(Alignment.CenterVertically),
                            )
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(top = 214.dp, start = 16.dp, end = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            // Same as the controls' bottom margin: both states share the in-call value, so flipping isIncoming does not shift the name
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (mainTrack == null || isPreviewing) {
                                ParticipantAvatar(
                                    mainName,
                                    mainAvatar,
                                    Modifier.size(88.dp),
                                    shape = RoundedCornerShape(8.dp),
                                )
                                Text(
                                    text = mainName,
                                    color = MossColors.white1,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }

                        // Control area: in-call (y=528, single hang-up); incoming (y=515, decline + answer).
                        // Three toggles at 72, spacing 32, next row spacing 27.
                        //
                        // **Both states share one bottom margin**: the two designs differ by 13dp, and isIncoming only flips after Stream join succeeds,
                        // so a 13dp jump would land right at connect time, while the user is looking at this row. Use the in-call 113: in-call is
                        // the longest-lived state, so the few-second incoming state aligns to it.
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(bottom = 113.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(27.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                                CallControl(
                                    if (isMuted) ResourceR.drawable.ic_conversation_call_microphone_disable else ResourceR.drawable.ic_conversation_call_microphone_enable,
                                    interacting(onToggleMute),
                                    72.dp,
                                )
                                CallControl(
                                    if (isVideoEnabled) ResourceR.drawable.ic_conversation_call_video_enable else ResourceR.drawable.ic_conversation_call_video_disable,
                                    interacting(onToggleVideo),
                                    72.dp,
                                )
                                CallControl(
                                    speakerButtonIcon(activeAudioDeviceId),
                                    interacting(onSpeakerClick),
                                    72.dp,
                                )
                            }
                            if (isIncoming) {
                                Row(horizontalArrangement = Arrangement.spacedBy(46.dp)) {
                                    CallControl(
                                        ResourceR.drawable.ic_conversation_call_disable,
                                        interacting(onEndCall),
                                        72.dp
                                    )
                                    AcceptButton(72.dp, isAccepting, onAccept)
                                }
                            } else {
                                CallControl(ResourceR.drawable.ic_conversation_call_disable, interacting(onEndCall), 72.dp)
                            }
                        }
                    }
                }
            }

            // The local preview only appears after connecting, including voice calls: without video it falls back to the avatar.
            // While dialing/ringing the large view is the peer's avatar; another self in the top-right is just noise
            if (isConnected) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .then(if (isInPipMode) Modifier else Modifier.statusBarsPadding())
                        .padding(top = if (isInPipMode) 16.dp else 72.dp, end = 16.dp)
                        // In PiP the preview is only 50dp wide, so a tap is more likely accidental than a swap; taps in PiP belong to the system anyway
                        .then(
                            if (isInPipMode) {
                                Modifier
                            } else {
                                Modifier.clickable(onClick = interacting { localIsMain = !localIsMain })
                            },
                        ),
                    shape = RoundedCornerShape(3.dp),
                    color = MossColors.white1,
                ) {
                    Box(
                        Modifier.size(
                            width = if (isInPipMode) 50.dp else 100.dp,
                            height = if (isInPipMode) 80.dp else 160.dp,
                        )
                    ) {
                        cornerTrack?.let { track ->
                            StreamVideoView(
                                track,
                                Modifier.fillMaxSize(),
                                mirrorHorizontally = !localIsMain && isFrontCamera
                            )
                        }
                        if (cornerTrack == null) {
                            // Whoever is in the preview now gets both the background and avatar: after a swap it is the peer, so do not keep showing self
                            CallBackground(backgroundUrl = if (localIsMain) peerAvatar else localAvatar) {
                                Box(Modifier.fillMaxSize()) {
                                    ParticipantAvatar(
                                        if (localIsMain) peerName else localName,
                                        if (localIsMain) peerAvatar else localAvatar,
                                        Modifier
                                            .align(Alignment.Center)
                                            .size(40.dp),
                                        shape = RoundedCornerShape(6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** How long without interaction before hiding the controls. Change the auto-hide duration only here. */
private const val CONTROLS_AUTO_HIDE_MILLIS = 5_000L

// When the peer turns off the camera, hand over to the avatar directly instead of waiting for a first frame that will never come.
internal fun canRetainCameraPreview(
    isVideoEnabled: Boolean,
    isConnected: Boolean,
    hasMainVideo: Boolean,
): Boolean = isVideoEnabled && (!isConnected || hasMainVideo)

@Preview(name = "Caller dialing", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun OneToOneCallScreenPreview() {
    OneToOneCallScreen(
        peerName = "Alice",
        duration = "00:12",
        isConnected = true,
        remoteVideoTrack = ParticipantState.Video(sessionId = "preview-remote", track = null, enabled = true, paused = false),
        localVideoTrack = ParticipantState.Video(sessionId = "preview-local", track = null, enabled = true, paused = false),
        isMuted = false,
        isVideoEnabled = true,
        audioDevices = listOf(AudioDeviceId.EARPIECE, AudioDeviceId.SPEAKERPHONE),
        activeAudioDeviceId = AudioDeviceId.SPEAKERPHONE,
        onToggleMute = {},
        onToggleVideo = {},
        onEndCall = {},
        onEnterPictureInPicture = {},
        onSwitchCamera = {},
    )
}

@Preview(name = "Callee incoming", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun OneToOneIncomingCallScreenPreview() {
    OneToOneCallScreen(
        peerName = "Bert Pullman",
        isMuted = false,
        isVideoEnabled = false,
        audioDevices = listOf(AudioDeviceId.EARPIECE, AudioDeviceId.SPEAKERPHONE),
        activeAudioDeviceId = AudioDeviceId.EARPIECE,
        isIncoming = true,
        onToggleMute = {},
        onToggleVideo = {},
        onAccept = {},
        onEndCall = {},
        onEnterPictureInPicture = {},
        onSwitchCamera = {},
    )
}

@Preview(name = "Callee incoming video preview", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun OneToOneIncomingVideoPreviewCallScreenPreview() {
    OneToOneCallScreen(
        peerName = "Bert Pullman",
        isMuted = false,
        isVideoEnabled = true,
        audioDevices = listOf(AudioDeviceId.EARPIECE, AudioDeviceId.SPEAKERPHONE),
        activeAudioDeviceId = AudioDeviceId.SPEAKERPHONE,
        isIncoming = true,
        showCameraPreview = true,
        onToggleMute = {},
        onToggleVideo = {},
        onAccept = {},
        onEndCall = {},
        onEnterPictureInPicture = {},
        onSwitchCamera = {},
    )
}

@Preview(name = "Callee answering", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun OneToOneAcceptingCallScreenPreview() {
    OneToOneCallScreen(
        peerName = "Bert Pullman",
        isMuted = false,
        isVideoEnabled = false,
        audioDevices = listOf(AudioDeviceId.EARPIECE, AudioDeviceId.SPEAKERPHONE),
        activeAudioDeviceId = AudioDeviceId.EARPIECE,
        isIncoming = true,
        isAccepting = true,
        onToggleMute = {},
        onToggleVideo = {},
        onAccept = {},
        onEndCall = {},
        onEnterPictureInPicture = {},
        onSwitchCamera = {},
    )
}
