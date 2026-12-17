package io.mosavi.android.sdk.repo.normal.callback.conversationroom

import io.mosavi.android.sdk.model.schema.ConversationRoom
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class DBConversationRoomObserver :
    DBBaseObserver<ConversationRoom, ConversationRoomOperateCallback>(),
    ConversationRoomOperateCallback {
}