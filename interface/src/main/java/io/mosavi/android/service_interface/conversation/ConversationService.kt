package io.mosavi.android.service_interface.conversation

import androidx.fragment.app.Fragment
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.MessageExtra
import io.mosavi.android.sdk.nostr.model.MessageType

interface ConversationService {

    fun getTextSizeExampleConversationFragment(): Fragment

    fun renderTextSizeConversation(textSize: Float)

    fun onDestroy()

    fun sendMessageByPrivate(
        pubkey: String,
        content: String,
        msgType: MessageType,
        extra: MessageExtra?,
        isOnlyGenEvent: Boolean = false,
        quoteEventId: String? = null,
        tempEventId: String? = null
    ): Event?
}