package io.mosavi.android.sdk.model.res

import android.os.Parcelable
import io.mosavi.android.sdk.model.schema.ChannelMemberRole
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.model.Event
import com.squareup.moshi.Json
import kotlinx.parcelize.Parcelize

/**
 * Channel: the full channel object (response body of create / edit / join and similar APIs).
 * `channelId` / `linkCode` live inside `metadata`; owner / admin are expressed uniformly via the `role` field of `memberList`
 * (ownerPubkey / adminList are no longer maintained separately).
 */
data class CreateChannelResponse(
    /**
     * Subset of channel members (elements include owner / admin / member roles, distinguished by role).
     * **Contents vary by API** (see each API's response notes); use `GET /v1/channels/{channelId}/members` for the full member list.
     */
    val memberList: List<ChannelMemberRes>?,

    val metadata: ChannelMetadataRes
)

/**
 * ChannelMember: member details (covers owner / admin / member roles; distinguished by the role field).
 * Used by Channel.memberList and member-related API responses.
 */
data class ChannelMemberRes(
    /**
     * The member's alias within this channel (similar to a Discord server nickname).
     * null or empty when unset / not returned by older APIs. Max 50 characters (aligned with group `GroupMemberAliasMaxLength`).
     */
    val alias: String?,

    val channelId: String,

    /**
     * Whether the member joined anonymously (real nickname / avatar hidden from regular members)
     */
    val isHidden: Boolean,

    val joinedAt: Long,
    val pubkey: String,

    val role: ChannelMemberRoleRes,

    /**
     * Last modification time of this member entry (13-digit millisecond timestamp).
     * Clients can compare against the local cache for delta sync; 0 when not returned by the older API (`POST /v1/channels`).
     */
    val updatedAt: Long = 0L,

    /**
     * The member's Nostr identity name (`name` from kind:0 metadata).
     * null or empty when the profile is missing / not returned by older APIs.
     */
    val name: String? = null,

    /**
     * Member avatar URL; null when not yet returned by the server, in which case the client shows the default avatar.
     */
    val avatar: String? = null,

    /**
     * Self's membership state in this channel; only returned in the memberList of `GET /api/v1/me/channels`, null elsewhere.
     * `joined` active member / `blocked` blocked / `left` left voluntarily / `removed` removed.
     */
    val state: String? = null,
) {
    fun getShowName(): String {
        return if (alias.isNullOrEmpty()) {
            if (name.isNullOrEmpty()) {
                EncodingUtils.pubkeyShortKey(pubkey)
            } else {
                name
            }
        } else {
            alias
        }
    }
}

/**
 * `GET /v1/channels/{channelId}`: Response body for fetching channel info (join page refresh).
 *
 * Scenario: a non-member refreshes channel info (name / description / avatar / announcement / member count, etc.) before joining.
 * The caller must be logged in but **need not be a channel member**; the response `data` only contains `metadata` (no `memberList`).
 */
data class GetChannelResponse(
    val metadata: ChannelMetadataRes,
)

/**
 * `GET /api/v1/links/preview`: Response body for invite link preview (shared by channels and groups).
 *
 * The server routes by `linkCode` prefix: `ch_` → `type=channel`, `gr_` → `type=group`.
 * The `metadata` structure depends on `type`; only channels are consumed for now, so it is strongly typed as [ChannelMetadataRes].
 * For group links, `metadata` (GroupMetadata, schema defined by the group service) cannot be parsed into this type,
 * and the caller receives a deserialization failure callback.
 */
data class PreviewLinkResponse(
    val type: PreviewLinkType,
    val metadata: ChannelMetadataRes? = null,
)

/**
 * `GET /api/v1/links/preview`: Entity type the preview link belongs to (determined by the server from the `linkCode` prefix).
 * Moshi deserialization throws when the server introduces a new value; requires a matching client upgrade / staged rollout.
 */
enum class PreviewLinkType {
    @Json(name = "channel")
    CHANNEL,

    @Json(name = "group")
    GROUP,
}

