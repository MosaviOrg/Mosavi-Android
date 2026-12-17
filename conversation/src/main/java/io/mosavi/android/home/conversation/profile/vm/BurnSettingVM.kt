package io.mosavi.android.home.conversation.profile.vm

import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.observer.ConversationObservable
import io.mosavi.android.base.observer.NostrObservableResultListener
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.home.util.ConversationUtils
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.SubId
import io.mosavi.android.sdk.nostr.model.BurnTTLConfig
import io.mosavi.android.sdk.nostr.model.Event

class BurnSettingVM : BaseVM<Any>() {

    private var burnEventId: String? = null

    fun load(activity: AppCompatActivity) {
        ConversationObservable.addBurnConfigObservable(activity, object :
            NostrObservableResultListener {
            override fun onOk(eventId: String) {
                if (eventId == burnEventId) {
                    activity.finish()
                }
            }

            override fun onSubscribeResult(
                relay: Relay,
                subscribeId: SubId,
                event: Event
            ) {
            }

            override fun onEOSE(
                relay: Relay,
                subscribeId: SubId
            ) {
            }

            override fun onFailed(
                relay: Relay,
                msg: String,
                eventId: String?
            ) {
                if (eventId == burnEventId) {
                    activity.finish()
                }
            }
        })
    }

    fun publishTTL(
        pubkey: String?,
        config: BurnTTLConfig,
        isGroup: Boolean,
        errorCb: ((UiError) -> Unit)? = null,
        successCb: (() -> Unit)? = null
    ) {
        pubkey ?: return
        burnEventId = ConversationUtils.publishTTL(
            pubkey,
            config,
            isGroup,
            viewModelScope,
            errorCb,
            successCb
        )
    }
}