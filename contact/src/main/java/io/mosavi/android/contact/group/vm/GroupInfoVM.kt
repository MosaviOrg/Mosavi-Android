package io.mosavi.android.contact.group.vm

import android.app.Activity
import android.content.Intent
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.bot.BotRepository
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.data.GroupRepository
import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.manager.GroupOperateManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.observer.MossNostrObservable
import io.mosavi.android.base.observer.NostrErrorListener
import io.mosavi.android.base.util.FileProxyUtils
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.contact.R
import io.mosavi.android.contact.group.GroupInfoActivity
import io.mosavi.android.contact.util.ActivityUtils
import io.mosavi.android.media_preview.uploader.observeStatus
import io.mosavi.android.media_preview.uploader.upload
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.ChannelMemberDto
import io.mosavi.android.sdk.model.dto.GroupMemberDto
import io.mosavi.android.sdk.model.req.FilePurpose
import io.mosavi.android.sdk.model.req.JoinGroupReq
import io.mosavi.android.sdk.model.req.UpdateMyAliasRequest
import io.mosavi.android.sdk.model.req.UploadJoinKeyReq
import io.mosavi.android.sdk.model.req.VersionNumberReq
import io.mosavi.android.sdk.model.res.GroupCreateRes
import io.mosavi.android.sdk.model.res.GroupVersion
import io.mosavi.android.sdk.model.res.JoinGroupRes
import io.mosavi.android.sdk.model.res.MemberGenKey
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.model.schema.Conversation
import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.nip.Nip44v2
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.GroupNotification
import io.mosavi.android.sdk.nostr.model.GroupNotificationInfo
import io.mosavi.android.sdk.nostr.model.GroupNotificationType
import io.mosavi.android.sdk.nostr.model.Keys
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.repo.DBHelper
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.repo.normal.callback.conversation.ConversationOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.group.GroupMetadataOperateCallback
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toJson
import com.hjq.toast.Toaster
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import java.io.File

class GroupInfoVM : BaseGroupMetadataVM<Boolean>() {

    private val _uiAvatarSharedState = MutableSharedFlow<UiState<String>>(1)

    val uiAvatarSharedState: SharedFlow<UiState<String>> = _uiAvatarSharedState

    private val _joinApplyState = MutableSharedFlow<UiState<JoinGroupRes>>(1)
    val joinApplyState: SharedFlow<UiState<JoinGroupRes>> = _joinApplyState

    private val _uploadJoinKeyState = MutableSharedFlow<UiState<GroupCreateRes>>(1)
    val uploadJoinKeyState: SharedFlow<UiState<GroupCreateRes>> = _uploadJoinKeyState

    var groupId: String? = null

    val stateApplied = "applied"
    val statePending = "pending"
    val stateJoined = "joined"

    fun load(activity: GroupInfoActivity, groupId: String?, errorCb: () -> Unit) {
        var c = false
        var g = false
        this.groupId = groupId
        MossDBObservable.addObservable(
            activity, ConversationRepo.instance, object : ConversationOperateCallback {
                override fun onExtraUpdate(data: Conversation, extra: String) {
                }

                override fun onCreate(data: Conversation) {
                    L.d("GroupInfoVM $groupId ${data.chatId} ${data.toJson()}")
                    if (data.chatId == this@GroupInfoVM.groupId) {
                        c = true
                        openConversation(g, activity)
                    }
                }

                override fun onUpdate(data: Conversation) {

                }

                override fun onDelete(data: Conversation) {
                }
            })
        MossDBObservable.addObservable(
            activity, GroupMetadataRepo.instance, object : GroupMetadataOperateCallback {

                override fun onCreate(data: GroupMetadata) {
                    if (data.id == this@GroupInfoVM.groupId) {
                        L.d("onCreate", data.toJson())
                        g = true
                        openConversation(c, activity)
                    }
                }

                override fun onUpdate(data: GroupMetadata) {
                }

                override fun onDelete(data: GroupMetadata) {
                }
            })
        MossNostrObservable.addNostrErrorListener(activity, object : NostrErrorListener {
            override fun onFailed(relay: Relay, msg: String, eventId: String?) {
                if (eventId == null) {
                    errorCb.invoke()
                }
            }
        })
        if (UserManager.getCurrentUserProfile()?.getBotKey()?.isEmpty() == true) {
            viewModelScope.launch {
                BotRepository.getBotProfile().catchApiHttpException {
                    L.e(it)
                }.collect { bot ->
                    UserManager.getCurrentUserProfile()?.let {
                        it.setBotKey(bot.nostrPubkey)
                        UserManager.saveCurrentUser(it)
                    }
                }
            }
        }
    }

