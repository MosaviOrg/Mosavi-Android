package io.mosavi.android.contact.group.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.data.GroupRepository
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.contact.R
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.GroupNoticeDeleteReq
import io.mosavi.android.sdk.model.res.GroupNoticeItem
import io.mosavi.android.sdk.model.res.GroupOwnerTransferStatus
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

class GroupOwnerTransferListVM : BaseVM<List<GroupNoticeItem>>() {

    private val _uiDeleteSharedState = MutableSharedFlow<UiState<String?>>(1)

    val uiDeleteSharedState: SharedFlow<UiState<String?>> = _uiDeleteSharedState

    fun loadData() {
        val mpk = UserManager.getCurrentUserProfile()?.pubkey
        viewModelScope.launch {
            _uiSharedState.emit(UiState.Loading())
            GroupRepository.groupNotices().catchApiHttpException {
                _uiSharedState.emit(UiState.Error(ApiError.convert(it)))
            }.collect { res ->
                res.notices.forEach { i ->
                    convertNotices(mpk, i)
                }
                _uiSharedState.emit(UiState.Success(res.notices))
            }
        }
    }

    fun convertNotices(mpk: String?, i: GroupNoticeItem) {
        val gm = GroupMetadataRepo.instance.querySync(i.content.groupId)
        i.content.groupName = gm?.groupName()
        i.content.picture = gm?.picture
        var statusTxtId = 0
        if (i.content.fromOwnerPubkey == mpk) {
            val to = GroupMemberRepo.instance.queryDtoNameSync(
                i.content.groupId, i.content.toOwnerPubkey
            )
            i.content.hint = getStr(
                R.string.contacts_tab_group_notices_group_transfer_notice_content_initiator,
                to?.getShowName(i.content.toOwnerPubkey) ?: ""
            )
            statusTxtId =
                when (GroupOwnerTransferStatus.getStatus(i.content.status)) {
                    GroupOwnerTransferStatus.PENDING -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_pending_initiator
                    }

                    GroupOwnerTransferStatus.EXPIRED -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_expired
                    }

                    GroupOwnerTransferStatus.ACCEPTED -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_accepted_initiator
                    }

                    GroupOwnerTransferStatus.REJECTED -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_declined_initiator
                    }

                    GroupOwnerTransferStatus.CANCELED -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_withdrawn_initiator
                    }

                    null -> 0
                }
        } else {
            val from = GroupMemberRepo.instance.queryDtoNameSync(
                i.content.groupId, i.content.fromOwnerPubkey
            )
            i.content.hint = getStr(
                R.string.contacts_tab_group_notices_group_transfer_notice_content_recipient,
                from?.getShowName(i.content.fromOwnerPubkey) ?: ""
            )
            statusTxtId =
                when (GroupOwnerTransferStatus.getStatus(i.content.status)) {
                    GroupOwnerTransferStatus.PENDING -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_pending_recipient
                    }

                    GroupOwnerTransferStatus.EXPIRED -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_expired
                    }

                    GroupOwnerTransferStatus.ACCEPTED -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_accepted_recipient

                    }

                    GroupOwnerTransferStatus.REJECTED -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_declined_recipient

                    }

                    GroupOwnerTransferStatus.CANCELED -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_withdrawn_recipient
                    }

                    null -> 0
                }
        }
        i.content.statusTxt = getStr(statusTxtId)
    }

    fun deleteGroupNotice(noticeId: String?) {
        viewModelScope.launch {
            _uiDeleteSharedState.emit(UiState.Loading())
            val req = if (noticeId == null) {
                GroupNoticeDeleteReq()
            } else {
                GroupNoticeDeleteReq(listOf(noticeId))
            }
            GroupRepository.deleteGroupNotices(req).catchApiHttpException {
                _uiDeleteSharedState.emit(UiState.Error(ApiError.convert(it)))
            }.collect { res ->
                _uiDeleteSharedState.emit(UiState.Success(noticeId))
            }
        }
    }

}