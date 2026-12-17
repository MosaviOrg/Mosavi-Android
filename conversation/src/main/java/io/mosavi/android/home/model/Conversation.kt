package io.mosavi.android.home.model

import android.os.Parcel
import android.os.Parcelable
import androidx.appcompat.app.AppCompatActivity
import com.drake.spannable.replaceSpan
import com.drake.spannable.span.HighlightSpan
import io.mosavi.android.base.util.MossMediaRef
import io.mosavi.android.base.util.MossMediaResolver
import io.mosavi.android.base.util.RegexUtil
import io.mosavi.android.resource.R
import io.mosavi.android.sdk.model.dto.ConversationItemDto
import io.mosavi.android.sdk.nostr.model.ChatCallState
import io.mosavi.android.sdk.nostr.model.GroupNotification
import io.mosavi.android.sdk.nostr.model.MessageExtra
import io.mosavi.android.sdk.nostr.model.TextPreview
import io.mosavi.android.sdk.nostr.model.VoiceExtra
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.toolkit.web.util.ChromeUtils
import com.linkedin.android.spyglass.mentions.MentionsEditable
import kotlinx.parcelize.Parcelize
import java.lang.ref.WeakReference

abstract class IConversationMessage(
    open var isSelf: Boolean,
    open var conversation: ConversationItemDto,
) {

    private var isSelected = false

    private var selectEnable = false

    var burnProgress = 0.00

    val ttl: Long by lazy {
        conversation.extra?.fromJson<MessageExtra>()?.ttl ?: 0L
    }

    fun selectToggle() {
        isSelected = !isSelected
    }

    fun selectEnableToggle() {
        selectEnable = !selectEnable
    }
}

/**
 * Temporary message, not counted for positions in the RecyclerView
 */
open class TempConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
) : IConversationMessage(isSelf, conversation) {}

open class TextConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
) : IConversationMessage(isSelf, conversation) {

    fun getRichMessage(
        weakActivity: WeakReference<AppCompatActivity>,
    ): CharSequence {
        conversation.plaintext?.let { txt ->
            var result: CharSequence = txt
            result = result.replaceSpan(RegexUtil.url.toRegex()) {
                val url = it.value
                val activity = weakActivity.get() ?: return@replaceSpan it.value
                HighlightSpan(activity.getColor(R.color.friend_color3)) {
                    ChromeUtils.tryOpenShareUrl(activity, url)
                }
            }/*          .replaceSpan(RegexUtil.nostr.toRegex()) {
                      val nostr = it.value
                      HighlightSpan(weakActivity.get()?.getColor(R.color.friend_color3)) {
                          weakActivity.get()?.let { a ->
                              a.startActivity(WebActivity.intent(a, nostr))
                          }
                      }
                  }*/
            return result
        } ?: run {
            return ""
        }

    }

}

open class GreetingConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
) : TextConversationMessage(isSelf, conversation) {}

open class ChatStartConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
) : TextConversationMessage(isSelf, conversation) {}

open class ImageConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
    val mediaExtra: MessageExtra?,
) : IConversationMessage(isSelf, conversation) {

    private val encrypted: Boolean get() = !mediaExtra?.fileKey.isNullOrEmpty()

    fun imageRef(): MossMediaRef = MossMediaRef(
        rawPath = conversation.plaintext,
        fileKey = mediaExtra?.fileKey,
        chunked = encrypted,
    )

    /** Thumbnail descriptor: falls back to the original image when the encrypted thumbnail is missing. */
    fun thumbRef(): MossMediaRef = when {
        !encrypted -> MossMediaRef(conversation.plaintext, null, false)
        mediaExtra?.thumbnail.isNullOrBlank() -> imageRef()
        else -> MossMediaRef(
            mediaExtra.thumbnail,
            mediaExtra.fileKey,
            true
        )
    }

    fun getThumbImagePath(): String? = MossMediaResolver.resolve(thumbRef()).data

}

open class VideoConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
    val mediaExtra: MessageExtra?,
) : IConversationMessage(isSelf, conversation) {

    private val encrypted: Boolean get() = !mediaExtra?.fileKey.isNullOrEmpty()

    fun videoRef(): MossMediaRef = MossMediaRef(
        rawPath = conversation.plaintext,
        fileKey = mediaExtra?.fileKey,
        chunked = encrypted,
    )

    fun coverRef(): MossMediaRef =
        if (!encrypted && !mediaExtra?.cover.isNullOrEmpty()) {
            MossMediaRef(mediaExtra.cover, null, false)
        } else {
            MossMediaRef(
                mediaExtra?.thumbnail,
                mediaExtra?.fileKey,
                true
            )
        }

    fun getCoverPath(): String? = MossMediaResolver.resolve(coverRef()).data

    fun getVideoPath(): String? = MossMediaResolver.resolve(videoRef()).data

}

open class ContactCardConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
    val contactPubkey: String? = null,
    var contactName: String? = null,
    var contactAvatar: String? = null,
) : IConversationMessage(isSelf, conversation) {}

open class QuoteConversationMessage(
    var id: String?,
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
    var quoteContent: QuoteContent
) : TempConversationMessage(isSelf, conversation) {}

data class QuoteContent(
    val type: Int?,
    val text: String?,
    val mediaUrl: String?,
    val fileKey: String? = null,
)

open class TextPreviewConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
    val preview: TextPreview?,
) : TempConversationMessage(isSelf, conversation) {}

open class DateConversationMessage(
    var content: String,
    override var conversation: ConversationItemDto,
) : TempConversationMessage(false, conversation) {}

