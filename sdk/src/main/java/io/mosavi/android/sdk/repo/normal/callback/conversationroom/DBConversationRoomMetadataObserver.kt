package io.mosavi.android.sdk.repo.normal.callback.conversationroom

import io.mosavi.android.sdk.model.schema.ConversationRoomMetadata
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class DBConversationRoomMetadataObserver :
    DBBaseObserver<ConversationRoomMetadata, ConversationRoomMetadataOperateCallback>(),
    ConversationRoomMetadataOperateCallback {
}