/**
 * `DELETE /v1/channels/{channelId}/member/quit`: Response body for voluntarily leaving a channel.
 *
 * A member leaves voluntarily (not allowed for the owner, who must first transfer via `POST /v1/channels/{channelId}/owner/change`); the server returns the latest `metadata`
 * (`memberCount` already decremented / `updatedAt` changed). Local side effects (deleting own ChannelMember record,
 * refreshing local metadata) are handled by the caller; no relay system notice event is produced.
 */
data class QuitChannelResponse(
    val metadata: ChannelMetadataRes,
)

/**
 * `GET /v1/channels/{channelId}/members`: Response body for querying the channel member list.
 *
 * Cursor-based pagination: a null `nextCursor` means the end. Sorted by `channel_seq` (join order within the channel);
 * with `role=all` the server always puts owner / admin before members. Clients group and render by the `role` field.
 */
data class ChannelMembersRes(
    val memberList: List<ChannelMemberRes>,
    val limit: Int,
    val hasMore: Boolean,
    val nextCursor: String? = null,
)

data class UpdateChannelMembers(
    val memberList: List<ChannelMemberRes>,
)

data class RemoveChannelMember(
    val channelId: String,
    val member: ChannelMemberRes?
)

/**
 * Role: member role
 */
enum class ChannelMemberRoleRes {
    @Json(name = "admin")
    ADMIN,

    @Json(name = "member")
    MEMBER,

    @Json(name = "owner")
    OWNER;

    fun toDBRole(): ChannelMemberRole = when (this) {
        ADMIN -> ChannelMemberRole.ADMIN
        MEMBER -> ChannelMemberRole.NORMAL
        OWNER -> ChannelMemberRole.OWNER
    }
}

/**
 * `GET /api/v1/me/channels`: Self's membership state in a channel (only carried by memberList elements).
 */
enum class ChannelMemberStateRes {
    JOINED,

    BLOCKED,

    LEFT,

    REMOVED,
}

/**
 * ChannelMetadata: channel metadata (business attributes live here; counterpart of a group's encryptedMetadata, but channels store it as plaintext without end-to-end encryption)
 */
@Parcelize
data class ChannelMetadataRes(
    /**
     * Channel announcement (publish / edit / delete all go through this field of PUT /channels/{id})
     */
    val announcement: String? = null,

    /**
     * Channel avatar URL (optional)
     */
    val avatar: String? = null,

    /**
     * Channel ID (64-char hex, derived from a server seed; not sent or echoed by the client)
     */
    val channelId: String,

    val createdAt: Long,
    val description: String? = null,

    /**
     * Whether the channel has been disbanded (soft-delete flag; the DB has a field with the same name)
     */
    val disbanded: Boolean,

    val name: String,

    /**
     * Current channel member count (computed / cached by the server); 0 when not returned by older responses.
     */
    val memberCount: Int = 0,

    /**
     * Whether the channel is searchable in the plaza (default `true`); defaults apply when not returned by older responses.
     */
    val publicSearchEnabled: Boolean = true,

    /**
     * Whether all members are muted (default `false`); defaults apply when not returned by older responses.
     */
    val allMuted: Boolean = false,

    /**
     * Last modification time of the channel (13-digit millisecond timestamp); 0 when not returned by older responses.
     * Clients can compare against the locally cached `updatedAt` for delta sync.
     */
    val updatedAt: Long = 0L,

    /**
     * Code segment of the public invite link (generated by the server; the client builds the full share URL from it).
     * Empty when the channel is disbanded or the caller is blocked; treated as empty when not returned by older responses.
     */
    val linkCode: String = ""
) : Parcelable

/**
 * `POST /v1/channels/{channelId}/members/invite`: Response body for inviting members.
 *
 * Same shape as `removeMembers` / `addAdmins` / `removeAdmins`:
 * - `succeeded`: pubkeys that joined directly (approval not required; the server has published the system notice and synced via Switchboard)
 * - `failed`: pubkeys that did not take effect, with reasons
 *
 * Note: users requiring approval are in neither `succeeded` nor `failed`; the server sends a DM event on their behalf and waits for acceptance.
 */
data class InviteMembersRes(
    val succeeded: List<String>,
    val failed: List<InviteMemberFailedItem>
)

/**
 * A failed invite entry.
 */
data class InviteMemberFailedItem(
    val pubkey: String,
    val reason: InviteFailedReason
)