open class RecallConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
) : IConversationMessage(isSelf, conversation) {}

open class GreetingHintConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
) : IConversationMessage(isSelf, conversation) {}

open class BlockConversationMessage(
    override var conversation: ConversationItemDto,
) : IConversationMessage(true, conversation)

open class DeletedConversationMessage(
    override var conversation: ConversationItemDto,
) : IConversationMessage(true, conversation)

open class VoiceConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
    val mediaExtra: VoiceExtra?,
    var seek: Int? = 0,
    /**
     * 1:playing 2:paused 3:finish
     */
    var playState: Int = 0,
) : IConversationMessage(isSelf, conversation) {
    companion object {
        const val PLAYING = 1
        const val FINISHED = 2
    }
}

open class GroupCardConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
    var groupId: String?,
    var name: String? = null,
    var avatar: String? = null,
    var sig: String? = null,
    var createdAt: Long? = null,
    val sharedPubkey: String? = null,
    val shareUserName: String? = null,
    val version: String? = null
) : IConversationMessage(isSelf, conversation) {}

open class CallConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
    val msgExtra: MessageExtra,
) : IConversationMessage(isSelf, conversation) {}

open class GroupNotificationConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
    var group: GroupNotification,
    var content: String,
) : IConversationMessage(isSelf, conversation) {}

open class FileConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
    var fileName: String?,
    var fileSize: String?,
    val fileKey: String?,
    var localPath: String?
) : IConversationMessage(isSelf, conversation) {

    fun fileRef(): MossMediaRef = MossMediaRef(
        rawPath = conversation.plaintext,
        fileKey = fileKey,
        chunked = !fileKey.isNullOrEmpty(),
    )

    fun getFilePath(): String? = MossMediaResolver.resolve(fileRef()).data
}

open class GroupCallConversationMessage(
    override var conversation: ConversationItemDto,
    val callState: ChatCallState,
) : IConversationMessage(true, conversation)

open class TeamConversationMessage(
    var isMixed: Boolean,
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
) : TextConversationMessage(isSelf, conversation) {}

open class IncompatibleConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
) : TextConversationMessage(isSelf, conversation)

open class ChannelCardConversationMessage(
    override var isSelf: Boolean,
    override var conversation: ConversationItemDto,
    val channelId: String?,
    val name: String? = null,
    val picture: String? = null,
) : IConversationMessage(isSelf, conversation)

data class Draft(
    val roomId: String,
    val createdAt: Long,
    var content: MentionsEditable?,
    var quoteId: String?,
    var mentions: List<UserNameMentionable>?
) : Parcelable {
    constructor(parcel: Parcel) : this(
        roomId = parcel.readString() ?: "",
        createdAt = parcel.readLong(),
        content = parcel.readParcelable<MentionsEditable>(MentionsEditable::class.java.classLoader),
        quoteId = parcel.readString(),
        mentions = arrayListOf<UserNameMentionable>().apply {
            parcel.readList(this, UserNameMentionable::class.java.classLoader)
        })

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeString(roomId)
        parcel.writeLong(createdAt)
        parcel.writeParcelable(content, flags)
        parcel.writeString(quoteId)
        parcel.writeList(mentions)
    }

    override fun describeContents(): Int {
        return 0
    }

    companion object CREATOR : Parcelable.Creator<Draft> {
        override fun createFromParcel(parcel: Parcel): Draft {
            return Draft(parcel)
        }

        override fun newArray(size: Int): Array<Draft?> {
            return arrayOfNulls(size)
        }
    }
}

data class RecallMessageCache(
    val messageId: String,
    val createdAt: Long,
    var content: MentionsEditable?,
    var quoteId: String?,
    var mentions: List<UserNameMentionable>?
) : Parcelable {
    constructor(parcel: Parcel) : this(
        messageId = parcel.readString() ?: "",
        createdAt = parcel.readLong(),
        content = parcel.readParcelable<MentionsEditable>(MentionsEditable::class.java.classLoader),
        quoteId = parcel.readString(),
        mentions = arrayListOf<UserNameMentionable>().apply {
            parcel.readList(this, UserNameMentionable::class.java.classLoader)
        })

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeString(messageId)
        parcel.writeLong(createdAt)
        parcel.writeParcelable(content, flags)
        parcel.writeString(quoteId)
        parcel.writeList(mentions)
    }

    override fun describeContents(): Int {
        return 0
    }

    companion object CREATOR : Parcelable.Creator<RecallMessageCache> {
        override fun createFromParcel(parcel: Parcel): RecallMessageCache {
            return RecallMessageCache(parcel)
        }

        override fun newArray(size: Int): Array<RecallMessageCache?> {
            return arrayOfNulls(size)
        }
    }
}

@Parcelize
data class TeamMixedTextData(
    val content: String
) : Parcelable {
    fun getRichMessage(
        weakActivity: WeakReference<AppCompatActivity>,
    ): CharSequence {
        content.let { txt ->
            var result: CharSequence = txt
            result = result.replaceSpan(RegexUtil.url.toRegex()) {
                val url = it.value
                HighlightSpan(weakActivity.get()?.getColor(R.color.friend_color3)) {
                    weakActivity.get()?.let { a ->
                        ChromeUtils.startChromeTab(a, url)
                    }
                }
            }
            return result
        }

    }
}

@Parcelize
data class TeamMixedImageData(
    val imageUrl: String, val width: Int, val height: Int, var isLoadSuccess: Boolean = true
) : Parcelable
