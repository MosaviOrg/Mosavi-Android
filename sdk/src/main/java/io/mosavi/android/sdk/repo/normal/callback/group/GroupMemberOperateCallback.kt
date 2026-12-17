package io.mosavi.android.sdk.repo.normal.callback.group

import io.mosavi.android.sdk.model.schema.GroupMember
import io.mosavi.android.sdk.repo.normal.callback.OperateCallback

interface GroupMemberOperateCallback : OperateCallback<GroupMember> {
    fun onRoleChange(modifyGroupId: String?)
}