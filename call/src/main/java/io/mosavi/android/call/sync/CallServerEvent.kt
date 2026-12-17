package io.mosavi.android.call.sync

import androidx.annotation.Keep
import io.mosavi.android.call.model.res.CallSnapshotResponse
import com.squareup.moshi.JsonClass

/**
 * Downstream event envelope. Switchboard and Push share the same payload, and the same version may
 * arrive twice via both channels; the version fence absorbs that.
 *
 * What WS receives at the outermost level is the Switchboard forwarding envelope, with this layer in its `data`. That layer is
 * unwrapped by [io.mosavi.android.call.sync.CallEventSynchronizer.onDownstreamMessage] (`data` may be ciphertext and must be decrypted first) and isn't represented here.
 *
 * **The envelope doesn't duplicate `callId` / `stateVersion`**: they're payload fields, and a second copy would only create a trap of "which to trust
 * when they disagree". The payload **does not contain** `mediaConfig` / `token`: credentials are only delivered via successful HTTP responses.
 */
@Keep
@JsonClass(generateAdapter = true)
internal data class CallServerEvent(
    val cmd: String? = null,
    /** Commit time (ms) of the server transaction that produced this version. **Not used for clock correction**. */
    val occurredAt: Long? = null,
    val data: CallSnapshotResponse? = null,
) {
    val type: CallEventType get() = CallEventType.of(cmd)

    val callId: String? get() = data?.callId

    val stateVersion: Long? get() = data?.stateVersion
}

/**
 * Assigns a `cmd` to a Push payload. The push `extra` is the single-call snapshot itself, **without WS's
 * `cmd` envelope**, and downstream decides presentation by cmd, so this layer has to decide it itself.
 *
 * There are only two options, chosen by the caller based on "is this call still ringing" (see isPushRinging in CallEventSynchronizer):
 * ringing means incoming, anything else means "this device should wrap up". **It can't always be incoming**: on a device woken by FCM with WS not yet
 * connected, the caller's terminal hang-up push is the callee's only way to learn the call was cancelled; consuming it as incoming would drop it,
 * and the banner would keep ringing until the ring timeout.
 *
 * The version fence, storing and presentation still go through [CallEventSynchronizer.onEvent], with no per-source branches.
 */
internal fun CallSnapshotResponse.asPushEvent(ringing: Boolean) =
    CallServerEvent(cmd = if (ringing) CMD_INCOMING else CMD_END, data = this)

/**
 * The three downstream events. 1v1 and group share the same cmds and are dispatched by the payload's `chatType`;
 * splitting into two sets of cmds would just make the same decision twice.
 */
internal enum class CallEventType {
    /** `call.incoming`: 1v1 incoming calls and group call invites. */
    INCOMING,

    /**
     * `call.end`: **does not mean "the call has ended"**; it means "this device should wrap up". The distinction relies only on the payload's `state`
     */
    END,

    /** `call.group.banner`: the group has a call available to join; not a ringing call. */
    GROUP_BANNER,

    UNKNOWN;

    companion object {
        fun of(raw: String?): CallEventType = when (raw) {
            CMD_INCOMING -> INCOMING
            CMD_END -> END
            CMD_GROUP_BANNER -> GROUP_BANNER
            else -> UNKNOWN
        }
    }
}

/**
 * Pure presentation event, **not in [CallEventType]**: its payload isn't a snapshot and has no `stateVersion`; entering `onEvent`
 * it would just be dropped by the version null check. It's routed in onDownstreamMessage before cmd recognition; see CallToastEvent.
 */
internal const val CMD_TOAST = "call.toast"

private const val CMD_INCOMING = "call.incoming"
private const val CMD_END = "call.end"
private const val CMD_GROUP_BANNER = "call.group.banner"

/** Discriminator for downstream messages: only the new call service's category is recognized. */
internal const val SWITCHBOARD_CATEGORY = "callsvc"
