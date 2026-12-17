package io.mosavi.android.call.telecom

import kotlinx.coroutines.flow.StateFlow

/**
 * Port for system incoming calls, notifications, ringtones and audio endpoints.
 *
 * It is **only a presentation and system integration layer**: no failure may block the answer/hang-up business flow.
 * Whether or not registration succeeds, the CallStyle notification exists, so the user always has a second answer entry to tap.
 */
interface TelecomGateway {

    val state: StateFlow<TelecomState>

    /**
     * Presents a call: posts the notification first (and starts ringing for incoming calls), then tries to register a system incoming call.
     *
     * Both 1:1 incoming calls and explicit group invites are registered; group banners are not (they are not ringing calls).
     * **Outgoing calls do not start ringback here**: ringback waits until the foreground service holds audio focus; see startRingback.
     */
    fun register(call: TelecomCallInfo)

    /**
     * Caller ringback: plays once the server has created the session and the foreground service is up (for 1:1 and group callers, voice and video
     * alike, without waiting for the local join), until the **first remote** `participant-joined`
     * (until setActive stops it).
     */
    fun startRingback(callId: String)

    /** Called after the server accepts the answer and local media starts connecting; incoming calls `answer()` first, then `setActive()`. */
    fun setActive(callId: String)

    /**
     * Tears down the system call. **Every registered incoming call must eventually reach here**: a dangling session occupies the only registration slot,
     * and no later incoming call reaches the system call UI. Stops ringing and removes the notification as well.
     *
     * **Claimed by callId**: if the registration slot holds a different call, skip it; otherwise the teardown of one call would remove the call the user
     * is currently on (see TelecomGatewayImpl.disconnect for the implementation).
     *
     * A null [callId] means **unconditional teardown**, only for global cleanup like logout; same as
     * [io.mosavi.android.call.media.CallMediaGateway.leave]: the registered call may no longer be in
     * the session table then (snapshot replacement deletes ringing sessions), so tearing down by callId might find nothing.
     */
    fun disconnect(callId: String?, cause: TelecomDisconnectCause)

    /** Switches the audio endpoint. In no-Telecom mode Stream routes via AudioManager itself, so this is a no-op. */
    fun setAudioEndpoint(deviceId: String)

    /**
     * The output device the user **tapped themselves**, used only to correct the incoming ringtone's output.
     *
     * Separate from [setAudioEndpoint]: that one carries both the user's choice and automatic Telecom endpoint emissions,
     * and while unanswered the endpoint is always earpiece, so mixed together "the user wants speaker" cannot be told from "the endpoint defaulted to earpiece",
     * which showed up as switching to speaker on the incoming screen doing nothing. Actual routing is not changed here; it still goes through Stream.
     */
    fun setRingerUserDevice(deviceId: String)

    /**
     * Silences this incoming call when a volume key is pressed while ringing (only call on ACTION_UP; see CallRinger.silenceIncoming for why).
     *
     * @return true if the key press was consumed; false if no incoming call is ringing, and the caller should hand the event back to the system.
     */
    fun silenceRinger(): Boolean
}

data class TelecomCallInfo(
    val callId: String,
    val displayName: String,
    /** Only used for the `tel:` address; the peer pubkey for 1:1, the groupId for groups. */
    val address: String,
    val isVideo: Boolean,
    /** false means the caller side: registered as an outgoing call, and the ringtone plays ringback. */
    val isIncoming: Boolean,
    /** Decides which call screen the notification opens (1:1 and group are separate entries; see presentation). */
    val isGroup: Boolean = false,
)

/** The client does not upload end reasons to the server; this only maps the system `DisconnectCause`. */
enum class TelecomDisconnectCause {
    /** The local user declined or hung up. */
    LOCAL,

    /** The peer ended the call. */
    REMOTE,

    /** Ringing stopped / timed out unanswered. */
    MISSED,

    /** Answered on another device (`CALL_ALREADY_ANSWERED`). */
    ANSWERED_ELSEWHERE,

    /** Busy rejection, registration failure. */
    BUSY,

    /** Local failure (media join failure, Telecom internal error). */
    ERROR,
}

data class TelecomState(
    val registeredCallId: String? = null,
    val isActive: Boolean = false,
    /** Non-null means "no-Telecom mode": only the notification is presented, business commands still work. */
    val degradedReason: String? = null,
    /** Missing `POST_NOTIFICATIONS`: no incoming call UI at all in the background/on the lock screen; must be observable. */
    val isNotificationPermissionMissing: Boolean = false,
    val availableEndpointIds: List<String> = emptyList(),
    val activeEndpointId: String? = null,
)
