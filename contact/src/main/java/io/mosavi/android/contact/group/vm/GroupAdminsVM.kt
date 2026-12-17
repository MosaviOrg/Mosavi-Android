package io.mosavi.android.contact.group.vm

import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.GroupOperateManager
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.util.ToasterExt
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.contact.R
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.schema.GroupMember
import io.mosavi.android.sdk.nostr.model.GroupAdminsModifyType
import io.mosavi.android.sdk.repo.DBHelper
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.callback.group.GroupMemberOperateCallback
import kotlinx.coroutines.launch

class GroupAdminsVM : BaseVM<String?>() {

    fun load(activity: AppCompatActivity, groupId: String?) {
        MossDBObservable.addObservable(
            activity, GroupMemberRepo.instance, object : GroupMemberOperateCallback {
                override fun onRoleChange(modifyGroupId: String?) {
                    if (groupId == modifyGroupId) { // Members of the current group changed
                        DBHelper.runInQueue {
                            viewModelScope.launch {
                                _uiSharedState.emit(
                                    UiState.Success(modifyGroupId)
                                )
                            }
                        }
                    }
                }

                override fun onCreate(data: GroupMember) {
                    if (groupId == data.id) { // Members of the current group changed
                        DBHelper.runInQueue {
                            viewModelScope.launch {
                                _uiSharedState.emit(
                                    UiState.Success(groupId)
                                )
                            }
                        }
                    }
                }

                override fun onUpdate(data: GroupMember) {
                }

                override fun onDelete(data: GroupMember) {
                    if (groupId == data.id) { // Members of the current group changed
                        DBHelper.runInQueue {
                            viewModelScope.launch {
                                _uiSharedState.emit(
                                    UiState.Success(groupId)
                                )
                            }
                        }
                    }
                }

            })
    }

    /**
     * Update group admins
     * @param groupId group ID
     * @param adminPubkeys updated admin list
     */
    fun removeGroupAdmins(
        groupId: String?,
        adminPubkeys: Array<String>
    ) {
        viewModelScope.launch {
            _uiSharedState.emit(
                UiState.Loading()
            )
        }
        GroupOperateManager.modifyGroupAdmins(
            viewModelScope,
            groupId ?: "",
            adminPubkeys,
            GroupAdminsModifyType.REMOVE,
            { ToasterExt.showCustomContent(getStr(R.string.group_manage_admin_removed_toast)) },
            {
                viewModelScope.launch {
                    _uiSharedState.emit(UiState.Error(it))
                }
            }
        )
    }

}