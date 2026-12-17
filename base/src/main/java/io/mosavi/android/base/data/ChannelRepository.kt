package io.mosavi.android.base.data

import io.mosavi.android.sdk.model.req.AddBlacklistRequest
import io.mosavi.android.sdk.model.req.AppointAdminsRequest
import io.mosavi.android.sdk.model.req.ChannelContactReq
import io.mosavi.android.sdk.model.req.ChannelInboxParams
import io.mosavi.android.sdk.model.req.ChannelOwnerTransferActionReq
import io.mosavi.android.sdk.model.req.ChannelOwnerTransferReq
import io.mosavi.android.sdk.model.req.ChatHistoryDirection
import io.mosavi.android.sdk.model.req.CreateChannelRequest
import io.mosavi.android.sdk.model.req.DeleteChannelNoticesReq
import io.mosavi.android.sdk.model.req.DisableMyHiddenRequest
import io.mosavi.android.sdk.model.req.InviteMembersRequest
import io.mosavi.android.sdk.model.req.JoinChannelRequest
import io.mosavi.android.sdk.model.req.PreviewQRCodeParams
import io.mosavi.android.sdk.model.req.RemoveBlacklistRequest
import io.mosavi.android.sdk.model.req.RemoveMembersRequest
import io.mosavi.android.sdk.model.req.RevokeAdminsRequest
import io.mosavi.android.sdk.model.req.UpdateChannelRequest
import io.mosavi.android.sdk.model.req.UpdateMyAliasRequest
import io.mosavi.android.sdk.model.req.UpdateMyPreferencesRequest
import io.mosavi.android.sdk.model.res.AddBlacklistRes
import io.mosavi.android.sdk.model.res.AppointAdminsRes
import io.mosavi.android.sdk.model.res.ChannelInboxResponse
import io.mosavi.android.sdk.model.res.ChannelMembersRes
import io.mosavi.android.sdk.model.res.ChannelNoticeRes
import io.mosavi.android.sdk.model.res.ChannelOwnerTransferRes
import io.mosavi.android.sdk.model.res.ConversationEventsResponse
import io.mosavi.android.sdk.model.res.CreateChannelResponse
import io.mosavi.android.sdk.model.res.DeleteChannelNoticesRes
import io.mosavi.android.sdk.model.res.GetChannelResponse
import io.mosavi.android.sdk.model.res.InviteMembersRes
import io.mosavi.android.sdk.model.res.ListChannelBlacklistRes
import io.mosavi.android.sdk.model.res.ListMyChannelsResponse
import io.mosavi.android.sdk.model.res.MyContactsRes
import io.mosavi.android.sdk.model.res.MyPreferencesRes
import io.mosavi.android.sdk.model.res.PreviewLinkResponse
import io.mosavi.android.sdk.model.res.QuitChannelResponse
import io.mosavi.android.sdk.model.res.RemoveMembersRes
import io.mosavi.android.sdk.model.res.RevokeAdminsRes
import io.mosavi.android.sdk.model.res.SearchChannelBlacklistRes
import io.mosavi.android.sdk.model.res.SearchChannelData
import io.mosavi.android.sdk.model.res.SearchChannelMembersRes
import io.mosavi.android.sdk.model.res.SearchChannelsPageData
import io.mosavi.android.sdk.net.http.BaseRepository
import kotlinx.coroutines.flow.Flow

object ChannelRepository : BaseRepository<ChannelApiService>() {

    private fun service(): ChannelApiService {
        return getService<ChannelApiService>()
    }

    suspend fun create(
        req: CreateChannelRequest
    ): Flow<CreateChannelResponse> {
        return safeApiCall {
            service().createChannel(req)
        }
    }

    /**
     * `GET /v1/channels/{channelId}`: Gets channel info (refresh on the join page).
     *
     * Refreshes channel metadata from a non-member's view; the response only contains `metadata`, and the caller decides whether to persist it.
     */
    suspend fun getChannel(channelId: String): Flow<GetChannelResponse> {
        return safeApiCall {
            service().getChannel(channelId)
        }
    }