/**
 * Reason an invite failed (hard rejection; the client may show it to the user).
 */
enum class InviteFailedReason {
    /** Blocked by the channel */
    @Json(name = "isBlocked")
    IS_BLOCKED,

    /** Already in the channel */
    @Json(name = "already_member")
    ALREADY_MEMBER,

    /** The invite would exceed the channel member limit */
    @Json(name = "capacity_exceeded")
    CAPACITY_EXCEEDED,
}

/**
 * `POST /v1/channels/{channelId}/contacts`: Response body for querying channel-specific attributes of contacts.
 *
 * Incremental: the server only returns pubkeys with at least one non-default state; clients use defaults for pubkeys not returned:
 * `isBlocked=false` / `alreadyMember=false` / `requireApproval=true`.
 */
data class MyContactsRes(
    val list: List<ContactEntry>
)

/**
 * `POST /v1/channels/{channelId}/contacts`: Channel-specific attribute entry for an address book contact (merge key: pubkey).
 *
 * Basic contact info such as username / avatar / alias is already available locally and not returned here.
 */
data class ContactEntry(
    val pubkey: String,
    /**
     * The contact's "require my approval to add me to channels" privacy setting.
     * When `true` the invite flow must build a DM event (channel card) for them and add it to eventList; not needed when `false`.
     */
    val requireApproval: Boolean,
    /** Whether the contact is blocked by this channel; the client grays it out as unselectable */
    val isBlocked: Boolean,
    /** Whether the contact is already an active member of this channel; the client grays it out as unselectable */
    val alreadyMember: Boolean
)

/**
 * `GET /api/v1/me/preferences`: Response body for fetching my preferences (combined).
 *
 * Currently only `requireApproval`, reserved for more privacy fields; the client fetches once on cold start / entering settings and caches locally.
 */
data class MyPreferencesRes(
    /**
     * User-level "require my approval to add me to channels" privacy setting (default `true`).
     */
    val requireApproval: Boolean
)

/**
 * `GET /v1/channels/notices`: Response body for viewing the notice list.
 *
 * After this read the server advances the read watermark and pushes a badge reset (unreadCount=0) to all devices via Switchboard;
 * the client does not need to write the watermark. Currently noticeType is always [ChannelNoticeType.OWNER_TRANSFER].
 */
data class ChannelNoticeRes(
    val unreadCount: Int,
    val notices: List<ChannelNoticeItem>,
)

/**
 * Channel notice entry; currently [noticeType] is only OWNER_TRANSFER and [content] maps to [ChannelOwnerTransferItem].
 */
data class ChannelNoticeItem(
    val noticeId: String,
    val noticeType: ChannelNoticeType,
    val content: ChannelOwnerTransferItem,
)

/**
 * Channel notice type. Moshi deserialization throws when the server introduces a new value; requires a matching client upgrade / staged rollout.
 */
enum class ChannelNoticeType {
    @Json(name = "owner_transfer")
    OWNER_TRANSFER,
}

/**
 * Channel ownership transfer notice content. Field semantics match [GroupOwnerTransferItem]; channels use a separate type with strict non-null fields.
 *
 * `@Parcelize` is used to pass it via Intent to [ChannelOwnerTransferActivity].
 */
@Parcelize
data class ChannelOwnerTransferItem(
    val channelId: String,
    val applyId: String,
    val fromOwnerPubkey: String,
    val fromName: String?,
    val toName: String?,
    val toOwnerPubkey: String,
    var status: ChannelOwnerTransferStatus,
    val createdAt: Long,
    val expiredAt: Long,
    var hint: String? = null,
    var statusTxt: String? = null,
    var channelName: String? = null,
    var channelAvatar: String? = null,
) : Parcelable

/**
 * Channel transfer request status. Moshi deserialization throws when the server introduces a new value; requires a matching client upgrade / staged rollout.
 */
enum class ChannelOwnerTransferStatus {
    @Json(name = "pending")
    PENDING,

    @Json(name = "accepted")
    ACCEPTED,

    @Json(name = "rejected")
    REJECTED,

    @Json(name = "canceled")
    CANCELED,

    @Json(name = "expired")
    EXPIRED,
}

