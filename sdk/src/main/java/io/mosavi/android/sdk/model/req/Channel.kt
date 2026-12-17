package io.mosavi.android.sdk.model.req

import io.mosavi.android.sdk.nostr.model.Event
import com.squareup.moshi.Json


/**
 * CreateChannelRequest: request body of `POST /v1/channels` (create a channel).
 *
 * The creator automatically becomes Owner; the server generates channelId and linkCode internally and publishes the creation system notice event itself,
 * so the client does not need to send a Nostr event.
 */
data class CreateChannelRequest(
    /**
     * Channel metadata (fields aligned with the response body `Channel.metadata`)
     */
    val metadata: ChannelMetadataReq,
)

/**
 * Channel metadata (fields aligned with the response body `Channel.metadata`)
 */
data class ChannelMetadataReq(

    val name: String,
    /**
     * Channel avatar URL (optional; the client first uploads to the file service to obtain the URL, then passes it in)
     */
    val avatar: String? = null,

    val description: String? = null
)


/**
 * UpdateChannelRequest: request to edit channel info; all fields are optional, but the body must contain at least 1 field (`minProperties: 1`).
 * Passing an empty string `""` for `announcement` deletes the announcement; omitting the field leaves it unchanged.
 * When publishing / editing an announcement (non-empty), the **client** creates the announcement channel message event and submits it in [eventList],
 * and the client is responsible for FCM push notifications to channel members; no event is sent when deleting (`""`).
 */
data class UpdateChannelRequest(
    /**
     * Channel announcement:
     * - New value (non-empty string) → publish / edit the announcement
     * - Empty string `""` → delete the announcement
     */
    var announcement: String? = null,

    /**
     * Channel avatar URL (optional; the client first uploads to the file service to obtain the URL, then passes it in)
     */
    val avatar: String? = null,

    val description: String? = null,
    val name: String? = null,
    /**
     * Whether the channel is searchable in the plaza (default `true`); defaults apply when not returned by older responses.
     */
    val publicSearchEnabled: Boolean? = null,

    /**
     * Whether all members are muted (default `false`); defaults apply when not returned by older responses.
     */
    val allMuted: Boolean? = null,

    /**
     * Event required when there is an announcement
     */
    var eventList: List<Event>? = null
)


/**
 * UpdateMyPreferencesRequest: update user-level preferences (currently only `requireApproval`, reserved for more privacy fields).
 */
data class UpdateMyPreferencesRequest(
    /**
     * User-level "require my approval to add me to channels" privacy setting:
     * - `true` → invitees must confirm via a DM card
     * - `false` → invitees join directly and a system notice is sent
     */
    val requireApproval: Boolean
)

/**
 * UpdateMyAliasRequest: update my alias in this channel (similar to a Discord server nickname).
 */
data class UpdateMyAliasRequest(
    /**
     * Alias within the channel:
     * - Non-empty string → set / change alias (length ≤ 50)
     * - Empty string `""` → clear alias; the client UI falls back to the Moments username
     */
    val alias: String
)

/**
 * `PUT /v1/channels/{channelId}/member/hidden`: Request body for lifting my anonymous state in this channel.
 *
 * Currently always `isHidden = false` (voluntarily lifting anonymity, cannot be reverted); can be extended here if visibility policies grow.
 */
data class DisableMyHiddenRequest(
    /** Always `false`, meaning lift anonymity */
    val isHidden: Boolean = false,
)

/**
 * `POST /v1/channels/{channelId}/join`: Request body for joining a channel.
 *
 * A non-member joins a channel voluntarily. `isHidden` is affected by the channel's default anonymity setting.
 * `operator_pubkey = self` (own action); the system notice event "%s joined the channel" is published to the relay by the **server**,
 * so the client does not need to send an event.
 */
data class JoinChannelRequest(
    /** Whether to join anonymously (false = public, true = anonymous) */
    val isHidden: Boolean,
)

/**
 * `POST /v1/channels/{channelId}/members/invite`: Request body for inviting members.
 *
 * The server routes by the invitee's "require my approval to add me to channels" privacy setting:
 * - Approval not required: the server adds the member directly and generates the system notice event, listed in `succeeded[]`
 * - Approval required: the server forwards the matching DM event (channel card) from [eventList] to the relay and waits for acceptance
 * - Blocked / already in channel / over limit: listed in `failed[]`
 *
 * `eventList` only contains DM events for invitees requiring approval (signed with the inviter's private key, NIP-04/NIP-17);
 * it may be empty if none require approval. Max length ≤ 50; [pubkeys] max 100 (configurable).
 */
