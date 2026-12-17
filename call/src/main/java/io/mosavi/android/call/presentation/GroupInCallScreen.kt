package io.mosavi.android.call.presentation

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.call.R
import io.mosavi.android.call.media.AudioDeviceId
import io.getstream.video.android.core.ParticipantState
import io.mosavi.android.resource.R as ResourceR

/**
 * Group in-room screen.
 *
 * Top to bottom: top bar -> main view (1:1, full width) -> 125dp member strip -> scroll bar -> bottom control bar.
 */
@Composable
fun GroupInCallScreen(
    primaryParticipant: CallParticipant,
    participants: List<CallParticipant>,
    duration: String = stringResource(R.string.video_call_float_waiting),
    isMuted: Boolean,
    isVideoEnabled: Boolean,
    /** Available audio output devices, values from [AudioDeviceId], the union of the SDK device list and the system's. */
    audioDevices: List<String> = emptyList(),
    activeAudioDeviceId: String? = null,
    onSelectAudioDevice: (String) -> Unit = {},
    onToggleMute: () -> Unit,
    onToggleVideo: () -> Unit,
    onEnterPictureInPicture: () -> Unit,
    onLeave: () -> Unit,
    onInvite: () -> Unit,
    onSwitchCamera: () -> Unit,
    /**
     * Local avatar used as the background. Not taken from [primaryParticipant]: in the window where this device is not yet in the Stream snapshot
     * but a remote is already subscribed, the main view shows someone else.
     */
    selfAvatar: String? = null,
    /** PiP window: only the main view + duration + two status dots remain, all controls hidden (matching legacy). */
    isInPipMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    // Tapping a small avatar = swap with the main view; if the person left and the id no longer matches, fall back to primaryParticipant
    var mainId by remember { mutableStateOf<String?>(null) }
    // The roster was already deduplicated in GroupCallVM.buildRoster (one tile per person), so just concatenate here
    val ordered = listOf(primaryParticipant) + participants
    val mainIndex = ordered.indexOfFirst { it.id == mainId }.takeIf { it >= 0 } ?: 0
    // Put the former main view back into the tile that was tapped away; other members keep their positions
    val tiles = ordered.toMutableList().apply { this[mainIndex] = this[0] }.drop(1)
    if (isInPipMode) {
        GroupCallPip(ordered[mainIndex], duration, isMuted, isVideoEnabled, modifier)
        return
    }
    CallBackground(backgroundUrl = selfAvatar) {
        // The control panel is an overlay above the content and takes no height in the Column: expanded it is taller than the remaining space,
        // and laid out in the Column its bottom would be clipped (losing the collapse arrow). Legacy was also a bottom-constrained overlay.
        BoxWithConstraints(modifier.fillMaxSize()) {
            // The device sheet extends up to the bottom edge of the main view: screen height - status bar - top bar - main view (a square whose side is the width)
            val audioSheetMaxHeight = maxHeight -
                WindowInsets.statusBars.asPaddingValues().calculateTopPadding() -
                TOP_BAR_HEIGHT -
                maxWidth
            // Expanded height: the remaining space below the member strip, with the top edge right against the strip so it no longer covers avatars.
            // The main view is square, so the closer the screen is to square the less space remains; when two button rows do not fit it is better to cover the member strip again
            // than to squash the panel to 0 height: SizeTransform would clip all buttons, and even the collapse arrow could not be tapped
            val panelExpandedHeight =
                (audioSheetMaxHeight - TILE_SIZE).coerceAtLeast(PANEL_EXPANDED_MIN_HEIGHT)
            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .statusBarsPadding()
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CallControl(
                            ResourceR.drawable.ic_conversation_call_pip,
                            onEnterPictureInPicture,
                            56.dp,
                            contentScale = ContentScale.None,
                        )
                        // Counterweight to the camera button on the right: when it hides this must step aside too, or the centered duration shifts right by 28dp
                        if (isVideoEnabled) Box(Modifier.size(56.dp))
                    }

                    Text(duration, color = MossColors.white1, fontSize = 16.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // With the camera off, front/rear switching is a button that does nothing
                        if (isVideoEnabled) {
                            CallControl(
                                ResourceR.drawable.ic_conversation_call_camera,
                                onSwitchCamera,
                                56.dp,
                                contentScale = ContentScale.None,
                            )
                        }
                        CallControl(
                            ResourceR.drawable.ic_contact_add,
                            onInvite,
                            56.dp,
                            contentScale = ContentScale.None,
                            tint = MossColors.white1,
                        )
                    }
                }
                GroupCallee(
                    ordered[mainIndex],
                    isMain = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f),
                )
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(TILE_SIZE),
                ) {
                    items(tiles, key = CallParticipant::id) { participant ->
                        GroupCallee(
                            participant,
                            isMain = false,
                            modifier = Modifier
                                .size(TILE_SIZE)
                                .clickable { mainId = participant.id },
                        )
                    }
                }
            }
            CallControlPanel(
                isMuted = isMuted,
                isVideoEnabled = isVideoEnabled,
                audioDevices = audioDevices,
                activeAudioDeviceId = activeAudioDeviceId,
                onSelectAudioDevice = onSelectAudioDevice,
                onToggleMute = onToggleMute,
                onToggleVideo = onToggleVideo,
                onLeave = onLeave,
                audioSheetMaxHeight = audioSheetMaxHeight,
                expandedHeight = panelExpandedHeight,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/**
 * PiP window: a square main view on top, below it the call duration + two status dots for camera/microphone,
 * brand green when on and gray when off. The whole block has a white background, independent of the in-room screen's dark background.
 */
@Composable
internal fun GroupCallPip(
    participant: CallParticipant,
    duration: String,
    isMuted: Boolean,
    isVideoEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(MossColors.containerBg)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
        ) {
            key(participant.id) {
                participant.videoTrack?.let { track ->
                    StreamVideoView(track, Modifier.fillMaxSize(), participant.isMirrored)
                } ?: ParticipantAvatar(
                    participant.name,
                    participant.avatar,
                    Modifier.fillMaxSize(),
                    shape = RectangleShape,
                )
            }
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(20.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, PIP_NAME_SCRIM)))
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = participant.name,
                    modifier = Modifier.weight(1f, fill = false),
                    color = MossColors.brand7,
                    fontSize = 12.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (participant.isMuted) {
                    Image(
                        painter = painterResource(ResourceR.drawable.ic_group_callee_microphone_off_mini),
                        contentDescription = null,
                    )
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Text(
                text = duration,
                color = MossColors.brand7,
                fontSize = 12.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PipStateIcon(ResourceR.drawable.ic_call_pip_camera, isVideoEnabled)
                PipStateIcon(ResourceR.drawable.ic_call_pip_microphone, !isMuted)
            }
        }
    }
}

