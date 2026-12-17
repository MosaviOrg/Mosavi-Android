package io.mosavi.android.home.conversation

import android.os.Bundle
import android.view.View
import androidx.core.net.toUri
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.fragment.BaseDialogFragment
import io.mosavi.android.base.manager.RepairManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.FileProxyUtils
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.base.util.MediaUtil
import io.mosavi.android.base.util.MessageUtil
import io.mosavi.android.home.databinding.FragmentMessageResendDialogBinding
import io.mosavi.android.home.util.ConversationUtils
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.model.res.FileUploadRes
import io.mosavi.android.sdk.model.schema.Conversation
import io.mosavi.android.sdk.nostr.data.nip.Nip04
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.MessageExtra
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.GroupKeyRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.sdk.util.toJson
import com.hjq.toast.Toaster
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MessageResendDialogFragment : BaseDialogFragment<FragmentMessageResendDialogBinding>() {

    private var conversation: Conversation? = null
    private var groupId: String? = null
    private var channelId: String? = null

    companion object {
        const val TAG = "MessageResendDialogFragment"
        fun newInstance(): MessageResendDialogFragment {
            return MessageResendDialogFragment()
        }
    }

    override fun obtainViewBinding(): FragmentMessageResendDialogBinding {
        return FragmentMessageResendDialogBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        dialog?.setCanceledOnTouchOutside(false)
        binding.messageResendCancel.setOnClickListener { dismiss() }
        binding.messageResendConfirm.setOnClickListener {
            if (channelId != null) {
                MessageUtil.checkChannelAnonymous(activity, channelId) {
                    checkThenSend()
                }
            } else {
                checkThenSend()
            }
        }
    }

    /** First check with the relay whether it was actually sent; if so, don't resend */
    private fun checkThenSend() {
        val id = conversation?.id ?: return close()
        showLoadingDialog(false)
        lifecycleScope.launch {
            val sent = withContext(Dispatchers.IO) { RepairManager.isMessageSent(id) }
            dismissLoadingDialog()
            if (sent) close() else send()
        }
    }

    private fun send() {
        val currentUser = UserManager.getCurrentUserProfile()
        if (currentUser == null) {
            Toaster.show(io.mosavi.android.base.R.string.toast_network_error)
            close()
            return
        }
        val type = MessageType.valueOf(conversation?.type)
        if (type == MessageType.FILE || type == MessageType.IMAGE || type == MessageType.VIDEO || type == MessageType.VOICE) {
            val content = conversation?.plaintext
            // Only local files (content:// or /storage, etc.) need re-uploading; full http URLs and /api chunk relative paths are already uploaded, so resend directly.
            if (content != null && FileProxyUtils.isLocalFilePath(content)) {
                val fileName: String
                val uri = if (content.startsWith("content://")) {
                    val i = content.toUri()
                    fileName = FileUtils.getFileName(i) ?: ""
                    i
                } else {
                    fileName = File(content).name
                    FileUtils.fileToContentUri(File(content))
                }
                val originalExtra =
                    ConversationUtils.getMessageExtra(conversation?.extra, conversation?.type)
                showLoadingDialog(false)
                lifecycleScope.launch {
                    runCatching {
                        // Reuse the original thumbnail if readable locally; if unreadable/never existed, regenerate from the source file by uri; if that still fails use null (resend without a thumbnail, same as the first send).
                        // Generation is CPU/IO heavy (video frame extraction), so run it on the IO thread to avoid main-thread jank/ANR.
                        val thumbnailFile = withContext(Dispatchers.IO) {
                            originalExtra?.thumbnail?.takeIf { FileUtils.canRead(it) }?.let(::File)
                                ?: uri?.let { u ->
                                    when (type) {
                                        MessageType.IMAGE -> MediaUtil.createImageThumbnail(u)
                                        MessageType.VIDEO -> MediaUtil.createVideoThumbnail(u)
                                        else -> null
                                    }
                                }
                        }
                        ConversationUtils.uploadFile(activity, fileName, uri, thumbnailFile, {
                            L.e("Message resend upload failed code=${it.code} msg=${it.message}")
                            Toaster.show(io.mosavi.android.base.R.string.toast_network_error)
                            dismissLoadingDialog()
                            close()
                        }, {
                            try {
                                val extra = buildResendExtraAfterUpload(
                                    uploadRes = it,
                                    sourceFileName = fileName,
                                    currentUser = currentUser,
                                )
                                FileCacheManager.writeFileMap(it.filePath ?: "", content)
                                conversation?.plaintext = it.filePath
                                resend(extra, currentUser)
                                dismissLoadingDialog()
                                close()
                            } catch (e: IllegalStateException) {
                                L.e(e, "Message resend rebuild encrypted extra failed")
                                Toaster.show(io.mosavi.android.base.R.string.toast_network_error)
                                dismissLoadingDialog()
                                close()
                            }
                        }, tempId = conversation?.id)
                    }.onFailure {
                        // Fallback for unexpected exceptions while preparing thumbnails/starting the upload, ensuring loading is always dismissed and the dialog closes
                        L.e(it, "Message resend prepare failed")
                        dismissLoadingDialog()
                        close()
                    }
                }
            } else {
                resend(
                    ConversationUtils.getMessageExtra(
                        conversation?.extra,
                        conversation?.type
                    ),
                    currentUser
                )
                close()
            }
        } else {
            resend(currentUser = currentUser)
            close()
        }
    }

    private fun close() {
        try {
            dismissAllowingStateLoss()
        } catch (e: Exception) {
            L.e(e)
        }
    }

    private fun resend(overrideExtra: MessageExtra? = null, currentUser: User) {
        conversation?.let { c ->
            val extra = overrideExtra ?: ConversationUtils.getMessageExtra(c.extra, c.type)
            if (channelId?.isNotEmpty() == true) {
                ConversationRepo.instance.delete(c.id)
                MessageType.valueOf(c.type)?.let {
                    ConversationUtils.sendMessageByChannel(
                        c.chatId ?: "",
                        c.plaintext ?: "",
                        it,
                        extra,
                        c.parentId,
                        null,
                        extra?.mentions
                    )
                }
            } else if (groupId?.isNotEmpty() == true) {
                ConversationRepo.instance.delete(c.id)
                val genKey = GroupKeyRepo.instance.queryLastGroupNormalKeySync(groupId)?.pubkey
                MessageType.valueOf(c.type)?.let {
                    val event = ConversationUtils.sendMessageByGroup(
                        groupId ?: "",
                        genKey ?: "",
                        c.plaintext ?: "",
                        it,
                        extra,
                        c.parentId,
                        null,
                        extra?.mentions
                    )
                    persistTtlOnly(event)
                }
            } else {
                val relationship = ContactRelationshipRepo.instance.queryRelationshipOnlySync(
                    conversation?.chatId, currentUser.pubkey
                )
                ConversationUtils.deleteLocal(relationship, c.id)
                MessageType.valueOf(c.type)?.let { type ->
                    val privateExtra = if (type == MessageType.IMAGE || type == MessageType.VIDEO || type == MessageType.FILE || type == MessageType.VOICE) {
                        val targetChatId = c.chatId.orEmpty()
                        val rebuilt = (extra?.toJson()?.fromJson<MessageExtra>()) ?: MessageExtra()
                        rebuilt.fileName = rebuilt.fileName?.let {
                            encryptForPrivateResend(it, currentUser.secretKey, targetChatId)
                        }
                        rebuilt.fileKey = rebuilt.fileKey?.let {
                            encryptForPrivateResend(it, currentUser.secretKey, targetChatId)
                        }
                        rebuilt.thumbnail = rebuilt.thumbnail?.let {
                            encryptForPrivateResend(it, currentUser.secretKey, targetChatId)
                        }
                        rebuilt.localUri = null
                        rebuilt
                    } else {
                        extra
                    }
                    val event = ConversationUtils.sendMessageByPrivate(
                        c.chatId ?: "", c.plaintext ?: "", type, privateExtra, c.parentId, null, relationship
                    )
                    persistTtlOnly(event)
                }
            }
        }
    }

    private fun buildResendExtraAfterUpload(
        uploadRes: FileUploadRes,
        sourceFileName: String,
        currentUser: User,
    ): MessageExtra {
        val originalExtra =
            ConversationUtils.getMessageExtra(conversation?.extra, conversation?.type)
        val extra = (originalExtra?.toJson()?.fromJson<MessageExtra>()) ?: MessageExtra()
        val isGroupOrChannelMessage = !groupId.isNullOrEmpty() || !channelId.isNullOrEmpty()
        val targetChatId = conversation?.chatId.orEmpty()

        val uploadedCover = uploadRes.cover
        val uploadedThumbnailPath = uploadRes.thumbnailPath
        val originalCover = originalExtra?.cover
        val originalThumbnail = originalExtra?.thumbnail

        if (!uploadedCover.isNullOrBlank() && !originalCover.isNullOrBlank()) {
            FileCacheManager.writeFileMap(uploadedCover, originalCover)
        }
        if (!uploadedThumbnailPath.isNullOrBlank() && !originalThumbnail.isNullOrBlank()) {
            FileCacheManager.writeFileMap(uploadedThumbnailPath, originalThumbnail)
        }

        extra.fileName = if (isGroupOrChannelMessage) {
            sourceFileName
        } else {
            encryptForPrivateResend(sourceFileName, currentUser.secretKey, targetChatId)
        }

        uploadRes.fileKey?.let { fileKey ->
            extra.fileKey = if (isGroupOrChannelMessage) {
                fileKey
            } else {
                encryptForPrivateResend(fileKey, currentUser.secretKey, targetChatId)
            }
        }

        uploadRes.thumbnailPath?.let { thumbnailPath ->
            extra.thumbnail = if (isGroupOrChannelMessage) {
                thumbnailPath
            } else {
                encryptForPrivateResend(thumbnailPath, currentUser.secretKey, targetChatId)
            }
        } ?: run {
            // No thumbnail uploaded this time (original unreadable and regeneration failed) -> clear it, so a stale thumbnail path copied from the original extra isn't sent
            extra.thumbnail = null
        }

        extra.localUri = null
        return extra
    }

    /**
     * Only merges the ttl from the broadcast event into the extra already stored in the DB, to avoid having the in-memory "encrypted" sentExtra
     * overwrite the plaintext fields (thumbnail / fileKey / fileName) that saveDirectMessage already decrypted and stored.
     */
    private fun persistTtlOnly(event: Event?) {
        val eventId = event?.id ?: return
        val tagTtl = event.getTagTtl()?.toLongOrNull() ?: return
        if (tagTtl <= 0) return
        val current = ConversationRepo.instance.querySync(eventId)
            ?.extra
            ?.fromJson<MessageExtra>() ?: return
        current.ttl = tagTtl
        ConversationRepo.instance.updateExtra(eventId, current.toJson())
    }

    private fun encryptForPrivateResend(
        value: String,
        secretKey: String,
        targetChatId: String,
    ): String {
        if (secretKey.isBlank() || targetChatId.isBlank()) {
            throw IllegalStateException("Unable to resend encrypted media without current user key context")
        }
        return Nip04.encrypt(value, secretKey, targetChatId)
    }

    fun show(
        manager: FragmentManager,
        tag: String,
        groupId: String?,
        channelId: String?,
        conversation: Conversation
    ) {
        this.conversation = conversation
        this.groupId = groupId
        this.channelId = channelId
        super.show(manager, tag)
    }
}
