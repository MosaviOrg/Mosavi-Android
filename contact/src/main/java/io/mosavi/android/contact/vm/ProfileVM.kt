package io.mosavi.android.contact.vm

import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.observer.UserObservable
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.util.catchDBException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.model.DBError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.res.UserMomentsPreview
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.model.schema.ServerMetadata
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.RelationShipState
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.ServerMetadataRepo
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.repo.normal.callback.contactrelationship.ContactRelationshipOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.usermetadata.UserMetadataOperateCallback
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.Language
import io.mosavi.android.service_interface.moments.MomentsService
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

class ProfileVM : BaseVM<UserMetadata>() {

    private val _friendShipSharedState = MutableSharedFlow<UiState<ContactRelationship>>(1)

    val friendShipSharedState: SharedFlow<UiState<ContactRelationship>> = _friendShipSharedState

    private val _teamSharedState = MutableSharedFlow<UiState<ServerMetadata>>(1)

    val teamSharedState: SharedFlow<UiState<ServerMetadata>> = _teamSharedState


    private val _momentsSharedState = MutableSharedFlow<UiState<UserMomentsPreview>>(1)

    val momentsSharedState: SharedFlow<UiState<UserMomentsPreview>> = _momentsSharedState

    fun loadContactDetail(context: AppCompatActivity, pubkey: String) {
        addDBObservables(context, pubkey)
        viewModelScope.launch(Dispatchers.IO) {
            loadFromDB(pubkey)
            UserObservable.subscribeMetaData(context, pubkey)
        }
    }

    suspend fun fetchMoments(pubkey: String) {
        val service = MomentsService::class.service()
        service?.fetchUserMomentsPreview(pubkey)?.catchApiHttpException {

        }?.collect {
            _momentsSharedState.emit(UiState.Success(it))
        }
    }

    fun loadTeamProfile() {
        viewModelScope.launch {
            val teamProfile = ServerMetadataRepo.instance.queryByType(
                ConversationRoomType.TEAM.value.toString(), Language.getExportLanguage()
            )
            if (teamProfile != null) {
                _teamSharedState.emit(UiState.Success(teamProfile))
            } else {
                _teamSharedState.emit(UiState.Error(DBError.NotFoundError()))
            }
        }
    }

    private fun addDBObservables(context: AppCompatActivity, pubkey: String) {
        MossDBObservable.addObservable(
            context, ContactRelationshipRepo.instance, object : ContactRelationshipOperateCallback {
                override fun onCreate(data: ContactRelationship) {
                    emitRelationship(data, pubkey)
                }

                override fun onUpdate(data: ContactRelationship) {
                    emitRelationship(data, pubkey)
                }

                override fun onDelete(data: ContactRelationship) {
                    emitRelationship(data, pubkey)
                }
            })

        MossDBObservable.addObservable(
            context, UserMetadataRepo.instance, object : UserMetadataOperateCallback {
                override fun onContactShowNameChanged(data: ContactItemDto) {
                }

                override fun onCreate(data: UserMetadata) {
                    emit(data, pubkey)
                }

                override fun onUpdate(data: UserMetadata) {
                    emit(data, pubkey)
                }

                override fun onDelete(data: UserMetadata) {

                }
            })
    }

    private suspend fun loadContactRelationship(pubkey: String) {
        UserManager.getCurrentUserProfile()?.let { u ->
            ContactRelationshipRepo.instance.queryShip(u.pubkey, pubkey).catchDBException {
                L.e(it)
            }.collect {
                var ship = it
                if (ship == null) {
                    ship = ContactRelationship()
                    ship.sourceKey = u.pubkey
                    ship.targetKey = pubkey
                    ship.state = RelationShipState.APPLY.value
                }
                if (ContactRepo.instance.safeQuery(pubkey) != null) {
                    ship.state = RelationShipState.ACCEPT.value
                }
                _friendShipSharedState.emit(UiState.Success(ship))
            }
        }
    }

    fun getBlockState(sourceKey: String?, targetKey: String?): Boolean {
        val passiveShip = ContactRelationshipRepo.instance.queryRelationshipOnlySync(
            sourceKey, targetKey
        )
        return passiveShip?.blocked == true
    }

    private suspend fun loadFromDB(pubkey: String) {
        UserMetadataRepo.instance.queryByFlow(pubkey).catchDBException {
            _uiSharedState.emit(UiState.Error(DBError.DBError()))
        }.collect {
            it?.let {
                _uiSharedState.emit(UiState.Success(it))
                loadContactRelationship(pubkey)
            } ?: run {
                val u = UserMetadata()
                u.pubkey = pubkey
                _uiSharedState.emit(UiState.Success(u))
                loadContactRelationship(pubkey)
            }
        }
    }

    private fun emit(data: UserMetadata, pubkey: String) {
        if (data.pubkey == pubkey) {
            viewModelScope.launch {
                _uiSharedState.emit(UiState.Success(data))
                loadContactRelationship(pubkey)
            }
        }
    }

    private fun emitRelationship(data: ContactRelationship, pubkey: String) {
        if (data.sourceKey == pubkey || data.targetKey == pubkey) {
            viewModelScope.launch {
                loadContactRelationship(pubkey)
            }
        }
    }

    fun getRequestDirection(pubkey: String?): Boolean {
        return ContactRelationshipRepo.instance.getRequestDirection(
            UserManager.getCurrentUserProfile()?.pubkey, pubkey
        )
    }
}