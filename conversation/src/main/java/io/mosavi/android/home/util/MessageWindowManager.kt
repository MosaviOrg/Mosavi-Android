package io.mosavi.android.home.util


import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.R
import io.mosavi.android.base.manager.ChannelManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.AudioPlayer
import io.mosavi.android.base.util.ChannelHelper
import io.mosavi.android.base.util.ClipboardUtils
import io.mosavi.android.base.util.dismissLoadingDialog
import io.mosavi.android.base.util.showLoadingDialog
import io.mosavi.android.home.adapter.ConversationAdapter
import io.mosavi.android.home.conversation.ConversationFragment
import io.mosavi.android.home.conversation.MessageDeleteDialogFragment
import io.mosavi.android.home.model.ChatStartConversationMessage
import io.mosavi.android.home.model.IConversationMessage
import io.mosavi.android.home.model.IncompatibleConversationMessage
import io.mosavi.android.home.spi.MessageForwardServiceImpl
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.dto.ConversationItemDto
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.MessageSendState
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.service_interface.conversation.ForwardMessageParam
import io.mosavi.android.toolkit.keyboard.getSoftInputHeight
import io.mosavi.android.toolkit.text.TextPopWindow
import io.mosavi.android.toolkit.text.selection.TextSelectionController
import io.mosavi.android.base.util.dp2px
import com.hjq.toast.ToastParams
import com.hjq.toast.Toaster
import com.hjq.toast.style.CustomToastStyle

object MessageWindowManager {

    private var selectHelper: TextSelectionController? = null

