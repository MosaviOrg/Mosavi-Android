package io.mosavi.android.home.spi

import androidx.fragment.app.Fragment
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.home.conversation.ConversationFragment
import io.mosavi.android.home.util.ConversationUtils
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.MessageExtra
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.service_interface.conversation.ConversationService
import com.xiaojinzi.component.anno.ServiceAnno

@ServiceAnno(value = [ConversationService::class])
class ConversationServiceImpl : ConversationService {
    private var conversationFragment: ConversationFragment? = null

    override fun getTextSizeExampleConversationFragment(): Fragment {
        conversationFragment = ConversationFragment.newTextSizeExampleInstance()
        return conversationFragment!!
    }

    override fun renderTextSizeConversation(textSize: Float) {
        conversationFragment?.changeTextSize(textSize)
    }

    override fun onDestroy() {
        conversationFragment?.onDestroy()
        conversationFragment = null
    }

    override fun sendMessageByPrivate(
        pubkey: String,
        content: String,
        msgType: MessageType,
        extra: MessageExtra?,
        isOnlyGenEvent: Boolean,
        quoteEventId: String?,
        tempEventId: String?
    ): Event? {
        val mpk = UserManager.getCurrentUserProfile()?.pubkey ?: return null
        val relationship =
            ContactRelationshipRepo.instance.queryRelationshipOnlySync(pubkey, mpk)
        return ConversationUtils.sendMessageByPrivate(
            pubkey,
            content,
            msgType,
            extra,
            quoteEventId,
            tempEventId,
            relationship,
            isOnlyGenEvent
        )
    }

}