package io.mosavi.android.contact.group.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.data.GroupRepository
import io.mosavi.android.base.manager.GroupOperateManager
import io.mosavi.android.base.manager.GroupOperateManager.genGroupMemberUpdateReq
import io.mosavi.android.base.manager.GroupOperateManager.saveGroupInfo
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.req.HandleJoinRequestsReq
import io.mosavi.android.sdk.model.res.GroupCreateRes
import io.mosavi.android.sdk.model.res.JoinRequestsRes
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.GroupNotification
import io.mosavi.android.sdk.nostr.model.GroupNotificationInfo
import io.mosavi.android.sdk.nostr.model.GroupNotificationType
import io.mosavi.android.sdk.nostr.model.Keys
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.repo.DBHelper
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.util.toJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

class GroupJoinRequestVM : BaseGroupMetadataVM<JoinRequestsRes>() {

    private val _handleJoinKeyState = MutableSharedFlow<UiState<GroupCreateRes?>>(1)
    val handleJoinKeyState: SharedFlow<UiState<GroupCreateRes?>> = _handleJoinKeyState

    fun joinRequests(
        groupId: String?,
        page: Int,
    ) {
        if (groupId == null) return
        viewModelScope.launch {
            _uiSharedState.emit(UiState.Loading())
            GroupRepository.joinRequests(
                groupId, page
            ).catchApiHttpException {
                _uiSharedState.emit(UiState.Error(ApiError.convert(it)))
            }.collect { result ->
                GroupOperateManager.fetchProfileByPubkeys(
                    result.list.map { it.applicantPubkey },
                    {
                        emitSuccess(result)
                    }, {
                        emitSuccess(result)
                    })
            }
        }
    }

    fun emitSuccess(result: JoinRequestsRes) {
        viewModelScope.launch(Dispatchers.IO) {
            DBHelper.runInQueue {
                result.list.forEach { item ->
                    val userMetadata = UserMetadataRepo.instance.safeQuery(item.applicantPubkey)
                    item.name =
                        userMetadata?.name ?: EncodingUtils.pubkeyShortKey(item.applicantPubkey)
                    item.picture = userMetadata?.picture
                }
                viewModelScope.launch {
                    _uiSharedState.emit(UiState.Success(result))
                }
            }
        }
    }


    fun handleJoinRequests(
        groupId: String?,
        addPubkeys: List<String>?,
        rejectPubkeys: List<String>?,
    ) {
        if (groupId == null) return
        viewModelScope.launch {
            _handleJoinKeyState.emit(UiState.Loading())
            val me = UserManager.getCurrentUserProfile() ?: return@launch
            val meKeys = Keys(me.pubkey, me.secretKey)
            val events = mutableListOf<String>()
            val req = HandleJoinRequestsReq()
            if (!addPubkeys.isNullOrEmpty()) { //Approve new members joining
                val groupKeys = KeyUtils.generateKeys()
                val firstUserName =
                    UserMetadataRepo.instance.safeQuery(addPubkeys.getOrNull(0))?.getRealName()
                val invitePair = Event.createGroupMessage(
                    groupId, groupKeys.pubkey, MessageType.GROUP_NOTIFICATION, GroupNotification(
                        GroupNotificationType.ADD.value, GroupNotificationInfo(
                            founder = me.getShowName(),
                            username = firstUserName ?: "",
                            pubkeys = addPubkeys
                        )
                    ).toJson(), meKeys
                )
                events.add(Event.createGiftWarp(groupKeys.pubkey, invitePair).toJson())
                genGroupMemberUpdateReq(
                    groupId, me, groupKeys, true, addPubkeys, events
                )?.let { memberUpdateReq ->
                    req.versionNumber = memberUpdateReq.versionNumber
                    req.genPubkey = memberUpdateReq.genPubkey
                    req.memberGenkeyList = memberUpdateReq.memberGenkeyList
                    req.metadata = memberUpdateReq.metadata
                    req.eventList = memberUpdateReq.eventList
                }
            }
            if (!rejectPubkeys.isNullOrEmpty()) { //Reject new members joining
                val queryVersions = GroupMetadataRepo.instance.queryVersions(groupId)
                req.versionNumber = queryVersions
                req.rejectList = rejectPubkeys
            }
            req.versionNumber ?: return@launch
            GroupRepository.handleJoinRequests(groupId, req)
                .catchApiHttpException {
                    _handleJoinKeyState.emit(UiState.Error(ApiError.convert(it)))
                }.collect {
                    if (it != null) {
                        saveGroupInfo(me, it, true, events, {
                            viewModelScope.launch {
                                _handleJoinKeyState.emit(UiState.Error(ApiError.NetworkError()))
                            }
                        }, {
                            viewModelScope.launch {
                                _handleJoinKeyState.emit(UiState.Success(it))
                            }
                        })
                    } else
                        _handleJoinKeyState.emit(UiState.Success(it))
                }
        }
    }
}