    private fun openConversation(can: Boolean, activity: GroupInfoActivity) {
        if (!can) return
        viewModelScope.launch(Dispatchers.IO) {
            delay(500)
            Router.with(activity).host(RouterMap.Conversation.HOST)
                .path(RouterMap.Conversation.Detail.PATH)
                .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP).putString(
                    RouterMap.Conversation.Detail.Params.PUBKEY, groupId
                ).putInt(
                    RouterMap.Conversation.Detail.Params.TYPE,
                    RouterMap.Conversation.Detail.Type.GROUP
                ).forward {
                    ActivityUtils.clear()
                }
        }
    }

    fun immediateOpenConversation(activity: Activity) {
        viewModelScope.launch(Dispatchers.IO) {
            Router.with(activity).host(RouterMap.Conversation.HOST)
                .path(RouterMap.Conversation.Detail.PATH)
                .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP).putString(
                    RouterMap.Conversation.Detail.Params.PUBKEY, groupId
                ).putInt(
                    RouterMap.Conversation.Detail.Params.TYPE,
                    RouterMap.Conversation.Detail.Type.GROUP
                ).forward {
                    ActivityUtils.clear()
                }
        }
    }

    fun createGroup(
        activity: Activity,
        groupName: String,
        picture: String?,
        pubkeys: Array<String>,
        isReview: Boolean,
        errorCb: (UiError) -> Unit
    ) {
        GroupOperateManager.createGroup(
            viewModelScope,
            groupName,
            picture,
            pubkeys,
            isReview,
            {
                groupId = it
            }, {
                errorCb.invoke(it)
            }, { id ->
                if (groupId == id) {
                    immediateOpenConversation(activity)
                }
            }
        )
    }


    fun getGroupMeta(id: String?): GroupMetadata? {
        return GroupMetadataRepo.instance.querySync(id)
    }

    fun getChannelMeta(id: String?): ChannelMetadata? {
        return ChannelMetadataRepo.instance.query(id)
    }

    fun getGroupMemberDto(id: String?): GroupMemberDto? {
        return GroupMemberRepo.instance.queryDtoSync(
            id, UserManager.getCurrentUserProfile()?.pubkey
        )
    }


    fun getChannelMemberDto(id: String?): ChannelMemberDto? {
        return ChannelMemberRepo.instance.queryUserDto(
            id, UserManager.getCurrentUserProfile()?.pubkey
        )
    }

    fun updateGroupInfo(
        groupId: String?,
        picture: String?,
        name: String,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        if (groupId == null) return
        GroupOperateManager.updateGroupNameOrPicture(
            viewModelScope,
            groupId,
            name,
            picture,
            errorCb,
            successCb
        )
    }

    fun updateGroupRemark(groupId: String?, name: String) {
        groupId ?: return
        DBOperatorManager.updateMetadataExtraInfo(groupId) {
            it.remark = name
        }
    }

    fun updateGroupAlias(
        groupId: String?,
        alias: String,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        groupId ?: return
        val me = UserManager.getCurrentUserProfile() ?: return
        GroupOperateManager.memberChangeAlias(
            viewModelScope,
            me,
            groupId,
            alias,
            errorCb,
            successCb
        )
    }

    fun uploadFile(file: File) {
        viewModelScope.launch {
            if (!FileUtils.canRead(file)) return@launch
            _uiAvatarSharedState.emit(UiState.Loading())

            file.upload(
                fileUseType = FilePurpose.AVATAR
            ).observeStatus(onSuccess = {
                it.data.filePath?.let { fp ->
                    val url = FileProxyUtils.getChunkedRemoteFileUrl(fp)
                    // Same as AvatarPreviewVM: record the URL -> local original file mapping so display prefers the local file,
                    // avoiding a cold load from the URL
                    FileCacheManager.writeFileMap(url, file.path)
                    _uiAvatarSharedState.emit(UiState.Success(url))
                } ?: run {
                    _uiAvatarSharedState.emit(UiState.Error(ApiError.NetworkError()))
                }
            }, onFailed = {
                _uiAvatarSharedState.emit(UiState.Error(UiError(it.code, it.message)))
            })
        }
    }

    fun joinGroup(
        groupId: String?,
        version: String?,
        createdAt: Long,
        sharedPubkey: String?,
        sig: String?
    ) {
        if (groupId == null || version == null || sharedPubkey == null || sig == null) {
            Toaster.show(R.string.group_qrcode_or_card_version_outdated_toast)
            return
        }
        viewModelScope.launch {
            _joinApplyState.emit(UiState.Loading())
            GroupRepository.joinGroup(
                groupId, JoinGroupReq(sharedPubkey, createdAt, sig, version)
            ).catchApiHttpException {
                _joinApplyState.emit(UiState.Error(ApiError.convert(it)))
            }.collect {
                when (it.state) {
                    stateJoined -> {
                        val me = UserManager.getCurrentUserProfile()
                        val versionNumber = it.versionNumber
                        val owner = it.owner
                        val metadata = it.metadata
                        val genkey = it.genkey
                        if (me != null && versionNumber != null && owner != null && metadata != null && genkey != null) {
                            GroupOperateManager.saveGroupInfo(
                                me, GroupCreateRes(
                                    versionNumber, groupId, owner, metadata,
                                    null, it.adminList, genkey
                                ), null, null, {
                                    viewModelScope.launch {
                                        _joinApplyState.emit(UiState.Error(ApiError.NetworkError()))
                                    }
                                }, {
                                    DBHelper.runInQueue {
                                        viewModelScope.launch {
                                            GroupMemberRepo.instance.delete(groupId)
                                            DBHelper.runInQueue {
                                                GroupOperateManager.fetchTargetVersionGroupMember(
                                                    me, groupId, VersionNumberReq(0, 0, 0),
                                                    false,
                                                    { error ->
                                                        viewModelScope.launch {
                                                            _joinApplyState.emit(UiState.Error(error))
                                                        }
                                                    }
                                                ) {
                                                    DBHelper.runInQueue {
                                                        viewModelScope.launch {
                                                            _joinApplyState.emit(
                                                                UiState.Success(it)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                })
                        }
                    }

                    else -> {
                        _joinApplyState.emit(UiState.Success(it))
                    }
                }
            }
        }
    }

    fun uploadJoinKey(groupId: String?, genKey: MemberGenKey?, versionNumber: GroupVersion?) {
        if (groupId.isNullOrBlank() || genKey == null || versionNumber == null) return
        val me = UserManager.getCurrentUserProfile() ?: return
        val meKeys = Keys(me.pubkey, me.secretKey)
        viewModelScope.launch(Dispatchers.IO) {
            Nip44v2.decrypt(genKey.encryptedKey, MossSDK.groupPrivateKey, genKey.encryptPubkey)
                ?.let { genPrikey ->
                    val pk = KeyUtils.derivePubkey(genPrikey)
                    val events = mutableListOf<String>()
                    val joinMsgPair = Event.createGroupMessage(
                        groupId, pk, MessageType.GROUP_NOTIFICATION, GroupNotification(
                            GroupNotificationType.JOIN.value, GroupNotificationInfo(
                                username = me.getShowName(), pubkey = me.pubkey
                            )
                        ).toJson(), meKeys
                    )
                    events.add(Event.createGiftWarp(pk, joinMsgPair).toJson())
                    _uploadJoinKeyState.emit(UiState.Loading())
                    val memberGenKey =
                        io.mosavi.android.sdk.model.req.MemberGenKey(meKeys.pubkey)
                    memberGenKey.encryptedKey =
                        Nip44v2.encrypt(genPrikey, meKeys.privkey, meKeys.pubkey)
                    GroupRepository.uploadJoinKey(
                        groupId, UploadJoinKeyReq(versionNumber, pk, memberGenKey, events)
                    ).catchApiHttpException {
                        _uploadJoinKeyState.emit(UiState.Error(ApiError.convert(it)))
                    }.collect {
                        GroupOperateManager.saveGroupInfo(me, it, null, events, {
                            viewModelScope.launch {
                                _uploadJoinKeyState.emit(UiState.Error(ApiError.NetworkError()))
                            }
                        }, {
                            DBHelper.runInQueue {
                                viewModelScope.launch {
                                    GroupOperateManager.fetchTargetVersionGroupMember(
                                        me, groupId, VersionNumberReq(0, 0, 0), false, { error ->
                                            viewModelScope.launch {
                                                _uploadJoinKeyState.emit(UiState.Error(error))
                                            }
                                        }
                                    ) {
                                        DBHelper.runInQueue {
                                            viewModelScope.launch {
                                                _uploadJoinKeyState.emit(UiState.Success(it))
                                            }
                                        }
                                    }
                                }
                            }
                        })
                    }
                } ?: run {
                _uploadJoinKeyState.emit(UiState.Error(ApiError.NetworkError()))
            }
        }
    }

    fun updateChannelMyAlias(
        channelId: String?, alias: String, errorCb: (UiError) -> Unit, successCb: () -> Unit
    ) {
        channelId ?: return
        viewModelScope.launch {
            ChannelRepository.updateMyAlias(channelId, UpdateMyAliasRequest(alias))
                .catchApiHttpException {
                    errorCb.invoke(ApiError.convert(it))
                }.collect {
                    successCb.invoke()
                }
        }
    }

}
