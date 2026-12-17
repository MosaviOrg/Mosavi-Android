package io.mosavi.android.home.conversation.profile.vm

import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.firebase.FirebaseManager
import io.mosavi.android.base.firebase.model.PushMute
import io.mosavi.android.base.manager.ChannelManager
import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.manager.GroupOperateManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.ProfileActionType
import io.mosavi.android.base.model.ProfileUser
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.util.catchDBException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.home.model.ChannelVo
import io.mosavi.android.home.model.ConversationRoomVo
import io.mosavi.android.home.model.GroupMetadataVo
import io.mosavi.android.home.model.ProfileItemAvatarType
import io.mosavi.android.home.model.ProfileItemUser
import io.mosavi.android.home.util.ConversationUtils
import io.mosavi.android.sdk.model.DBError
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.GroupMemberDto
import io.mosavi.android.sdk.model.schema.ChannelMember
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.model.schema.ConversationRoom
import io.mosavi.android.sdk.model.schema.ConversationRoomMetadata
import io.mosavi.android.sdk.model.schema.GroupMember
import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.nostr.model.BurnTTLConfig
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.GroupMemberRole
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomMetadataRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.repo.normal.callback.channel.ChannelMemberOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.channel.ChannelMetadataOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.conversationroom.ConversationRoomMetadataOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.conversationroom.ConversationRoomOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.group.GroupMemberOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.group.GroupMetadataOperateCallback
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

class ConversationProfileVM : BaseVM<ConversationRoomVo>() {

    private val _uiUsersSharedState =
        MutableSharedFlow<UiState<Triple<Boolean, List<ProfileUser>, List<ProfileUser>>>>(1)

    val uiUsersSharedState: SharedFlow<UiState<Triple<Boolean, List<ProfileUser>, List<ProfileUser>>>> =
        _uiUsersSharedState

