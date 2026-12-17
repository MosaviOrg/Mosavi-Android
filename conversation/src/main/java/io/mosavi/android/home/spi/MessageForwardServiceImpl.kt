package io.mosavi.android.home.spi

import android.app.Activity
import io.mosavi.android.base.R
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.home.cache.ForwardMessageCache
import io.mosavi.android.home.model.ForwardMessage
import io.mosavi.android.sdk.nostr.model.MessageExtra
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.util.RemoteConfigUtils
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.service_interface.conversation.ForwardMessageParam
import io.mosavi.android.service_interface.conversation.MessageForwardService
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.ServiceAnno
import com.xiaojinzi.component.impl.Router

@ServiceAnno(value = [MessageForwardService::class])
class MessageForwardServiceImpl : MessageForwardService {

    override fun forward(activity: Activity, param: ForwardMessageParam) {
        if ((param.burnAt ?: 0) > 0 &&
            !RemoteConfigUtils.getChatConfig().enableBarMessageForward
        ) {
            Toaster.show(R.string.chat_disappear_msg_forward_not_supported_toast)
            return
        }
        val extra = param.extraJson?.fromJson<MessageExtra>()
        extra?.ttl = null
        ForwardMessageCache.cache = ForwardMessage(
            param.plaintext,
            MessageType.valueOf(param.type) ?: MessageType.TEXT,
            extra
        )
        Router.with(activity).host(RouterMap.Contact.HOST)
            .path(RouterMap.Contact.Select.PATH)
            .putInt(
                RouterMap.Contact.Select.Params.TYPE,
                RouterMap.Contact.Select.Type.SELECT_MULTI
            )
            .putString(
                RouterMap.Contact.Select.Params.ACTION,
                RouterMap.Contact.Select.SelectAction.IN_APP_FORWARD
            )
            .forward()
    }
}
