package io.mosavi.android.home.conversation.vm

import android.net.Uri
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.Divider
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.base.util.MediaUtil
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.home.R
import io.mosavi.android.home.cache.ForwardMessageCache
import io.mosavi.android.home.model.ForwardMessageType
import io.mosavi.android.home.model.ForwardRealMessage
import io.mosavi.android.home.model.ForwardRoomInfo
import io.mosavi.android.home.util.ConversationUtils
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.vo.SelectConversationRoom
import io.mosavi.android.sdk.nostr.data.nip.Nip04
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.MessageExtra
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomMetadataRepo
import io.mosavi.android.sdk.repo.normal.GroupKeyRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.sdk.util.toJson
import io.mosavi.android.service_interface.contact.ContactShareFilesService
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

class ForwardMessageVM : BaseVM<List<Any>>() {

    val messageForwardState = MutableSharedFlow<UiState<Boolean>>(1)

    fun load(
        shareText: String?,
        uris: ArrayList<Uri>?,
        rooms: ArrayList<SelectConversationRoom>?,
        action: String?,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val messages = mutableListOf<Any>()
            rooms?.forEachIndexed { index, selectConversationRoom ->
                when (selectConversationRoom.type) {
                    ConversationRoomType.PRIVATE.value -> {
                        ContactRepo.instance.querySync(selectConversationRoom.id)?.let { c ->
                            messages.add(
                                ForwardRoomInfo(
                                    c.pubkey, c.getShowName(), c.picture,
                                    selectConversationRoom.type,
                                    ConversationRoomMetadataRepo.instance.query(c.pubkey)?.barTTL
                                        ?: 0
                                )
                            )
                            if (index < rooms.size - 1)
                                messages.add(Divider(Divider.DIVIDER_CONTACT))
                        }
                    }

                    ConversationRoomType.PRIVATE_GROUP.value -> {
                        GroupMetadataRepo.instance.querySync(selectConversationRoom.id)?.let { g ->
                            var name = g.name
                            val count =
                                GroupMemberRepo.instance.queryEffectiveCount(selectConversationRoom.id)
                                    ?: 0
                            if (count > 0) {
                                name += "(${count})"
                            }
                            messages.add(
                                ForwardRoomInfo(
                                    g.id, name, g.picture, selectConversationRoom.type,
                                    ConversationRoomMetadataRepo.instance.query(g.id)?.barTTL
                                        ?: 0
                                )
                            )
                            if (index < rooms.size - 1)
                                messages.add(Divider(Divider.DIVIDER_CONTACT))
                        }
                    }

                    ConversationRoomType.CHANNEL.value -> {
                        ChannelMetadataRepo.instance.query(selectConversationRoom.id)?.let { ch ->
                            var name = ch.name
                            if (ch.memberCount > 0) {
                                name += "(${ch.memberCount})"
                            }
                            messages.add(
                                ForwardRoomInfo(
                                    ch.id, name, ch.picture, selectConversationRoom.type,
                                    ConversationRoomMetadataRepo.instance.query(ch.id)?.barTTL
                                        ?: 0
                                )
                            )
                            if (index < rooms.size - 1)
                                messages.add(Divider(Divider.DIVIDER_CONTACT))
                        }
                    }
                }
            }
            if (action == RouterMap.Contact.Select.SelectAction.IN_APP_FORWARD) {
                ForwardMessageCache.cache?.let { forwardMessage ->
                    messages.add(
                        ForwardRealMessage(
                            forwardMessage.msgType.value,
                            forwardMessage.content,
                            forwardMessage.msgExtra
                        )
                    )
                    _uiSharedState.emit(UiState.Success(messages))
                }
                return@launch
            }

            if (!shareText.isNullOrEmpty()) {
                messages.add(ForwardRealMessage(ForwardMessageType.LINK.value, shareText, null))
                _uiSharedState.emit(UiState.Success(messages))
                return@launch
            }

            if (!shareText.isNullOrEmpty()) {
                messages.add(ForwardRealMessage(MessageType.TEXT.value, shareText, null))
                _uiSharedState.emit(UiState.Success(messages))
                return@launch
            }
            if (!uris.isNullOrEmpty()) {
                if (uris.count() == 1) {
                    val uri = uris[0]
                    getMessageExtra(uri, null)?.let { it ->
                        messages.add(ForwardRealMessage(it.first.value, uri.toString(), it.second))
                    }
                } else {
                    val content =
                        "[${getStr(R.string.se_multi_files_forward_text_one_by_one)}] ${uris.count()} ${
                            getStr(R.string.se_multi_files_forward_suffix_one_by_one)
                        }"
                    messages.add(ForwardRealMessage(ForwardMessageType.MULTI.value, content, null))

                }
                _uiSharedState.emit(UiState.Success(messages))
            }
        }
    }

    fun sendForwardMessage(
        shareText: String?,
        shareUris: ArrayList<Uri>?,
        rooms: ArrayList<SelectConversationRoom>?,
        action: String?,
        forwardNote: String?,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            messageForwardState.emit(UiState.Loading())

            if (action == RouterMap.Contact.Select.SelectAction.IN_APP_FORWARD) {
                ForwardMessageCache.cache?.let { forwardMessage ->
                    val secretKey = UserManager.getCurrentUserProfile()?.secretKey.orEmpty()
                    val isMedia = forwardMessage.msgType in PRIVATE_ENCRYPTED_MEDIA
                    rooms?.forEach { room ->
                        val isPrivate = room.type == ConversationRoomType.PRIVATE.value
                        // Can't encrypt without the private key: skip this private chat so media fields aren't sent in plaintext
                        if (isPrivate && isMedia && secretKey.isBlank()) return@forEach
                        val extra = if (isPrivate && isMedia) {
                            encryptForPrivateForward(
                                forwardMessage.msgExtra, secretKey, room.id.orEmpty()
                            )
                        } else {
                            forwardMessage.msgExtra
                        }
                        if (!forwardNote.isNullOrEmpty()) {
                            sendMessage(room.id, room.type, forwardNote, MessageType.TEXT)
                        }
                        sendMessage(
                            room.id,
                            room.type,
                            forwardMessage.content,
                            forwardMessage.msgType,
                            extra
                        )
                    }
                }
                messageForwardState.emit(UiState.Success(true))
                return@launch
            }
            if (!shareText.isNullOrEmpty()) {//Text share
                rooms?.forEach { room ->
                    if (!forwardNote.isNullOrEmpty()) {
                        sendMessage(room.id, room.type, forwardNote, MessageType.TEXT)
                    }
                    sendMessage(room.id, room.type, shareText, MessageType.TEXT)
                }
                messageForwardState.emit(UiState.Success(true))
                return@launch
            }
            if (!shareUris.isNullOrEmpty()) {//File share
                var isUploaded = true
                val shareFilesService = ContactShareFilesService::class.service()
                shareUris.forEach { uri ->
                    val file = shareFilesService?.getShareUris()?.get(uri)
                    if (file == null) {
                        isUploaded = false
                        return@forEach
                    }
                }
                if (isUploaded) {
                    rooms?.forEach { room ->
                        if (!forwardNote.isNullOrEmpty()) {
                            sendMessage(room.id, room.type, forwardNote, MessageType.TEXT)
                        }
                        shareUris.forEach { uri ->
                            val file = shareFilesService?.getShareUris()?.get(uri)
                            if (file != null) {
                                var messageExtra: Pair<MessageType, MessageExtra>? = null
                                messageExtra =
                                    if (room.type == ConversationRoomType.PRIVATE.value) {
                                        getMessageExtra(uri, room.id)
                                    } else {
                                        getMessageExtra(uri, null)
                                    }
                                if (messageExtra != null) {
                                    val isPrivate =
                                        room.type == ConversationRoomType.PRIVATE.value
                                    val secretKey =
                                        UserManager.getCurrentUserProfile()?.secretKey.orEmpty()
                                    val peerId = room.id.orEmpty()
                                    if (!file.cover.isNullOrEmpty()) {
                                        messageExtra.second.cover =
                                            if (isPrivate) {
                                                Nip04.encrypt(file.cover ?: "", secretKey, peerId)
                                            } else {
                                                file.cover
                                            }
                                    }
                                    file.fileKey?.takeIf { it.isNotEmpty() }?.let { fk ->
                                        messageExtra.second.fileKey =
                                            if (isPrivate) Nip04.encrypt(fk, secretKey, peerId) else fk
                                    }
                                    file.thumbnailPath?.takeIf { it.isNotEmpty() }?.let { tp ->
                                        messageExtra.second.thumbnail =
                                            if (isPrivate) Nip04.encrypt(tp, secretKey, peerId) else tp
                                    }
                                    sendMessage(
                                        room.id,
                                        room.type,
                                        file.filePath ?: "",
                                        messageExtra.first,
                                        messageExtra.second
                                    )
                                }
                            }
                        }
                    }
                }
                messageForwardState.emit(UiState.Success(isUploaded))
                return@launch
            }
            messageForwardState.emit(UiState.Success(true))
        }
    }

    private fun getMessageExtra(
        uri: Uri? = null,
        receivePubkey: String? = null,
    ): Pair<MessageType, MessageExtra>? {
        if (uri != null) {
            val msgType = if (FileUtils.isImage(uri)) MessageType.IMAGE
            else if (FileUtils.isVideo(uri)) MessageType.VIDEO
            else MessageType.FILE
            val duration = when (msgType) {
                MessageType.VIDEO -> {
                    MediaUtil.getMediaDuration(uri)
                }

                else -> {
                    null
                }
            }
            val dimPair = when (msgType) {
                MessageType.IMAGE -> {
                    MediaUtil.getImageDimensions(uri)
                }

                MessageType.VIDEO -> {
                    MediaUtil.getVideoDimensions(uri)
                }

                else -> {
                    null
                }
            }
            var dim: String? = null
            dimPair?.let { d ->
                dim = "${d.first}x${d.second}"
            }
            val extra = MessageExtra(dim = dim, duration = duration)
            extra.fileSize = FileUtils.getFileSize(uri)
            FileUtils.getFileName(uri)?.let { name ->
                extra.fileName = if (receivePubkey.isNullOrEmpty()) {
                    name
                } else {
                    UserManager.getCurrentUserProfile()?.secretKey?.let { pri ->
                        Nip04.encrypt(name, pri, receivePubkey)
                    }
                }
            }
            return Pair(msgType, extra)
        }
        return null
    }

    private fun sendMessage(
        roomId: String?,
        roomType: Int,
        content: String,
        msgType: MessageType,
        msgExtra: MessageExtra? = null,
    ) {
        roomId ?: return
        when (roomType) {
            ConversationRoomType.PRIVATE.value -> {
                val ship = ContactRelationshipRepo.instance.queryRelationshipOnlySync(
                    roomId, UserManager.getCurrentUserProfile()?.pubkey
                )
                ConversationUtils.sendMessageByPrivate(
                    roomId, content, msgType, msgExtra, null, null, ship
                )
            }

            ConversationRoomType.PRIVATE_GROUP.value -> {
                GroupKeyRepo.instance.queryLastGroupNormalKeySync(roomId)?.pubkey?.let { pk ->
                    ConversationUtils.sendMessageByGroup(
                        roomId, pk, content, msgType, msgExtra, null, null, null
                    )
                }
            }

            ConversationRoomType.CHANNEL.value -> {
                ConversationUtils.sendMessageByChannel(roomId, content, msgType, msgExtra)
            }
        }
    }

    /**
     * Forwarding media to a private chat: the source comes from the local DB, where fileName / fileKey / thumbnail / cover of private chat messages were already decrypted to plaintext,
     * so they must be NIP-04 encrypted again per the private chat send convention before sending to a private chat.
     *
     * Returns a deep copy and doesn't modify the original object in ForwardMessageCache (the same forward is also sent as-is to groups and channels).
     */
    private fun encryptForPrivateForward(
        extra: MessageExtra?,
        secretKey: String,
        peerPubkey: String,
    ): MessageExtra? {
        val copy = extra?.toJson()?.fromJson<MessageExtra>() ?: return null
        fun enc(value: String?) =
            value?.takeIf { it.isNotEmpty() }?.let { Nip04.encrypt(it, secretKey, peerPubkey) }
        copy.fileName = enc(copy.fileName)
        copy.fileKey = enc(copy.fileKey)
        copy.thumbnail = enc(copy.thumbnail)
        copy.cover = enc(copy.cover)
        copy.localUri = null
        return copy
    }

    private companion object {
        /** Message types whose extra media fields must be encrypted when sent to a private chat */
        val PRIVATE_ENCRYPTED_MEDIA = setOf(
            MessageType.IMAGE, MessageType.VIDEO, MessageType.FILE, MessageType.VOICE
        )
    }
}