    /**
     * `GET /api/v1/links/preview`: Invite link preview (shared by channels / groups).
     *
     * Fetches preview metadata using the share link's `linkCode`; for `type=channel`, `metadata` is the channel metadata,
     * while a group link's `metadata` can't be parsed into [PreviewLinkResponse.metadata] and goes to the error callback.
     */
    suspend fun previewLink(linkCode: String): Flow<PreviewLinkResponse> {
        return safeApiCall {
            service().previewLink(linkCode)
        }
    }

    /**
     * `PUT /v1/channels/{channelId}`: Edits channel info (partial update).
     *
     * `fields` only contains fields to change; pass `""` for `announcement` to delete the announcement.
     * Must contain at least 1 field, otherwise the server returns `VE-001`.
     */
    suspend fun updateChannelMetadata(
        channelId: String,
        req: UpdateChannelRequest,
    ): Flow<CreateChannelResponse> {
        return safeApiCall {
            service().updateChannel(channelId, req)
        }
    }

    /**
     * `DELETE /v1/channels/{channelId}`: Disbands the channel (owner only).
     *
     * On success the server returns an empty object and the Flow emits an Any instance; local side effects (marking `disbanded`) are handled by the caller.
     * Repeated calls on a disbanded channel still return `SUCCESS` (idempotent).
     */
    suspend fun disbandChannel(channelId: String): Flow<Any> {
        return safeApiCall {
            service().disbandChannel(channelId)
        }
    }

    /**
     * `POST /v1/channels/{channelId}/contacts`: Queries channel-level traits for contacts (before picking invitees).
     *
     * The result is **incremental**: the client treats pubkeys not in the list as defaults
     * (`isBlocked=false` / `alreadyMember=false` / `requireApproval=true`).
     */
    suspend fun channelContacts(
        channelId: String,
        pubkeys: List<String>
    ): Flow<MyContactsRes> {
        return safeApiCall {
            service().channelContacts(channelId, ChannelContactReq(pubkeys))
        }
    }

    /**
     * `GET /api/v1/me/preferences`: Fetches the current user's channel service preferences.
     *
     * Fetched once on client cold start / entering settings and cached locally.
     */
    suspend fun myPreferences(): Flow<MyPreferencesRes> {
        return safeApiCall {
            service().myPreferences()
        }
    }

    /**
     * `GET /api/v1/me/channels`: Fetches my channel list (delta sync).
     *
     * Omitting `since` / passing `0` returns everything; for multi-page sync use the same `since` for all pages and advance `page` until `hasMore=false`.
     * Metadata and member entries are merged, sorted and paged, then split by type into the response `metadataList` / `memberList`.
     */
    suspend fun myChannelList(
        since: Long? = null,
        page: Int? = null,
        pageSize: Int? = null,
    ): Flow<ListMyChannelsResponse> {
        return safeApiCall {
            service().myChannelList(since, page, pageSize)
        }
    }

    /**
     * `PUT /api/v1/me/preferences`: Updates user-level preferences.
     *
     * On success the server returns an empty object and the Flow emits an empty Map instance.
     */
    suspend fun updateMyPreferences(req: UpdateMyPreferencesRequest): Flow<Any> {
        return safeApiCall {
            service().updateMyPreferences(req)
        }
    }

    /**
     * `PUT /v1/channels/{channelId}/member/alias`: Updates my alias in this channel (similar to a Discord server nickname).
     *
     * Passing an empty string `""` for `alias` clears it, and the client UI falls back to the Moments username;
     * the updated ChannelMember is pushed via Switchboard to all channel members.
     */
    suspend fun updateMyAlias(
        channelId: String,
        req: UpdateMyAliasRequest,
    ): Flow<Any> {
        return safeApiCall {
            service().updateMyAlias(channelId, req)
        }
    }

