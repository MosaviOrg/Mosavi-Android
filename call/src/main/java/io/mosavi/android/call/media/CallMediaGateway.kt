package io.mosavi.android.call.media

import io.mosavi.android.call.domain.MediaPhase
import io.getstream.video.android.core.CameraManager
import io.getstream.video.android.core.ParticipantState
import kotlinx.coroutines.flow.StateFlow

/**
 * Local media port: the media SDK is the source of truth for media, but must not be used to infer the server-side business final state.
 *
 * Only one call may be in a room per process at any moment; the implementation owns that uniqueness rather than relying on callers.
 */
interface CallMediaGateway {

    val state: StateFlow<CallMediaState>

    /**
     * Joins the room. [callId] is only used to tie media state and logs back to the session;
     * credentials must not be persisted or logged; the implementation may keep them in memory only until this call ends, for SDK token refresh on reconnect.
     *
     * @param media Stream room coordinates (backend `mediaConfig`).
     * @param token Stream user JWT; `user_id` is the local pubkey. Valid only for this call.
     *
     * @param isGroup Groups never auto-enable the camera: they start as voice by default, even when joining an existing video call ([isVideo] is true).
     *   Others in the room may have cameras on, but the local user still joins with the camera off and turns it on themselves.
     * @param preparationId The commandId used for the caller's preparation; callees match the preparation by callId directly.
     */
    suspend fun join(
        callId: String,
        media: MediaConfig,
        token: String?,
        isVideo: Boolean,
        isGroup: Boolean,
        preparationId: String? = null,
    ): Result<Unit>

    /**
     * Leaves the room. Failures are not retried; local resources are released regardless.
     *
     * @param callId Leave only if the call currently in the room is this one. **Only one call is in a room per process**, and callers often
     *   reach here after a network round trip (`/end`) or a join wait, by which time the room may already belong to the user's next call.
     *   Without an ownership check that call would be torn down. Pass `null` to leave unconditionally (global cleanup such as logout).
     */
    fun leave(callId: String? = null)

    /**
     * Immediately stops microphone and camera **capture**: turns devices off rather than muting; muting may still capture, which is not equivalent for privacy.
     * Called at the moment of hang-up, without waiting for the network.
     *
     * @param callId Same as leave: only stop capture for this call, never the next call's microphone.
     */
    fun stopCapture(callId: String? = null)

    fun setMicrophoneEnabled(enabled: Boolean)

    fun setCameraEnabled(enabled: Boolean)

    fun switchCamera()

    fun setAudioDevice(deviceId: String)

    /**
     * Preparation during dialing and incoming ringing: not in the room yet, but the screen already renders by this call's type. The device icon, device sheet
     * and camera button state all come from here.
     *
     * Without preparation these would have no value until joining: the sheet would have no options, and the icon would jump from earpiece to
     * speaker at the moment of answering. **So presentation needs no special case for ringing**: the incoming and in-call screens read the same media
     * (see OneToOneCallActivity using media.isCameraEnabled directly); keep that dependency in mind when changing this.
     *
     * Does nothing when another call comes in mid-call: media state belongs to the current call.
     *
     * @param isGroup Same as join: the camera on the group incoming screen is always prepared as off.
     * @param preparationId Callees pass callId; callers without a callId yet pass commandId, matched via the same-named parameter of join.
     */
    fun prepare(preparationId: String, isVideo: Boolean, isGroup: Boolean)
}

/** Stream room coordinates, taken from `mediaConfig` in the credential response. */
data class MediaConfig(val apiKey: String, val callType: String, val callId: String)

