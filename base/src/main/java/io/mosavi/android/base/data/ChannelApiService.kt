package io.mosavi.android.base.data

import io.mosavi.android.sdk.model.req.AddBlacklistRequest
import io.mosavi.android.sdk.model.req.AppointAdminsRequest
import io.mosavi.android.sdk.model.req.ChannelContactReq
import io.mosavi.android.sdk.model.req.ChannelInboxParams
import io.mosavi.android.sdk.model.req.ChannelOwnerTransferActionReq
import io.mosavi.android.sdk.model.req.ChannelOwnerTransferReq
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
import io.mosavi.android.sdk.model.res.ApiResponse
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
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface ChannelApiService {

    @POST("/v1/channels")
    suspend fun createChannel(@Body req: CreateChannelRequest): ApiResponse<CreateChannelResponse>

    /**
     * Gets channel info (refresh on the join page).
     *
     * The caller must be logged in (with auth headers) but **need not be a channel member**; join permission checks (blocklist / member limit)
     * aren't done here -- they're handled by `POST /v1/channels/{channelId}/join`.
     * The response `data` only returns `metadata` (no `memberList`).
     */
    @GET("/v1/channels/{channelId}")
    suspend fun getChannel(@Path("channelId") channelId: String): ApiResponse<GetChannelResponse>

    /**
     * Invite link preview (shared by channels / groups).
     *
     * Fetches the entity preview metadata using the share link's `linkCode`; the caller must be logged in (auth headers are injected by the global interceptor),
     * and **need not be a channel / group member**. The response `data` contains `type` + `metadata` (no `memberList`).
     * Currently only `type=channel` is consumed; the group branch's `metadata` can't be parsed into [PreviewLinkResponse.metadata].
     */
    @GET("/api/v1/links/preview")
    suspend fun previewLink(@Query("linkCode") linkCode: String): ApiResponse<PreviewLinkResponse>

    /**
     * Edits channel info.
     *
     * `body` is a partial update map: only include fields to change (omitted key = unchanged).
     * Passing an empty string `""` for `announcement` deletes the announcement; the server automatically generates an "announcement changed" system message event and publishes it to the Relay.
     * Must contain at least 1 field, otherwise `VE-001` is returned.
     */
    @PUT("/v1/channels/{channelId}")
    suspend fun updateChannel(
        @Path("channelId") channelId: String,
        @Body body: UpdateChannelRequest
    ): ApiResponse<CreateChannelResponse>

    /**
     * Disbands the channel (owner only).
     *
     * The server puts the channel into the terminal `disbanded=true` state, terminates any in-progress transfer, invalidates public invite links,
     * and notifies former members via a Relay system notice + Switchboard multi-device push.
     * On success `data` is an empty object; repeated calls on a disbanded channel still return `SUCCESS` (idempotent).
     * Errors: `7604` owner only (admin / member calls return this code).
     */
    @DELETE("/v1/channels/{channelId}")
    suspend fun disbandChannel(
        @Path("channelId") channelId: String
    ): ApiResponse<Any>

    /**
     * Queries channel-level traits for contacts (before picking invitees).
     *
     * The server only returns entries in a **non-default state** (incremental); the client treats missing pubkeys as defaults:
     * `isBlocked=false` / `alreadyMember=false` / `requireApproval=true`.
     */
    @POST("/v1/channels/{channelId}/contacts")
    suspend fun channelContacts(
        @Path("channelId") channelId: String,
        @Body req: ChannelContactReq,
    ): ApiResponse<MyContactsRes>

    /**
     * Fetches the current user's channel service preferences (combined endpoint).
     *
     * Fetched once on client cold start / entering settings and cached locally; user-level (not per channel).
     */
    @GET("/api/v1/me/preferences")
    suspend fun myPreferences(): ApiResponse<MyPreferencesRes>

    /**
     * Fetches my channel list (delta sync).
     *
     * The server returns delta entries where `updatedAt > since`: omitting `since` / passing `0` means first sync and returns everything.
     * For multiple pages, use the same `since` for all pages and advance `page` until `hasMore=false`. Metadata and members are merged, sorted and paged,
     * then split by type into the response `metadataList` / `memberList`.
     */
    @GET("/api/v1/me/channels")
    suspend fun myChannelList(
        @Query("since") since: Long? = null,
        @Query("page") page: Int? = null,
        @Query("pageSize") pageSize: Int? = null,
    ): ApiResponse<ListMyChannelsResponse>

    /**
     * Updates user-level preferences.
     *
     * On success the server returns an empty object (`data: {}`); shares the resource path with [myPreferences].
     */
    @PUT("/api/v1/me/preferences")
    suspend fun updateMyPreferences(@Body body: UpdateMyPreferencesRequest): ApiResponse<Any>

    /**
     * Updates my alias in this channel (similar to a Discord server nickname).
     *
     * On success the server returns an empty object; the updated `ChannelMember` is pushed via Switchboard to all channel members (including my other devices),
     * and no Relay notice event is sent (alias changes are silent).
     */
    @PUT("/v1/channels/{channelId}/member/alias")
    suspend fun updateMyAlias(
        @Path("channelId") channelId: String,
        @Body body: UpdateMyAliasRequest
    ): ApiResponse<Any>

    /**
     * Joins a channel.
     *
     * A non-member joins on their own; the server publishes a notice event + Switchboard multi-device sync. The response `memberList` only contains owner + admins.
     * Errors: `7620` blocked / `7621` member limit reached (see [convert]).
     */
    @POST("/v1/channels/{channelId}/join")
    suspend fun joinChannel(
        @Path("channelId") channelId: String,
        @Body body: JoinChannelRequest,
    ): ApiResponse<CreateChannelResponse>

    /**
     * Leaves a channel.
     *
     * A member leaves on their own; the owner can't (transfer first via `POST /v1/channels/{channelId}/owner/change`, otherwise the server returns `7624`).
     * The server removes the caller's member record in the channel (including traits / hidden identity), syncs `memberQuit` to the caller's devices via Switchboard,
     * and pushes `updateMetadata` to all channel members to refresh `memberCount`.
     * **No Relay broadcast event is produced** (the leave notice is only visible locally). The response `data.metadata` returns the latest channel metadata.
     */
    @DELETE("/v1/channels/{channelId}/member/quit")
    suspend fun quitChannel(
        @Path("channelId") channelId: String,
    ): ApiResponse<QuitChannelResponse>

    /**
     * Invites members.
     *
     * The server routes by each invitee's "requires approval" privacy setting: those without approval join directly and go into `succeeded[]`;
     * for those with approval, the server sends the corresponding DM event from [InviteMembersRequest.eventList] to the Relay on the caller's behalf,
     * and they're in neither `succeeded` nor `failed`; hard rejections (blocklist / already joined / over limit) go into `failed[]`.
     */
    @POST("/v1/channels/{channelId}/members/invite")
    suspend fun inviteMembers(
        @Path("channelId") channelId: String,
        @Body body: InviteMembersRequest,
    ): ApiResponse<InviteMembersRes>

    /**
     * Queries the channel member list (cursor + limit pagination).
     *
     * Only handles member / candidate list queries outside search; member search is a separate endpoint, [searchChannelMembers] (`GET /v1/channels/{channelId}/members/search`).
     * With `role=all` the server always sorts owner -> admin -> member.
     */
    @GET("/v1/channels/{channelId}/members")
    suspend fun channelMemberList(
        @Path("channelId") channelId: String,
        @Query("role") role: String? = null,
        @Query("mode") mode: String? = null,
        @Query("cursor") cursor: String? = null,
        @Query("limit") limit: Int? = null,
    ): ApiResponse<ChannelMembersRes>

    /**
     * Searches members within a channel (page-based pagination).
     *
     * Only serves the "member list search box" and "@ mention list search"; searches active members of the current channel, with flat results (no sections).
     * The server searches `alias` / `name` / `pubkey` (pubkey exact match only) and returns `matchedHighlights` for matches.
     * `mode` is the `isHidden` filter (omitted = default by role; `hidden_only` / `non_hidden`); @ mention must pass `non_hidden`.
     */
    @GET("/v1/channels/{channelId}/members/search")
    suspend fun searchChannelMembers(
        @Path("channelId") channelId: String,
        @Query("keyword") keyword: String,
        @Query("page") page: Int? = null,
        @Query("pageSize") pageSize: Int? = null,
        @Query("mode") mode: String? = null,
    ): ApiResponse<SearchChannelMembersRes>

    /**
     * Removes members (without blocking).
     *
     * `eventList` is generated and sent by the server; the client only passes pubkeys.
     * Business results are returned in `removed` / `skipped`; HTTP is always 200 and business errors are expressed via `code`.
     */
    @POST("/v1/channels/{channelId}/members/remove")
    suspend fun removeMembers(
        @Path("channelId") channelId: String,
        @Body req: RemoveMembersRequest,
    ): ApiResponse<RemoveMembersRes>

    /**
     * Appoints admins (visible to owner).
     *
     * The client pre-builds the notice eventList per the 1164 quick reference (length = pubkeys * 3), which the server sends to the Relay within a transaction.
     * Business results are returned in `appointed` / `skipped`; HTTP is always 200 and business errors are expressed via `code`.
     */
    @POST("/v1/channels/{channelId}/admins")
    suspend fun appointAdmins(
        @Path("channelId") channelId: String,
        @Body req: AppointAdminsRequest,
    ): ApiResponse<AppointAdminsRes>

    /**
     * Revokes admins (visible to owner).
     *
     * Uses POST (a DELETE body is non-standard). The client pre-builds the notice eventList per the 1164 quick reference (length = pubkeys * 3),
     * which the server sends to the Relay within a transaction. Business results are returned in `revoked` / `skipped`; HTTP is always 200.
     */
    @POST("/v1/channels/{channelId}/admins/remove")
    suspend fun revokeAdmins(
        @Path("channelId") channelId: String,
        @Body req: RevokeAdminsRequest,
    ): ApiResponse<RevokeAdminsRes>

    /**
     * Adds to the blocklist (supports batches).
     *
     * Blocking is a state transition: member -> blocklist; a target can be blocked even if they're no longer a member.
     * Owner / admin only (regular members get `7604`); the owner can block any role except themselves, admins can only block regular members.
     * Business results are returned in `succeeded` / `failed` (for `failed[].reason` see [AddBlacklistFailedItem.Reason]),
     * HTTP is always 200 and business errors are expressed via `code`.
     */
    @POST("/v1/channels/{channelId}/blacklist")
    suspend fun addChannelBlacklist(
        @Path("channelId") channelId: String,
        @Body req: AddBlacklistRequest,
    ): ApiResponse<AddBlacklistRes>

    /**
     * Views the blocklist (cursor + limit pagination).
     *
     * Owner / admin only (regular members get `7604`). Blocked users are already non-members and aren't in the [channelMemberList] set.
     * Omit `cursor` on the first request, then pass the previous response's `nextCursor` until `hasMore=false`.
     */
    @GET("/v1/channels/{channelId}/blacklist")
    suspend fun listChannelBlacklist(
        @Path("channelId") channelId: String,
        @Query("cursor") cursor: String? = null,
        @Query("limit") limit: Int? = null,
    ): ApiResponse<ListChannelBlacklistRes>

    /**
     * Removes from the blocklist (supports batches).
     *
     * Uses POST (same principle as `POST /v1/channels/{channelId}/admins/remove`: a DELETE body is non-standard). Owner / admin only;
     * removal is a state transition: blocklist -> non-member; membership and message history aren't restored automatically. Handled in a server transaction.
     * On success `data` is an empty object; HTTP is always 200 and business errors are expressed via `code`.
     */
    @POST("/v1/channels/{channelId}/blacklist/remove")
    suspend fun removeChannelBlacklist(
        @Path("channelId") channelId: String,
        @Body req: RemoveBlacklistRequest,
    ): ApiResponse<Any>

    /**
     * Searches the channel blocklist (page-based pagination).
     *
     * Only serves the "search box at the top of the channel blocklist page"; searches blocked users of the current channel. The server searches `name` / `pubkey`
     * (pubkey exact match only, alias not searched) and returns `matchedHighlights` for `name` matches. Owner / admin only.
     */
    @GET("/v1/channels/{channelId}/blacklist/search")
    suspend fun searchChannelBlacklist(
        @Path("channelId") channelId: String,
        @Query("keyword") keyword: String,
        @Query("page") page: Int? = null,
        @Query("pageSize") pageSize: Int? = null,
    ): ApiResponse<SearchChannelBlacklistRes>

    /**
     * Removes my hidden status in this channel.
     *
     * Only active regular members (role=member) can call this; owner / admin get `7604`, inactive members get `7640`.
     * Always passes `isHidden=false`; this can't be undone. Idempotent: returns SUCCESS if already not hidden.
     * Returns an empty object on success; the updated `ChannelMember` is pushed via Switchboard `updateMember` only to the caller's own devices,
     * and no Relay notice event is sent.
     */
    @PUT("/v1/channels/{channelId}/member/hidden")
    suspend fun disableMyHidden(
        @Path("channelId") channelId: String,
        @Body body: DisableMyHiddenRequest,
    ): ApiResponse<Any>

    /**
     * Views the channel notification list.
     *
     * Sorted by `createdAt` descending; after reading, the server advances the read watermark and pushes a cleared badge snapshot to all devices.
     * In phase 1 `noticeType` is always `owner_transfer`.
     */
    @GET("/v1/channels/notices")
    suspend fun channelNotices(): ApiResponse<ChannelNoticeRes>

    /**
     * Deletes channel notifications (single / multiple / all).
     *
     * `noticeIds = []` clears all of the current user's notifications; `noticeIds = ["id", ...]` deletes the given ones.
     * Soft delete; the server pushes a badge snapshot to the caller's devices via Switchboard.
     */
    @POST("/v1/channels/removeNotices")
    suspend fun deleteChannelNotices(
        @Body req: DeleteChannelNoticesReq,
    ): ApiResponse<DeleteChannelNoticesRes>

    /**
     * Starts a channel transfer (called by the owner).
     *
     * The server creates a transfer request (valid for 72h) and also pushes it via Switchboard to the recipient's and initiator's devices.
     * Errors: `7604` owner only (non-owner calls return it directly).
     */
    @POST("/v1/channels/{channelId}/owner/change")
    suspend fun channelOwnerTransfer(
        @Path("channelId") channelId: String,
        @Body req: ChannelOwnerTransferReq,
    ): ApiResponse<ChannelOwnerTransferRes>

    /**
     * Handles a channel transfer action (accept / reject / withdraw).
     *
     * The request must be `pending` and not expired; action permissions are checked by the server:
     * - for `accept` / `reject` the caller must be the recipient
     * - for `cancel` the caller must be the original channel owner and the initiator
     *
     * The response reuses [ChannelOwnerTransferRes] -- the `status` field reflects the state after the action
     * (`accepted` / `rejected` / `canceled`).
     */
    @POST("/v1/channels/{channelId}/owner/change/{applyId}")
    suspend fun channelOwnerTransferAction(
        @Path("channelId") channelId: String,
        @Path("applyId") applyId: String,
        @Body req: ChannelOwnerTransferActionReq,
    ): ApiResponse<ChannelOwnerTransferRes>

    /**
     * Aggregated search (first page of the in-app universal search).
     *
     * The caller must be logged in but **need not** have joined any channel; currently searches by `channel.name` only.
     * The server only returns `unjoinedChannelList` (public channels not joined), always serving `page=1` / `pageSize=20`
     * as the first page, which may contain fewer than 20 items; "joined channels" are searched locally by the client. The server trims `keyword` first;
     * empty / all-whitespace strings return `VE-001` (7400). Load more for unjoined channels uses `GET /v1/search/channels`.
     */
    @GET("/api/v1/search")
    suspend fun uniSearch(
        @Query("keyword") keyword: String,
        @Query("page") page: Int? = null,
        @Query("pageSize") pageSize: Int? = null,
    ): ApiResponse<SearchChannelData>

    /**
     * Searches unjoined channels (load more for the "unjoined channels" section of aggregated search).
     *
     * The caller must be logged in but **need not** have joined any channel; currently searches by `channel.name` only and returns only public channels the user hasn't joined.
     * Page-based pagination with `pageSize` fixed at 20; directly continues the first page (`page=1`) of [uniSearch] (`GET /api/v1/search`),
     * so requests start from `page=2`. `scope` is reserved and currently only supports `unjoined`. The server trims `keyword` first;
     * empty / all-whitespace strings return `VE-001` (7400).
     */
    @GET("/api/v1/search/channels")
    suspend fun searchUnjoinedChannels(
        @Query("keyword") keyword: String,
        @Query("scope") scope: String? = null,
        @Query("page") page: Int? = null,
        @Query("pageSize") pageSize: Int? = null,
    ): ApiResponse<SearchChannelsPageData>

    /**
     * Channel inbox aggregated fetch: requestId session pagination; the first request uploads all channel cursors + since, later pages only send requestId + page.
     */
    @POST("/api/v1/chat/me/inbox")
    suspend fun chatInbox(
        @Body req: ChannelInboxParams,
    ): ApiResponse<ChannelInboxResponse>

    /**
     * Incremental channel message sync.
     */
    @GET("/api/v1/chat/me/events/sync")
    suspend fun syncChatEvents(
        @Query("since") since: Long? = null,
    ): ApiResponse<ConversationEventsResponse>

    /**
     * Paged channel history query (kind=4001), used for scrolling in the conversation UI.
     *
     * `direction=after` returns `created_at >= since/1000`, `before` returns `<= since/1000`, both sorted by `created_at` ascending;
     * fewer than [pageSize] results means the boundary was reached. The client dedupes by (createdAt, messageId).
     *
     * @param since 13-digit millisecond query baseline.
     * @param chatId channel ID (required).
     * @param direction `before` / `after` (see [io.mosavi.android.sdk.model.req.ChatHistoryDirection]).
     * @param pageSize items per page, 1..200.
     */
    @GET("/api/v1/chat/me/messages")
    suspend fun chatMessages(
        @Query("since") since: Long,
        @Query("chatId") chatId: String,
        @Query("direction") direction: String,
        @Query("pageSize") pageSize: Int,
    ): ApiResponse<ConversationEventsResponse>

    /**
     * QR code scheme validation (server-side fallback when the local whitelist can't recognize it).
     *
     * Valid: code=0; unrecognized / not yet supported: code=6506; data is null in both cases.
     */
    @POST("/api/v1/qrcode/preview")
    suspend fun previewQRCode(
        @Body body: PreviewQRCodeParams,
    ): ApiResponse<Boolean>
}