/** The icon itself is gray; when on it is tinted brand green as a whole (matching legacy imageTintList). */
@Composable
private fun PipStateIcon(@DrawableRes iconRes: Int, isOn: Boolean) {
    Image(
        painter = painterResource(iconRes),
        contentDescription = null,
        colorFilter = ColorFilter.tint(if (isOn) MossColors.brand7 else PIP_ICON_OFF),
    )
}

/** Member view: the main view and a strip tile are the same thing, differing only in size and font size. */
@Composable
private fun GroupCallee(
    participant: CallParticipant,
    isMain: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        // Key by person: recreate the renderer when the person changes; one renderer on two tracks goes black
        key(participant.id) {
            participant.videoTrack?.let { track ->
                StreamVideoView(track, Modifier.fillMaxSize(), participant.isMirrored)
            } ?: ParticipantAvatar(
                participant.name,
                participant.avatar,
                Modifier.fillMaxSize(),
                shape = RectangleShape,
            )
        }
        if (participant.isConnecting) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(CONNECTING_SCRIM),
                contentAlignment = Alignment.Center,
            ) {
                ConnectingDots()
            }
        }
        NameLabel(participant, isMain, Modifier.align(Alignment.BottomStart))
    }
}

/** Name bar: a black bottom fade + name, followed by a red microphone when muted (the icon has its own 35% white circle). */
@Composable
private fun NameLabel(
    participant: CallParticipant,
    isMain: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(if (isMain) 54.dp else 23.dp)
            .background(Brush.verticalGradient(listOf(Color.Transparent, NAME_SCRIM)))
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = participant.name,
            modifier = Modifier.weight(1f, fill = false),
            color = MossColors.white1,
            fontSize = if (isMain) 18.sp else 14.sp,
            lineHeight = if (isMain) 26.sp else 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (participant.isMuted) {
            Image(
                painter = painterResource(
                    if (isMain) {
                        ResourceR.drawable.ic_group_callee_microphone_off
                    } else {
                        ResourceR.drawable.ic_group_callee_microphone_off_mini
                    },
                ),
                contentDescription = null,
            )
        }
    }
}

