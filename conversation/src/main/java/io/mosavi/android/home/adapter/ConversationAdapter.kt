package io.mosavi.android.home.adapter

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Parcelable
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.size.Size
import com.drake.brv.BindingAdapter
import com.drake.brv.listener.OnBindViewHolderListener
import com.drake.brv.utils.setup
import com.drake.spannable.addSpan
import com.drake.spannable.movement.ClickableMovementMethod
import com.drake.spannable.setSpan
import com.drake.spannable.span.HighlightSpan
import io.mosavi.android.base.compose.nav.Nav3Launcher
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.ChannelRoute
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.AudioPlayer
import io.mosavi.android.base.util.FileProxyUtils
import io.mosavi.android.base.util.MediaUtil
import io.mosavi.android.base.util.RegexUtil
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.avatarGroup
import io.mosavi.android.base.util.catchDBException
import io.mosavi.android.base.util.conversationAnimLoad
import io.mosavi.android.base.util.conversationLoad
import io.mosavi.android.base.util.dismissLoadingDialog
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.drawableEnd
import io.mosavi.android.base.util.drawableStart
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.isLightTheme
import io.mosavi.android.base.util.showLoadingDialog
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.widget.VerticalSpaceItemDecoration
import io.mosavi.android.home.R
import io.mosavi.android.home.conversation.ConversationFileActivity
import io.mosavi.android.home.conversation.ConversationFragment
import io.mosavi.android.home.conversation.ConversationTeamPreviewActivity
import io.mosavi.android.home.conversation.ConversationTextPreviewActivity
import io.mosavi.android.home.conversation.MessageResendDialogFragment
import io.mosavi.android.home.databinding.ItemContactCardMessageBinding
import io.mosavi.android.home.databinding.ItemFileMessageBinding
import io.mosavi.android.home.databinding.ItemGroupCardMessageBinding
import io.mosavi.android.home.databinding.ItemImageMessageBinding
import io.mosavi.android.home.databinding.ItemTeamMixedMessageStartBinding
import io.mosavi.android.home.databinding.ItemTextMessageEndBinding
import io.mosavi.android.home.databinding.ItemTextMessageStartBinding
import io.mosavi.android.home.databinding.ItemVideoMessageBinding
import io.mosavi.android.home.databinding.ItemVoiceMessageEndBinding
import io.mosavi.android.home.databinding.ItemVoiceMessageStartBinding
import io.mosavi.android.home.databinding.LayoutItemFileMessageEndBinding
import io.mosavi.android.home.databinding.LayoutItemFileMessageStartBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationContactCardEndBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationContactCardStartBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationDateBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationGroupCardEndBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationGroupCardStartBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationImageMessageEndBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationImageMessageStartBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationNotificationBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationQuoteEndBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationQuoteStartBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationRecallBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationTeamMixedBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationTextMessageEndBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationTextMessageStartBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationTextPreviewEndBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationTextPreviewStartBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationVideoMessageEndBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationVideoMessageStartBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationVoiceEndBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationVoiceStartBinding
import io.mosavi.android.home.model.BlockConversationMessage
import io.mosavi.android.home.model.CallConversationMessage
import io.mosavi.android.home.model.ChannelCardConversationMessage
import io.mosavi.android.home.model.ChatStartConversationMessage
import io.mosavi.android.home.model.ContactCardConversationMessage
import io.mosavi.android.home.model.DateConversationMessage
import io.mosavi.android.home.model.DeletedConversationMessage
import io.mosavi.android.home.model.FileConversationMessage
import io.mosavi.android.home.model.GreetingConversationMessage
import io.mosavi.android.home.model.GreetingHintConversationMessage
import io.mosavi.android.home.model.GroupCallConversationMessage
import io.mosavi.android.home.model.GroupCardConversationMessage
import io.mosavi.android.home.model.GroupNotificationConversationMessage
import io.mosavi.android.home.model.IConversationMessage
import io.mosavi.android.home.model.ImageConversationMessage
import io.mosavi.android.home.model.IncompatibleConversationMessage
import io.mosavi.android.home.model.QuoteConversationMessage
import io.mosavi.android.home.model.RecallConversationMessage
import io.mosavi.android.home.model.TeamConversationMessage
import io.mosavi.android.home.model.TeamMixedImageData
import io.mosavi.android.home.model.TeamMixedTextData
import io.mosavi.android.home.model.TextConversationMessage
import io.mosavi.android.home.model.TextPreviewConversationMessage
import io.mosavi.android.home.model.UpdateBurnProgress
import io.mosavi.android.home.model.VideoConversationMessage
import io.mosavi.android.home.model.VoiceConversationMessage
import io.mosavi.android.home.util.ConversationUtils
import io.mosavi.android.home.util.MessageWindowManager
import io.mosavi.android.home.util.RecallMessageCacheManager
import io.mosavi.android.home.util.TextClickableMovementMethod
import io.mosavi.android.home.widget.MessageStateView
import io.mosavi.android.home.widget.expandable.ListMoreTextView
import io.mosavi.android.home.widget.expandable.MyClickSpan
import io.mosavi.android.media_preview.ImagePreviewManager
import io.mosavi.android.media_preview.util.FileSaver
import io.mosavi.android.resource.LottieAssetNames
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.model.dto.RecallMessageInfo
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.res.BurnCountdownMessage
import io.mosavi.android.sdk.model.schema.ChannelMemberRole
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.data.Pubkey
import io.mosavi.android.sdk.nostr.model.CallType
import io.mosavi.android.sdk.nostr.model.ChatCallState
import io.mosavi.android.sdk.nostr.model.GroupMemberRole
import io.mosavi.android.sdk.nostr.model.GroupNotificationType
import io.mosavi.android.sdk.nostr.model.MESSAGE_FILE_LOADING
import io.mosavi.android.sdk.nostr.model.MessageExtra
import io.mosavi.android.sdk.nostr.model.MessageSendState
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.nostr.model.RelationShip
import io.mosavi.android.sdk.nostr.model.RelationShipState
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.RemoteConfigUtils
import io.mosavi.android.sdk.util.TimeUtils
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.sdk.util.toJson
import io.mosavi.android.toolkit.web.util.ChromeUtils
import com.hjq.toast.Toaster
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import java.math.BigDecimal
import java.math.RoundingMode