    fun load(activity: AppCompatActivity, pubkey: String) {
        emit(pubkey, 0)
        MossDBObservable.addObservable(
            activity, ConversationRoomRepo.instance, object : ConversationRoomOperateCallback {

                override fun onCreate(data: ConversationRoom) {
                }

                override fun onUpdate(data: ConversationRoom) {
                    if (data.id == pubkey) {
                        emit(pubkey)
                    }
                }

                override fun onDelete(data: ConversationRoom) {

                }
            })
        MossDBObservable.addObservable(
            activity,
            ConversationRoomMetadataRepo.instance,
            object : ConversationRoomMetadataOperateCallback {
                override fun onCreate(data: ConversationRoomMetadata) {
                    if (data.id == pubkey) {
                        emit(pubkey)
                    }
                }

                override fun onUpdate(data: ConversationRoomMetadata) {
                    if (data.id == pubkey) {
                        emit(pubkey)
                    }
                }

                override fun onDelete(data: ConversationRoomMetadata) {

                }
            })
        MossDBObservable.addObservable(
            activity, GroupMetadataRepo.instance, object : GroupMetadataOperateCallback {

                override fun onCreate(data: GroupMetadata) {

                }

                override fun onUpdate(data: GroupMetadata) {
                    if (data.id == pubkey) {
                        emit(pubkey)
                    }
                }

                override fun onDelete(data: GroupMetadata) {
                    if (data.id == pubkey) {
                        emit(pubkey)
                    }
                }

            })
        MossDBObservable.addObservable(
            activity, GroupMemberRepo.instance, object : GroupMemberOperateCallback {
                override fun onCreate(data: GroupMember) {
                    if (data.id == pubkey) {
                        emit(pubkey)
                    }
                }

                override fun onUpdate(data: GroupMember) {
                    if (data.id == pubkey) {
                        emit(pubkey)
                    }
                }

                override fun onDelete(data: GroupMember) {
                    if (data.id == pubkey) {
                        if (data.pubkey == UserManager.getCurrentUserProfile()?.pubkey) {
                            Router.with(activity).host(RouterMap.App.HOST).path(RouterMap.App.PATH)
                                .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP).forward {
                                    activity.onBackPressedDispatcher.onBackPressed()
                                }
                        } else {
                            emit(pubkey)
                        }
                    }
                }

                override fun onRoleChange(modifyGroupId: String?) {
                    if (modifyGroupId == pubkey) {
                        emit(pubkey)
                    }
                }
            })
        MossDBObservable.addObservable(
            activity, ChannelMetadataRepo.instance, object : ChannelMetadataOperateCallback {
                override fun onCreate(data: ChannelMetadata) {
                }

                override fun onUpdate(data: ChannelMetadata) {
                    if (data.id == pubkey) {
                        emit(pubkey)
                    }
                }

                override fun onDelete(data: ChannelMetadata) {
                }
            })
        MossDBObservable.addObservable(
            activity, ChannelMemberRepo.instance, object : ChannelMemberOperateCallback {
                override fun onCreate(data: ChannelMember) {
                    if (data.id == pubkey) {
                        emit(pubkey)
                    }
                }

                override fun onUpdate(data: ChannelMember) {
                    if (data.id == pubkey) {
                        emit(pubkey)
                    }
                }

                override fun onDelete(data: ChannelMember) {
                    if (data.id == pubkey) {
                        emit(pubkey)
                    }
                }
            })
    }

    private fun isGroupDisband(gm: GroupMetadata?): Boolean {
        var hasMe =
            GroupMemberRepo.instance.hasMe(gm?.id, UserManager.getCurrentUserProfile()?.pubkey)
        if (gm?.disbanded == true) {
            hasMe = false
        }
        return hasMe == false
    }

    private var debounceJob: Job? = null
    private fun emit(pubkey: String, delay: Long = 100) {
        debounceJob?.cancel()
        debounceJob = viewModelScope.launch {
            if (delay > 0) {
                delay(delay)
            }
            ConversationRoomRepo.instance.queryConversationRoomDtoAsync(pubkey).catchDBException {
                _uiSharedState.emit(UiState.Error(DBError.DBError()))
            }.collect { room ->
                val mpk = UserManager.getCurrentUserProfile()?.pubkey ?: return@collect
                var gmo: GroupMetadataVo? = null
                if (room.type == ConversationRoomType.PRIVATE_GROUP.value) {
                    gmo = generateGroup(pubkey, mpk)
                }
                var channelVo: ChannelVo? = null
                if (room.type == ConversationRoomType.CHANNEL.value) {
                    channelVo = generateChannel(pubkey, mpk)
                }
                val vo = ConversationRoomVo(dto = room, gmo, channelVo)
                _uiSharedState.emit(UiState.Success(vo))
            }
        }
    }

    private fun generateChannel(pubkey: String, mpk: String): ChannelVo? {
        val chm = ChannelMetadataRepo.instance.query(pubkey) ?: return null
        val cm = ChannelMemberRepo.instance.query(pubkey, mpk)
        val role = cm?.role ?: 0
        var meDto = ChannelMemberRepo.instance.queryMemberDto(pubkey, mpk)
        if (meDto?.pubkey.isNullOrEmpty()) {
            meDto = null
        }
        return ChannelVo(chm, role, meDto)
    }

    private fun generateGroup(
        pubkey: String,
        mpk: String,
    ): GroupMetadataVo {
        val gm = GroupMetadataRepo.instance.querySync(pubkey)
        val members = GroupMemberRepo.instance.querySync(pubkey)
        var gmr = members?.find { it.pubkey == mpk }
        val memberCount = members?.size ?: 0
        val owner = members?.find { it.role == GroupMemberRole.OWNER.value }?.pubkey
        val actionList = mutableListOf<ProfileItemUser>()
        if (owner == UserManager.getCurrentUserProfile()?.pubkey || gmr?.role == GroupMemberRole.ADMIN.value || gmr?.role == GroupMemberRole.OWNER.value) {
            actionList.add(
                ProfileItemUser(
                    ProfileItemAvatarType.ADMIN_ADD, "", gmr?.role ?: 0, "", null
                )
            )
            actionList.add(
                ProfileItemUser(
                    ProfileItemAvatarType.MINUS, "", gmr?.role ?: 0, "", null
                )
            )

        } else if (gm?.requireReview == true) {
            actionList.add(
                ProfileItemUser(
                    ProfileItemAvatarType.SHARE, "", gmr?.role ?: 0, "", null
                )
            )
        } else if (gm?.requireReview == false) {
            actionList.add(
                ProfileItemUser(
                    ProfileItemAvatarType.MEMBER_ADD, "", gmr?.role ?: 0, "", null
                )
            )
        }

        val count = (20 - actionList.size).coerceAtLeast(0).coerceAtMost(memberCount)

        val memberList = mutableListOf<ProfileItemUser>()
        members?.subList(0, count)?.forEach {
            memberList.add(
                ProfileItemUser(
                    ProfileItemAvatarType.USER,
                    it.pubkey ?: "",
                    it.role,
                    it.getShowName(it.pubkey) ?: "",
                    it.picture
                )
            )
        }
        memberList.addAll(actionList)
        if (gmr == null) {
            gmr = GroupMemberDto().apply {
                this.pubkey = mpk
                name = UserManager.getCurrentUserProfile()?.getShowName() ?: ""
                role = GroupMemberRole.NORMAL.value
            }
        }
        return GroupMetadataVo(gmr, gm, isGroupDisband(gm), memberCount, memberList)
    }

    private fun emitUsers(gm: GroupMetadataVo?) {
        val isDisband = isGroupDisband(gm?.group)
        val totalResult = mutableListOf<ProfileUser>()
        var result = mutableListOf<ProfileUser>()
        var hasMore = false
        if (isDisband) {
            viewModelScope.launch {
                _uiUsersSharedState.emit(UiState.Success(Triple(hasMore, result, totalResult)))
            }
            return
        }
        val mk = UserManager.getCurrentUserProfile()?.pubkey
        var minus: ProfileUser? = null
        GroupMemberRepo.instance.querySync(gm?.group?.id)?.forEach {
            if (mk == it.pubkey && it.role != GroupMemberRole.NORMAL.value) {
                minus = ProfileUser(type = ProfileActionType.MINUS)
            }
            result.add(ProfileUser(it.pubkey, it.name, it.picture, ProfileActionType.USER))
        }
        totalResult.addAll(result)
        var size = 0
        minus?.let {
            size = 18
        } ?: run {
            size = 19
        }
        hasMore = result.size > size
        result = if (hasMore) result.subList(0, size) else result
        val groupMember = GroupMemberRepo.instance.querySync(
            gm?.group?.id, UserManager.getCurrentUserProfile()?.pubkey
        )
        val owner = GroupMemberRepo.instance.queryGroupOwner(gm?.group?.id)?.pubkey
        if (owner == UserManager.getCurrentUserProfile()?.pubkey || groupMember?.role == GroupMemberRole.ADMIN.value || groupMember?.role == GroupMemberRole.OWNER.value) {
            result.add(ProfileUser(type = ProfileActionType.ADMIN_ADD))
        } else if (gm?.group?.requireReview == true) {
            result.add(ProfileUser(type = ProfileActionType.SHARE))
        } else if (gm?.group?.requireReview == false) {
            result.add(ProfileUser(type = ProfileActionType.MEMBER_ADD))
        }
        minus?.let {
            result.add(it)
        }
        viewModelScope.launch {
            _uiUsersSharedState.emit(UiState.Success(Triple(hasMore, result, totalResult)))
        }
    }

    fun updateFirebaseMute(chatId: String, chatType: Int, isMute: Boolean) {
        val mute = PushMute(chatId, chatType, isMute)
        FirebaseManager.mute(mute)
    }

    fun updateConversationRoom(pubkey: String, isMute: Boolean, isStick: Boolean) {
        DBOperatorManager.updateMetadataExtraInfo(pubkey) {
            it.isMute = isMute
            it.isSticky = isStick
        }
    }

    fun leaveGroup(
        groupId: String?, errorCb: (UiError) -> Unit, successCb: () -> Unit
    ) {
        groupId ?: return
        val me = UserManager.getCurrentUserProfile() ?: return
        GroupOperateManager.leaveGroup(viewModelScope, me, groupId, errorCb, successCb)
    }

    fun leaveChannel(
        channelId: String?, errorCb: (UiError) -> Unit, successCb: () -> Unit
    ) {
        channelId ?: return
        val me = UserManager.getCurrentUserProfile() ?: return
        ChannelManager.leaveChannel(viewModelScope, me, channelId, errorCb, successCb)
    }

    fun updateGroupConversationRoom(
        groupId: String?,
        isMute: Boolean,
        isStick: Boolean,
        isSaveContact: Boolean,
        isOnScreenName: Boolean
    ) {
        groupId ?: return
        DBOperatorManager.updateMetadataExtraInfo(groupId) {
            it.isMute = isMute
            it.isSticky = isStick
            it.saveToContacts = isSaveContact
            it.onScreenNames = isOnScreenName
        }
    }

    fun getGroupMemberRole(groupId: String?): GroupMemberRole {
        groupId ?: return GroupMemberRole.NORMAL
        val me = UserManager.getCurrentUserProfile()
        val gm = GroupMemberRepo.instance.getNotLeft(groupId, me?.pubkey)
        return GroupMemberRole.valueOf(gm?.role)
    }

    fun publishTTL(
        pubkey: String?,
        config: BurnTTLConfig,
        isGroup: Boolean,
        errorCb: ((UiError) -> Unit)? = null,
        successCb: (() -> Unit)? = null
    ) {
        pubkey ?: return
        ConversationUtils.publishTTL(pubkey, config, isGroup, viewModelScope, errorCb, successCb)
    }
}