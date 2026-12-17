package io.mosavi.android.home.conversation.profile.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.observer.ContactObservable
import io.mosavi.android.base.observer.NostrObservableResultListener
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.home.conversation.profile.ConversationDeleteSheetFragment
import io.mosavi.android.sdk.model.DBError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.SubId
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import kotlinx.coroutines.launch

class ConversationDeleteVM : BaseVM<Boolean>() {

    private var deleteEventId = ""

    fun load(pubkey: String?, fragment: ConversationDeleteSheetFragment) {
        ContactObservable.updateUserMetadataExtraInfoObservable(
            fragment,
            object : NostrObservableResultListener {
                override fun onOk(eventId: String) {
                    if (eventId == deleteEventId) {
                        ConversationRepo.instance.deleteAllBySoft(pubkey)
                        viewModelScope.launch {
                            _uiSharedState.emit(UiState.Success(true))
                        }
                    }
                }

                override fun onFailed(relay: Relay, msg: String, eventId: String?) {
                }

                override fun onSubscribeResult(relay: Relay, subscribeId: SubId, event: Event) {

                }

                override fun onEOSE(relay: Relay, subscribeId: SubId) {
                }
            })
    }

    fun deleteConversationRoom(pubkey: String) {
        viewModelScope.launch {
            ConversationRepo.instance.deleteByRoomId(pubkey)
            DBOperatorManager.deleteRoomConversations(pubkey, {
                _uiSharedState.emit(UiState.Error(DBError.DBError()))
            }, { deleteEventId = it })
        }
    }
}