package io.mosavi.android.sdk.repo.normal.callback.conversation

import io.mosavi.android.sdk.model.schema.Conversation
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class DBConversationObserver : DBBaseObserver<Conversation, ConversationOperateCallback>(),
    ConversationOperateCallback {
    override fun onExtraUpdate(data: Conversation, extra: String) {
        observers.forEach { it.value.onExtraUpdate(data, extra) }
    }
}