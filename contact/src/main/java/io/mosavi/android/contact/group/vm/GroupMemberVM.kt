package io.mosavi.android.contact.group.vm

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.ProfileActionType
import io.mosavi.android.base.model.ProfileUser
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.schema.GroupMember
import io.mosavi.android.sdk.nostr.model.GroupMemberRole
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.repo.normal.callback.group.GroupMemberOperateCallback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class GroupMemberVM : BaseVM<List<ProfileUser>>() {

    fun load(activity: FragmentActivity, groupId: String?) {
        MossDBObservable.addObservable(
            activity,
            GroupMemberRepo.instance,
            object : GroupMemberOperateCallback {
                override fun onCreate(data: GroupMember) {

                }

                override fun onUpdate(data: GroupMember) {
                }

                override fun onDelete(data: GroupMember) {
                    if (data.id == groupId) {
                        emit(groupId)
                    }
                }

                override fun onRoleChange(modifyGroupId: String?) {
                }
            })
        emit(groupId)
    }

    private fun emit(groupId: String?) {
        val result = mutableListOf<ProfileUser>()
        val mk = UserManager.getCurrentUserProfile()?.pubkey
        var minus: ProfileUser? = null
        var add: ProfileUser? = null
        viewModelScope.launch(Dispatchers.IO) {
            GroupMemberRepo.instance.querySync(groupId)?.forEach {
                if (mk == it.pubkey && it.role != GroupMemberRole.NORMAL.value) {
                    minus = ProfileUser(type = ProfileActionType.MINUS)
                    add = ProfileUser(type = ProfileActionType.ADMIN_ADD)
                }
                result.add(ProfileUser(it.pubkey, it.name, it.picture, ProfileActionType.USER))
            }
            add?.let {
                result.add(it)
            }
            minus?.let {
                result.add(it)
            } ?: kotlin.run {
                val isReview = GroupMetadataRepo.instance.querySync(groupId)?.requireReview
                if (isReview == true) {
                    result.add(ProfileUser(type = ProfileActionType.SHARE))
                } else {
                    result.add(ProfileUser(type = ProfileActionType.MEMBER_ADD))
                }
            }
            var i = 0
            result.chunked(100).forEach {
                if (i == 0) {
                    delay(500)
                }
                i++
                _uiSharedState.emit(UiState.Success(it))
            }
        }
    }

}