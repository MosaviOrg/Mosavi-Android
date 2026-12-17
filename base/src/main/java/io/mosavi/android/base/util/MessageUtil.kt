package io.mosavi.android.base.util

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.R
import io.mosavi.android.base.manager.ChannelManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.nostr.model.MessageExtra
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.nostr.model.PushMessageType
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.util.fromJson
import com.hjq.toast.Toaster
import java.text.BreakIterator
import java.util.Locale

object MessageUtil {

    fun toAbridgeMsg(
        msgType: Int,
        content: String,
        extra: String?
    ): String {
        when (MessageType.valueOf(msgType)) {
            MessageType.TEXT -> {
                return content
            }

            MessageType.IMAGE -> {
                return "[${getStr(R.string.message_tag_photo)}]"
            }

            MessageType.VIDEO -> {
                return "[${getStr(R.string.message_tag_video)}]"
            }

            MessageType.CONTACT_CARD -> {
                return "[${getStr(R.string.message_tag_contact)}]"
            }

            MessageType.RECALL -> {
                return getStr(R.string.message_recall_inform_other)
            }

            MessageType.VOICE -> {
                var d = ""
                extra?.fromJson<MessageExtra>()?.let {
                    d = ((it.duration ?: 0) / 1000).toString()
                }
                return "[${getStr(R.string.message_tag_audio)}] $d\""
            }

            MessageType.FILE -> {
                return "[${getStr(R.string.message_tag_file)}]"
            }

            MessageType.GROUP_CARD -> {
                return "[${getStr(R.string.message_tag_group_card)}]"
            }

            MessageType.CALL -> {
                return "[${getStr(R.string.message_tag_missed_call)}]"
            }

            MessageType.CHANNEL_CARD -> {
                return "[${getStr(R.string.message_tag_channel_card)}]"
            }

            null -> {
                // Push-only types (e.g. friend requests) carry their own text; other unknown message types need a newer client
                return if (PushMessageType.entries.any { it.value == msgType }) {
                    content
                } else {
                    getStr(io.mosavi.android.sdk.R.string.chat_upgrade_required_to_view_message_placeholder)
                }
            }

            else -> {
                return content
            }
        }
    }

    fun subString(text: String, end: Int): String {
        if (text.length < end) {
            return text
        }
        val safeEnd = text.offsetByCodePoints(0, text.codePointCount(0, end))
        return text.substring(0, safeEnd)
    }

    fun subGrapheme(text: String, end: Int): String {
        if (end <= 0 || text.isEmpty()) return ""

        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(text)
        var count = 0

        while (true) {
            val next = iterator.next()
            if (next == BreakIterator.DONE || next > text.length) {
                // Reached the end or got an abnormal index
                return text
            }
            count++
            if (count == end) {
                // Return the truncated result normally
                return text.take(next)
            }
        }
    }

    fun trimIncompleteEmojiAtEnd(text: String): String {
        if (text.isEmpty()) return text
        // Get the total number of codePoints in the string
        val codePointCount = text.codePointCount(0, text.length)
        // Check backward starting from the last codePoint
        for (i in codePointCount downTo codePointCount - 3) {
            val safeEnd = text.offsetByCodePoints(0, i)
            val sub = text.take(safeEnd)
            // If the substring is valid (doesn't end with a high surrogate)
            if (!Character.isHighSurrogate(sub.last())) {
                return sub
            }
        }
        return text // All truncations are invalid; return the original text
    }

    fun calStringCodePointCount(content: String?): Int {
        return content.toString().codePointCount(0, content?.length ?: 0)
    }

    /**
     * Checks whether you're a hidden member of the channel
     * @param okAction  boolean whether it was tapped. true means not hidden after tapping OK, false means not hidden by default
     */
    fun checkChannelAnonymous(
        activity: FragmentActivity?,
        channelId: String?,
        okAction: (Boolean) -> Unit
    ) {
        activity ?: return
        val mpk = UserManager.getCurrentUserProfile()?.pubkey ?: return
        channelId ?: return
        val isHidden = ChannelMemberRepo.instance.query(channelId, mpk)?.isHidden ?: false
        if (isHidden) {
            activity.supportFragmentManager.setFragmentResultListener(
                AlertDialogFragment.REQUEST_KEY, activity
            ) { _, bundle ->
                if (bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)) {
                    activity.showLoadingDialog()
                    ChannelManager.disableMyHidden(activity.lifecycleScope, channelId, {
                        activity.dismissLoadingDialog()
                        Toaster.show(it.message)
                    }, {
                        activity.dismissLoadingDialog()
                        okAction.invoke(true)
                    })
                }
            }
            AlertDialogFragment.newInstance(
                0,
                R.string.channel_invisible_send_message_will_exit_mode_popup_content,
                R.string.universal_cancel_button,
                R.string.universal_ok_button
            ).show(activity.supportFragmentManager, AlertDialogFragment.TAG)
        } else {
            okAction.invoke(false)
        }
    }
}