data class InviteMembersRequest(
    /** Invitee public keys (≥ 1, ≤ 100, configurable) */
    val pubkeys: List<String>,
    /** DM event list (channel cards), only for invitees requiring approval; may be empty */
    val eventList: List<Event>
)

data class ChannelContactReq(
    val pubkeys: List<String>
)

/**
 * Per-channel cursor for the channel inbox (unread aggregation); uploaded as an element of [ChannelInboxParams.channels].
 *
 * Only uploaded on the first request (without requestId); ignored when paging.
 */
data class ChannelInboxCursorReq(
    /** Local channel ID, matching the `p` tag value of relay.event; must be non-empty and unique within the array */
    val chatId: String,
    /** Timestamp of the last read message in this channel (**seconds**, same unit as event.created_at); 0 on cold start / never read, must not be negative */
    val lastReadAt: Long,
)

/**
 * Channel inbox aggregated fetch request body (`/api/v1/chat/me/inbox`), paginated by requestId session.
 *
 * - **First request** ([requestId] empty): upload all [channels] (non-empty, max 2000 total) and the global lower bound [since];
 *   the server stores them in Redis and returns [ChannelInboxResponse.requestId] and page 1.
 * - **Paging request**: only [requestId] + [page]; [channels] / [since] are ignored by the server (taken from the session).
 *   When the session expires the server returns `6703`, and the full body must be resent to rebuild the session.
 */
data class ChannelInboxParams(
    /** All channel cursors uploaded on the first request (non-empty, max 2000 total); null when paging */
    val channels: List<ChannelInboxCursorReq>? = null,
    /** Channel page number (1-based); required when paging, page 1 by default on the first request */
    val page: Int? = null,
    /** Session ID returned by the first response; passing it enables paging mode, null on the first request */
    val requestId: String? = null,
    /** Global event lower bound, **13-digit milliseconds** (server divides by 1000 to seconds); 0 on the first request, null when paging (taken from the session) */
    val since: Long? = null,
)

/**
 * Channel history paging direction (`direction` of `/api/v1/chat/me/messages`).
 *
 * [BEFORE] fetches created_at <= since/1000 (older messages), [AFTER] fetches created_at >= since/1000 (newer messages);
 * both return in ascending created_at order; fewer than pageSize results means the boundary is reached.
 */
enum class ChatHistoryDirection {
    BEFORE,

    AFTER,
}

/**
 * `POST /v1/channels/removeNotices`: Request body for deleting channel notices.
 *
 * `noticeIds = []` clears all; `noticeIds = ["id", ...]` deletes the specified ones.
 * Soft-delete semantics; server limit is 100 (not enforced by the client; excess is rejected by the server).
 */
data class DeleteChannelNoticesReq(
    val noticeIds: List<String> = listOf(),
)

/**
 * `POST /v1/channels/{channelId}/owner/change`: Request body for initiating a channel ownership transfer.
 *
 * Simpler than group transfer: no versionNumber / genkey / ownerSig, only the transferee pubkey.
 * The caller must be the owner, otherwise the server returns `C-04.BE-001` (7604).
 */
data class ChannelOwnerTransferReq(
    /** Transferee public key (64-char hex); must be an active member of the channel and not self */
    val targetPubkey: String,
)

/**
 * `POST /v1/channels/{channelId}/owner/change/{applyId}`: Request body for acting on a channel ownership transfer.
 *
 * `action` determines the semantics:
 * - [ChannelOwnerTransferAction.ACCEPT] transferee accepts
 * - [ChannelOwnerTransferAction.REJECT] transferee rejects
 * - [ChannelOwnerTransferAction.CANCEL] original owner withdraws
 *
 * Caller permissions are checked by the server (unauthorized roles get `C-04.BE-001` / 7604).
 */
data class ChannelOwnerTransferActionReq(
    val action: ChannelOwnerTransferAction,
)

/**
 * The three channel transfer actions.
 */
enum class ChannelOwnerTransferAction {
    @Json(name = "accept")
    ACCEPT,

    @Json(name = "reject")
    REJECT,

    @Json(name = "cancel")
    CANCEL,
}