/** Three dots shown while waiting to join. Legacy used Lottie; Compose does not add a dependency for three dots. */
@Composable
private fun ConnectingDots() {
    val transition = rememberInfiniteTransition(label = "connecting")
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        repeat(3) { index ->
            val alpha by transition.animateFloat(
                initialValue = 0.3f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    tween(600, delayMillis = index * 200),
                    RepeatMode.Reverse,
                ),
                label = "connecting-dot-$index",
            )
            Box(
                Modifier
                    .size(10.dp)
                    .background(Color.White.copy(alpha = alpha), CircleShape)
            )
        }
    }
}

/**
 * Bottom control bar. Collapsed by default: a row of 44dp small buttons with the expand arrow on the far left;
 * tapping the arrow switches to the 1:1-style 72dp large buttons (matching legacy's grid(4) <-> grid(3) layouts).
 *
 * [initiallyExpanded] is only for @Preview; expanded or not is pure UI state and is not hoisted to the coordinator.
 */
@Composable
private fun CallControlPanel(
    isMuted: Boolean,
    isVideoEnabled: Boolean,
    audioDevices: List<String>,
    activeAudioDeviceId: String?,
    onSelectAudioDevice: (String) -> Unit,
    onToggleMute: () -> Unit,
    onToggleVideo: () -> Unit,
    onLeave: () -> Unit,
    /** Expanded height: the remaining space below the member strip. The collapsed state ignores it; its height is just the button row. */
    expandedHeight: Dp,
    /** Max height of the device sheet, see [AudioDeviceSheet]. */
    audioSheetMaxHeight: Dp = Dp.Unspecified,
    initiallyExpanded: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var isExpanded by remember { mutableStateOf(initiallyExpanded) }
    var isPickingAudioDevice by remember { mutableStateOf(false) }
    // With only earpiece + speaker a tap switches directly; otherwise the device sheet opens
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
            maxHeight = audioSheetMaxHeight,
        )
    }
    val micIcon = if (isMuted) {
        ResourceR.drawable.ic_conversation_call_microphone_disable
    } else {
        ResourceR.drawable.ic_conversation_call_microphone_enable
    }
    val speakerIcon = speakerButtonIcon(activeAudioDeviceId)
    val videoIcon = if (isVideoEnabled) {
        ResourceR.drawable.ic_conversation_call_video_enable
    } else {
        ResourceR.drawable.ic_conversation_call_video_disable
    }
    // Expand/collapse: height animates via AnimatedContent's default SizeTransform, and the two button sets cross-fade
    AnimatedContent(
        targetState = isExpanded,
        modifier = modifier
            .fillMaxWidth()
            .background(PANEL_BG, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)),
        transitionSpec = {
            fadeIn(tween(200)) togetherWith fadeOut(tween(200)) using
                SizeTransform(clip = true) { _, _ -> tween(200) }
        },
        // The panel is a BottomCenter overlay, so both contents are drawn against the container bottom: the default TopStart would make the bottom
        // button row and the collapse arrow slide relative to the screen bottom during the height animation
        contentAlignment = Alignment.BottomStart,
        label = "call-controls",
    ) { expanded ->
        if (expanded) {
            // The collapse arrow overlaps the left of the hang-up row instead of taking its own row; its own row would make the panel 57dp taller,
            // pressing onto the member strip above (matching legacy's bottom|start)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(expandedHeight)
                    .navigationBarsPadding()
                    .padding(bottom = 19.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    // The panel height is pinned to the remaining space below the member strip, and the two button rows split spacing by the remaining height:
                    // a fixed 27dp would push out of the panel on short screens and get clipped by AnimatedContent
                    verticalArrangement = Arrangement.SpaceEvenly,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        CallControl(micIcon, onToggleMute, 72.dp)
                        CallControl(speakerIcon, onSpeakerClick, 72.dp)
                        CallControl(videoIcon, onToggleVideo, 72.dp)
                    }
                    CallControl(ResourceR.drawable.ic_conversation_call_disable, onLeave, 72.dp)
                }
                CallControl(
                    ResourceR.drawable.ic_group_call_action_switch,
                    { isExpanded = false },
                    30.dp,
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 30.dp, bottom = 7.dp)
                        .rotate(180f),
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 30.dp, end = 30.dp, top = 27.dp, bottom = 19.dp),
                horizontalArrangement = Arrangement.spacedBy(27.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CallControl(
                    ResourceR.drawable.ic_group_call_action_switch,
                    { isExpanded = true },
                    30.dp,
                )
                CallControl(micIcon, onToggleMute, 44.dp)
                CallControl(speakerIcon, onSpeakerClick, 44.dp)
                CallControl(videoIcon, onToggleVideo, 44.dp)
                CallControl(ResourceR.drawable.ic_conversation_call_disable, onLeave, 44.dp)
            }
        }
    }
}