/**
 * `POST /v1/channels/removeNotices`: Response body for deleting a channel notice.
 *
 * After a successful deletion the server pushes the updated badge snapshot to the caller's devices via Switchboard.
 */
data class DeleteChannelNoticesRes(
    val deletedCount: Int,
)

/**
 * `GET /api/v1/me/channels`: Response body for fetching my channel list.
 *
 * The server merges "channel metadata" and "channel members" into one delta result set with `updatedAt > since`, paginated in ascending
 * `updatedAt` order and then split by type into [metadataList] / [memberList]. For multi-page sync all pages use the same `since` and advance `page`
 * until `hasMore=false`.
 */
data class ListMyChannelsResponse(
    val page: Int,
    val pageSize: Int,
    val hasMore: Boolean,
    /**
     *  Maximum updatedAt returned in this round (used as `since` for the next delta sync).
     */
    val maxUpdatedAt: Long,
    /**
     * Channel metadata entries on this page (flat [ChannelMetadataRes]); the first sync (`since=0`) returns channels visible to the current user, empty when nothing changed.
     * Disbanding is expressed via [ChannelMetadataRes.disbanded]=true; membership state is not expressed here (see [memberList]).
     */
    val metadataList: List<ChannelMetadataRes>,
    /**
     * Channel member entries on this page ([ChannelMemberRes] with required [ChannelMemberRes.state]).
     * `left` / `removed` / `blocked` are only sent when the member is self; other members only receive role / alias changes,
     * and the client upserts by `pubkey`.
     */
    val memberList: List<ChannelMemberRes>,
)

/**
 * `POST /v1/channels/{channelId}/owner/change`: Response body for initiating a channel ownership transfer.
 *
 * On success `status = PENDING`, valid for 72h; the server also pushes via Switchboard to the transferee
 * (invitation state) and to the initiator's devices (pending state sync).
 */
data class ChannelOwnerTransferRes(
    val channelId: String,
    /** Transfer request ID (generated by the server; required by the accept / reject / cancel APIs) */
    val applyId: String,
    val targetPubkey: String,
    val expiredAt: Long,
    val status: ChannelOwnerTransferStatus,
)

/**
 * Per-channel result of the channel inbox (unread aggregation); element of [ChannelInboxResponse.list].
 *
 * Only includes channels the current user is in (`left_at IS NULL`); non-member channels are dropped by the server without error.
 */
data class ChannelInboxItem(
    /** Channel ID, matching the request (except non-member ones) */
    val chatId: String,
    /**
     * Number of new chat messages since lastReadAt (only `msg_type=1`, excluding own messages), **open interval** `created_at > lastReadAt`,
     * uncapped real count (may exceed 100); display truncation like "99+" is handled by the UI. 0 when there are no new messages.
     */
    val unreadCount: Long = 0,
    /** `eventList[0].created_at` (seconds), saves client-side sorting; 0 when there are no events */
    val lastEventAt: Long = 0,
    /** `eventList[0].id`, for deduplication; empty when there are no events */
    val lastEventId: String = "",
    /**
     * Latest events since the global since, **closed interval** `created_at >= since/1000` (all `msg_type`, including own messages),
     * ordered by `created_at desc`, capped by the server at 100 per channel; empty when there are no events.
     */
    val eventList: List<Event> = emptyList(),
)

/**
 * Channel inbox aggregated fetch response (`/api/v1/chat/me/inbox`), paginated by requestId session.
 *
 * The first request returns [requestId] and page 1; subsequent pages use [requestId] + page until [hasMore] = false.
 * [nextSince] is the global event upper bound of this round (13-digit milliseconds); clients should persist it as the next delta since.
 */
data class ChannelInboxResponse(
    /** Whether there is a next page */
    val hasMore: Boolean = false,
    /** Result list for the current page */
    val list: List<ChannelInboxItem> = emptyList(),
    /** Global event upper bound of this round (**13-digit milliseconds**), the since baseline for the next request; 0 when there are no events */
    val nextSince: Long = 0,
    /** Current page number (1-based) */
    val page: Int = 1,
    /** Session ID; must be sent back when paging */
    val requestId: String = "",
    /** Total number of pages */
    val totalPages: Int = 1,
)