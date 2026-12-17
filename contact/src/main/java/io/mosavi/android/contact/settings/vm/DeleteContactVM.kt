package io.mosavi.android.contact.settings.vm

import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.observer.ContactObservable
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.observer.NostrObservableResultListener
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.DBError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.schema.Contact
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.SubId
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.RelationShip
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.callback.contact.ContactOperateCallback
import io.mosavi.android.service_interface.moments.MomentsService
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.launch

class DeleteContactVM : BaseVM<Boolean>() {

    private var friendShipEventId = ""

    fun loadDelete(owner: LifecycleOwner, pubkey: String) {
        MossDBObservable.addObservable(
            owner,
            ContactRepo.instance,
            object : ContactOperateCallback {
                override fun onCreate(data: Contact) {
                }

                override fun onUpdate(data: Contact) {
                }

                override fun onDelete(data: Contact) {
                    if (data.pubkey == pubkey) {
                        viewModelScope.launch {
                            _uiSharedState.emit(UiState.Success(true))
                        }
                    }
                }
            })
        ContactObservable.updateFriendShipObservable(owner, object : NostrObservableResultListener {
            override fun onOk(eventId: String) {
                if (eventId == friendShipEventId) {
                    viewModelScope.launch {
                        ContactRepo.instance.delete(pubkey)
                        ConversationRepo.instance.deleteByRoomId(pubkey)
                        DBOperatorManager.deleteRoomConversations(pubkey, {
                            _uiSharedState.emit(UiState.Error(DBError.DBError()))
                        }, {
                        }, {
                            it.chatting = false
                            it.isHide = true
                            it.alias = ""
                            it.remark = ""
                            it.tags = emptyList()
                        })
                    }
                    friendShipEventId = ""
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

    fun deleteContact(pubkey: String) {
        viewModelScope.launch {
            _uiSharedState.emit(UiState.Loading())
            UserManager.getCurrentUserProfile()?.let { u ->
                ContactRelationshipRepo.instance.queryRelationshipOnlyAsync(u.pubkey, pubkey)
                    .collect { ship ->
                        ship?.let { s ->
                            val rs = RelationShip(
                                s.state ?: "", s.text ?: ""
                            ).apply {
                                stateTime = s.stateTime
                                deleted = true
                                deletedTime = MossSDK.getTimestamp()
                                blocked = s.blocked
                                blockedTime = s.blockedTime
                            }
                            friendShipEventId = NostrClient.updateFriendShip(pubkey, rs).id
                            ContactRepo.instance.delete(pubkey)
                            val service = MomentsService::class.service()
                            service?.reportDeleteRelationship(pubkey, MossSDK.getTimestamp())
                        }
                    }
            }
        }
    }

}