    /**
     * `PUT /v1/channels/{channelId}/member/hidden`: Removes my hidden status in this channel.
     *
     * Only active regular members can call this; it can't be undone. On success the server returns an empty object; the updated ChannelMember
     * is pushed via Switchboard to the caller's own devices.
     */
    suspend fun disableMyHidden(
        channelId: String,
        req: DisableMyHiddenRequest = DisableMyHiddenRequest(),
    ): Flow<Any> {
        return safeApiCall {
            service().disableMyHidden(channelId, req)
        }
    }

    /**
     * `POST /v1/channels/{channelId}/join`: Joins a channel (a non-member joining on their own).
     *
     * `isHidden` is chosen in the UI: public join -> `false`, hidden join -> `true`. The response is the full `Channel` object
     * (`metadata` + owner/admin `memberList`), which the caller persists locally before opening the conversation.
     */
    suspend fun joinChannel(
        channelId: String,
        req: JoinChannelRequest,
    ): Flow<CreateChannelResponse> {
        return safeApiCall {
            service().joinChannel(channelId, req)
        }
    }

    /**
     * `DELETE /v1/channels/{channelId}/member/quit`: Leaves a channel.
     *
     * On success the server returns the latest `metadata` (`memberCount` already decremented); local side effects
     * (deleting my own ChannelMember record + refreshing local metadata) are handled by [ChannelManager.quitChannel].
     * `7624`: the channel owner isn't allowed to leave (transfer first via `POST /v1/channels/{channelId}/owner/change`).
     */
    suspend fun quitChannel(channelId: String): Flow<QuitChannelResponse> {
        return safeApiCall {
            service().quitChannel(channelId)
        }
    }

    /**
     * `POST /v1/channels/{channelId}/members/invite`: Invites members (not persisted locally; the caller handles the UI based on the result).
     *
     * The server routes by each invitee's "requires approval" privacy setting:
     * - approval off -> joins directly, goes into `succeeded`
     * - approval on -> the server sends a DM event to the Relay; in neither `succeeded` nor `failed`
     * - hard rejection (blocklist / already joined / over limit) -> goes into `failed`
     */
    suspend fun inviteMembers(
        channelId: String,
        req: InviteMembersRequest,
    ): Flow<InviteMembersRes> {
        return safeApiCall {
            service().inviteMembers(channelId, req)
        }
    }

    /**
     * `GET /v1/channels/{channelId}/members`: Queries the channel member list (cursor + limit pagination).
     *
     * Only for member / candidate list queries outside search; for member search see `searchChannelMembers` (`GET /v1/channels/{channelId}/members/search`).
     * Omit `cursor` on the first request, then pass the previous response's `nextCursor` until `hasMore=false`.
     */
    suspend fun channelMemberList(
        channelId: String,
        role: String? = null,
        mode: String? = null,
        cursor: String? = null,
        limit: Int? = null,
    ): Flow<ChannelMembersRes> {
        return safeApiCall {
            service().channelMemberList(channelId, role, mode, cursor, limit)
        }
    }

    /**
     * `GET /v1/channels/{channelId}/members/search`: Searches members within a channel (page-based pagination).
     *
     * The server searches `alias` / `name` / `pubkey` and returns `matchedHighlights` for matches; `mode` is the `isHidden` filter.
     */
    suspend fun searchChannelMembers(
        channelId: String,
        keyword: String,
        page: Int? = null,
        pageSize: Int? = null,
        mode: String? = null,
    ): Flow<SearchChannelMembersRes> {
        return safeApiCall {
            service().searchChannelMembers(channelId, keyword, page, pageSize, mode)
        }
    }

    /**
     * `POST /v1/channels/{channelId}/members/remove`: Removes members (without blocking).
     *
     * The maximum per call is set by server config; the caller controls the number of `pubkeys` per call.
     */
    suspend fun removeMembers(
        channelId: String,
        req: RemoveMembersRequest,
    ): Flow<RemoveMembersRes> {
        return safeApiCall {
            service().removeMembers(channelId, req)
        }
    }

    /**
     * `POST /v1/channels/{channelId}/admins`: Appoints admins.
     *
     * Currently `req.eventList` defaults to an empty array, and the backend may reject it with a BE / VE error code;
     * pass the full eventList once Nostr event construction is wired up.
     */
    suspend fun appointAdmins(
        channelId: String,
        req: AppointAdminsRequest,
    ): Flow<AppointAdminsRes> {
        return safeApiCall {
            service().appointAdmins(channelId, req)
        }
    }

