package io.mosavi.android.contact.group.vm

import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.GroupOperateManager
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo

class GroupManageVM : BaseGroupMetadataVM<GroupMetadata>() {

    fun load(groupManageActivity: AppCompatActivity, groupId: String?) {
        val gm = GroupMetadataRepo.instance.querySync(groupId)
        gm?.let {
            _uiSharedState.tryEmit(UiState.Success(it))
        }
    }

    fun updateGroupShare(
        groupId: String?,
        isShare: Boolean,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        groupId ?: return
        GroupOperateManager.updateGroupRequireReview(
            viewModelScope, groupId, isShare, errorCb, successCb
        )
    }

    fun disbandGroup(
        groupId: String?, errorCb: (UiError) -> Unit, successCb: () -> Unit
    ) {
        groupId ?: return
        GroupOperateManager.groupDisband(viewModelScope, groupId, errorCb, successCb)
    }

}