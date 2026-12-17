package io.mosavi.android.sdk.repo.normal.callback.group

import io.mosavi.android.sdk.model.schema.GroupMessageExtension
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class DBGroupMessageExtensionObserver :
    DBBaseObserver<GroupMessageExtension, GroupMessageExtensionOperateCallback>(),
    GroupMessageExtensionOperateCallback {
}