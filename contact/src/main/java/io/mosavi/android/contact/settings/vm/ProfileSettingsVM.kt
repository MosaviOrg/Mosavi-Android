package io.mosavi.android.contact.settings.vm

import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.model.RelationShip
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.callback.contactrelationship.ContactRelationshipOperateCallback
import io.mosavi.android.service_interface.moments.MomentsService
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.launch

class ProfileSettingsVM : BaseVM<Boolean>() {

    fun load(owner: LifecycleOwner, pubkey: String) {
        MossDBObservable.addObservable(
            owner,
            ContactRelationshipRepo.instance,
            object : ContactRelationshipOperateCallback {
                override fun onCreate(data: ContactRelationship) {
                    change(pubkey, data)
                }

                override fun onUpdate(data: ContactRelationship) {
                    change(pubkey, data)
                }

                override fun onDelete(data: ContactRelationship) {
                    change(pubkey, data)
                }
            })
        send(pubkey)
    }

    private fun change(pubkey: String, data: ContactRelationship) {
        viewModelScope.launch {
            if (pubkey == data.targetKey) {
                _uiSharedState.emit(UiState.Success(data.blocked))
            }
        }
    }

    private fun send(pubkey: String) {
        viewModelScope.launch {
            UserManager.getCurrentUserProfile()?.let { u ->
                ContactRelationshipRepo.instance.queryRelationshipOnlyAsync(u.pubkey, pubkey)
                    .collect {
                        it?.let {
                            _uiSharedState.emit(UiState.Success(it.blocked))
                        } ?: run {
                            _uiSharedState.emit(UiState.Success(false))
                        }
                    }
            }
        }
    }

    fun updateBlock(pubkey: String, isChecked: Boolean) {
        viewModelScope.launch {
            UserManager.getCurrentUserProfile()?.let { u ->
                ContactRelationshipRepo.instance.queryRelationshipOnlyAsync(u.pubkey, pubkey)
                    .collect { ship ->
                        ship?.let { s ->
                            val rs = RelationShip(
                                s.state ?: "", s.text ?: ""
                            ).apply {
                                stateTime = s.stateTime
                                deleted = s.deleted
                                deletedTime = s.deletedTime
                                blocked = isChecked
                                blockedTime = if (isChecked) MossSDK.getTimestamp() else 0
                            }
                            val service = MomentsService::class.service()
                            if (isChecked) {
                                service?.reportBlockRelationship(pubkey, MossSDK.getTimestamp())
                            } else {
                                service?.removeBlockRelationship(pubkey, MossSDK.getTimestamp())
                            }
                            NostrClient.updateFriendShip(pubkey, rs)
                            DBOperatorManager.updateMetadataExtraInfo(pubkey) {
                                it.isHide = isChecked
                                it.chatting = true
                            }
                        }
                    }
            }
        }
    }

}