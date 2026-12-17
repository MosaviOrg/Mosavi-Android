package io.mosavi.android.call.domain

/**
 * The call foreground service. Keeping the call alive relies on it, not on Telecom; Telecom only provides incoming call presentation,
 * system call state and audio endpoints.
 *
 * **It must be alive while a media session exists**: keeping a media session without an FGS is forbidden; once the app goes to the background
 * the mic gets cut and the process can be reclaimed at any time, showing up as "the peer can't hear after connecting, the call ends mysteriously", which is very hard to track down.
 */
interface CallForegroundController {

    /**
     * Start the call foreground service, or upgrade its type based on [isVideo] and currently granted permissions.
     *
     * [ringing] true means the **ringing phase**: there is no media session yet, the service declares the `phoneCall` type, and its only job is
     * to move the incoming notification onto a channel exempt from `POST_NOTIFICATIONS`. When ringing turns into answering, call again with
     * `ringing = false`; the same service instance changes type and the notification isn't interrupted.
     *
     * @return false if starting failed (no background-start exemption, or the type isn't allowed on Android 14+).
     *  A failure during a call (`ringing = false`) **is a command failure**; the caller must not "continue the call without an FGS".
     *  A failure during ringing only means "this incoming call has no FGS notification"; **don't hang up the incoming call because of it**.
     */
    fun start(callId: String, isVideo: Boolean, ringing: Boolean = false): Boolean

    fun stop()
}