/** Top bar height, equal to its largest button (legacy `?android:attr/actionBarSize`). */
private val TOP_BAR_HEIGHT = 56.dp

/** Minimum expanded height that fits two rows of 72dp buttons + row spacing + bottom padding. */
private val PANEL_EXPANDED_MIN_HEIGHT = 190.dp

private val TILE_SIZE = 125.dp

/** PiP name bar fades to 50% Gray11. */
private val PIP_NAME_SCRIM = Color(0x80383838)

/** Status dot when off: Gray6. */
private val PIP_ICON_OFF = Color(0xFFA6A6A6)

/** Night-mode Gray11 dialog background. */
private val PANEL_BG = Color(0xFF383838)

/** Name bar fades to 50% black. */
private val NAME_SCRIM = Color(0x80000000)

/** Dimmed (70% black) before joining. */
private val CONNECTING_SCRIM = Color(0xB3000000)

@Preview(name = "In room · controls collapsed", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun GroupInCallScreenPreview() {
    GroupInCallScreen(
        primaryParticipant = CallParticipant(id = "1", name = "Bert Pullman", isMuted = true),
        participants = listOf(
            CallParticipant(
                id = "2",
                name = "Bean",
                videoTrack = ParticipantState.Video(sessionId = "preview-bean", track = null, enabled = true, paused = false),
            ),
            CallParticipant(id = "3", name = "Beanaaaaaaaaaaaa", isConnecting = true),
            CallParticipant(id = "4", name = "Beanaaaaaaaaaaaa", isConnecting = true),
            CallParticipant(id = "5", name = "Carol", isMuted = true),
        ),
        isMuted = false,
        isVideoEnabled = true,
        audioDevices = listOf(AudioDeviceId.EARPIECE, AudioDeviceId.SPEAKERPHONE),
        activeAudioDeviceId = AudioDeviceId.SPEAKERPHONE,
        onToggleMute = {},
        onToggleVideo = {},
        onEnterPictureInPicture = {},
        onLeave = {},
        onInvite = {},
        onSwitchCamera = {},
    )
}

@Preview(name = "PiP · waiting to connect", showBackground = true, widthDp = 70, heightDp = 130)
@Composable
private fun GroupCallPipWaitingPreview() {
    GroupCallPip(
        participant = CallParticipant(id = "1", name = "Nina12312312"),
        duration = stringResource(R.string.video_call_float_waiting),
        isMuted = false,
        isVideoEnabled = true,
    )
}

@Preview(
    name = "PiP · in call (muted + camera off)",
    showBackground = true,
    widthDp = 70,
    heightDp = 130
)
@Composable
private fun GroupCallPipMutedPreview() {
    GroupCallPip(
        participant = CallParticipant(id = "1", name = "Nina12312312", isMuted = true),
        duration = "59:59",
        isMuted = true,
        isVideoEnabled = false,
    )
}

@Preview(name = "PiP · in call (with video)", showBackground = true, widthDp = 70, heightDp = 130)
@Composable
private fun GroupCallPipVideoPreview() {
    GroupCallPip(
        participant = CallParticipant(
            id = "1",
            name = "Nina12312312",
            videoTrack = ParticipantState.Video(sessionId = "preview-pip", track = null, enabled = true, paused = false),
        ),
        duration = "01:20",
        isMuted = false,
        isVideoEnabled = true,
    )
}

@Preview(name = "In room · controls expanded", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun GroupInCallControlPanelExpandedPreview() {
    Box(
        Modifier
            .fillMaxWidth()
            .background(Color.Black),
        contentAlignment = Alignment.BottomCenter
    ) {
        CallControlPanel(
            isMuted = true,
            isVideoEnabled = false,
            audioDevices = listOf(AudioDeviceId.EARPIECE, AudioDeviceId.SPEAKERPHONE),
            activeAudioDeviceId = AudioDeviceId.SPEAKERPHONE,
            onSelectAudioDevice = {},
            onToggleMute = {},
            onToggleVideo = {},
            onLeave = {},
            expandedHeight = 240.dp,
            initiallyExpanded = true,
        )
    }
}
