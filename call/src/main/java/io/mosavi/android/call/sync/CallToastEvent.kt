package io.mosavi.android.call.sync

import androidx.annotation.Keep
import io.mosavi.android.sdk.nostr.data.utils.Sha256Utils
import io.mosavi.android.sdk.util.toHexString
import com.squareup.moshi.JsonClass

/**
 * Downstream payload of `call.toast`: the server provides `code` + `toastText` rendered in the recipient's language
 * + the arguments for filling placeholders. The client dispatches only by `code`; the `toastKey` also in the payload
 * isn't parsed, since when `toastText` is absent the local text is also chosen by `code`.
 *
 * Shares the outer three-part envelope with [CallServerEvent], but `data` isn't a call snapshot: no `state` / `stateVersion`,
 * no part in the version fence, no session stored; a pure presentation event. Hence a separate model rather than stuffing fields into
 * [io.mosavi.android.call.model.res.CallSnapshotResponse], which would make "can this payload
 * create a session" a question you can only answer after looking at cmd.
 */
@Keep
@JsonClass(generateAdapter = true)
internal data class CallToastEvent(
    val cmd: String? = null,
    /** Same semantics as [CallServerEvent.occurredAt]: server transaction commit time, not used for clock correction. */
    val occurredAt: Long? = null,
    val data: CallToastPayload? = null,
)

@Keep
@JsonClass(generateAdapter = true)
internal data class CallToastPayload(
    val callId: String? = null,
    /**
     * Text code; decides what fills `@@` and which local text to use when `toastText` is absent; see TOAST_CODE_* for values.
     * Unrecognized ones are dropped entirely, since we wouldn't know what fills `@@`.
     */
    val code: Int? = null,
    /**
     * Text rendered in the recipient's language; the placeholder is always `@@` and the server doesn't fill it (nicknames are on the client).
     * Absent only when the CMS lacks the entry; then the local text is chosen by `code`.
     */
    val toastText: String? = null,
    val params: CallToastParams? = null,
)

/**
 * Union of the arguments used by each `code`; each code uses a few of them (the server doesn't define a payload per text):
 *
 * - 3 / 4 (voice / video request) → `callerPubkey`
 * - 2 (group invite busy) → `groupId` + `inviterPubkey` + `isVideo`
 *
 * Not split into a sealed type by code: the three texts use four fields in total, and typing them would need a separate adapter selection logic;
 * revisit when there are a dozen or more.
 */
@Keep
@JsonClass(generateAdapter = true)
internal data class CallToastParams(
    val callerPubkey: String? = null,
    val groupId: String? = null,
    val inviterPubkey: String? = null,
    val isVideo: Boolean? = null,
)

/** `toastText` is plain text without placeholders, shown as-is. */
internal const val TOAST_CODE_PLAIN = 1

/** A group member was dropped from this invite for being busy; `@@` = the inviter's group nickname. The text doesn't distinguish voice/video, so `isVideo` is unused. */
internal const val TOAST_CODE_GROUP_INVITE_BUSY = 2

/** 1v1 callee is busy and the peer is requesting a voice call; `@@` = caller nickname. The code itself distinguishes voice/video; `isVideo` is ignored. */
internal const val TOAST_CODE_CALLEE_VOICE_REQUEST = 3

/** Same as [TOAST_CODE_CALLEE_VOICE_REQUEST], for video. */
internal const val TOAST_CODE_CALLEE_VIDEO_REQUEST = 4

/** Placeholder in server texts, used at any position. */
internal const val TOAST_PLACEHOLDER = "@@"

/** Message id of the local gray-text notice for group busy: derived from callId, shared by the write (CallEventSynchronizer) and the delete after joining (CallSessionCoordinator). */
internal fun groupCallNotJoinedHintId(callId: String): String =
    Sha256Utils.digest("groupCallNotJoined:$callId".toByteArray()).toHexString()
