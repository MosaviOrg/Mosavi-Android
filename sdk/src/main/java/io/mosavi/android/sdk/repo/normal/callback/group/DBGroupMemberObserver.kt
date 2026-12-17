package io.mosavi.android.sdk.repo.normal.callback.group

import io.mosavi.android.sdk.model.schema.GroupMember
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class DBGroupMemberObserver : DBBaseObserver<GroupMember, GroupMemberOperateCallback>(),
    GroupMemberOperateCallback {
    override fun onRoleChange(modifyGroupId: String?) {
        observers.forEach { it.value.onRoleChange(modifyGroupId) }
    }

}