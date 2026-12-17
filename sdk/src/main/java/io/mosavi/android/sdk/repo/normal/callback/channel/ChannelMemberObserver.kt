package io.mosavi.android.sdk.repo.normal.callback.channel

import io.mosavi.android.sdk.model.schema.ChannelMember
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class ChannelMemberObserver : DBBaseObserver<ChannelMember, ChannelMemberOperateCallback>(),
    ChannelMemberOperateCallback {

}