package io.mosavi.android.base.data

import io.mosavi.android.sdk.model.req.BurnStatusReq
import io.mosavi.android.sdk.model.req.GroupCreateReq
import io.mosavi.android.sdk.model.req.GroupDisbandReq
import io.mosavi.android.sdk.model.req.GroupGenkeyLatestReq
import io.mosavi.android.sdk.model.req.GroupMemberAddMemberReq
import io.mosavi.android.sdk.model.req.GroupMemberAliasReq
import io.mosavi.android.sdk.model.req.GroupMemberLatestReq
import io.mosavi.android.sdk.model.req.GroupMemberQuitReq
import io.mosavi.android.sdk.model.req.GroupMemberUpdateReq
import io.mosavi.android.sdk.model.req.GroupMetadataLatestReq
import io.mosavi.android.sdk.model.req.GroupMetadataUpdateReq
import io.mosavi.android.sdk.model.req.GroupNoticeDeleteReq
import io.mosavi.android.sdk.model.req.GroupOwnerTransferApplyReq
import io.mosavi.android.sdk.model.req.GroupOwnerTransferReq
import io.mosavi.android.sdk.model.req.GroupSyncDataReq
import io.mosavi.android.sdk.model.req.HandleJoinRequestsReq
import io.mosavi.android.sdk.model.req.JoinGroupReq
import io.mosavi.android.sdk.model.req.ModifyGroupAdminsReq
import io.mosavi.android.sdk.model.req.UpgradeGroupReq
import io.mosavi.android.sdk.model.req.UploadJoinKeyReq
import io.mosavi.android.sdk.model.res.ApiResponse
import io.mosavi.android.sdk.model.res.BurnRes
import io.mosavi.android.sdk.model.res.GroupCreateRes
import io.mosavi.android.sdk.model.res.GroupDisbandRes
import io.mosavi.android.sdk.model.res.GroupGenkeyLatestRes
import io.mosavi.android.sdk.model.res.GroupMemberAddMemberRes
import io.mosavi.android.sdk.model.res.GroupMemberAliasRes
import io.mosavi.android.sdk.model.res.GroupMemberLatestRes
import io.mosavi.android.sdk.model.res.GroupMetadataLatestRes
import io.mosavi.android.sdk.model.res.GroupMetadataUpdateRes
import io.mosavi.android.sdk.model.res.GroupNoticeRes
import io.mosavi.android.sdk.model.res.GroupOwnerTransferApplyRes
import io.mosavi.android.sdk.model.res.GroupOwnerTransferRes
import io.mosavi.android.sdk.model.res.GroupSyncDataRes
import io.mosavi.android.sdk.model.res.JoinGroupRes
import io.mosavi.android.sdk.model.res.JoinRequestsRes
import io.mosavi.android.sdk.model.res.ModifyGroupAdminRes
import io.mosavi.android.sdk.model.res.UnUpgradeGroupRes
import io.mosavi.android.sdk.model.res.UpgradeGroupRes
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.QueryMap

interface GroupApiService {

    @POST("api/v1/dismsg/status")
    suspend fun burnStatus(@Body body: BurnStatusReq): ApiResponse<BurnRes>

    @POST("/v1/groups/create")
    suspend fun createGroup(
        @Body req: GroupCreateReq
    ): ApiResponse<GroupCreateRes>

    @POST("/v1/groups/{groupId}/metadata/update")
    suspend fun updateGroupMeta(
        @Path("groupId") groupId: String,
        @Body req: GroupMetadataUpdateReq
    ): ApiResponse<GroupMetadataUpdateRes>

    @POST("/v1/groups/{groupId}/admin/add")
    suspend fun addGroupAdmins(
        @Path("groupId") groupId: String,
        @Body req: ModifyGroupAdminsReq
    ): ApiResponse<ModifyGroupAdminRes>

    @POST("v1/groups/{groupId}/admin/remove")
    suspend fun removeGroupAdmins(
        @Path("groupId") groupId: String,
        @Body req: ModifyGroupAdminsReq
    ): ApiResponse<ModifyGroupAdminRes>

    @POST("/v1/groups/{groupId}/member/add")
    suspend fun adminAddMember(
        @Path("groupId") groupId: String, @Body req: GroupMemberUpdateReq
    ): ApiResponse<GroupCreateRes>