class ConversationAdapter(
    val activity: AppCompatActivity,
    var fragment: ConversationFragment?,
    private var textSize: Float,
    recycler: RecyclerView,
) {
    private val chatMessageConfig = RemoteConfigUtils.getChatConfig()//Remote config
    private val contentMaxWidth = calculateContentMaxWidth()//Max width
    private val weakActivity = WeakReference(activity)
    private val textClickableMethod = TextClickableMovementMethod()
    private val isLight: Boolean by lazy {
        activity.isLightTheme()
    }
    private var isShowName = false

    init {
        val manager = LinearLayoutManager(activity)
        recycler.layoutManager = manager
        // Disable add/remove/change item animations: inserting new messages (notifyItemRangeInserted) doesn't slide/fade in;
        // notifyItemChanged no longer cross-fades either, further reducing rebind flicker.
        recycler.itemAnimator = null
    }

    private val adapter = recycler.setup {
        addType<DateConversationMessage> {
            R.layout.recycler_item_conversation_date
        }
        addType<TextConversationMessage> {
            if (isSelf) {
                R.layout.recycler_item_conversation_text_message_end
            } else {
                R.layout.recycler_item_conversation_text_message_start
            }
        }
        addType<CallConversationMessage> {
            if (isSelf) {
                R.layout.recycler_item_conversation_text_message_end
            } else {
                R.layout.recycler_item_conversation_text_message_start
            }
        }
        addType<GreetingConversationMessage> {
            if (isSelf) {
                R.layout.recycler_item_conversation_text_message_end
            } else {
                R.layout.recycler_item_conversation_text_message_start
            }
        }
        addType<ChatStartConversationMessage> {
            if (isSelf) {
                R.layout.recycler_item_conversation_notification
            } else {
                R.layout.recycler_item_conversation_text_message_start
            }
        }
        addType<ImageConversationMessage> {
            if (isSelf) {
                R.layout.recycler_item_conversation_image_message_end
            } else {
                R.layout.recycler_item_conversation_image_message_start
            }
        }
        addType<ContactCardConversationMessage> {
            if (isSelf) {
                R.layout.recycler_item_conversation_contact_card_end
            } else {
                R.layout.recycler_item_conversation_contact_card_start
            }
        }
        addType<VideoConversationMessage> {
            if (isSelf) {
                R.layout.recycler_item_conversation_video_message_end
            } else {
                R.layout.recycler_item_conversation_video_message_start
            }
        }
        addType<QuoteConversationMessage> {
            if (isSelf) {
                R.layout.recycler_item_conversation_quote_end
            } else {
                R.layout.recycler_item_conversation_quote_start
            }
        }
        addType<TextPreviewConversationMessage> {
            if (isSelf) {
                R.layout.recycler_item_conversation_text_preview_end
            } else {
                R.layout.recycler_item_conversation_text_preview_start
            }
        }
        addType<RecallConversationMessage> {
            R.layout.recycler_item_conversation_recall
        }
        addType<GreetingHintConversationMessage> {
            R.layout.recycler_item_conversation_notification
        }
        addType<BlockConversationMessage> {
            R.layout.recycler_item_conversation_notification
        }
        addType<DeletedConversationMessage> {
            R.layout.recycler_item_conversation_notification
        }
        addType<VoiceConversationMessage> {
            if (isSelf) {
                R.layout.recycler_item_conversation_voice_end
            } else {
                R.layout.recycler_item_conversation_voice_start
            }
        }
        addType<GroupCardConversationMessage> {
            if (isSelf) {
                R.layout.recycler_item_conversation_group_card_end
            } else {
                R.layout.recycler_item_conversation_group_card_start
            }
        }
        addType<GroupNotificationConversationMessage> {
            R.layout.recycler_item_conversation_notification
        }
        addType<FileConversationMessage> {
            if (isSelf) {
                R.layout.layout_item_file_message_end
            } else {
                R.layout.layout_item_file_message_start
            }
        }
        addType<GroupCallConversationMessage> {
            R.layout.recycler_item_conversation_recall
        }
        addType<TeamConversationMessage> {
            if (isMixed) {
                R.layout.recycler_item_conversation_team_mixed
            } else {
                R.layout.recycler_item_conversation_text_message_start
            }
        }
        addType<IncompatibleConversationMessage> {
            if (isSelf) {
                R.layout.recycler_item_conversation_text_message_end
            } else {
                R.layout.recycler_item_conversation_text_message_start
            }
        }
        addType<ChannelCardConversationMessage> {
            if (isSelf) {
                R.layout.recycler_item_conversation_contact_card_end
            } else {
                R.layout.recycler_item_conversation_contact_card_start
            }
        }
        onBind {
            onPayload {
                if (it.isNotEmpty()) {
                    val last = it.last()
                    if (last is UpdateBurnProgress) {
                        this.itemView.findViewById<MessageStateView>(R.id.conversation_state)
                            ?.updateBurnProgress(last.burnProgress)
                    }
                }
            }
            when (val m = getModel<Any>()) {
                is DateConversationMessage -> {
                    val binding = getBinding<RecyclerItemConversationDateBinding>()
                    binding.conversationItemDate.text = m.content
                }

                is GreetingConversationMessage -> {
                    textRender(m)
                }

                is ChatStartConversationMessage -> {
                    if (m.isSelf) {
                        val binding = getBinding<RecyclerItemConversationNotificationBinding>()
                        binding.conversationContent.text = m.conversation.plaintext
                    } else {
                        textRender(m)
                    }
                }

                is TeamConversationMessage -> {
                    if (m.isMixed) {
                        val plaintext = m.conversation.plaintext
                        if (!plaintext.isNullOrBlank()) {
                            val strings = RegexUtil.splitTextByImageUrl(plaintext)
                            if (strings.isNotEmpty()) {
                                val binding = getBinding<RecyclerItemConversationTeamMixedBinding>()
                                binding.root.setData(isShowName, m.conversation, m.burnProgress)
                                val subBinding = ItemTeamMixedMessageStartBinding.bind(binding.root)
                                if (subBinding.rvTeamMixed.itemDecorationCount == 0) {
                                    subBinding.rvTeamMixed.addItemDecoration(
                                        VerticalSpaceItemDecoration(10)
                                    )
                                }
                                val teamMixedAdapter =
                                    TeamMixedAdapter(subBinding.rvTeamMixed, activity, false)
                                val list = ArrayList<Parcelable>()
                                strings.forEach { item ->
                                    if (RegexUtil.isImageUrl(item)) {
                                        var width: Int?
                                        var height: Int?
                                        try {
                                            val uri = item.toUri()
                                            width = uri.getQueryParameter("width")?.toIntOrNull()
                                            height = uri.getQueryParameter("height")?.toIntOrNull()
                                        } catch (e: Exception) {
                                            width = null
                                            height = null
                                        }
                                        list.add(
                                            TeamMixedImageData(
                                                item,
                                                width ?: 160.dp2px(),
                                                height ?: 160.dp2px()
                                            )
                                        )
                                    } else {
                                        list.add(TeamMixedTextData(item))
                                    }
                                }
                                teamMixedAdapter.addData(list)
                                val gesture = GestureDetector(
                                    activity, object : GestureDetector.SimpleOnGestureListener() {
                                        override fun onDoubleTap(e: MotionEvent): Boolean {
                                            activity.startActivity(
                                                ConversationTeamPreviewActivity.intent(
                                                    activity, list
                                                )
                                            )
                                            return true
                                        }
                                    })
                                subBinding.rvTeamMixed.setOnTouchListener { _, event ->
                                    gesture.onTouchEvent(event)
                                }
                            }
                        }
                    } else {
                        textRender(m)
                    }
                }

                is TextConversationMessage -> {
                    textRender(m)
                }

                is ImageConversationMessage -> {
                    val sizeRatio = MediaUtil.getMediaRatio(m.mediaExtra?.dim)
                    val width = sizeRatio?.first ?: MediaUtil.imageMaxSize
                    val height = sizeRatio?.second ?: MediaUtil.imageMaxSize
                    val thumbUrl = m.getThumbImagePath()
                    // mediaExtra.fileKey was already Nip04-decrypted for private chats when saved by DBOperatorManager,
                    // so it is plain base64 here and can be passed directly as X-MOSS-FILE-KEY to the Coil interceptor.
                    val fileKey = m.mediaExtra?.fileKey
                    if (m.isSelf) {
                        val binding = getBinding<RecyclerItemConversationImageMessageEndBinding>()
                        binding.root.setData(m.conversation, m.burnProgress)
                        val subBinding = ItemImageMessageBinding.bind(binding.root)
                        subBinding.conversationContentMedia.conversationAnimLoad(
                            thumbUrl,
                            Size(width, height),
                            {
                                subBinding.conversationContentCard.setCardBackgroundColor(Color.TRANSPARENT)
                            },
                            {
                                subBinding.conversationContentCard.setCardBackgroundColor(
                                    ContextCompat.getColor(
                                        activity, io.mosavi.android.resource.R.color.gray_4
                                    )
                                )
                            },
                            fileKey,
                        )
                        subBinding.conversationContentCard.updateLayoutParams<ConstraintLayout.LayoutParams> {
                            this.width = width
                            this.height = height
                            val ratio = if (width > height) "h," else "w,"
                            dimensionRatio = (ratio + sizeRatio?.third)
                        }
                    } else {
                        val binding = getBinding<RecyclerItemConversationImageMessageStartBinding>()
                        binding.root.setData(isShowName, m.conversation, m.burnProgress)
                        val subBinding = ItemImageMessageBinding.bind(binding.root)
                        subBinding.conversationContentMedia.conversationAnimLoad(
                            thumbUrl,
                            Size(width, height),
                            {
                                subBinding.conversationContentCard.setCardBackgroundColor(Color.TRANSPARENT)
                            },
                            {
                                subBinding.conversationContentCard.setCardBackgroundColor(
                                    ContextCompat.getColor(
                                        activity, io.mosavi.android.resource.R.color.gray_4
                                    )
                                )
                            },
                            fileKey,
                        )
                        subBinding.conversationContentCard.updateLayoutParams<ConstraintLayout.LayoutParams> {
                            this.width = width
                            this.height = height
                            val ratio = if (width > height) "h," else "w,"
                            dimensionRatio = (ratio + sizeRatio?.third)
                        }
                    }
                }

                is VideoConversationMessage -> {
                    val sizeRatio = MediaUtil.getMediaRatio(m.mediaExtra?.dim)
                    val width = sizeRatio?.first ?: MediaUtil.imageMaxSize
                    val height = sizeRatio?.second ?: MediaUtil.imageMaxSize
                    val fileKey = m.mediaExtra?.fileKey
                    var duration = ""
                    m.mediaExtra?.duration?.let { d ->
                        duration = TimeUtils.formatMilliseconds(d)
                    }
                    // When the cover is missing, only fall back to grabbing a frame from the local video file (zero traffic);
                    // no fallback for remote URLs, so Coil doesn't download and decrypt the whole video just for one cover frame
                    var cover = m.getCoverPath()
                        ?: m.getVideoPath()?.takeIf { FileProxyUtils.isLocalFilePath(it) }
                    if (m.isSelf) {
                        val binding = getBinding<RecyclerItemConversationVideoMessageEndBinding>()
                        binding.root.setData(m.conversation, m.burnProgress)
                        val video = ItemVideoMessageBinding.bind(binding.root).conversationVideo
                        val durationView =
                            ItemVideoMessageBinding.bind(binding.root).conversationVideoDuration
                        video.conversationLoad(cover, Size(width, height), fileKey)
                        durationView.text = duration
                        video.updateLayoutParams<ConstraintLayout.LayoutParams> {
                            this.width = width
                            this.height = height
                            val ratio = if (width > height) "h," else "w,"
                            dimensionRatio = (ratio + sizeRatio?.third)
                        }
                    } else {
                        val binding = getBinding<RecyclerItemConversationVideoMessageStartBinding>()
                        binding.root.setData(isShowName, m.conversation, m.burnProgress)
                        val subBinding = ItemVideoMessageBinding.bind(binding.root)
                        subBinding.conversationVideo.conversationLoad(
                            cover,
                            Size(width, height),
                            fileKey
                        )
                        subBinding.conversationVideoDuration.text = duration
                        subBinding.conversationVideo.updateLayoutParams<ConstraintLayout.LayoutParams> {
                            this.width = width
                            this.height = height
                            val ratio = if (width > height) "h," else "w,"
                            dimensionRatio = (ratio + sizeRatio?.third)
                        }
                    }
                }

                is ContactCardConversationMessage -> {
                    if (m.isSelf) {
                        val binding = getBinding<RecyclerItemConversationContactCardEndBinding>()
                        binding.root.setData(m.conversation, m.burnProgress)
                        ItemContactCardMessageBinding.bind(binding.root).conversationContactCard.setContent(
                            m.contactPubkey, m.contactName, m.contactAvatar
                        )
                    } else {
                        val binding = getBinding<RecyclerItemConversationContactCardStartBinding>()
                        binding.root.setData(isShowName, m.conversation, m.burnProgress)
                        ItemContactCardMessageBinding.bind(binding.root).conversationContactCard.setContent(
                            m.contactPubkey, m.contactName, m.contactAvatar
                        )
                    }
                }

                is GroupCardConversationMessage -> {
                    if (m.isSelf) {
                        val binding = getBinding<RecyclerItemConversationGroupCardEndBinding>()
                        binding.root.setData(m.conversation, m.burnProgress)
                        ItemGroupCardMessageBinding.bind(binding.root).conversationGroupCard.setGroupContent(
                            m.shareUserName, m.name, m.avatar
                        )
                    } else {
                        val binding = getBinding<RecyclerItemConversationGroupCardStartBinding>()
                        binding.root.setData(isShowName, m.conversation, m.burnProgress)
                        ItemGroupCardMessageBinding.bind(binding.root).conversationGroupCard.setGroupContent(
                            m.shareUserName, m.name, m.avatar
                        )
                    }
                }

                is QuoteConversationMessage -> {
                    val quoteContent = m.quoteContent
                    val imageSize = 38.dp2px()
                    val paddingEnd = 38.dp2px()
                    if (m.isSelf) {
                        val binding = getBinding<RecyclerItemConversationQuoteEndBinding>()
                        binding.conversationQuoteContent.text = quoteContent.text
                        quoteContent.mediaUrl?.let { url ->
                            when (quoteContent.type) {
                                MessageType.CONTACT_CARD.value -> {
                                    binding.conversationQuoteImage.avatar(
                                        m.conversation.pubkey, url
                                    )
                                    binding.conversationQuoteImage.foreground = null
                                }

                                MessageType.GROUP_CARD.value -> {
                                    binding.conversationQuoteImage.avatarGroup(url)
                                    binding.conversationQuoteImage.foreground = null
                                }

                                MessageType.IMAGE.value -> {
                                    binding.conversationQuoteImage.conversationLoad(
                                        url, null, quoteContent.fileKey
                                    )
                                    binding.conversationQuoteImage.foreground = null
                                }

                                MessageType.VIDEO.value -> {
                                    binding.conversationQuoteImage.conversationLoad(
                                        url, null, quoteContent.fileKey
                                    )
                                    binding.conversationQuoteImage.foreground =
                                        activity.getDrawable(io.mosavi.android.resource.R.drawable.ic_video_play)
                                    binding.conversationQuoteImage.foregroundGravity =
                                        Gravity.CENTER
                                }
                            }
                            binding.conversationQuoteImageContainer.updateLayoutParams {
                                width = imageSize
                                height = imageSize
                            }
                            binding.conversationQuoteContent.setPadding(4.dp2px(), 0, paddingEnd, 0)
                            binding.conversationQuoteImageContainer.visible()
                        } ?: run {
                            binding.conversationQuoteImageContainer.gone()
                            binding.conversationQuoteContent.setPadding(4.dp2px(), 0, 0, 0)
                        }
                    } else {
                        val binding = getBinding<RecyclerItemConversationQuoteStartBinding>()
                        binding.conversationQuoteContent.text = quoteContent.text
                        quoteContent.mediaUrl?.let { url ->
                            when (quoteContent.type) {
                                MessageType.CONTACT_CARD.value -> {
                                    binding.conversationQuoteImage.avatar(
                                        m.conversation.pubkey, url
                                    )
                                    binding.conversationQuoteImage.foreground = null
                                }

                                MessageType.GROUP_CARD.value -> {
                                    binding.conversationQuoteImage.avatarGroup(url)
                                    binding.conversationQuoteImage.foreground = null
                                }

                                MessageType.IMAGE.value -> {
                                    binding.conversationQuoteImage.conversationLoad(
                                        url, null, quoteContent.fileKey
                                    )
                                    binding.conversationQuoteImage.foreground = null
                                }

                                MessageType.VIDEO.value -> {
                                    binding.conversationQuoteImage.conversationLoad(
                                        url, null, quoteContent.fileKey
                                    )
                                    binding.conversationQuoteImage.foreground =
                                        activity.getDrawable(io.mosavi.android.resource.R.drawable.ic_video_play)
                                    binding.conversationQuoteImage.foregroundGravity =
                                        Gravity.CENTER
                                }
                            }
                            binding.conversationQuoteImageContainer.updateLayoutParams {
                                width = imageSize
                                height = imageSize
                            }
                            binding.conversationQuoteContent.setPadding(4.dp2px(), 0, paddingEnd, 0)
                            binding.conversationQuoteImageContainer.visible()
                        } ?: run {
                            binding.conversationQuoteContent.setPadding(4.dp2px(), 0, 0, 0)
                            binding.conversationQuoteImageContainer.gone()
                        }
                    }
                }

                is TextPreviewConversationMessage -> {
                    if (m.isSelf) {
                        val binding = getBinding<RecyclerItemConversationTextPreviewEndBinding>()
                        binding.conversationPreview.setContent(m.preview)
                    } else {
                        val binding = getBinding<RecyclerItemConversationTextPreviewStartBinding>()
                        binding.conversationPreview.setContent(m.preview)
                    }
                }

                is GreetingHintConversationMessage -> {
                    val binding = getBinding<RecyclerItemConversationNotificationBinding>()
                    binding.conversationContent.text = m.conversation.plaintext
                }

                is RecallConversationMessage -> {
                    val binding = getBinding<RecyclerItemConversationRecallBinding>()
                    if (m.conversation.type == MessageType.BURN_STATE.value) {
                        if (m.ttl == 0L) {
                            binding.conversationTag.setImageResource(io.mosavi.android.resource.R.drawable.ic_burn_close_hint)
                        } else {
                            binding.conversationTag.setImageResource(io.mosavi.android.resource.R.drawable.ic_burn_open_hint)
                        }
                        binding.conversationTag.visible()
                    } else {
                        binding.conversationTag.gone()
                    }
                    if (m.conversation.isDisappearing) {
                        binding.conversationState.setRecallContent(
                            m.conversation.state, m.burnProgress
                        )
                        binding.conversationState.visible()
                    } else {
                        binding.conversationState.gone()
                    }
                    if (m.conversation.type == MessageType.RECALL.value) { //Recalled message
                        if (m.isSelf && m.conversation.plaintext?.startsWith("{") == true) {
                            m.conversation.plaintext?.fromJson<RecallMessageInfo>()
                                ?.let { recallInfo ->
                                    if (recallInfo.recallType == MessageType.TEXT.value && TimeUtils.isWithinValidPeriod(
                                            recallInfo.recallAt, System.currentTimeMillis()
                                        ) && RecallMessageCacheManager.get(m.conversation.id) != null
                                    ) {//The original message is text, the recall time is within the allowed window, and the cache is not empty
                                        binding.recallEdit.setRecallTime(recallInfo.recallAt)
                                        binding.recallEdit.visible()
                                    } else {
                                        binding.recallEdit.gone()
                                    }
                                } ?: run {
                                binding.recallEdit.gone()
                            }
                        } else {
                            binding.recallEdit.gone()
                        }
                        binding.conversationContent.text =
                            if (m.isSelf) getStr(R.string.message_recall_inform_self)
                            else "${m.conversation.userName} ${getStr(R.string.message_recall_inform_other)}"
                    } else {
                        binding.recallEdit.gone()
                        binding.conversationContent.text = m.conversation.plaintext
                    }
                }

                is BlockConversationMessage -> {
                    val binding = getBinding<RecyclerItemConversationNotificationBinding>()
                    binding.conversationContent.text = m.conversation.plaintext
                }

                is DeletedConversationMessage -> {
                    val binding = getBinding<RecyclerItemConversationNotificationBinding>()
                    binding.conversationContent.text = m.conversation.plaintext
                    binding.conversationContent.movementMethod =
                        ClickableMovementMethod.getInstance()
                    binding.conversationContent.append(
                        " ".addSpan(getStr(R.string.chat_single_content_deleted_add))
                            .setSpan(HighlightSpan(activity.getColor(io.mosavi.android.resource.R.color.friend_color3)) {
                                if (ContactRelationshipRepo.instance.queryRelationshipOnlySync(
                                        fragment?.pubkey ?: "",
                                        UserManager.getCurrentUserProfile()?.pubkey
                                    )?.deleted == false
                                ) {
                                    Toaster.show(R.string.chat_single_content_block_add_friend_popup)
                                } else {
                                    UserManager.getCurrentUserProfile()?.let { u ->
                                        val rs = RelationShip(
                                            RelationShipState.APPLY.value, "",
                                        ).apply {
                                            ContactRelationshipRepo.instance.queryRelationshipOnlySync(
                                                u.pubkey, fragment?.pubkey ?: ""
                                            )?.let { s ->
                                                stateTime = MossSDK.getTimestamp()
                                                deleted = s.deleted
                                                deletedTime = s.deletedTime
                                                blocked = s.blocked
                                                blockedTime = s.blockedTime
                                            }
                                        }
                                        fragment?.pubkey?.let { pk ->
                                            NostrClient.updateFriendShip(pk, rs)
                                            Toaster.show(R.string.universal_sent_toast)
                                        }
                                    }
                                }
                            })
                    )
                }

                is VoiceConversationMessage -> {
                    var duration = 0L
                    m.mediaExtra?.duration?.let { d ->
                        duration = (d / 1000)
                    }
                    var minLen: Int
                    var maxLen: Int
                    var durationFrom: Long
                    var durationTo: Long
                    if (duration <= 10) {
                        minLen = 64
                        maxLen = 146
                        durationFrom = 1
                        durationTo = 10
                    } else if (duration <= 30) {
                        minLen = 146
                        maxLen = 191
                        durationFrom = 10
                        durationTo = 30
                    } else {
                        minLen = 191
                        maxLen = 234
                        durationFrom = 30
                        durationTo = 60
                    }
                    val width = (minLen + (maxLen - minLen) * (duration.coerceIn(
                        durationFrom, durationTo
                    ) - durationFrom) / (durationTo - durationFrom).toFloat()).toInt().dp2px()
                    val fileName =
                        if (isLight) LottieAssetNames.IC_VOICE_LISTENING_DARK else LottieAssetNames.IC_VOICE_LISTENING_LIGHT
                    if (m.isSelf) {
                        val binding = getBinding<RecyclerItemConversationVoiceEndBinding>()
                        binding.root.setData(m.conversation, m.burnProgress)
                        val subBinding = ItemVoiceMessageEndBinding.bind(binding.root)
                        subBinding.conversationVoiceDuration.text = "$duration\""
                        subBinding.conversationVoiceItemLayout.minimumWidth = width
                        subBinding.conversationVoiceListening.setAnimation(LottieAssetNames.IC_VOICE_LISTENING_DARK)
                        if (m.playState == VoiceConversationMessage.PLAYING) {
                            subBinding.conversationVoiceListening.playAnimation()
                        } else {
                            subBinding.conversationVoiceListening.setImageResource(io.mosavi.android.resource.R.drawable.ic_voice_listening_black)
                            subBinding.conversationVoiceListening.progress = 0f
                            subBinding.conversationVoiceListening.cancelAnimation()
                        }
                    } else {
                        val binding = getBinding<RecyclerItemConversationVoiceStartBinding>()
                        if (m.conversation.isDisappearing) {//Disappearing voice messages are handled as regular messages
                            binding.root.setData(isShowName, m.conversation, m.burnProgress)
                        } else {
                            binding.root.setVoiceReceivedData(
                                isShowName, m.mediaExtra?.isListened == false, m.conversation
                            )
                        }
                        val subBinding = ItemVoiceMessageStartBinding.bind(binding.root)
                        subBinding.conversationVoiceDuration.text = "$duration\""
                        subBinding.conversationVoiceItemLayout.minimumWidth = width
                        subBinding.conversationVoiceListening.setAnimation(fileName)
                        if (m.playState == VoiceConversationMessage.PLAYING) {
                            subBinding.conversationVoiceListening.playAnimation()
                        } else {
                            subBinding.conversationVoiceListening.setImageResource(io.mosavi.android.resource.R.drawable.ic_voice_listening)
                            subBinding.conversationVoiceListening.progress = 0f
                            subBinding.conversationVoiceListening.cancelAnimation()
                        }
                    }
                }

                is CallConversationMessage -> {
                    val content = when (m.msgExtra.chatCallState) {
                        ChatCallState.Ended.name.lowercase() -> {
                            m.msgExtra.duration?.let { d ->
                                getStr(R.string.chat_single_content_duration) + " ${
                                    TimeUtils.formatMilliseconds(
                                        d
                                    )
                                }"
                            }
                        }

                        ChatCallState.Declined.name.lowercase() -> {
                            getStr(R.string.chat_single_content_declined)
                        }

                        ChatCallState.Canceled.name.lowercase() -> {
                            getStr(R.string.chat_single_content_canceled)
                        }

                        ChatCallState.Timeout.name.lowercase() -> {
                            getStr(R.string.chat_single_content_self_timeout)
                        }

                        ChatCallState.Busy.name.lowercase() -> {
                            getStr(R.string.call_callee_missed_busy_label)
                        }

                        else -> {
                            ""
                        }
                    }
                    val callDrawable = if (m.isSelf) {
                        if (CallType.VOICE.value == m.msgExtra.chatCallType) {
                            io.mosavi.android.resource.R.drawable.ic_conversation_call_voice_caller
                        } else {
                            io.mosavi.android.resource.R.drawable.ic_conversation_call_video_caller
                        }
                    } else {
                        if (CallType.VOICE.value == m.msgExtra.chatCallType) {
                            io.mosavi.android.resource.R.drawable.ic_conversation_call_voice_callee
                        } else {
                            io.mosavi.android.resource.R.drawable.ic_conversation_call_video_callee
                        }
                    }
                    if (m.isSelf) {
                        val binding = getBinding<RecyclerItemConversationTextMessageEndBinding>()
                        binding.root.setData(m.conversation, m.burnProgress)
                        val subBinding = ItemTextMessageEndBinding.bind(binding.root)
                        subBinding.conversationText.textSize = textSize
                        subBinding.conversationText.text = content
                        subBinding.conversationText.drawableEnd(callDrawable)
                        subBinding.conversationText.setOnTouchListener(null)
                    } else {
                        val binding = getBinding<RecyclerItemConversationTextMessageStartBinding>()
                        binding.root.setData(isShowName, m.conversation, m.burnProgress)
                        val subBinding = ItemTextMessageStartBinding.bind(binding.root)
                        subBinding.conversationText.textSize = textSize
                        subBinding.conversationText.text = content
                        subBinding.conversationText.drawableStart(callDrawable)
                        subBinding.conversationText.setOnTouchListener(null)
                    }
                }

                is GroupNotificationConversationMessage -> {
                    val binding = getBinding<RecyclerItemConversationNotificationBinding>()
                    if (m.group.type == GroupNotificationType.ADD_ADMIN.value
                        && (m.group.info.adminPubkeys?.contains(UserManager.getCurrentUserProfile()?.pubkey) == true)
                    ) { //You were made an admin
                        val fullText = m.content.addSpan(
                            (" " + getStr(R.string.group_manage_admin_view_details_btn)).setSpan(
                                HighlightSpan(
                                    ContextCompat.getColor(
                                        activity,
                                        io.mosavi.android.resource.R.color.friend_color3
                                    )
                                ) {
                                    if (GroupMemberRepo.instance.querySync(
                                            m.conversation.chatId,
                                            UserManager.getCurrentUserProfile()?.pubkey
                                        )?.role == GroupMemberRole.ADMIN.value
                                    ) {
                                        Router.with(activity).host(RouterMap.Contact.HOST)
                                            .path(RouterMap.Contact.Group.Admins.PATH).putString(
                                                RouterMap.Contact.Group.Params.GROUP_ID,
                                                m.conversation.chatId
                                            ).forward()
                                    } else {
                                        Toaster.show(R.string.group_manage_no_longer_admin_action_blocked)
                                    }
                                }
                            )
                        )
                        binding.conversationContent.text = fullText
                        binding.conversationContent.movementMethod = textClickableMethod
                    } else if (m.group.type == GroupNotificationType.CHANNEL_ADMIN_ADDED.value
                        && (m.group.info.admins?.map { it.pubkey }
                            ?.contains(UserManager.getCurrentUserProfile()?.pubkey) == true)
                    ) { //You were made an admin
                        val fullText = m.content.addSpan(
                            (" " + getStr(R.string.group_manage_admin_view_details_btn)).setSpan(
                                HighlightSpan(
                                    ContextCompat.getColor(
                                        activity,
                                        io.mosavi.android.resource.R.color.friend_color3
                                    )
                                ) {
                                    if (ChannelMemberRepo.instance.query(
                                            m.conversation.chatId ?: "",
                                            UserManager.getCurrentUserProfile()?.pubkey ?: ""
                                        )?.role == ChannelMemberRole.ADMIN.value
                                    ) {
                                        Router.with(activity).host(RouterMap.Contact.HOST)
                                            .path(RouterMap.Contact.Channel.Admin.PATH).putString(
                                                RouterMap.Contact.Channel.Params.CHANNEL_ID,
                                                m.conversation.chatId
                                            ).forward()
                                    } else {
                                        Toaster.show(R.string.group_manage_no_longer_admin_action_blocked)
                                    }
                                }
                            )
                        )
                        binding.conversationContent.text = fullText
                        binding.conversationContent.movementMethod = textClickableMethod
                    } else if (m.group.type == GroupNotificationType.CHANGE_OWNER.value) {
                        val me = UserManager.getCurrentUserProfile()
                        val content = if (m.group.info.newOwnerPubkey == me?.pubkey) {
                            getStr(R.string.group_manage_transfer_you_are_new_owner)
                        } else {
                            getStr(
                                R.string.group_manage_transfer_user_is_new_owner,
                                m.group.info.newOwnerName ?: ""
                            )
                        }
                        binding.conversationContent.text = content
                        binding.conversationState.setGroupNotificationContent(m.burnProgress)
                        binding.conversationState.visible(m.conversation.isDisappearing)
                        binding.conversationContent.drawableStart(0)
                    } else if (m.group.type == GroupNotificationType.CHANNEL_DESC_CHANGED.value) {
                        val fullText = m.content.addSpan(
                            (" " + getStr(R.string.group_manage_admin_view_details_btn)).setSpan(
                                HighlightSpan(
                                    ContextCompat.getColor(
                                        activity,
                                        io.mosavi.android.resource.R.color.friend_color3
                                    )
                                ) {
                                    val had = ChannelMemberRepo.instance.query(
                                        m.conversation.chatId ?: "",
                                        UserManager.getCurrentUserProfile()?.pubkey ?: ""
                                    )
                                    if (had != null) {
                                        Nav3Launcher.launch(
                                            context,
                                            ChannelRoute.CreateOrDetail(
                                                isModify = true, channelId = m.conversation.chatId
                                            ),
                                        )
                                    } else {
                                        Toaster.show(R.string.channel_action_unavailable_after_exit_toast)
                                    }
                                }
                            )
                        )
                        binding.conversationContent.text = fullText
                        binding.conversationContent.movementMethod = textClickableMethod
                        binding.conversationState.setGroupNotificationContent(m.burnProgress)
                        binding.conversationState.visible(m.conversation.isDisappearing)
                        binding.conversationContent.drawableStart(0)
                    } else {
                        binding.conversationState.gone()
                        binding.conversationContent.drawableStart(0)
                        binding.conversationContent.text = m.content
                    }
                }

                is FileConversationMessage -> {
                    if (m.isSelf) {
                        val binding = getBinding<LayoutItemFileMessageEndBinding>()
                        binding.root.setData(m.conversation, m.burnProgress)
                        ItemFileMessageBinding.bind(binding.root).conversationFile.setFileContent(
                            m.fileName, m.fileSize, m.localPath
                        )
                    } else {
                        val binding = getBinding<LayoutItemFileMessageStartBinding>()
                        binding.root.setData(isShowName, m.conversation, m.burnProgress)
                        ItemFileMessageBinding.bind(binding.root).conversationFile.setFileContent(
                            m.fileName, m.fileSize, m.localPath
                        )
                    }
                }

                is GroupCallConversationMessage -> {
                    val binding = getBinding<RecyclerItemConversationRecallBinding>()
                    binding.conversationTag.gone()
                    binding.recallEdit.gone()
                    if (m.callState == ChatCallState.Created) {
                        binding.conversationContent.text =
                            "${m.conversation.userName} ${getStr(R.string.message_inform_group_call_started)}"
                    } else {
                        binding.conversationContent.setText(R.string.message_inform_group_call_ended)
                    }
                    if (m.conversation.isDisappearing) {
                        binding.conversationState.setRecallContent(
                            m.conversation.state, m.burnProgress
                        )
                        binding.conversationState.visible()
                    } else {
                        binding.conversationState.gone()
                    }
                }

                is IncompatibleConversationMessage -> {
                    textRender(m)
                }

                is ChannelCardConversationMessage -> {
                    if (m.isSelf) {
                        val binding = getBinding<RecyclerItemConversationContactCardEndBinding>()
                        binding.root.setData(m.conversation, m.burnProgress)
                        ItemContactCardMessageBinding.bind(binding.root).conversationContactCard.setChannelContent(
                            m.name, m.picture
                        )
                    } else {
                        val binding = getBinding<RecyclerItemConversationContactCardStartBinding>()
                        binding.root.setData(isShowName, m.conversation, m.burnProgress)
                        ItemContactCardMessageBinding.bind(binding.root).conversationContactCard.setChannelContent(
                            m.name, m.picture
                        )
                    }
                }
            }
        }

        onClick(R.id.conversation_avatar) {
            val m = getModel<Any>()
            if (m is IConversationMessage) {
                if (m.conversation.type == MessageType.TEXT_TEAM.value) {
                    Router.with(activity).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Profile.PATH)
                        .putString(RouterMap.Contact.Profile.Params.PUBKEY, m.conversation.pubkey)
                        .putInt(
                            RouterMap.Contact.Profile.Params.TYPE,
                            RouterMap.Conversation.Detail.Type.TEAM
                        ).forward()
                } else Router.with(activity).host(RouterMap.Contact.HOST)
                    .path(RouterMap.Contact.Profile.PATH)
                    .putString(RouterMap.Contact.Profile.Params.PUBKEY, m.conversation.pubkey)
                    .forward()
            }
        }
        onClick(R.id.conversation_quote) {
            val m = getModel<Any>()
            if (m is QuoteConversationMessage) {
                if (m.conversation.deletedAt != null || m.conversation.type == MessageType.RECALL.value) {
                    return@onClick
                }
                val cm = ConversationUtils.toIConversationMessage(m.conversation)
                if (cm.isEmpty()) {
                    return@onClick
                }
                val ic = cm[0]
                if (ic.conversation.type == MessageType.RECALL.value || (ic.conversation.deletedAt
                        ?: 0) > 0L
                ) {
                    return@onClick
                }
                if (ic is TextConversationMessage) {
                    activity.startActivity(
                        ConversationTextPreviewActivity.intent(
                            activity, ic.conversation.id
                        )
                    )
                } else {
                    itemClick(true, ic)
                }
//                fragment.conversationPosition(m.conversation.id)
            }
        }
        onClick(R.id.conversation_preview) {
            val m = getModel<Any>()
            if (m is TextPreviewConversationMessage) {
                m.preview?.url?.let {
                    ChromeUtils.startChromeTab(activity, it)
                }
            }
        }
        onClick(R.id.conversation_state) {
            val m = getModel<Any>()
            if (m is IConversationMessage && m.conversation.state == MessageSendState.FAILED.value) {
                CoroutineScope(Dispatchers.IO).launch {
                    ConversationRepo.instance.queryConversation(m.conversation.id)
                        .catchDBException { e ->
                            L.e(e)
                        }.collect { item ->
                            item?.let { i ->
                                if (fragment?.isChannel() == true && fragment?.isChannelMuted == true) {
                                    Toaster.show(R.string.channel_chat_send_forbidden_all_members_muted)
                                } else {
                                    MessageResendDialogFragment.newInstance().show(
                                        (activity as FragmentActivity).supportFragmentManager,
                                        MessageResendDialogFragment.TAG,
                                        if (fragment?.isGroup() == true) fragment?.pubkey else null,
                                        if (fragment?.isChannel() == true) fragment?.pubkey else null,
                                        i
                                    )
                                }
                            }
                        }
                }
            }
        }
        onClick(R.id.conversation_content) {
            itemClick(false, getModel())
        }
        onClick(R.id.conversation_text) {
            itemClick(false, getModel())
        }
        onLongClick(R.id.conversation_content) {
            MessageWindowManager.pop(
                this@ConversationAdapter,
                getModel<IConversationMessage>(),
                modelPosition,
                findView(R.id.conversation_content)
            )
        }
        onLongClick(R.id.conversation_text) {
            MessageWindowManager.pop(
                this@ConversationAdapter,
                getModel<IConversationMessage>(),
                modelPosition,
                findView(R.id.conversation_text)
            )
        }
        onLongClick(R.id.conversation_avatar) {
            if (fragment?.hasLeft() == false) {
                getModel<IConversationMessage>().conversation.pubkey?.let {
                    if (it != UserManager.getCurrentUserProfile()?.pubkey && (fragment?.isGroup() == true || fragment?.isChannel() == true)) {
                        fragment?.addMention(it)
                    }
                }
            }
        }
        onClick(R.id.conversation_text) {
            itemClick(false, getModel())
        }
        onClick(R.id.recall_edit) {
            val m = getModel<RecallConversationMessage>()
            if (m.conversation.type == MessageType.RECALL.value) { //Recalled message
                CoroutineEventBus.tryPost(m)
            }
        }
    }

    private fun BindingAdapter.BindingViewHolder.itemClick(
        isQuote: Boolean,
        m: IConversationMessage,
    ) {
        when (m) {
            is ImageConversationMessage, is VideoConversationMessage -> {
                if (isQuote) {
                    openSingleMediaPreview(m)
                } else {
                    openMediaPreview(modelPosition)
                }
                if (m is VideoConversationMessage) {
                    AudioPlayer.stopAudio()
                }
            }

            is ContactCardConversationMessage -> {
                openContactCard(m.contactPubkey)
            }

            is VoiceConversationMessage -> {
                if (MossSDK.hasCallingRoom()) {
                    Toaster.show(R.string.video_call_toast_feature_block)
                    return
                }
                playVoice(m, true)
            }

            is CallConversationMessage -> {
                Router.with(activity).host(RouterMap.Call.HOST).path(RouterMap.Call.PATH)
                    .putString(RouterMap.Call.Params.PUBKEY, fragment?.pubkey ?: "")
                    .putString(
                        RouterMap.Call.Params.TYPE, m.msgExtra.chatCallType
                    ).putBoolean(
                        RouterMap.Call.Params.IS_CALLER, true
                    ).forward()
            }

            is GroupCardConversationMessage -> {
                Router.with(activity).host(RouterMap.Contact.HOST)
                    .path(RouterMap.Contact.Group.Info.PATH)
                    .putString(RouterMap.Contact.Group.Params.GROUP_ID, m.groupId)
                    .putString(RouterMap.Contact.Group.Info.Params.GROUP_NAME, m.name)
                    .putString(RouterMap.Contact.Group.Info.Params.GROUP_PICTURE, m.avatar)
                    .putString(
                        RouterMap.Contact.Group.Info.Params.ACTION,
                        RouterMap.Contact.Group.Info.Action.JOIN
                    ).putString(
                        RouterMap.Contact.Group.Info.Params.FROM,
                        RouterMap.Contact.Group.Info.From.CARD
                    ).putLong(
                        RouterMap.Contact.Group.Info.Params.CREATED_AT, m.createdAt
                    ).putString(RouterMap.Contact.Group.Info.Params.SHARED_PUB_KEY, m.sharedPubkey)
                    .putString(RouterMap.Contact.Group.Info.Params.VERSION, m.version)
                    .putString(RouterMap.Contact.Group.Info.Params.SIG, m.sig).forward()
            }

            is FileConversationMessage -> {
                when (m.localPath) {
                    null -> {
                        m.localPath = MESSAGE_FILE_LOADING
                        downloadFile(m)
                    }

                    MESSAGE_FILE_LOADING -> {}

                    else -> {
                        if (m.localPath?.startsWith("http") == true) {
                            m.localPath = MESSAGE_FILE_LOADING
                            downloadFile(m)
                        } else {
                            openFile(m)
                        }
                    }
                }
            }

            is ChannelCardConversationMessage -> {
                val channelId = m.channelId
                if (channelId.isNullOrEmpty()) return
                Router.with(activity).host(RouterMap.Contact.Channel.HOST)
                    .putString(RouterMap.Contact.Channel.Params.CHANNEL_ID, channelId)
                    .forward()
            }
        }
    }

    private fun openFile(m: FileConversationMessage) {
        try {
            activity.startActivity(
                ConversationFileActivity.intent(
                    activity, m.fileName, m.localPath, m.fileSize
                )
            )
        } catch (e: Exception) {
            L.e(e)
            activity.showLoadingDialog()
            downloadFile(m)
            return
        }
    }

    private fun downloadFile(m: FileConversationMessage) {
        updatePosition(m)
        val extra = m.conversation.extra?.fromJson<MessageExtra>()
        m.conversation.plaintext?.let {
            val lp = FileCacheManager.getLocalPath(it)
            if (lp != null) {
                extra?.let { ex ->
                    activity.dismissLoadingDialog()
                    ex.localUri = lp
                    ConversationRepo.instance.updateExtra(
                        m.conversation.id, ex.toJson()
                    )
                }
                return@let
            }


            FileSaver.saveEncryptedFileDirect(
                activity, m.getFilePath() ?: "", m.fileKey, onSuccess = { path ->
                    extra?.let { ex ->
                        activity.dismissLoadingDialog()
                        ex.localUri = path
                        FileCacheManager.writeFileMap(it, path)
                        ConversationRepo.instance.updateExtra(
                            m.conversation.id, ex.toJson()
                        )
                    }
                }, onError = {
                    activity.runOnUiThread {
                        activity.dismissLoadingDialog()
                        Toaster.show(getStr(io.mosavi.android.base.R.string.file_preview_download_failed))
                        m.localPath = null
                        updatePosition(m)
                    }
                }, onProgress = { _, _, _ -> }, displayName = extra?.fileName
            )
        }
    }

    private fun playVoice(m: VoiceConversationMessage, fromUi: Boolean = false) {
        val content = m.conversation.plaintext
        if (!content.isNullOrEmpty()) {
            if (m.mediaExtra?.isListened == false) {
                m.mediaExtra.isListened = true
                ConversationRepo.instance.updateVoiceExtra(
                    m.conversation.id, m.mediaExtra.toJson()
                )
            }
            if (m.playState == VoiceConversationMessage.PLAYING) {
                m.seek = AudioPlayer.pauseAudio()
                m.playState = VoiceConversationMessage.FINISHED
                updatePosition(m)
                playNextVoice(m, fromUi)
            } else {
                AudioPlayer.downloadAndPlay(content, m.seek, m.mediaExtra?.fileKey, onFinish = {
                    m.seek = 0
                    m.playState = VoiceConversationMessage.FINISHED
                    updatePosition(m)
                    playNextVoice(m, false)
                }, onSuccess = {
                    m.playState = VoiceConversationMessage.PLAYING
                    updatePosition(m)
                })
            }
        }
    }

    private fun playNextVoice(m: VoiceConversationMessage, pauseFromUi: Boolean) {
        if (m.isSelf) {
            return
        }
        adapter.models?.find {
            it is VoiceConversationMessage && it != m && !it.isSelf && (it.conversation.createdAt
                ?: 0) >= (m.conversation.createdAt ?: 0)
        }?.let {
            if (it is VoiceConversationMessage && !pauseFromUi) {
                if (it.mediaExtra?.isListened == false) {
                    playVoice(it)
                }
            }
        }
    }

    fun cancelPlayVoice(position: Int) {
        var m: VoiceConversationMessage? = null
        adapter.models?.forEachIndexed { i, item ->
            if (i == position && item is VoiceConversationMessage) {
                m = item
                m.playState = VoiceConversationMessage.FINISHED
            }
        }
        if (m != null) {
            updatePosition(m)
        }
    }

    fun cancelAllPlayVoice() {
        try {
            AudioPlayer.stopAudio()
            val voiceMessages = ArrayList<VoiceConversationMessage>()
            adapter.models?.forEachIndexed { i, item ->
                if (item is VoiceConversationMessage) {
                    if (item.playState != VoiceConversationMessage.FINISHED) {
                        item.playState = VoiceConversationMessage.FINISHED
                        voiceMessages.add(item)
                    }
                }
            }
            if (voiceMessages.isNotEmpty()) {
                voiceMessages.forEach {
                    updatePosition(it)
                }
            }
        } catch (e: Exception) {
            L.e(e)
        }
    }

    private fun openContactCard(pubkey: String?) {
        Router.with(activity).host(RouterMap.Contact.HOST).path(RouterMap.Contact.Profile.PATH)
            .putString(
                RouterMap.Contact.Profile.Params.PUBKEY, pubkey
            ).forward()
    }

    private fun BindingAdapter.BindingViewHolder.textRender(m: TextConversationMessage) {
        if (m.isSelf) {
            val binding = getBinding<RecyclerItemConversationTextMessageEndBinding>()
            setConversationContent(
                ItemTextMessageEndBinding.bind(binding.root).conversationText, m
            )
            binding.root.setData(m.conversation, m.burnProgress)
        } else {
            val binding = getBinding<RecyclerItemConversationTextMessageStartBinding>()
            setConversationContent(
                ItemTextMessageStartBinding.bind(binding.root).conversationText, m
            )
            binding.root.setData(isShowName, m.conversation, m.burnProgress)
        }
    }

    private fun calculateContentMaxWidth(): Int {
        // Get the screen width
        val screenWidth = activity.resources.displayMetrics.widthPixels
        // Avatar width + spacing right of the avatar + left padding
        val leftMargin = (38 + 12 + 12).dp2px()
        // Compute the available width for MoreTextView
        val maxWidth = screenWidth - leftMargin - 54.dp2px()
        return maxWidth
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setConversationContent(
        conversationContent: ListMoreTextView, m: TextConversationMessage
    ) {
        val gesture = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                activity.startActivity(
                    ConversationTextPreviewActivity.intent(
                        activity, m.conversation.id
                    )
                )
                return true
            }
        })
        if (m is TeamConversationMessage) {
            conversationContent.setMoreCanFold(false)
        } else {
            conversationContent.maxWidth = contentMaxWidth
            conversationContent.setShowMaxLines(chatMessageConfig.maxDisplayedTextLines)
            conversationContent.setFoldLines(chatMessageConfig.maxFoldedTextLines)
        }
        conversationContent.textSize = textSize
        conversationContent.text = m.getRichMessage(weakActivity)
        conversationContent.setCompoundDrawablesRelativeWithIntrinsicBounds(
            0, 0, 0, 0
        )
        conversationContent.movementMethod = textClickableMethod
        conversationContent.tag = gesture
        conversationContent.setOnTouchListener { _, event ->
            gesture.onTouchEvent(event)
        }
        conversationContent.setOnAllSpanClickListener(object : MyClickSpan.OnAllSpanClickListener {
            override fun onClick(widget: View?) {
                activity.startActivity(
                    ConversationTextPreviewActivity.intent(
                        activity, m.conversation.id
                    )
                )
            }
        })
    }

    fun openMediaPreview(position: Int, isMute: Boolean = false) {
        ImagePreviewManager.preview(
            activity, position, isMute, ConversationUtils.toImagePreview(adapter.models),
            historyLoader = ConversationUtils.mediaHistoryLoader
        )
    }

    private fun openSingleMediaPreview(m: IConversationMessage) {
        ImagePreviewManager.preview(
            activity, ConversationUtils.toImagePreview(listOf(m)),
            historyLoader = ConversationUtils.mediaHistoryLoader
        )
    }

    fun changeTextSize(textSize: Float) {
        this.textSize = textSize
        adapter.notifyItemRangeChanged(0, adapter.models?.size ?: 0)
    }

    /**
     * Filters out items already in the list, so the same message / date label isn't inserted twice by multiple rendering paths
     * (incremental onCreate / batched firstLoad):
     * - main messages are deduped by conversation.id;
     * - date labels (DateConversationMessage) are deduped by content (consistent with addPosition; only one per date string
     *   is kept across the whole list);
     * - quote bubbles (QuoteConversationMessage) share the id of their main message and are let through without dedup.
     */
    private fun dedupAgainstExisting(
        data: List<Any>?,
        models: List<Any?>? = adapter.models,
    ): List<Any>? {
        if (data.isNullOrEmpty() || models.isNullOrEmpty()) return data
        // Build dedup keys in a single pass: main message id set + date content set. Quote bubbles borrow the parent id and are skipped.
        val existingIds = HashSet<String>()
        val existingDates = HashSet<String>()
        models.forEach {
            when (it) {
                is DateConversationMessage -> existingDates.add(it.content)
                is QuoteConversationMessage -> {}
                is IConversationMessage -> it.conversation.id?.let(existingIds::add)
            }
        }
        if (existingIds.isEmpty() && existingDates.isEmpty()) return data
        return data.filterNot {
            when (it) {
                is DateConversationMessage -> it.content in existingDates
                is QuoteConversationMessage -> false
                is IConversationMessage -> it.conversation.id in existingIds
                else -> false
            }
        }
    }

    fun addMore(position: Int, data: List<Any>?) {
        adapter.addModels(dedupAgainstExisting(data), false, position)
    }

    fun addMore(data: List<Any>?) {
        adapter.addModels(dedupAgainstExisting(data), false)
    }

    fun addPosition(data: List<Any>) {
        val existingModels = adapter.models ?: run {
            adapter.addModels(data.reversed(), false)
            return
        }

        // 1. Dedupe and extract the new IConversationMessage items (shares dedupAgainstExisting with addMore:
        //    main by id, dates by content, quote bubbles let through)
        val newMessages = dedupAgainstExisting(data, existingModels)
            .orEmpty()
            .filterIsInstance<IConversationMessage>()
            .toMutableList()
        if (newMessages.isEmpty()) return

        // 4. If a QuoteMessage is included, put DateMessages last and reverse the other messages
        val hasQuote = newMessages.any { it is QuoteConversationMessage }
        val (dateMessages, otherMessages) = newMessages.partition { it is DateConversationMessage }

        val messagesToInsert = if (hasQuote) {
            otherMessages.reversed() + dateMessages
        } else {
            newMessages
        }

        // 5. Insertion sort (by insertedAt)
        for (msg in messagesToInsert) {
            val insertIndex = existingModels.toMutableList().indexOfLast {
                it is IConversationMessage && (msg.conversation.insertedAt
                    ?: 0) > (it.conversation.insertedAt ?: 0)
            }.let { if (it == -1) 0 else it + 1 }
            // Only animation=true uses notifyItemRangeInserted (false triggers a full notifyDataSetChanged),
            // avoiding rebind flicker of other image/video messages when sending/receiving regular messages
            adapter.addModels(listOf(msg), true, insertIndex)
        }
    }

    fun getRecentPosition(): Int {
        return adapter.models?.size?.minus(1) ?: 0
    }

    fun addByPosition(data: List<Any>) {
        val models = adapter.models ?: run {
            adapter.addModels(data, false)
            return
        }
        val id = data.firstNotNullOfOrNull {
            if (it is IConversationMessage) {
                if (it.conversation.parentId != null) {
                    it.conversation.parentId
                } else {
                    it.conversation.id
                }
            } else null
        }
        val anchor = models.indexOfFirst {
            it is IConversationMessage && id == it.conversation.id
        }
        if (anchor == -1) return
        // Targeted insert after the anchor: in BRV 1.6.1, addModels only uses notifyItemRangeInserted when the second param animation is true
        // (false triggers a full notifyDataSetChanged refresh);
        // use true to avoid rebind flicker of other image/video messages. The rv.post attached to the true branch
        // only calls invalidateItemDecorations to redraw dividers and has no scrolling side effects.
        adapter.addModels(data, true, anchor + 1)
    }

    fun update(update: List<Any>) {
        val newItem = update.getOrNull(0)
        val original = adapter.models?.toList() ?: return
        val mutable = adapter.mutable
        var deleteQuotePosition = -1
        val changed = mutableListOf<Int>()
        original.forEachIndexed { i, item ->
            if (item is IConversationMessage && newItem is IConversationMessage) {
                if (item.conversation.id == newItem.conversation.id || item.conversation.id == newItem.conversation.tempId) {
                    if (newItem.conversation.type == MessageType.RECALL.value && item is QuoteConversationMessage) {
                        val quoteContent = item.quoteContent.copy(
                            text = getStr(R.string.chat_quoted_recalled),
                            mediaUrl = null,
                            fileKey = null
                        )
                        item.quoteContent = quoteContent
                        item.conversation.type = MessageType.RECALL.value
                        changed.add(i)
                    } else {
                        if (item.isSelf == newItem.isSelf && item !is DateConversationMessage) {
                            if (item !is QuoteConversationMessage && item !is RecallConversationMessage) {
                                mutable[i] = newItem
                                changed.add(i)
                            }
                            val nqp = i + 1
                            if (newItem.conversation.type == MessageType.RECALL.value && original.getOrNull(
                                    nqp
                                ) is QuoteConversationMessage
                            ) {
                                deleteQuotePosition = nqp
                            }
                        }
                    }
                } else if (newItem.conversation.id != item.conversation.id && item is VoiceConversationMessage) {
                    item.playState = VoiceConversationMessage.FINISHED
                    changed.add(i)
                }
            }
        }
        // Only refresh items that actually changed, avoiding a full notifyDataSetChanged that makes other image messages flicker on rebind
        changed.forEach { adapter.notifyItemChanged(it) }
        if (deleteQuotePosition in original.indices) {
            mutable.removeAt(deleteQuotePosition)
            adapter.notifyItemRemoved(deleteQuotePosition)
        }
    }

    fun updatePosition(m: IConversationMessage) {
        update(listOf(m))
    }

    fun delete(ids: List<String>) {
        if (ids.isEmpty()) {
            return
        }
        val idSet = ids.toHashSet()
        val datas = mutableListOf<Any?>()
        adapter.models?.forEach { item ->
            if (item is IConversationMessage) {
                // The reply message owning the quote bubble was itself deleted -> remove the quote bubble
                if (item is QuoteConversationMessage && item.id in idSet) {
                    return@forEach
                }
                if (item.conversation.id in idSet) {
                    if (item is QuoteConversationMessage) {
                        val quoteContent = item.quoteContent.copy(
                            text = getStr(R.string.chat_quoted_deleted),
                            mediaUrl = null,
                            fileKey = null
                        )
                        item.quoteContent = quoteContent
                        item.conversation.deletedAt = MossSDK.getTimestamp()
                        datas.add(item)
                    }
                    // A regular message bubble was deleted -> remove it by not adding it to the new list
                    return@forEach
                }
                datas.add(item)
            } else {
                datas.add(item)
            }
        }
        adapter.models = datas
    }

    fun updateTargetAvatar(pubkey: Pubkey?, avatarUrl: String?) {
        if (pubkey == null) return
        val changed = mutableListOf<Int>()
        adapter.models?.forEachIndexed { i, item ->
            // Skip if the avatar URL is unchanged: avoids needless flicker from rebinding/reloading/fading in the same URL
            if (item is IConversationMessage && item.conversation.pubkey == pubkey &&
                item.conversation.userAvatar != avatarUrl
            ) {
                item.conversation.userAvatar = avatarUrl
                changed.add(i)
            }
        }
        // Only refresh items that actually changed, avoiding a full notifyDataSetChanged that makes other image messages flicker on rebind
        changed.forEach { adapter.notifyItemChanged(it) }
    }

    fun updateShowName(isShowName: Boolean) {
        if (this.isShowName == isShowName) return
        this.isShowName = isShowName
        adapter.notifyDataSetChanged()
    }

    fun updateTargetCountdown(message: BurnCountdownMessage) {
        adapter.models?.forEachIndexed { index, any ->
            if (any is IConversationMessage? && any?.conversation?.id == message.msgId) {
                any.let {
                    any.conversation.burnAt = message.burnAt
                    val time = message.burnAt - message.time
                    val ttl = BigDecimal(any.ttl)
                    if (time > 0 && ttl > BigDecimal.ZERO) {
                        any.burnProgress = (BigDecimal.ONE - BigDecimal(time).divide(
                            ttl, 2, RoundingMode.HALF_UP
                        )).toDouble()
                        adapter.notifyItemChanged(
                            index, UpdateBurnProgress(index, any.burnProgress)
                        )
                    }
                }
            }
        }
    }

    fun getModelSize(): Int {
        return adapter.models?.size ?: 0
    }

    fun clearModels() {
        adapter.models = null
    }

    fun getModels(): List<Any?>? {
        return adapter.models
    }

    fun addOnBindViewHolders(listener: OnBindViewHolderListener) {
        adapter.onBindViewHolders.add(listener)
    }
}
