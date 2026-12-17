package io.mosavi.android.sdk.repo.normal.callback.group

import io.mosavi.android.sdk.model.schema.GroupApplyInfo
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class DBGroupApplyInfoObserver : DBBaseObserver<GroupApplyInfo, GroupApplyInfoOperateCallback>(),
    GroupApplyInfoOperateCallback {
}