    @POST("/v1/groups/{groupId}/member/remove")
    suspend fun adminRemoveMember(
        @Path("groupId") groupId: String, @Body req: GroupMemberUpdateReq
    ): ApiResponse<GroupCreateRes>

    @POST("/v1/groups/genkey/list")
    suspend fun genkeyLatest(
        @QueryMap map: Map<String, String?>,
        @Body body: GroupGenkeyLatestReq
    ): ApiResponse<GroupGenkeyLatestRes>

    @POST("/v1/groups/metadata/list")
    suspend fun metadataLatest(
        @QueryMap map: Map<String, String?>,
        @Body body: GroupMetadataLatestReq
    ): ApiResponse<GroupMetadataLatestRes>

    @POST("/v1/groups/member/list")
    suspend fun memberLatest(
        @QueryMap map: Map<String, String?>,
        @Body body: GroupMemberLatestReq
    ): ApiResponse<GroupMemberLatestRes>

    @POST("/v1/groups/{groupId}/member/invite")
    suspend fun memberAddMember(
        @Path("groupId") groupId: String,
        @Body body: GroupMemberAddMemberReq
    ): ApiResponse<GroupMemberAddMemberRes>

    @POST("/v1/groups/{groupId}/member/quit")
    suspend fun memberQuit(
        @Path("groupId") groupId: String,
        @Body body: GroupMemberQuitReq
    ): ApiResponse<Any>

    @POST("/v1/groups/{groupId}/member/alias")
    suspend fun memberAlias(
        @Path("groupId") groupId: String,
        @Body body: GroupMemberAliasReq
    ): ApiResponse<GroupMemberAliasRes>

    @POST("/v1/groups/{groupId}/disband")
    suspend fun groupDisband(
        @Path("groupId") groupId: String,
        @Body body: GroupDisbandReq
    ): ApiResponse<GroupDisbandRes>

    @POST("/v1/groups/{groupId}/genkey/update")
    suspend fun groupGenkeyUpgrade(
        @Path("groupId") groupId: String,
        @Body body: GroupMemberUpdateReq
    ): ApiResponse<GroupCreateRes>

    @GET("/v1/groups/latestGenkey/list")
    suspend fun unUpgradeGroups(): ApiResponse<UnUpgradeGroupRes>

    @POST("/v1/groups/upgrade")
    suspend fun upgradeGroups(
        @Body body: UpgradeGroupReq
    ): ApiResponse<UpgradeGroupRes>

    @POST("/v1/groups/{groupId}/owner/change")
    suspend fun groupOwnerTransfer(
        @Path("groupId") groupId: String,
        @Body body: GroupOwnerTransferReq
    ): ApiResponse<GroupOwnerTransferRes>

    @POST("/v1/groups/{groupId}/owner/change/{applyId}")
    suspend fun groupOwnerTransferApply(
        @Path("groupId") groupId: String,
        @Path("applyId") applyId: String,
        @Body body: GroupOwnerTransferApplyReq
    ): ApiResponse<GroupOwnerTransferApplyRes>

    @POST("/v1/groups/{groupId}/sync")
    suspend fun syncGroupData(
        @Path("groupId") groupId: String,
        @Body req: GroupSyncDataReq
    ): ApiResponse<GroupSyncDataRes>

    @POST("/v1/groups/{groupId}/member/join")
    suspend fun joinGroup(
        @Path("groupId") groupId: String,
        @Body req: JoinGroupReq
    ): ApiResponse<JoinGroupRes>

    @POST("/v1/groups/{groupId}/member/join/genkey")
    suspend fun uploadJoinKey(
        @Path("groupId") groupId: String,
        @Body req: UploadJoinKeyReq
    ): ApiResponse<GroupCreateRes>

    @GET("/v1/groups/{groupId}/joinRequests")
    suspend fun joinRequests(
        @Path("groupId") groupId: String,
        @QueryMap map: Map<String, Int>
    ): ApiResponse<JoinRequestsRes>

    @POST("v1/groups/{groupId}/joinRequests/handle")
    suspend fun handleJoinRequests(
        @Path("groupId") groupId: String,
        @Body req: HandleJoinRequestsReq
    ): ApiResponse<GroupCreateRes?>

    @GET("/v1/groups/notices")
    suspend fun groupNotices(): ApiResponse<GroupNoticeRes>

    @POST("/v1/groups/removeNotices")
    suspend fun deleteGroupNotices(
        @Body body: GroupNoticeDeleteReq
    ): ApiResponse<Any>

}