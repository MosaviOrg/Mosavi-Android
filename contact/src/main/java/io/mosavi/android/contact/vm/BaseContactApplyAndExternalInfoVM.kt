package io.mosavi.android.contact.vm

import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.firebase.FirebaseManager
import io.mosavi.android.base.firebase.model.PushMessage
import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.observer.ContactObservable
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.observer.NostrObservableResultListener
import io.mosavi.android.base.util.catchDBException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.model.DBError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.schema.Contact
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.model.schema.ContactTag
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.SubId
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.MetaDataExternalInfo
import io.mosavi.android.sdk.nostr.model.PushMessageType
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.ContactTagRepo
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.repo.normal.callback.contact.ContactOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.contactrelationship.ContactRelationshipOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.contacttag.ContactTagOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.usermetadata.UserMetadataOperateCallback
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

open class BaseContactApplyAndExternalInfoVM : BaseVM<Boolean>() {

    companion object {
        const val FRIENDSHIP = 1
        const val EXTERNAL = 2
    }

    private val updateMap = mutableMapOf<Int, Boolean>()
    protected var applyNeedPushEventId: String? = null

    @Synchronized
    protected fun prepareUpdate(vararg keys: Int) {
        keys.forEach { updateMap[it] = false }
    }

    // Get userMetadata
    private val _uiExternalInfoShardState = MutableSharedFlow<UiState<MetaDataExternalInfo>>(1)
    val uiExternalInfoShardState: SharedFlow<UiState<MetaDataExternalInfo>> =
        _uiExternalInfoShardState

    fun load(owner: LifecycleOwner, pubkey: String) {
        MossDBObservable.addObservable(
            owner,
            ContactRelationshipRepo.instance,
            object : ContactRelationshipOperateCallback {
                override fun onCreate(data: ContactRelationship) {
                    if (data.targetKey == pubkey) {
                        calculateResult(FRIENDSHIP)
                    }
                }

                override fun onUpdate(data: ContactRelationship) {
                    if (data.targetKey == pubkey) {
                        calculateResult(FRIENDSHIP)
                    }
                }

                override fun onDelete(data: ContactRelationship) {

                }
            })
        MossDBObservable.addObservable(
            owner,
            UserMetadataRepo.instance,
            object : UserMetadataOperateCallback {
                override fun onContactShowNameChanged(data: ContactItemDto) {}
                override fun onCreate(data: UserMetadata) {

                }

                override fun onUpdate(data: UserMetadata) {
                    if (data.pubkey == pubkey) {
                        calculateResult(EXTERNAL)
                    }
                }

                override fun onDelete(data: UserMetadata) {}
            })
        MossDBObservable.addObservable(
            owner,
            ContactTagRepo.instance,
            object : ContactTagOperateCallback {
                override fun onUpdateAllTags(publicKey: String, rtTagList: List<String>) {
                    if (publicKey == pubkey) {
                        calculateResult(EXTERNAL)
                    }
                }

                override fun onCreate(data: ContactTag) {

                }

                override fun onUpdate(data: ContactTag) {

                }

                override fun onDelete(data: ContactTag) {
                }

            })

        MossDBObservable.addObservable(
            owner,
            ContactRepo.instance,
            object : ContactOperateCallback {
                override fun onCreate(data: Contact) {
                }

                override fun onUpdate(data: Contact) {
                    if (data.pubkey == pubkey) {
                        calculateResult(EXTERNAL)
                    }
                }

                override fun onDelete(data: Contact) {
                }
            })
        viewModelScope.launch {
            ContactTagRepo.instance.queryTags(pubkey).catchDBException {
                _uiExternalInfoShardState.emit(UiState.Error(DBError.NotFoundError()))
            }.collect { tags ->
                UserMetadataRepo.instance.queryByFlow(pubkey).catchDBException {
                    _uiExternalInfoShardState.emit(UiState.Error(DBError.NotFoundError()))
                }.collect { u ->
                    u?.let {
                        _uiExternalInfoShardState.emit(
                            UiState.Success(
                                MetaDataExternalInfo(u.alias ?: "", u.remark ?: "", tags)
                            )
                        )
                    } ?: run {
                        _uiExternalInfoShardState.emit(
                            UiState.Error(DBError.NotFoundError())
                        )
                    }
                }
            }
            ContactObservable.updateUserMetadataExtraInfoObservable(
                owner,
                object : NostrObservableResultListener {
                    override fun onOk(eventId: String) {
                        UserManager.getCurrentUserProfile()?.let { u ->
                            val pushId = applyNeedPushEventId
                            if (pushId != null && pushId == eventId) {
                                val pushMsg = PushMessage(
                                    PushMessageType.APPLY.value,
                                    ConversationRoomType.PRIVATE.value,
                                    pubkey,
                                    u.getShowName(),
                                    "",
                                    eventId,
                                )
                                FirebaseManager.sendMessage(pushMsg)
                                // Push is sent only once, so clear applyEventId
                                applyNeedPushEventId = null
                            }
                        }
                    }

                    override fun onFailed(relay: Relay, msg: String, eventId: String?) {

                    }

                    override fun onSubscribeResult(
                        relay: Relay,
                        subscribeId: SubId,
                        event: Event,
                    ) {
                    }

                    override fun onEOSE(relay: Relay, subscribeId: SubId) {}
                })
        }
    }

    @Synchronized
    private fun calculateResult(key: Int) {
        if (updateMap.containsKey(key)) {
            updateMap.replace(key, true)
            if (updateMap.values.all { it }) {
                // Clear the state to avoid accidental triggers on later updates
                updateMap.clear()
                viewModelScope.launch {
                    _uiSharedState.emit(UiState.Success(true))
                }
            }
        }
    }

    protected fun updateMetadataExtraInfo(
        pubkey: String,
        newAlias: String?,
        newRemark: String?,
        newTags: List<String>?,
        chatting: Boolean?
    ): String {
        return DBOperatorManager.updateMetadataExtraInfo(pubkey) {
            newAlias?.let { a -> it.alias = a }
            newRemark?.let { r -> it.remark = r }
            newTags?.let { t -> it.tags = t }
            chatting?.let { c -> it.chatting = c }
            chatting?.let { c -> it.isHide = !c }
        }.id
    }
}