    fun pop(
        adapter: ConversationAdapter,
        iMessage: IConversationMessage,
        position: Int,
        view: View,
    ) {
        if (iMessage is IncompatibleConversationMessage) {
            return
        }
        // Your own greeting message in a private chat can't have long-press actions
        if (iMessage is ChatStartConversationMessage) {
            if (iMessage.isSelf) {
                return
            }
        }
        val data = iMessage.conversation
        val fragment = adapter.fragment
        val activity = adapter.activity
        val earPlay = Triple(
            io.mosavi.android.resource.R.drawable.ic_tool_pop_ear,
            R.string.chat_message_menu_speaker_off,
            object : TextPopWindow.OnSeparateItemClickListener {
                override fun onClick(titleResId: Int) {
                    UserManager.getCurrentUserProfile()?.let {
                        it.audioPlayable = false
                        adapter.cancelPlayVoice(position)
                        UserManager.saveCurrentUser(it)
                        showVoiceToast(false)
                    }
                }
            })
        val speakerPlay = Triple(
            io.mosavi.android.resource.R.drawable.ic_tool_pop_speaker,
            R.string.chat_message_menu_speaker_on,
            object : TextPopWindow.OnSeparateItemClickListener {
                override fun onClick(titleResId: Int) {
                    UserManager.getCurrentUserProfile()?.let {
                        it.audioPlayable = true
                        adapter.cancelPlayVoice(position)
                        UserManager.saveCurrentUser(it)
                        showVoiceToast(true)
                    }
                }
            })
        val recall = Triple(
            io.mosavi.android.resource.R.drawable.ic_tool_pop_recall,
            R.string.chat_message_menu_recall,
            object : TextPopWindow.OnSeparateItemClickListener {
                override fun onClick(titleResId: Int) {
                    val cur = MossSDK.getTimestamp()
                    if ((cur - (data.createdAt ?: cur)) < 120) {
                        data.id?.let { id ->
                            val deleteFragment =
                                MessageDeleteDialogFragment.newInstance(R.string.chat_single_content_recall_popup_desc)
                            deleteFragment.show(
                                activity.supportFragmentManager, MessageDeleteDialogFragment.TAG
                            )
                            activity.supportFragmentManager.setFragmentResultListener(
                                MessageDeleteDialogFragment.REQUEST_KEY, activity
                            ) { requestKey, result ->
                                if (MessageDeleteDialogFragment.REQUEST_KEY == requestKey) {
                                    val isConfirm =
                                        result.getBoolean(MessageDeleteDialogFragment.ARGS_IS_CONFIRM)
                                    if (isConfirm) {
                                        if (data.state == MessageSendState.PENDING.value) {
                                            // Recall while uploading: stop the file upload first to avoid pointless data usage;
                                            // when there is no in-flight upload cancelByTempId returns false and does nothing.
                                            ConversationUploadTracker.cancelByTempId(id)
                                            ConversationRepo.instance.updateRecall(id) { c ->
                                                c.id?.let { i ->
                                                    fragment?.recall(i)
                                                }
                                            }
                                        } else {
                                            fragment?.recall(id)
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Toaster.show(R.string.chat_single_content_recall_timeout_inform)
                    }
                }
            })
        val delete = Triple(
            io.mosavi.android.resource.R.drawable.ic_tool_pop_delete,
            R.string.chat_message_menu_delete,
            object : TextPopWindow.OnSeparateItemClickListener {
                override fun onClick(titleResId: Int) {
                    val deleteFragment =
                        MessageDeleteDialogFragment.newInstance(R.string.chat_single_content_delete_popup_desc)
                    deleteFragment.show(
                        activity.supportFragmentManager, MessageDeleteDialogFragment.TAG
                    )
                    activity.supportFragmentManager.setFragmentResultListener(
                        MessageDeleteDialogFragment.REQUEST_KEY, activity
                    ) { requestKey, result ->
                        if (MessageDeleteDialogFragment.REQUEST_KEY == requestKey) {
                            val isConfirm =
                                result.getBoolean(MessageDeleteDialogFragment.ARGS_IS_CONFIRM)
                            if (isConfirm) {
                                ConversationRepo.instance.deleteBySoft(data.id)
                            }
                        }
                    }
                }
            })
        if ((data.type == MessageType.TEXT.value || data.type == MessageType.TEXT_TEAM.value || data.type == MessageType.START_CHAT_HINT.value || data.type == MessageType.GREETING.value) && view is TextView) {
            var selectedText = view.text.toString()
            val selectAll = Triple(
                io.mosavi.android.resource.R.drawable.ic_tool_pop_select_all,
                R.string.chat_message_menu_select_all,
                object : TextPopWindow.OnSeparateItemClickListener {
                    override fun onClick(titleResId: Int) {
                        selectHelper?.selectAll()
                    }
                })
            val items = mutableListOf<Triple<Int, Int, TextPopWindow.OnSeparateItemClickListener>>()
            if (data.type != MessageType.TEXT_TEAM.value) {
                var type = data.type
                if (type == null || type == MessageType.START_CHAT_HINT.value || type == MessageType.GREETING.value) {
                    type = MessageType.TEXT.value
                }
                addForward(fragment, items, data, type)
                addQuote(fragment, items, data)
            }
            items.add(
                Triple(
                    io.mosavi.android.resource.R.drawable.ic_tool_pop_copy,
                    R.string.chat_message_menu_copy,
                    object : TextPopWindow.OnSeparateItemClickListener {
                        override fun onClick(titleResId: Int) {
                            copy(activity, selectedText)
                        }
                    })
            )
            val item = getRecallOrDelete(data, recall, delete)
            item?.let {
                items.add(it)
            }
            val trailingItems = addBlock(fragment, iMessage)
            val pop = TextPopWindow(activity, view, items)
            if (activity.getSoftInputHeight() == 0) {
                selectHelper?.release()
                selectHelper = TextSelectionController(
                    textView = view,
                    menu = pop,
                    highlightColor = ContextCompat.getColor(
                        activity, io.mosavi.android.resource.R.color.brand_8
                    ),
                    handleColor = ContextCompat.getColor(
                        activity, io.mosavi.android.resource.R.color.brand_3
                    ),
                    handleSize = 20.dp2px(),
                ) { content ->
                    selectedText = content.toString()
                    val selectItems =
                        if (item != null) mutableListOf(item) else mutableListOf()
                    if (data.type != MessageType.TEXT_TEAM.value) {
                        addQuote(fragment, items, data)
                    }
                    val actions =
                        mutableListOf<Triple<Int, Int, TextPopWindow.OnSeparateItemClickListener>>()
                    if (selectedText != view.text.toString()) {
                        actions.add(selectAll)
                        actions.addAll(trailingItems)
                        pop.updates(actions, selectItems)
                    } else {
                        actions.addAll(selectItems)
                        actions.addAll(trailingItems)
                        pop.updates(actions, listOf(selectAll))
                    }
                }.also { it.selectAll() }
            } else {
                items.addAll(trailingItems)
                pop.show()
            }
        } else if (data.type == MessageType.IMAGE.value || data.type == MessageType.FILE.value) {
            val items = mutableListOf<Triple<Int, Int, TextPopWindow.OnSeparateItemClickListener>>()
            addForward(fragment, items, data, data.type)
            addQuote(fragment, items, data)
            getRecallOrDelete(data, recall, delete)?.let {
                items.add(it)
            }
            items.addAll(addBlock(fragment, iMessage))
            val pop = TextPopWindow(activity, view, items)
            pop.show()
        } else if (data.type == MessageType.CONTACT_CARD.value || data.type == MessageType.GROUP_CARD.value) {
            val items = mutableListOf<Triple<Int, Int, TextPopWindow.OnSeparateItemClickListener>>()
            addForward(fragment, items, data, data.type)
            items.add(
                Triple(
                    io.mosavi.android.resource.R.drawable.ic_tool_pop_copy,
                    R.string.chat_message_menu_copy,
                    object : TextPopWindow.OnSeparateItemClickListener {
                        override fun onClick(titleResId: Int) {
                            copy(activity, data.plaintext)
                        }
                    })
            )
            addQuote(fragment, items, data)
            getRecallOrDelete(data, recall, delete)?.let { i ->
                items.add(i)
            }
            items.addAll(addBlock(fragment, iMessage))
            val pop = TextPopWindow(activity, view, items)
            pop.show()
        } else if (data.type == MessageType.VIDEO.value) {
            val items = mutableListOf<Triple<Int, Int, TextPopWindow.OnSeparateItemClickListener>>()
            addForward(fragment, items, data, data.type)
            val silent = Triple(
                io.mosavi.android.resource.R.drawable.ic_tool_pop_mute,
                R.string.chat_message_menu_silent_play,
                object : TextPopWindow.OnSeparateItemClickListener {
                    override fun onClick(titleResId: Int) {
                        adapter.openMediaPreview(position, true)
                    }
                })
            items.add(silent)
            addQuote(fragment, items, data)
            getRecallOrDelete(data, recall, delete)?.let { i ->
                items.add(i)
            }
            items.addAll(addBlock(fragment, iMessage))
            val pop = TextPopWindow(activity, view, items)
            pop.show()
        } else if (data.type == MessageType.VOICE.value) {
            val items = mutableListOf<Triple<Int, Int, TextPopWindow.OnSeparateItemClickListener>>()
            val isSpeaker = UserManager.getCurrentUserProfile()?.audioPlayable ?: true
            val item = if (isSpeaker) earPlay else speakerPlay
            items.add(item)
            addQuote(fragment, items, data)
            getRecallOrDelete(data, recall, delete)?.let { i ->
                items.add(i)
            }
            items.addAll(addBlock(fragment, iMessage))
            val pop = TextPopWindow(activity, view, items)
            pop.show()
        } else if (data.type == MessageType.CALL.value) {
            val items = mutableListOf<Triple<Int, Int, TextPopWindow.OnSeparateItemClickListener>>()
            addQuote(fragment, items, data)
            getRecallOrDelete(data, recall, delete)?.let { i ->
                items.add(i)
            }
            val pop = TextPopWindow(activity, view, items)
            pop.show()
        }
    }

    private fun showVoiceToast(isSpeaker: Boolean) {
        AudioPlayer.pauseAudio()
        val params = ToastParams()
        if (isSpeaker) {
            params.text = getStr(R.string.audio_message_speaker_on_toast)
            params.style =
                CustomToastStyle(io.mosavi.android.home.R.layout.layout_toast_voice_speaker)
        } else {
            params.text = getStr(R.string.audio_message_speaker_off_toast)
            params.style =
                CustomToastStyle(io.mosavi.android.home.R.layout.layout_toast_voice_ear)
        }
        Toaster.show(
            params
        )
    }

    private fun copy(activity: AppCompatActivity, selectedText: String?) {
        ClipboardUtils.write(selectedText)
    }

    private fun getRecallOrDelete(
        data: ConversationItemDto,
        recall: Triple<Int, Int, TextPopWindow.OnSeparateItemClickListener>,
        delete: Triple<Int, Int, TextPopWindow.OnSeparateItemClickListener>,
    ): Triple<Int, Int, TextPopWindow.OnSeparateItemClickListener>? {
        val cur = MossSDK.getTimestamp()
        return if ((cur - (data.createdAt
                ?: cur)) < 120 && data.pubkey == UserManager.getCurrentUserProfile()?.pubkey
        ) {
            if (data.type == MessageType.CALL.value) {
                delete
            } else {
                val mpk = UserManager.getCurrentUserProfile()?.pubkey ?: return null
                val isMember = when (data.chatType) {
                    ConversationRoomType.CHANNEL.value ->
                        ChannelMemberRepo.instance.query(data.chatId ?: "", mpk) != null

                    ConversationRoomType.PRIVATE_GROUP.value ->
                        GroupMemberRepo.instance.queryMember(data.chatId, mpk) != null

                    else -> true
                }
                if (!isMember) return null
                recall
            }
        } else {
            delete
        }
    }

    private fun addQuote(
        fragment: ConversationFragment?,
        list: MutableList<Triple<Int, Int, TextPopWindow.OnSeparateItemClickListener>>,
        data: ConversationItemDto,
    ) {
        if (fragment?.hasLeft() == true || fragment?.isChannelMuted == true) {
            return
        }
        val quote = Triple(
            io.mosavi.android.resource.R.drawable.ic_tool_pop_quote,
            R.string.chat_message_menu_quote,
            object : TextPopWindow.OnSeparateItemClickListener {
                override fun onClick(titleResId: Int) {
                    fragment?.showQuote(data.id, data)
                }
            })
        if (data.state == MessageSendState.SUCCESS.value) {
            val has = list.find { it.second == R.string.chat_message_menu_quote }
            if (has == null) {
                list.add(quote)
            }
        }
    }

    private fun addForward(
        fragment: ConversationFragment?,
        list: MutableList<Triple<Int, Int, TextPopWindow.OnSeparateItemClickListener>>,
        data: ConversationItemDto,
        type: Int?
    ) {
        fragment?.let {
            val forward = Triple(
                io.mosavi.android.resource.R.drawable.ic_tool_pop_forward,
                R.string.chat_message_menu_forward,
                object : TextPopWindow.OnSeparateItemClickListener {
                    override fun onClick(titleResId: Int) {
                        MessageForwardServiceImpl().forward(
                            fragment.requireActivity(), ForwardMessageParam(
                                plaintext = data.plaintext ?: "",
                                type = type ?: MessageType.TEXT.value,
                                extraJson = data.extra,
                                burnAt = data.burnAt,
                            )
                        )
                    }
                })
            if (data.state == MessageSendState.SUCCESS.value) {
                val has = list.find { it.second == R.string.chat_message_menu_forward }
                if (has == null) {
                    list.add(forward)
                }
            }
        }
    }

    private fun addBlock(
        fragment: ConversationFragment?,
        message: IConversationMessage,
    ): MutableList<Triple<Int, Int, TextPopWindow.OnSeparateItemClickListener>> {
        if (message.isSelf) {
            return mutableListOf()
        }
        if (fragment?.hasChannelBlockUserPermission(message.conversation.pubkey) != true) {
            return mutableListOf()
        }
        val block = Triple(
            io.mosavi.android.resource.R.drawable.ic_tool_pop_block,
            io.mosavi.android.home.R.string.channel_profile_manage_ban_menu,
            object : TextPopWindow.OnSeparateItemClickListener {
                override fun onClick(titleResId: Int) {
                    val act = fragment.activity ?: return
                    fragment.childFragmentManager.setFragmentResultListener(
                        AlertDialogFragment.REQUEST_KEY, act
                    ) { requestKey, result ->
                        if (AlertDialogFragment.REQUEST_KEY == requestKey) {
                            val isConfirm =
                                result.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)
                            if (isConfirm) {
                                val chatId = message.conversation.chatId
                                val pk = message.conversation.pubkey
                                if (chatId != null && pk != null) {
                                    act.showLoadingDialog()
                                    ChannelManager.blockChannelMember(
                                        act.lifecycleScope,
                                        chatId,
                                        listOf(pk),
                                        {
                                            Toaster.show(it.message)
                                            act.dismissLoadingDialog()
                                        },
                                        {
                                            act.dismissLoadingDialog()
                                        })
                                }
                            }
                        }
                    }
                    ChannelHelper.showBlockMemberDialog(fragment.childFragmentManager)
                }
            })
        if (fragment.isChannel()) {
            return mutableListOf(block)
        }
        return mutableListOf()
    }

    fun setTouchEvent(event: MotionEvent) {
        selectHelper?.onWindowTouch(event)
    }

    fun release() {
        selectHelper?.release()
        selectHelper = null
    }
}