    /**
     * `POST /v1/channels/{channelId}/admins/remove`: Revokes admins.
     *
     * Currently `req.eventList` defaults to an empty array, and the backend may reject it with a BE / VE error code;
     * pass the full eventList once Nostr event construction is wired up.
     */
    suspend fun revokeAdmins(
        channelId: String,
        req: RevokeAdminsRequest,
    ): Flow<RevokeAdminsRes> {
        return safeApiCall {
            service().revokeAdmins(channelId, req)
        }
    }

    /**
     * `POST /v1/channels/{channelId}/blacklist`: Adds to the blocklist (supports batches).
     *
     * Owner / admin only; permission checks and state transitions (member -> blocklist, deleting messages from the last 24h) are handled in a server transaction.
     * Business results are returned in [AddBlacklistRes.succeeded] / [AddBlacklistRes.failed]; HTTP is always 200.
     */
    suspend fun addBlacklist(
        channelId: String,
        req: AddBlacklistRequest,
    ): Flow<AddBlacklistRes> {
        return safeApiCall {
            service().addChannelBlacklist(channelId, req)
        }
    }

    /**
     * `GET /v1/channels/{channelId}/blacklist`: Views the blocklist (cursor + limit pagination).
     *
     * Owner / admin only; omit `cursor` on the first request, then pass the previous response's `nextCursor` until `hasMore=false`.
     */
    suspend fun channelBlacklist(
        channelId: String,
        cursor: String? = null,
        limit: Int? = null,
    ): Flow<ListChannelBlacklistRes> {
        return safeApiCall {
            service().listChannelBlacklist(channelId, cursor, limit)
        }
    }

    /**
     * `POST /v1/channels/{channelId}/blacklist/remove`: Removes from the blocklist (supports batches).
     *
     * Owner / admin only; the state transition (blocklist -> non-member) is handled in a server transaction; HTTP is always 200.
     */
    suspend fun removeBlacklist(
        channelId: String,
        req: RemoveBlacklistRequest,
    ): Flow<Any> {
        return safeApiCall {
            service().removeChannelBlacklist(channelId, req)
        }
    }

    /**
     * `GET /v1/channels/{channelId}/blacklist/search`: Searches the channel blocklist (page-based pagination).
     *
     * Owner / admin only; the server searches `name` / `pubkey` and returns `matchedHighlights` for `name` matches.
     */
    suspend fun searchChannelBlacklist(
        channelId: String,
        keyword: String,
        page: Int? = null,
        pageSize: Int? = null,
    ): Flow<SearchChannelBlacklistRes> {
        return safeApiCall {
            service().searchChannelBlacklist(channelId, keyword, page, pageSize)
        }
    }

    /**
     * `GET /v1/channels/notices`: Views the channel notification list.
     *
     * The server advances the watermark after this read, so the client needn't compensate; the caller renders the badge from [ChannelNoticeRes.unreadCount],
     * and once the list is received it can be treated as "read" on this device. Sorted by `createdAt` descending.
     */
    suspend fun channelNotices(): Flow<ChannelNoticeRes> {
        return safeApiCall {
            service().channelNotices()
        }
    }

    /**
     * `POST /v1/channels/removeNotices`: Deletes channel notifications.
     *
     * The caller picks the delete mode via `req.noticeIds` (empty array clears all / non-empty deletes the given ones).
     * The response [DeleteChannelNoticesRes.deletedCount] is used by the caller for toast feedback, etc.
     */
    suspend fun deleteChannelNotices(req: DeleteChannelNoticesReq): Flow<DeleteChannelNoticesRes> {
        return safeApiCall {
            service().deleteChannelNotices(req)
        }
    }

