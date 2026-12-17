package io.mosavi.android.base.data

import io.mosavi.android.sdk.model.req.BurnStatusReq
import io.mosavi.android.sdk.model.req.GroupBatchReq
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
import io.mosavi.android.sdk.net.http.BaseRepository
import io.mosavi.android.sdk.nostr.model.GroupAdminsModifyType
import io.mosavi.android.sdk.repo.normal.ConversationRepo.Companion.DEFAULT_PAGE_SIZE
import io.mosavi.android.sdk.util.toQueryMap
import kotlinx.coroutines.flow.Flow

object GroupRepository : BaseRepository<GroupApiService>() {

    private fun service(): GroupApiService {
        return getService<GroupApiService>()
    }

    suspend fun burnStatus(body: BurnStatusReq): Flow<BurnRes> {
        return safeApiCall {
            service().burnStatus(body)
        }
    }

    suspend fun createGroup(
        req: GroupCreateReq
    ): Flow<GroupCreateRes> {
        return safeApiCall {
            service().createGroup(req)
        }
    }

    suspend fun updateGroupMeta(
        groupId: String, req: GroupMetadataUpdateReq
    ): Flow<GroupMetadataUpdateRes> {
        return safeGroupApiCall(groupId) {
            service().updateGroupMeta(groupId, req)
        }
    }

    suspend fun adminAddMember(
        groupId: String, req: GroupMemberUpdateReq
    ): Flow<GroupCreateRes> {
        return safeGroupApiCall(groupId) {
            service().adminAddMember(groupId, req)
        }
    }

    suspend fun modifyGroupAdmins(
        groupId: String, req: ModifyGroupAdminsReq, modifyType: GroupAdminsModifyType
    ): Flow<ModifyGroupAdminRes> {
        return safeGroupApiCall(groupId) {
            if (modifyType == GroupAdminsModifyType.ADD) service().addGroupAdmins(groupId, req)
            else service().removeGroupAdmins(groupId, req)
        }
    }

    suspend fun adminRemoveMember(
        groupId: String, req: GroupMemberUpdateReq
    ): Flow<GroupCreateRes> {
        return safeGroupApiCall(groupId) {
            service().adminRemoveMember(groupId, req)
        }
    }

    suspend fun genkeyLatest(
        req: GroupBatchReq, body: GroupGenkeyLatestReq
    ): Flow<GroupGenkeyLatestRes> {
        return safeApiCall {
            service().genkeyLatest(req.toQueryMap(), body)
        }
    }

    suspend fun metadataLatest(
        req: GroupBatchReq, body: GroupMetadataLatestReq
    ): Flow<GroupMetadataLatestRes> {
        return safeApiCall {
            service().metadataLatest(req.toQueryMap(), body)
        }
    }

    suspend fun memberLatest(
        req: GroupBatchReq, body: GroupMemberLatestReq
    ): Flow<GroupMemberLatestRes> {
        return safeApiCall {
            service().memberLatest(req.toQueryMap(), body)
        }
    }

    suspend fun memberAddMember(
        groupId: String, body: GroupMemberAddMemberReq
    ): Flow<GroupMemberAddMemberRes> {
        return safeGroupApiCall(groupId) {
            service().memberAddMember(groupId, body)
        }
    }

    suspend fun memberQuit(
        groupId: String, body: GroupMemberQuitReq
    ): Flow<Any> {
        return safeGroupApiCall(groupId) {
            service().memberQuit(groupId, body)
        }
    }

    suspend fun memberAlias(
        groupId: String, body: GroupMemberAliasReq
    ): Flow<GroupMemberAliasRes> {
        return safeGroupApiCall(groupId) {
            service().memberAlias(groupId, body)
        }
    }

    suspend fun groupDisband(
        groupId: String, body: GroupDisbandReq
    ): Flow<GroupDisbandRes> {
        return safeGroupApiCall(groupId) {
            service().groupDisband(groupId, body)
        }
    }

    suspend fun groupGenkeyUpgrade(
        groupId: String, body: GroupMemberUpdateReq
    ): Flow<GroupCreateRes> {
        return safeGroupApiCall(groupId) {
            service().groupGenkeyUpgrade(groupId, body)
        }
    }

    suspend fun unUpgradeGroups(): Flow<UnUpgradeGroupRes> {
        return safeApiCall {
            service().unUpgradeGroups()
        }
    }

    suspend fun upgradeGroups(req: UpgradeGroupReq): Flow<UpgradeGroupRes> {
        return safeApiCall {
            service().upgradeGroups(req)
        }
    }

    suspend fun groupOwnerTransfer(
        groupId: String, req: GroupOwnerTransferReq
    ): Flow<GroupOwnerTransferRes> {
        return safeGroupApiCall(groupId) {
            service().groupOwnerTransfer(groupId, req)
        }
    }

    suspend fun groupOwnerTransferApply(
        groupId: String, applyId: String, req: GroupOwnerTransferApplyReq
    ): Flow<GroupOwnerTransferApplyRes> {
        return safeGroupApiCall(groupId) {
            service().groupOwnerTransferApply(groupId, applyId, req)
        }
    }

    suspend fun syncGroupData(
        groupId: String, req: GroupSyncDataReq
    ): Flow<GroupSyncDataRes> {
        return safeApiCall {
            service().syncGroupData(groupId, req)
        }
    }

    suspend fun joinGroup(
        groupId: String,
        req: JoinGroupReq
    ): Flow<JoinGroupRes> {
        return safeGroupApiCall(groupId) {
            service().joinGroup(groupId, req)
        }
    }

    suspend fun uploadJoinKey(
        groupId: String,
        req: UploadJoinKeyReq
    ): Flow<GroupCreateRes> {
        return safeGroupApiCall(groupId) {
            service().uploadJoinKey(groupId, req)
        }
    }

    suspend fun joinRequests(
        groupId: String,
        page: Int,
        pageSize: Int = DEFAULT_PAGE_SIZE,
    ): Flow<JoinRequestsRes> {
        return safeGroupApiCall(groupId) {
            service().joinRequests(
                groupId,
                mapOf("page" to page, "pageSize" to pageSize)
            )
        }
    }

    suspend fun handleJoinRequests(
        groupId: String,
        req: HandleJoinRequestsReq
    ): Flow<GroupCreateRes?> {
        return safeApiCallAllowEmpty(groupId) {
            service().handleJoinRequests(groupId, req)
        }
    }

    suspend fun groupNotices(): Flow<GroupNoticeRes> {
        return safeApiCall {
            service().groupNotices()
        }
    }

    suspend fun deleteGroupNotices(body: GroupNoticeDeleteReq): Flow<Any> {
        return safeApiCall {
            service().deleteGroupNotices(body)
        }
    }
}