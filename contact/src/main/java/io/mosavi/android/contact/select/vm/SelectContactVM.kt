package io.mosavi.android.contact.select.vm

import android.net.Uri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.bot.BotRepository
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.manager.GroupOperateManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.media_preview.util.ShareFilesUploadHelper
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.req.InviteMembersRequest
import io.mosavi.android.sdk.model.schema.Conversation
import io.mosavi.android.sdk.nostr.model.ChannelShare
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.GroupAdminsModifyType
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.callback.conversation.ConversationOperateCallback
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toJson
import io.mosavi.android.service_interface.conversation.ConversationService
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

class SelectContactVM : BaseVM<Boolean>() {

    var groupId: String? = null
    var isDone = false

    val addGroupAdminsState = MutableSharedFlow<UiState<Boolean>>(1)

    fun load(uris: ArrayList<Uri>?, activity: FragmentActivity) {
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
        MossDBObservable.addObservable(
            activity, ConversationRepo.instance, object : ConversationOperateCallback {
                override fun onExtraUpdate(data: Conversation, extra: String) {
                }

                override fun onCreate(data: Conversation) {
                    if (data.chatId == groupId && isDone) {
                        back(activity)
                    }
                }

                override fun onUpdate(data: Conversation) {

                }

                override fun onDelete(data: Conversation) {
                }
            })
        viewModelScope.launch(Dispatchers.IO) {
            ShareFilesUploadHelper.uploadShareFiles(uris) //Upload files
        }
    }

    private fun back(activity: FragmentActivity) {
        viewModelScope.launch {
            activity.onBackPressedDispatcher.onBackPressed()
        }
    }

    /**
     * Admin adds members
     */
    fun addMembers(
        groupId: String?,
        pks: Array<String>?,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        this.groupId = groupId
        if (groupId == null || pks == null) return
        val me = UserManager.getCurrentUserProfile() ?: return
        GroupOperateManager.adminAddNormalMember(
            viewModelScope,
            me,
            groupId,
            pks.toList(),
            errorCb,
            successCb
        )
    }

    /**
     * Admin removes members
     */
    fun removeMembers(
        groupId: String?,
        pks: Array<String>?,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        this.groupId = groupId
        if (groupId == null || pks == null) return
        val me = UserManager.getCurrentUserProfile() ?: return
        GroupOperateManager.adminRemoveMember(
            viewModelScope,
            me,
            groupId,
            pks.toList(),
            errorCb,
            successCb
        )
    }

    /**
     * Member invites others to join the group
     */
    fun memberAddMember(
        groupId: String?,
        pks: Array<String>?,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        this.groupId = groupId
        groupId ?: return
        pks ?: return
        val me = UserManager.getCurrentUserProfile() ?: return
        GroupOperateManager.normalAddNormalMember(
            viewModelScope,
            me,
            groupId,
            pks.toList(),
            errorCb,
            successCb
        )
    }

    /**
     * Update group admins
     * @param groupId group ID
     * @param adminPubkeys updated admin list
     */
    fun addGroupAdmins(
        groupId: String?,
        adminPubkeys: Array<String>,
    ) {
        viewModelScope.launch {
            addGroupAdminsState.emit(UiState.Loading())
        }
        GroupOperateManager.modifyGroupAdmins(
            viewModelScope,
            groupId ?: "",
            adminPubkeys,
            GroupAdminsModifyType.ADD,
            {
                viewModelScope.launch {
                    addGroupAdminsState.emit(UiState.Success(true))
                }
            }, {
                viewModelScope.launch {
                    addGroupAdminsState.emit(UiState.Error(it))
                }
            }
        )
    }

    /**
     *
     * Add members to a channel
     */
    fun channelAddMembers(
        channelId: String?,
        pks: Array<String>,
        needApprovalPubkeys: List<String>,
        successCb: () -> Unit,
        errorCb: (UiError) -> Unit
    ) {
        viewModelScope.launch {
            if (channelId.isNullOrEmpty()) {
                errorCb(ApiError.NetworkError())
                return@launch
            }
            val events = mutableListOf<Event>()
            val svc = ConversationService::class.service()
            val channel = ChannelMetadataRepo.instance.query(channelId)
            val mpk = UserManager.getCurrentUserProfile()?.pubkey ?: return@launch
            val finalPks: List<String> =
                ContactRelationshipRepo.instance.calculateNotDeleteAndBlockByPubkeys(mpk, pks.toList())
                    ?: emptyList()
            if (finalPks.isEmpty()) {
                successCb()
                return@launch
            }
            needApprovalPubkeys.filter { it != mpk }.forEach { i ->
                val share = ChannelShare(
                    channelId = channelId,
                    name = channel?.name ?: "",
                    picture = channel?.picture ?: "",
                )
                svc?.sendMessageByPrivate(
                    i,
                    share.toJson(),
                    MessageType.CHANNEL_CARD,
                    null,
                    true,
                    null,
                    null
                )?.let { ev ->
                    events.add(ev)
                }
            }
            ChannelRepository.inviteMembers(
                channelId,
                InviteMembersRequest(finalPks, events)
            ).catchApiHttpException {
                errorCb(ApiError.convert(it))
            }.collect {
                successCb()
            }
        }
    }

}
