package io.mosavi.android.call.presentation

import io.getstream.video.android.core.ParticipantState

/** UI rendering only; call state still comes from the coordinator. */
data class CallParticipant(
    val id: String,
    val name: String,
    val isMuted: Boolean = false,
    /** Avatar URL, loaded with coil3. Shown when there is no videoTrack. */
    val avatar: String? = null,
    /** Camera track; null means the camera is off / not subscribed yet, so the avatar is drawn. */
    val videoTrack: ParticipantState.Video? = null,
    /** Mirrored horizontally for self + front camera (matching legacy CalleeView.setMirror). */
    val isMirrored: Boolean = false,
    /**
     * Dimmed view + three-dot waiting animation (matching legacy CallState.initialized). **Shared by two cases**:
     * not joined yet (members still ringing), and in the room but with the stream interrupted
     * ([io.mosavi.android.call.media.MediaParticipant.isStreamInterrupted]); to the user both mean
     * "this person cannot connect right now".
     */
    val isConnecting: Boolean = false,
)
