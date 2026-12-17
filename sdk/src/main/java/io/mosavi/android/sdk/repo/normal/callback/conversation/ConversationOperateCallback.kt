package io.mosavi.android.sdk.repo.normal.callback.conversation

import io.mosavi.android.sdk.model.schema.Conversation
import io.mosavi.android.sdk.repo.normal.callback.OperateCallback

interface ConversationOperateCallback : OperateCallback<Conversation> {
    fun onExtraUpdate(data: Conversation, extra: String)
}