/** Media snapshot. Participants, tracks and devices follow the SDK; presentation renders it directly. */
data class CallMediaState(
    val phase: MediaPhase = MediaPhase.NONE,
    /** callId of the current join, used to tie media events back to the session; null when not in a room. */
    val callId: String? = null,
    val local: MediaParticipant? = null,
    val remotes: List<MediaParticipant> = emptyList(),
    /**
     * Once credentials are returned but participants are not ready yet, previews the SDK camera's local track directly; does not depend on activeCall.
     * Only set during JOINING / JOINED and cleared along with the state on leave; do not hold references to it outside.
     */
    val previewCamera: CameraManager? = null,
    val isMicrophoneEnabled: Boolean = true,
    val isCameraEnabled: Boolean = false,
    /**
     * Whether the local camera is front-facing. **Only used to decide whether to mirror the local view** (selfie perspective): front is mirrored,
     * back is not, and remote views are never flipped (matches legacy `CalleeView.setMirror`).
     */
    val isFrontCamera: Boolean = true,
    val audioDeviceIds: List<String> = emptyList(),
    val activeAudioDeviceId: String? = null,
    /**
     * Whether this is a video call (the server's `is_video`, not the current camera toggle).
     *
     * **Only used to pick the default output device when joining**: speaker for video, earpiece for voice. Toggling the camera mid-call
     * does not change it: routing is already decided, and jumping to the speaker mid-call would override the device the user picked.
     */
    val isVideoCall: Boolean = false,
    /**
     * **Local** network is poor: the SFU rates the local connection as Poor, or the connection is reconnecting (criteria in `StreamGatewayImpl`).
     *
     * **Only drives hints**: the business layer does not leave, rejoin or re-sign the token based on it.
     */
    val isNetworkPoor: Boolean = false,
) {
    /**
     * Remotes currently reporting a poor network (criteria and limits in [MediaParticipant.isNetworkPoor]).
     *
     * Group calls need to name who it is, so this yields people rather than a boolean. Derived from `remotes` instead of a stored field: storing it would
     * require syncing on every `remotes` change, one more invariant that can drift. Only drives hints.
     */
    val poorRemotes: List<MediaParticipant> get() = remotes.filter { it.isNetworkPoor }
}

data class MediaParticipant(
    val id: String,
    /** Stream userId (signed in the user JWT); currently by convention equal to the pubkey; a pseudonym may replace it later. */
    val userPubkey: String?,
    /** Camera video; null means the camera is off. When non-null the track may still be on its way (subscription is started by `StreamVideoView`). */
    val videoTrack: ParticipantState.Video? = null,
    /** **They muted their own microphone**. A broken stream is not muting; see `isStreamInterrupted`. */
    val isMicrophoneMuted: Boolean = false,
    /**
     * Their video is paused by the SFU (Stream's `video.paused`: not enough bandwidth, it was playing and now cannot).
     *
     * Must stay separate from `isMicrophoneMuted`: merging them would present "their network dropped" as "they muted themselves /
     * turned off the camera". One is a network fault, the other a user action; telling users the latter would be a lie.
     *
     * Attribution is not certain: it may also be insufficient local downlink bandwidth. For the peer's own network see `isNetworkPoor`.
     */
    val isStreamInterrupted: Boolean = false,
    /**
     * **The SFU rates their connection** as poor (Stream's `networkQuality` is Poor).
     *
     * Unlike `isStreamInterrupted`, attribution is certain: that signal cannot tell their uplink failing from our downlink not receiving,
     * while this is the SFU's direct rating of their connection, merely relayed locally. Local downlink loss must not be used to judge them.
     */
    val isNetworkPoor: Boolean = false,
    val isLocal: Boolean = false,
)

/**
 * Audio output device values, identical to legacy `TelecomCallRepository.AUDIO_TYPE_*`;
 * the mapping to Stream `StreamAudioDevice` subclasses is in `StreamGatewayImpl`.
 */
internal object AudioDeviceId {
    const val SPEAKERPHONE = "SPEAKERPHONE"
    const val EARPIECE = "EARPIECE"
    const val BLUETOOTH = "BLUETOOTH"
    const val WIRED = "WIRED"
}