    /**
     * `POST /v1/channels/{channelId}/owner/change`: Starts a channel transfer (called by the owner).
     *
     * Precondition: the caller must be the owner (non-owners get `7604` from the server);
     * server pushes are synced by the caller's devices themselves; this repo only returns the summary of this request.
     */
    suspend fun channelOwnerTransfer(
        channelId: String,
        req: ChannelOwnerTransferReq,
    ): Flow<ChannelOwnerTransferRes> {
        return safeApiCall {
            service().channelOwnerTransfer(channelId, req)
        }
    }

    /**
     * `POST /v1/channels/{channelId}/owner/change/{applyId}`: Handles a channel transfer action (accept / reject / withdraw).
     *
     * Precondition: accept / reject must be called by the recipient; cancel by the original owner.
     * Errors: request already final / expired / insufficient permission are returned by the server with the matching code (7604, etc.).
     */
    suspend fun channelOwnerTransferAction(
        channelId: String,
        applyId: String,
        req: ChannelOwnerTransferActionReq,
    ): Flow<ChannelOwnerTransferRes> {
        return safeApiCall {
            service().channelOwnerTransferAction(channelId, applyId, req)
        }
    }

    /**
     * `GET /api/v1/search`: Aggregated search (first page of the in-app universal search).
     *
     * Currently searches unjoined public channels by `channel.name` only; fixed `page=1` / `pageSize=20`, may return fewer than 20 items.
     * The caller ensures `keyword` is non-empty (the server returns `VE-001` if it's blank after trimming); "joined channels" are searched locally.
     * Load more for unjoined channels uses `GET /api/v1/search/channels` (continuing from `page=2`).
     */
    suspend fun uniSearch(
        keyword: String,
        page: Int = 1,
        pageSize: Int = 4,
    ): Flow<SearchChannelData> {
        return safeApiCall {
            service().uniSearch(keyword, page, pageSize)
        }
    }

    /**
     * `GET /api/v1/search/channels`: Searches unjoined channels (load more).
     *
     * Currently searches unjoined public channels by `channel.name` only; page-based with `pageSize` fixed at 20, directly continuing
     * the first page of `uniSearch` (`GET /api/v1/search`), so the caller starts from `page=2`. The caller ensures `keyword` is non-empty;
     * `scope` is reserved and currently only `unjoined`.
     */
    suspend fun searchUnjoinedChannels(
        keyword: String,
        page: Int,
        pageSize: Int = 20,
        scope: String = "unjoined",
    ): Flow<SearchChannelsPageData> {
        return safeApiCall {
            service().searchUnjoinedChannels(keyword, scope, page, pageSize)
        }
    }

    /**
     * Channel inbox aggregated fetch: requestId session pagination; each request maps to one page of results.
     */
    suspend fun chatInbox(req: ChannelInboxParams): Flow<ChannelInboxResponse> {
        return safeApiCall(silent = true) {
            service().chatInbox(req)
        }
    }

    /**
     * Incremental channel message sync.
     */
    suspend fun syncChatEvents(since: Long? = null): Flow<ConversationEventsResponse> {
        return safeApiCall(silent = true) {
            service().syncChatEvents(since)
        }
    }

    /**
     * Paged channel history query (scrolling in the conversation UI).
     *
     * Each request maps to one page; fewer than pageSize results means the boundary was reached.
     *
     * @param since 10-digit seconds query baseline, converted internally to the milliseconds the server requires. nextSince in the response is 13-digit milliseconds;
     * to continue with it, divide by 1000 first.
     */
    suspend fun chatMessages(
        since: Long,
        chatId: String,
        direction: ChatHistoryDirection,
        pageSize: Int,
    ): Flow<ConversationEventsResponse> {
        return safeApiCall(silent = true) {
            service().chatMessages(since * 1000, chatId, direction.name.lowercase(), pageSize)
        }
    }

    /**
     * Server-side fallback validation of a QR code scheme. Emits true if valid; unrecognized / unsupported (code=6506)
     * or other error codes cause [safeApiCall] to throw ApiHttpException.
     */
    suspend fun previewQRCode(scheme: String): Flow<Boolean> {
        return safeApiCall {
            service().previewQRCode(PreviewQRCodeParams(scheme))
        }
    }
}