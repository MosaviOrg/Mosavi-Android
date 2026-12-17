package io.mosavi.android.home.util

import android.content.Context
import android.icu.util.TimeUnit
import android.net.Uri
import com.drake.spannable.addSpan
import com.drake.spannable.setSpan
import com.drake.spannable.span.ColorSpan
import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.manager.DBOperatorManager.addSendChannelMessageEvent
import io.mosavi.android.base.manager.GroupOperateManager
import io.mosavi.android.base.manager.RelaySubscribeManager
import io.mosavi.android.base.manager.RepairManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.base.util.MossMediaRef
import io.mosavi.android.base.util.RegexUtil
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.home.R
import io.mosavi.android.home.data.ConversationRepository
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
import io.mosavi.android.home.model.QuoteContent
import io.mosavi.android.home.model.QuoteConversationMessage
import io.mosavi.android.home.model.RecallConversationMessage
import io.mosavi.android.home.model.TeamConversationMessage
import io.mosavi.android.home.model.TeamMixedImageData
import io.mosavi.android.home.model.TextConversationMessage
import io.mosavi.android.home.model.TextPreviewConversationMessage
import io.mosavi.android.home.model.VideoConversationMessage
import io.mosavi.android.home.model.VoiceConversationMessage
import io.mosavi.android.media_preview.ImagePreviewManager
import io.mosavi.android.media_preview.model.PreviewBean
import io.mosavi.android.media_preview.uploader.observeStatus
import io.mosavi.android.media_preview.uploader.upload
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.BurnCache
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.dto.ConversationItemDto
import io.mosavi.android.sdk.model.dto.ConversationRoomItemDto
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.BurnChatType
import io.mosavi.android.sdk.model.req.BurnConfigReq
import io.mosavi.android.sdk.model.req.FilePurpose
import io.mosavi.android.sdk.model.res.FileUploadRes
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.model.schema.GroupMessageExtension
import io.mosavi.android.sdk.net.http.ApiHttpException
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.data.nip.Nip04
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.nostr.data.utils.Sha256Utils
import io.mosavi.android.sdk.nostr.model.BurnData
import io.mosavi.android.sdk.nostr.model.BurnState
import io.mosavi.android.sdk.nostr.model.BurnTTLConfig
import io.mosavi.android.sdk.nostr.model.CallType
import io.mosavi.android.sdk.nostr.model.ChannelShare
import io.mosavi.android.sdk.nostr.model.ChatCallState
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.GROUP_MENTION_ALL_KEY
import io.mosavi.android.sdk.nostr.model.GroupNotification
import io.mosavi.android.sdk.nostr.model.GroupNotificationType
import io.mosavi.android.sdk.nostr.model.Keys
import io.mosavi.android.sdk.nostr.model.MessageExtra
import io.mosavi.android.sdk.nostr.model.MessageSendState
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.nostr.model.ShareGroup
import io.mosavi.android.sdk.nostr.model.Tag
import io.mosavi.android.sdk.nostr.model.TagType
import io.mosavi.android.sdk.nostr.model.VoiceExtra
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomMetadataRepo
import io.mosavi.android.sdk.repo.normal.GroupKeyRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.GroupMessageExtensionRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.TimeUtils
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.sdk.util.toJson
import io.mosavi.android.service_interface.conversation.ForwardMessageParam
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode

object ConversationUtils {

    fun toQuoteInputContent(dto: ConversationItemDto): String {
        val name = dto.userName
        return "$name:${toAbridgeMsg(dto)}"
    }

    fun toHomeContent(dto: ConversationRoomItemDto): Pair<CharSequence, MessageSendState> {
        val prefix: CharSequence
        val draft = DraftManager.get(dto.id)
        var state = MessageSendState.SUCCESS
        if (dto.isRequest) {
            prefix = "[${getStr(R.string.message_tag_alarm_join_request)}]".setSpan(
                ColorSpan(
                    MossSDK.getContext().getColor(io.mosavi.android.resource.R.color.error_6)
                )
            ).addSpan(toAbridgeMsg(dto))
        } else if (dto.isMention) {
            prefix = "[${getStr(R.string.message_tag_alarm_mentioned)}]".setSpan(
                ColorSpan(
                    MossSDK.getContext().getColor(io.mosavi.android.resource.R.color.error_6)
                )
            ).addSpan(toAbridgeMsg(dto))
        } else if (dto.isNotice) {
            val noticeLabel = if (dto.chatType == ConversationRoomType.CHANNEL.value) {
                getStr(R.string.channel_profile_announcement_entry_label)
            } else {
                getStr(R.string.message_tag_alarm_group_notice)
            }
            prefix = "[$noticeLabel]".setSpan(
                ColorSpan(
                    MossSDK.getContext().getColor(io.mosavi.android.resource.R.color.error_6)
                )
            ).addSpan(toAbridgeMsg(dto))
        } else if (draft != null) {
            prefix = "[${getStr(R.string.message_tag_drafts)}]".setSpan(
                ColorSpan(
                    MossSDK.getContext().getColor(io.mosavi.android.resource.R.color.error_6)
                )
            ).addSpan((if (dto.count > 0 && dto.isMute) "[${dto.count}] " else ""))
                .addSpan(draft.content.toString())
        } else {
            prefix = toAbridgeMsg(dto)
            state = MessageSendState.valueOf(dto.state)
        }
        return Pair(prefix, state)
    }

    private fun toAbridgeMsg(dto: ConversationItemDto): CharSequence {
        var result: CharSequence = ""
        markUnsupportedAsIncompatible(dto)
        if (dto.incompatible) {
            result = dto.plaintext.toString()
        } else {
            when (MessageType.valueOf(dto.type)) {
                MessageType.TEXT, MessageType.TEXT_TEAM, MessageType.BURN_STATE -> {
                    result = dto.plaintext.toString()
                }

                MessageType.START_CHAT_HINT, MessageType.BLOCKED_HINT, MessageType.DELETED_HINT, MessageType.GREETING_HINT, MessageType.GREETING -> {
                    result = dto.plaintext.toString()
                }

                MessageType.IMAGE -> {
                    result = "[${getStr(io.mosavi.android.base.R.string.message_tag_photo)}]"
                }

                MessageType.VIDEO -> {
                    result = "[${getStr(io.mosavi.android.base.R.string.message_tag_video)}]"
                }

                MessageType.CONTACT_CARD -> {
                    result = "[${getStr(R.string.message_tag_contact)}]"
                }

                MessageType.RECALL -> {
                    result = if (dto is ConversationRoomItemDto) {
                        if (isSelfMessage(dto)) getStr(R.string.message_recall_inform_self)
                        else "${dto.senderName} ${getStr(R.string.message_recall_inform_other)}"
                    } else {
                        if (isSelfMessage(dto)) getStr(R.string.message_recall_inform_self)
                        else "${dto.userName} ${getStr(R.string.message_recall_inform_other)}"
                    }

                }

                MessageType.VOICE -> {
                    val extra = getVoiceExtra(dto.extra)
                    val duration = extra?.duration?.div(1000)
                    val c =
                        "[${getStr(io.mosavi.android.base.R.string.message_tag_audio)}] $duration\""
                    result = if (!isSelfMessage(dto) && extra?.isListened == false) {
                        c.setSpan(
                            ColorSpan(
                                MossSDK.getContext()
                                    .getColor(io.mosavi.android.resource.R.color.error_6)
                            )
                        )
                    } else {
                        c
                    }
                }

                MessageType.CALL -> {
                    dto.extra?.fromJson<MessageExtra>()?.let {
                        result = when (it.chatCallType) {
                            CallType.VIDEO.value -> {
                                "[${getStr(io.mosavi.android.base.R.string.message_tag_video_call)}]"
                            }

                            CallType.VOICE.value -> {
                                "[${getStr(io.mosavi.android.base.R.string.message_tag_voice_call)}]"
                            }

                            else -> {
                                ""
                            }
                        }
                    } ?: run {
                        result = ""
                    }
                }

                MessageType.GROUP_CARD -> {
                    result = "[${getStr(R.string.message_tag_group_card)}]"
                }

                MessageType.GROUP_NOTIFICATION -> {
                    val pair = groupNotificationToContent(dto)
                    result = pair.second
                }

                MessageType.EMOJI -> {
                    result = ""
                }

                MessageType.FILE -> {
                    dto.extra?.fromJson<MessageExtra>()?.let {
                        result = "[${getStr(R.string.message_tag_file)}]" + it.fileName

                    } ?: run {
                        result = "[${getStr(R.string.message_tag_file)}]"
                    }
                }

                MessageType.GROUP_CALL -> {
                    // Handled by ConversationRoomItemDto below
                }

                null -> {
                    result = if (dto.plaintext == null) "" else dto.plaintext.toString()
                }

                MessageType.CHANNEL_CARD -> {
                    result = "[${getStr(R.string.message_tag_channel_card)}]"
                }
            }
        }
        if (dto is ConversationRoomItemDto) {
            if (dto.type == MessageType.GROUP_CALL.value) {
                dto.extra?.fromJson<MessageExtra>()?.let {
                    result = if (it.chatCallState == ChatCallState.Created.name.lowercase()) {
                        val me = UserManager.getCurrentUserProfile()
                        if (dto.pubkey == me?.pubkey) {
                            "${me?.getShowName()} ${getStr(R.string.message_inform_group_call_started)}"
                        } else {
                            "${dto.senderName} ${getStr(R.string.message_inform_group_call_started)}"
                        }
                    } else {
                        getStr(R.string.message_inform_group_call_ended)
                    }
                }
            } else if ((dto.chatType == ConversationRoomType.PRIVATE_GROUP.value || dto.chatType == ConversationRoomType.CHANNEL.value) && dto.type != MessageType.GROUP_NOTIFICATION.value && dto.type != MessageType.BURN_STATE.value && dto.type != MessageType.RECALL.value) {
                result =
                    if (result.isNotEmpty() && dto.pubkey != UserManager.getCurrentUserProfile()?.pubkey) {
                        val name = if (dto.senderName?.isNotEmpty() == true) {
                            dto.senderName
                        } else {
                            EncodingUtils.pubkeyShortKey(dto.pubkey)
                        }
                        "$name:".addSpan(result)
                    } else result
            }
            result = (if (dto.count > 0 && dto.isMute) "[${dto.count}] " else "").addSpan(result)
        }
        return result
    }

    fun toImagePreview(data: List<Any?>?): List<PreviewBean> {
        val res = mutableListOf<PreviewBean>()
        data?.forEach {
            val b = PreviewBean()
            when (it) {
                is ImageConversationMessage -> {
                    b.type = PreviewBean.IMAGE
                    b.imgRef = it.imageRef()
                    b.coverRef = it.thumbRef()
                    b.forwardContext = it.conversation.toForwardParamOrNull()
                    b.msgId = it.conversation.id
                    b.roomId = it.conversation.chatId
                    b.createdAt = it.conversation.createdAt ?: 0
                    res.add(b)
                }

                is VideoConversationMessage -> {
                    b.type = PreviewBean.VIDEO
                    b.videoRef = it.videoRef()
                    b.coverRef = it.coverRef()
                    b.forwardContext = it.conversation.toForwardParamOrNull()
                    b.msgId = it.conversation.id
                    b.roomId = it.conversation.chatId
                    b.createdAt = it.conversation.createdAt ?: 0
                    b.durationMs = it.mediaExtra?.duration
                    res.add(b)
                }

                else -> {
                    b.type = PreviewBean.NONE
                    res.add(b)
                }
            }
        }
        return res
    }

    /**
     * Fetches an earlier/later page of images and videos for a conversation: used when the full-size preview reaches an edge and when the grid aggregation page pages.
     * Passed to [io.mosavi.android.media_preview.ImagePreviewManager.preview] only from the conversation entry;
     * other entries (Moments, etc.) don't pass it, so the preview page keeps its original fixed list.
     */
    val mediaHistoryLoader =
        ImagePreviewManager.MediaHistoryLoader { roomId, createdAt, older, size ->
            val items = ConversationRepo.instance.queryMediaItemDtos(
                roomId, createdAt, size, older
            ).orEmpty()
            // When paging backward, SQL returns in descending order; reverse to chronological order before appending to the preview list.
            val ordered = if (older) items.asReversed() else items
            toImagePreview(ordered.flatMap { toIConversationMessage(it) })
        }

    private fun ConversationItemDto.toForwardParamOrNull(): ForwardMessageParam? {
        if (state != MessageSendState.SUCCESS.value) return null
        return ForwardMessageParam(
            plaintext = plaintext.orEmpty(),
            type = type ?: return null,
            extraJson = extra,
            burnAt = burnAt,
        )
    }

    fun toTeamImagePreview(data: List<TeamMixedImageData>): List<PreviewBean> {
        val res = mutableListOf<PreviewBean>()
        data.forEach {
            val b = PreviewBean()
            b.type = PreviewBean.IMAGE
            b.imgRef = MossMediaRef(it.imageUrl, null, false)
            b.coverRef = MossMediaRef(it.imageUrl, null, false)
            res.add(b)
        }
        return res
    }

    fun convertMessage(
        it: List<ConversationItemDto>,
        lastTimeCreatedAt: Long? = null,
    ): MutableList<Any>? {
        try {
            val data = mutableListOf<Any>()
            it.forEachIndexed { index, i ->
                if (index > 0) {
                    val curTime = i.createdAt
                    val forward = it[index - 1]
                    val forwardTime = forward.createdAt
                    if (!TimeUtils.oneDayAround(curTime ?: 0, forwardTime ?: 0)) {
                        data.add(DateConversationMessage(TimeUtils.messageDate(curTime), i))
                    }
                }
                data.addAll(toIConversationMessage(i))
            }
            if (it.isNotEmpty() && it.size < ConversationRepo.DEFAULT_PAGE_SIZE) {
                if (lastTimeCreatedAt != null) {
                    val first = it.first()
                    val currentDate = TimeUtils.messageDate(first.createdAt)
                    val lastTimeDate = TimeUtils.messageDate(lastTimeCreatedAt)
                    if (currentDate != lastTimeDate) {
                        data.add(
                            0,
                            DateConversationMessage(TimeUtils.messageDate(first.createdAt), first)
                        )
                    }
                } else {
                    val first = it.first()
                    data.add(
                        0, DateConversationMessage(TimeUtils.messageDate(first.createdAt), first)
                    )
                }
            }
            return data

        } catch (e: Exception) {
            L.e(e)
        }
        return null
    }

    fun addDateMessage(
        recentlyMsg: ConversationItemDto?,
        newMsg: ConversationItemDto,
    ): DateConversationMessage? {
        val recent = recentlyMsg?.createdAt
        val new = newMsg.createdAt
        if (!TimeUtils.oneDayAround(recent ?: 0, new ?: 0)) {
            return DateConversationMessage(TimeUtils.messageDate(new), newMsg)
        }
        return null
    }

    private fun hasQuoteType(dto: ConversationItemDto): Boolean {
        return dto.type != MessageType.BLOCKED_HINT.value && dto.type != MessageType.DELETED_HINT.value
    }

    fun toIConversationMessage(dto: ConversationItemDto): List<IConversationMessage> {
        val result = mutableListOf<IConversationMessage>()
        val isSelf = isSelfMessage(dto)
        markUnsupportedAsIncompatible(dto)
        if (dto.incompatible) {
            result.add(IncompatibleConversationMessage(isSelf, dto))
        } else {
            val type = messageType(dto)
            when (type) {
                MessageType.TEXT -> {
                    result.add(TextConversationMessage(isSelf, dto))
                }

                MessageType.IMAGE -> {
                    result.add(
                        ImageConversationMessage(
                            isSelf, dto, getMessageExtra(dto.extra, dto.type)
                        )
                    )
                }

                MessageType.VIDEO -> {
                    result.add(
                        VideoConversationMessage(isSelf, dto, getMessageExtra(dto.extra, dto.type))
                    )
                }

                MessageType.CONTACT_CARD -> {
                    val pk = EncodingUtils.npubNostrUriToNpubHex(dto.plaintext)
                    val c = UserMetadataRepo.instance.safeQuery(pk)
                    result.add(
                        ContactCardConversationMessage(
                            isSelf, dto, pk, c?.getShowName(), c?.picture
                        )
                    )
                }

                MessageType.RECALL -> {
                    result.add(RecallConversationMessage(isSelf, dto))
                }

                MessageType.GROUP_CARD -> {
                    val c = dto.plaintext?.fromJson<ShareGroup>()
                    val shareUserName =
                        UserMetadataRepo.instance.safeQuery(c?.sharedPubkey)
                            ?.getRealName()
                    result.add(
                        GroupCardConversationMessage(
                            isSelf,
                            dto,
                            c?.groupId,
                            c?.name,
                            c?.picture,
                            c?.sig,
                            c?.createdAt,
                            c?.sharedPubkey,
                            shareUserName,
                            c?.version
                        )
                    )
                }

                MessageType.CALL -> {
                    dto.extra?.fromJson<MessageExtra>()?.let {
                        val callerSelf = it.caller == UserManager.getCurrentUserProfile()?.pubkey
                        val u = UserMetadataRepo.instance.safeQuery(it.caller)
                        dto.pubkey = it.caller
                        dto.userName = u?.getShowName()
                        dto.userAvatar = u?.picture
                        result.add(CallConversationMessage(callerSelf, dto, it))
                    }
                }

                MessageType.EMOJI -> {
                    // EMOJI needs no handling
                }

                MessageType.GREETING -> {
                    result.add(GreetingConversationMessage(isSelf, dto))
                }

                MessageType.GREETING_HINT -> {
                    result.add(GreetingHintConversationMessage(isSelf, dto))
                }

                MessageType.START_CHAT_HINT -> {
                    result.add(ChatStartConversationMessage(isSelf, dto))
                }

                MessageType.BLOCKED_HINT -> {
                    result.add(BlockConversationMessage(dto))
                }

                MessageType.DELETED_HINT -> {
                    result.add(DeletedConversationMessage(dto))
                }

                MessageType.VOICE -> {
                    result.add(
                        VoiceConversationMessage(
                            isSelf,
                            dto,
                            getVoiceExtra(dto.extra),
                            0,
                            VoiceConversationMessage.FINISHED
                        )
                    )
                }

                MessageType.GROUP_NOTIFICATION -> {
                    val pair = groupNotificationToContent(dto)
                    pair.first?.let {
                        result.add(
                            GroupNotificationConversationMessage(
                                isSelf, dto, it, pair.second
                            )
                        )
                    }
                }

                MessageType.FILE -> {
                    // Handled by toConversationMessage below
                }

                MessageType.GROUP_CALL -> {
                    dto.extra?.fromJson<MessageExtra>()?.let {
                        if (it.chatCallState == ChatCallState.Created.name.lowercase()) {
                            result.add(
                                GroupCallConversationMessage(
                                    dto, ChatCallState.Created
                                )
                            )
                        } else {
                            result.add(
                                GroupCallConversationMessage(
                                    dto, ChatCallState.Ended
                                )
                            )
                        }
                    }
                }

                MessageType.BURN_STATE -> {
                    result.add(RecallConversationMessage(isSelf, dto))
                }

                MessageType.TEXT_TEAM -> {
                    result.add(
                        TeamConversationMessage(
                            RegexUtil.containsImageUrl(dto.plaintext ?: ""), isSelf, dto
                        )
                    )
                }

                MessageType.CHANNEL_CARD -> {
                    val c = dto.plaintext?.fromJson<ChannelShare>()
                    result.add(
                        ChannelCardConversationMessage(
                            isSelf, dto, c?.channelId, c?.name, c?.picture
                        )
                    )
                }
            }
            toConversationMessage(type, dto, result, isSelf)
        }
        result.forEach { item ->
            val burnAt = item.conversation.burnAt
            if (burnAt != null && burnAt > 0) {
                item.conversation.extra?.fromJson<MessageExtra>()?.ttl?.let { ttl ->
                    if (burnAt > ttl) { //Compute the disappearing message countdown progress
                        val time = burnAt - MossSDK.getTimestamp()
                        val ttlBigDecimal = BigDecimal(ttl)
                        if (time > 0 && ttlBigDecimal > BigDecimal.ZERO) {
                            item.burnProgress = (BigDecimal.ONE - BigDecimal(time).divide(
                                ttlBigDecimal, 2, RoundingMode.HALF_UP
                            )).toDouble()
                        }
                    }
                }
            }
        }
        val hasQuoteType = hasQuoteType(dto) && dto.type != MessageType.RECALL.value
        if (dto.parentId?.isNotEmpty() == true && hasQuoteType) {
            ConversationRepo.instance.safeQueryConversationItemDto(dto.parentId)?.let {
                if (it.id == null) {
                    // TODO Quoted messages in history may not be synced locally yet
                } else {
                    it.insertedAt = dto.insertedAt
                    val triple = adapterItemQuoteContent(it)
                    result.add(QuoteConversationMessage(dto.id, isSelf, it, triple))
                }
            }
        }
        return result
    }

    private fun formatFileSize(sizeInBytes: Long): String {
        val sizeInKB = sizeInBytes / 1024.0
        return if (sizeInKB >= 100) {
            // Above 100KB, show as MB
            val sizeInMB = sizeInKB / 1024.0
            String.format("%.2f MB", sizeInMB)
        } else {
            // Otherwise show as KB
            String.format("%.2f KB", sizeInKB)
        }
    }

    private fun groupNotificationToContent(dto: ConversationItemDto): Pair<GroupNotification?, String> {
        if (!dto.plaintext.isNullOrEmpty()) {
            dto.plaintext?.fromJson<GroupNotification>()?.let {
                val me = UserManager.getCurrentUserProfile()?.pubkey
                var hasMe = it.info.pubkeys?.contains(me)
                val content = when (GroupNotificationType.valueOfType(it.type)) {
                    GroupNotificationType.CREATE -> {
                        "${it.info.founder} ${getStr(R.string.message_inform_group_created)} \"${it.info.groupName}\""
                    }

                    GroupNotificationType.ADD -> {
                        if (hasMe == true && dto.pubkey != me) {
                            "${it.info.founder} ${getStr(R.string.message_inform_group_self_invited)}"
                        } else {
                            if ((it.info.pubkeys?.size ?: 1) > 1) {
                                "${it.info.username} ${
                                    getStr(
                                        R.string.message_inform_group_add_multi_android,
                                        it.info.number.toString()
                                    )
                                }"
                            } else {
                                "${it.info.username} ${getStr(R.string.message_inform_group_add_single)}"
                            }
                        }
                    }

                    GroupNotificationType.REMOVE -> {
                        if (hasMe == true) {
                            "${it.info.founder} ${getStr(R.string.message_inform_group_self_removed)}"
                        } else {
                            if ((it.info.pubkeys?.size ?: 1) > 1) {
                                "${it.info.username} ${
                                    getStr(
                                        R.string.message_inform_group_remove_multi_android,
                                        it.info.number.toString()
                                    )
                                }"
                            } else {
                                "${it.info.username} ${getStr(R.string.message_inform_group_remove_single)}"
                            }
                        }
                    }

                    GroupNotificationType.LEAVE -> {
                        getStr(R.string.message_inform_group_self_left)
                    }

                    GroupNotificationType.RENAME -> {
                        "${it.info.founder} ${getStr(R.string.message_inform_group_name_change)} \"${it.info.groupName}\""
                    }

                    GroupNotificationType.DISBANDED -> {
                        "${it.info.founder} ${getStr(R.string.message_inform_group_disband)}"
                    }

                    GroupNotificationType.JOIN -> {
                        hasMe = it.info.pubkey == me
                        if (hasMe) {
                            "${getStr(R.string.message_inform_group_joined_by_sharing_self)}"
                        } else {
                            "${it.info.username} ${getStr(R.string.message_inform_group_joined_by_sharing)}"
                        }
                    }

                    GroupNotificationType.ADD_ADMIN -> {
                        if (it.info.adminPubkeys?.contains(me) == true) { //You were made an admin
                            getStr(
                                R.string.group_manage_admin_assigned_by_owner_msg,
                                it.info.ownerName ?: ""
                            )
                        } else {
                            val owner = GroupMemberRepo.instance.queryGroupOwner(dto.chatId)?.pubkey
                            if (owner == me) {
                                //You are the owner and made someone else an admin
                                getStr(
                                    R.string.group_manage_admin_added_multiple_by_owner_msg,
                                    it.info.adminNames.orEmpty().joinToString(",")

                                )
                            } else {
                                //You are not the owner and someone else was made an admin
                                getStr(
                                    R.string.group_manage_admin_added_others_msg,
                                    it.info.adminNames.orEmpty().joinToString(",")

                                )
                            }
                        }
                    }

                    GroupNotificationType.REMOVE_ADMIN -> {
                        if (it.info.adminPubkeys?.contains(me) == true) { //You were removed as an admin
                            getStr(
                                R.string.group_manage_admin_removed_by_owner_former_admin_msg,
                                it.info.ownerName ?: ""
                            )
                        } else {
                            val owner = GroupMemberRepo.instance.queryGroupOwner(dto.chatId)?.pubkey
                            if (owner == me) {
                                //You are the owner and removed someone else as admin
                                getStr(
                                    R.string.group_manage_admin_removed_by_owner_executor_msg,
                                    it.info.adminNames.orEmpty().joinToString(",")

                                )
                            } else {
                                //You are not the owner and someone else was removed
                                getStr(
                                    R.string.group_manage_admin_removed_by_owner_viewer_msg,
                                    it.info.adminNames.orEmpty().joinToString(",")
                                )
                            }
                        }
                    }

                    GroupNotificationType.CHANGE_OWNER -> {
                        val me = UserManager.getCurrentUserProfile()
                        if (it.info.newOwnerPubkey == me?.pubkey) {
                            getStr(R.string.group_manage_transfer_you_are_new_owner)
                        } else {
                            getStr(
                                R.string.group_manage_transfer_user_is_new_owner,
                                it.info.newOwnerName ?: ""
                            )
                        }
                    }

                    GroupNotificationType.GROUP_CALL_NOT_JOINED -> {
                        getStr(R.string.call_group_call_not_joined_label)
                    }

                    GroupNotificationType.GROUP_CALL_VERSION_INCOMPATIBLE -> {
                        getStr(io.mosavi.android.resource.R.string.call_group_version_incompatible_initiator_gray_text)
                    }

                    GroupNotificationType.VOICE_CALL_VERSION_INCOMPATIBLE -> {
                        getStr(io.mosavi.android.resource.R.string.call_version_incompatible_voice_gray_text)
                    }

                    GroupNotificationType.VIDEO_CALL_VERSION_INCOMPATIBLE -> {
                        getStr(io.mosavi.android.resource.R.string.call_version_incompatible_video_gray_text)
                    }

                    GroupNotificationType.CHANNEL_CREATED -> {
                        getStr(
                            R.string.channel_chat_noti_channel_created,
                            it.info.username ?: "",
                            it.info.channelName ?: ""
                        )
                    }

                    GroupNotificationType.CHANNEL_INVITEES_JOINED -> {
                        val isOperator = it.info.operatorPubkey == me
                        val containsMe = it.info.pubkeys?.contains(me) == true
                        val total = it.info.number ?: 1
                        val others = total - 1
                        if (containsMe && !isOperator) {
                            getStr(
                                R.string.channel_chat_noti_invited_you_to_channel,
                                it.info.operatorUsername ?: ""
                            )
                        } else {
                            val base = if (others >= 1) {
                                getStr(
                                    R.string.channel_chat_noti_member_instantly_joined_multiple,
                                    it.info.username ?: "",
                                    others.toString()
                                )
                            } else {
                                getStr(
                                    R.string.channel_chat_noti_member_instantly_joined_single,
                                    it.info.username ?: ""
                                )
                            }
                            if (isOperator && it.info.hasPending == true) {
                                "$base\n${getStr(R.string.channel_chat_noti_other_invitees_need_self_consent)}"
                            } else {
                                base
                            }
                        }
                    }

                    GroupNotificationType.CHANNEL_PREVIEW_JOINED -> {
                        if (it.info.pubkey == me) {
                            getStr(R.string.channel_chat_noti_preview_join_you_joined)
                        } else {
                            getStr(
                                R.string.channel_chat_noti_preview_join_member_joined,
                                it.info.username ?: ""
                            )
                        }
                    }

                    GroupNotificationType.CHANNEL_PREVIEW_JOINED_ANON -> {
                        getStr(R.string.channel_chat_noti_preview_join_someone_joined)
                    }

                    GroupNotificationType.CHANNEL_PREVIEW_JOINED_ANON_SELF -> {
                        getStr(R.string.channel_chat_noti_preview_join_you_joined_anonymously)
                    }

                    GroupNotificationType.CHANNEL_MEMBER_REMOVED -> {
                        val total = it.info.number ?: 1
                        val others = total - 1
                        if (it.info.allAnonymous == true) {
                            if (total > 1) {
                                getStr(
                                    R.string.channel_chat_noti_member_removed_others_multi_invisible,
                                    total.toString()
                                )
                            } else {
                                getStr(R.string.channel_chat_noti_member_removed_others_single_invisible)
                            }
                        } else {
                            if (others >= 1) {
                                getStr(
                                    R.string.channel_chat_noti_member_removed_others_multi_visible,
                                    it.info.username ?: "",
                                    others.toString()
                                )
                            } else {
                                getStr(
                                    R.string.channel_chat_noti_member_removed_others_single_visible,
                                    it.info.username ?: ""
                                )
                            }
                        }
                    }

                    GroupNotificationType.CHANNEL_MEMBER_REMOVED_SELF -> {
                        getStr(R.string.channel_chat_noti_member_removed_removed_user)
                    }

                    GroupNotificationType.CHANNEL_NAME_CHANGED -> {
                        getStr(
                            R.string.channel_chat_noti_info_channel_name_changed,
                            it.info.username ?: "",
                            it.info.channelName ?: ""
                        )
                    }

                    GroupNotificationType.CHANNEL_DESC_CHANGED -> {
                        getStr(
                            R.string.channel_chat_noti_info_channel_desc_changed_prefix,
                            it.info.username ?: ""
                        )
                    }

                    GroupNotificationType.CHANNEL_MEMBER_LEFT -> {
                        getStr(R.string.channel_chat_noti_you_left_channel)
                    }

                    GroupNotificationType.CHANNEL_ADMIN_ADDED -> {
                        if (it.info.admins?.any { admin -> admin.pubkey == me } == true) {
                            val ownerName = ChannelMemberRepo.instance
                                .queryUserDto(dto.chatId, it.info.ownerPubkey)?.name ?: ""
                            getStr(R.string.channel_chat_noti_admin_assigned_by_owner, ownerName)
                        } else if (it.info.ownerPubkey == me) {
                            getStr(
                                R.string.channel_chat_noti_admin_added_multiple_by_owner,
                                it.info.admins?.joinToString(", ") { admin -> admin.username } ?: ""
                            )
                        } else {
                            getStr(
                                R.string.channel_chat_noti_admin_added_others,
                                it.info.admins?.joinToString(", ") { admin -> admin.username } ?: ""
                            )
                        }
                    }

                    GroupNotificationType.CHANNEL_ADMIN_REMOVED -> {
                        if (it.info.removedAdminPubkey == me) {
                            val ownerName = ChannelMemberRepo.instance
                                .queryUserDto(dto.chatId, it.info.ownerPubkey)?.name ?: ""
                            getStr(
                                R.string.channel_chat_noti_admin_removed_by_owner_former_admin,
                                ownerName
                            )
                        } else if (it.info.ownerPubkey == me) {
                            getStr(
                                R.string.channel_chat_noti_admin_removed_by_owner_executor,
                                it.info.username ?: ""
                            )
                        } else {
                            getStr(
                                R.string.channel_chat_noti_admin_removed_by_owner_viewer,
                                it.info.username ?: ""
                            )
                        }
                    }

                    GroupNotificationType.CHANNEL_OWNER_TRANSFERRED -> {
                        if (it.info.pubkey == me) {
                            getStr(R.string.channel_chat_noti_transfer_new_owner_recipient)
                        } else {
                            getStr(
                                R.string.channel_chat_noti_transfer_new_owner_initiator,
                                it.info.username ?: ""
                            )
                        }
                    }

                    GroupNotificationType.CHANNEL_MUTE_ALL_ENABLED -> {
                        if (it.info.pubkey == me) {
                            getStr(R.string.channel_chat_mute_all_members_enabled_noti_operator)
                        } else {
                            getStr(
                                R.string.channel_chat_mute_all_members_enabled_noti_others,
                                it.info.username ?: ""
                            )
                        }
                    }

                    GroupNotificationType.CHANNEL_MUTE_ALL_DISABLED -> {
                        if (it.info.pubkey == me) {
                            getStr(R.string.channel_chat_mute_all_members_disabled_noti_operator)
                        } else {
                            getStr(
                                R.string.channel_chat_mute_all_members_disabled_noti_others,
                                it.info.username ?: ""
                            )
                        }
                    }

                    GroupNotificationType.CHANNEL_DISSOLVED -> {
                        getStr(
                            R.string.channel_profile_manage_dissolve_noti_channel_dissolved,
                            it.info.username ?: ""
                        )
                    }

                    null -> {
                        getStr(io.mosavi.android.sdk.R.string.chat_upgrade_required_to_view_message_placeholder)
                    }
                }
                return Pair(it, content)
            }
        }
        return Pair(null, "")
    }

    fun toConversationMessage(
        type: MessageType,
        it: ConversationItemDto,
        result: MutableList<IConversationMessage>,
        isSelf: Boolean,
    ) {
        if (it.extra?.isNotEmpty() == true) {
            try {
                it.extra?.fromJson<MessageExtra>()?.let { ps ->
                    if (type == MessageType.TEXT) {
                        ps.previews?.forEach { p ->
                            result.add(
                                TextPreviewConversationMessage(
                                    isSelf, it, p
                                )
                            )
                        }
                    } else if (type == MessageType.FILE) {
                        val e = getMessageExtra(it.extra, it.type)
                        val size = e?.fileSize ?: 0
                        val fileSize = formatFileSize(size)
                        val uri = FileCacheManager.getLocalPath(it.plaintext)
                        result.add(
                            FileConversationMessage(
                                isSelf, it,
                                e?.fileName, fileSize, e?.fileKey, uri
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    /**
     * Message types this client doesn't know are shown as incompatible messages
     */
    fun isUnsupportedMessageType(type: Int?): Boolean {
        return type != null && MessageType.valueOf(type) == null
    }

    private fun markUnsupportedAsIncompatible(dto: ConversationItemDto) {
        if (isUnsupportedMessageType(dto.type)) {
            dto.incompatible = true
            dto.plaintext =
                getStr(io.mosavi.android.sdk.R.string.chat_upgrade_required_to_view_message_placeholder)
        }
    }

    fun isSelfMessage(it: ConversationItemDto): Boolean {
        return it.pubkey == UserManager.getCurrentUserProfile()?.pubkey
    }

    fun messageType(it: ConversationItemDto): MessageType {
        return it.type?.let { it1 -> MessageType.valueOf(it1) } ?: kotlin.run { MessageType.TEXT }
    }

    fun adapterItemQuoteContent(dto: ConversationItemDto): QuoteContent {
        var text = dto.userName + ":"
        var imageUrl: String? = null
        var fileKey: String? = null
        markUnsupportedAsIncompatible(dto)
        if (dto.incompatible) {
            text = dto.plaintext.toString()
        } else {
            when (dto.type) {
                MessageType.RECALL.value -> {
                    text = getStr(R.string.chat_quoted_recalled)
                }

                MessageType.TEXT.value -> {
                    text += dto.plaintext
                }

                MessageType.IMAGE.value -> {
                    val extra = dto.extra?.fromJson<MessageExtra>()
                    fileKey = extra?.fileKey
                    imageUrl = getQuoteImageThumbPath(dto.plaintext, extra)
                }

                MessageType.VIDEO.value -> {
                    val extra = dto.extra?.fromJson<MessageExtra>()
                    fileKey = extra?.fileKey
                    var cover = extra?.cover
                    cover?.let { c ->
                        UserManager.getCurrentUserProfile()?.secretKey?.let { sec ->
                            dto.pubkey?.let { pk ->
                                cover = Nip04.decrypt(c, sec, pk)
                            }
                        }
                    }
                    imageUrl = getQuoteVideoCoverPath(dto.plaintext, cover, extra)
                }

                MessageType.VOICE.value -> {
                    val extra = getVoiceExtra(dto.extra)
                    val duration = extra?.duration?.div(1000)
                    text += "[${getStr(io.mosavi.android.base.R.string.message_tag_audio)}] $duration\""
                }

                MessageType.CONTACT_CARD.value -> {
                    val u =
                        UserMetadataRepo.instance.safeQuery(EncodingUtils.npubNostrUriToNpubHex(dto.plaintext))
                    if (u != null) {
                        text += "\uD83D\uDC64" + u.getShowName()
                        imageUrl = u.picture ?: ""
                    }
                }

                MessageType.GROUP_CARD.value -> {
                    dto.plaintext?.fromJson<ShareGroup>()?.let { sg ->
                        text += "\uD83D\uDC65" + getStr(R.string.group_invitation_sender)
                        imageUrl = sg.picture ?: ""
                    }
                }

                MessageType.FILE.value -> {
                    dto.extra?.fromJson<MessageExtra>()?.let {
                        text += "[${getStr(R.string.message_tag_file)}]${it.fileName}"
                    }
                }

                MessageType.CALL.value -> {
                    dto.extra?.fromJson<MessageExtra>()?.let {
                        text += when (it.chatCallType) {
                            CallType.VIDEO.value -> {
                                "[${getStr(io.mosavi.android.base.R.string.message_tag_video_call)}]"
                            }

                            CallType.VOICE.value -> {
                                "[${getStr(io.mosavi.android.base.R.string.message_tag_voice_call)}]"
                            }

                            else -> {
                                ""
                            }
                        }
                    } ?: kotlin.run {
                        text = ""
                    }
                }

                else -> {
                    text += dto.plaintext
                }
            }
        }
        dto.deletedAt?.let {
            text = getStr(R.string.chat_quoted_deleted)
            imageUrl = null
            fileKey = null
        }
        return QuoteContent(dto.type, text, imageUrl, fileKey)
    }

    private fun getQuoteImageThumbPath(
        plaintext: String?,
        mediaExtra: MessageExtra?,
    ): String? {
        return if (mediaExtra?.fileKey.isNullOrEmpty()) {
            FileCacheManager.getLocalPath(plaintext) ?: plaintext
        } else {
            mediaExtra.thumbnail?.let {
                FileCacheManager.getLocalPath(it)
                    ?: "${MossSDK.BASE_URL}$it"
            } ?: run {
                FileCacheManager.getLocalPath(plaintext)
                    ?: plaintext?.let { path ->
                        "${MossSDK.BASE_URL}$path"
                    }
            }
        }
    }

    private fun getQuoteVideoCoverPath(
        plaintext: String?,
        cover: String?,
        mediaExtra: MessageExtra?,
    ): String? {
        return if (mediaExtra?.fileKey.isNullOrEmpty()) {
            FileCacheManager.getLocalPath(cover) ?: cover ?: plaintext
        } else {
            mediaExtra.thumbnail?.let {
                FileCacheManager.getLocalPath(it)
                    ?: "${MossSDK.BASE_URL}$it"
            } ?: run {
                FileCacheManager.getLocalPath(plaintext)
                    ?: plaintext?.let { path ->
                        "${MossSDK.BASE_URL}$path"
                    }
            }
        }
    }

    fun getMessageExtra(extra: String?, type: Int?): MessageExtra? {
        var mediaExtra: MessageExtra? = null
        if (type == MessageType.IMAGE.value || type == MessageType.VIDEO.value || type == MessageType.VOICE.value || type == MessageType.FILE.value) {
            try {
                mediaExtra = extra?.fromJson<MessageExtra>()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return mediaExtra
    }

    private fun getVoiceExtra(extra: String?): VoiceExtra? {
        var mediaExtra: VoiceExtra? = null
        try {
            mediaExtra = extra?.fromJson<VoiceExtra>()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return mediaExtra
    }

    sealed class SendTarget {
        data class Group(
            val groupId: String,
            val genPubKey: String,
            val mentions: List<String>? = null,
        ) : SendTarget()

        data class Channel(
            val channelId: String,
            val mentions: List<String>? = null,
        ) : SendTarget()

        data class Private(
            val pubkey: String,
            val relationship: ContactRelationship?,
        ) : SendTarget()
    }

    fun sendMessage(
        target: SendTarget,
        content: String,
        msgType: MessageType,
        extra: MessageExtra? = null,
        quoteEventId: String? = null,
        tempEventId: String? = null,
    ): Event? = when (target) {
        is SendTarget.Group -> sendMessageByGroup(
            target.groupId,
            target.genPubKey,
            content,
            msgType,
            extra,
            quoteEventId,
            tempEventId,
            target.mentions,
        )

        is SendTarget.Channel -> sendMessageByChannel(
            target.channelId,
            content,
            msgType,
            extra,
            quoteEventId,
            tempEventId,
            target.mentions,
        )

        is SendTarget.Private -> sendMessageByPrivate(
            target.pubkey,
            content,
            msgType,
            extra,
            quoteEventId,
            tempEventId,
            target.relationship,
        )
    }

    /**
     * @return Pair<event, event> originEvent, giftWarpEvent
     */
    fun sendMessageByGroup(
        groupId: String,
        genPubKey: String,
        content: String,
        msgType: MessageType,
        extra: MessageExtra?,
        quoteEventId: String? = null,
        tempEventId: String? = null,
        mentions: List<String>? = null
    ): Event? {
        L.d {
            "ConversationUtils sendMessageByGroup() groupId: $groupId, " + "genPubKey: $genPubKey, content: $content, msgType: $msgType, " + "extra: $extra, quoteEventId: $quoteEventId, tempEventId: $tempEventId, " + "mentions: $mentions"
        }
        val me = UserManager.getCurrentUserProfile() ?: return null
        val meKeys = Keys(me.pubkey, me.secretKey)
        val tags = mutableListOf<Tag>()
        val finalExtra = if (extra != null) {
            extra
        } else {
            val ext = MessageExtra()
            ext
        }
        if (!mentions.isNullOrEmpty()) {
            if (mentions.contains(GROUP_MENTION_ALL_KEY)) {
                finalExtra.mentionAll = true
            } else {
                finalExtra.mentions = mentions
            }
        }
        // Local file paths aren't sent with the message (consistent with private chat and channel sending)
        finalExtra.localUri = null
        tags.add(listOf(TagType.MESSAGE_EXTRA_INFO.value, finalExtra.toJson()))
        quoteEventId?.let {
            UserManager.getCurrentUserProfile()?.pubkey?.let { pk ->
                tags.add(listOf("e", quoteEventId, "", TagType.MESSAGE_QUOTE.value, pk))
            }
        }
        val barTTL = ConversationRoomMetadataRepo.instance.query(groupId)?.barTTL ?: 0
        val burnData = if (barTTL > 0) BurnData(barTTL) else null
        val triple = Event.createGroupMessageByOriginEvent(
            groupId, genPubKey, msgType, content, meKeys, tags, burnData
        )
        val giftWrapperKeys = KeyUtils.generateKeys()
        val event = NostrClient.createGiftWarp(
            genPubKey, triple.first, triple.third, giftWrapperKeys, burnData
        )
        val c = DBOperatorManager.generateConversation(
            triple.second, content, groupId, MessageSendState.PENDING, me, tempEventId
        )
        ConversationRepo.instance.createOrUpdate(c.second)
        GroupMessageExtensionRepo.instance.create(GroupMessageExtension().apply {
            rumorId = triple.second.id
            giftWrapperId = event.id
            wrapperPrivateKey = giftWrapperKeys.privkey
        })
        RelaySubscribeManager.addGroupMessageEvent(event, triple.second)
        RepairManager.retryPendingMessage(me, event.id, triple.second.id)
        return triple.second
    }

    fun sendMessageByPrivate(
        pubkey: String,
        content: String,
        msgType: MessageType,
        extra: MessageExtra?,
        quoteEventId: String? = null,
        tempEventId: String? = null,
        relationship: ContactRelationship? = null,
        isOnlyGenEvent: Boolean = false
    ): Event? {
        L.d {
            "ConversationUtils sendMessageByPrivate() pubkey: $pubkey, " + "content: $content, msgType: $msgType, extra: $extra, " + "quoteEventId: $quoteEventId, tempEventId: $tempEventId, " + "relationship: $relationship"
        }
        if (relationship == null) {
            return null
        }
        val me = UserManager.getCurrentUserProfile()
        me ?: return null
        val event: Event
        if (relationship.blocked) {
            event = NostrClient.mockDirectMessage(
                pubkey, content, msgType, extra, quoteEventId
            )
            DBOperatorManager.saveDirectMessage(
                me, event, MessageSendState.FAILED, tempEventId = tempEventId
            )
            val blockedEvent = NostrClient.mockDirectMessage(
                pubkey,
                getStr(R.string.chat_single_content_blocked_inform),
                MessageType.BLOCKED_HINT,
                null,
                event.id
            )
            blockedEvent.createdAt += 1
            DBOperatorManager.saveDirectMessage(
                me, blockedEvent, MessageSendState.SUCCESS
            )
        } else if (relationship.deleted) {
            event = NostrClient.mockDirectMessage(
                pubkey, content, msgType, extra, quoteEventId
            )
            DBOperatorManager.saveDirectMessage(
                me, event, MessageSendState.FAILED, tempEventId = tempEventId
            )
            val deletedEvent = NostrClient.mockDirectMessage(
                pubkey,
                getStr(R.string.chat_single_content_deleted_inform),
                MessageType.DELETED_HINT,
                null,
                event.id
            )
            deletedEvent.createdAt += 1
            DBOperatorManager.saveDirectMessage(
                me, deletedEvent, MessageSendState.SUCCESS
            )
        } else {
            extra?.localUri = null
            val barTTL = ConversationRoomMetadataRepo.instance.query(pubkey)?.barTTL ?: 0
            event = NostrClient.publishDirectMessage(
                pubkey,
                content,
                msgType,
                extra,
                quoteEventId,
                if (barTTL > 0) BurnData(barTTL) else null
            )
            if (isOnlyGenEvent) {
                return event
            } else {
                DBOperatorManager.saveDirectMessage(
                    me, event, MessageSendState.PENDING, tempEventId = tempEventId
                )
                RepairManager.retryPendingMessage(me, event.id, event.id)
            }
        }
        return event
    }

    fun sendMessageByChannel(
        channelId: String,
        content: String,
        msgType: MessageType,
        extra: MessageExtra?,
        quoteEventId: String? = null,
        tempEventId: String? = null,
        mentions: List<String>? = null
    ): Event? {
        val me = UserManager.getCurrentUserProfile()
        me ?: return null
        extra?.localUri = null
        val finalExtra = extra ?: MessageExtra()
        if (!mentions.isNullOrEmpty()) {
            if (mentions.contains(GROUP_MENTION_ALL_KEY)) {
                finalExtra.mentionAll = true
            } else {
                finalExtra.mentions = mentions
            }
        }
        val event = NostrClient.publishChannelMessage(
            channelId,
            content,
            msgType,
            finalExtra,
            quoteEventId,
        )
        addSendChannelMessageEvent(event)
        DBOperatorManager.saveChannelMessage(
            me, event, MessageSendState.PENDING, tempEventId = tempEventId
        )
        RepairManager.retryPendingMessage(me, event.id, event.id)
        return event
    }

    fun deleteLocal(relationship: ContactRelationship?, id: String?) {
        ConversationRepo.instance.delete(id)
        if (relationship?.blocked == true) {
            ConversationRepo.instance.deleteByParent(
                id, MessageType.BLOCKED_HINT.value
            )
        } else if (relationship?.deleted == true) {
            ConversationRepo.instance.deleteByParent(
                id, MessageType.DELETED_HINT.value
            )
        }
    }

    /**
     * @param tempId when the upload is triggered by a chat message, pass the message row id (resend case) to register it with
     *   [ConversationUploadTracker], so "recall while uploading" can locate and cancel the upload;
     *   uploads not triggered by chat messages can omit it.
     */
    fun uploadFile(
        context: Context?,
        fileName: String,
        uri: Uri?,
        thumbnailFile: File? = null,
        onFailure: (ApiHttpException) -> Unit,
        onSuccess: (FileUploadRes) -> Unit,
        tempId: String? = null,
    ) {
        if (context == null) {
            onFailure.invoke(ApiHttpException(-1, "context is null"))
            return
        }
        if (uri == null) {
            onFailure.invoke(ApiHttpException(-1, "uri not found"))
            return
        }
        if (!FileUtils.isUriFileReadable(context, uri)) {
            onFailure.invoke(ApiHttpException(-1, "file uri error"))
            return
        }
        UserManager.getCurrentUserProfile()?.let {
            CoroutineScope(Dispatchers.IO).launch {
                val uploadTask = uri.upload(
                    fileName = fileName,
                    fileUseType = FilePurpose.CHAT,
                    thumbnailFile = thumbnailFile,
                )
                tempId?.let { id -> ConversationUploadTracker.track(id, uploadTask.uploadId) }
                uploadTask.observeStatus(onSuccess = { result ->
                    tempId?.let(ConversationUploadTracker::untrack)
                    result.data.let(onSuccess)
                }, onFailed = {
                    tempId?.let(ConversationUploadTracker::untrack)
                    onFailure.invoke(
                        ApiHttpException(
                            it.code,
                            it.message.ifBlank { "upload failed" })
                    )
                })
            }
        }
    }

    fun getSecond(time: Long?, unit: String?): Long {
        time ?: return BurnCache.DEFAULT_BURN_TTL
        unit ?: return BurnCache.DEFAULT_BURN_TTL
        return when (unit) {
            TimeUnit.SECOND.subtype.lowercase() -> time.toLong()
            TimeUnit.MINUTE.subtype.lowercase() -> time * BurnCache.MINUTE_SECONDS
            TimeUnit.HOUR.subtype.lowercase() -> time * BurnCache.HOUR_SECONDS
            TimeUnit.DAY.subtype.lowercase() -> time * BurnCache.DAY_SECONDS
            TimeUnit.WEEK.subtype.lowercase() -> time * BurnCache.WEEK_SECONDS
            else -> time
        }
    }

    fun publishTTL(
        pubkey: String?,
        config: BurnTTLConfig,
        isGroup: Boolean,
        scope: CoroutineScope,
        errorCb: ((UiError) -> Unit)? = null,
        successCb: (() -> Unit)? = null
    ): String? {
        pubkey ?: return null
        var burnEventId: String? = null
        val me = UserManager.getCurrentUserProfile()
        val plainText = if (config.ttl > 0) {
            getStr(
                R.string.chat_disappear_msg_chat_page_old_version_enable_tip,
                me?.getShowName() ?: ""
            )
        } else {
            getStr(
                R.string.chat_disappear_msg_chat_page_old_version_disable_tip,
                me?.getShowName() ?: ""
            )
        }
        if (isGroup) {
            if (errorCb == null || successCb == null) {
                return null
            }
            if (GroupMetadataRepo.instance.querySync(pubkey)?.disbanded == true) {
                errorCb.invoke(ApiError.NetworkError())
                return null
            }
            val events = mutableListOf<String>()
            val genPubKey = GroupKeyRepo.instance.queryLastGroupNormalKeySync(pubkey)?.pubkey
            genPubKey ?: return null
            val mpk = me?.pubkey
            mpk ?: return null
            val tags = mutableListOf<Tag>()
            val burnData = BurnData(
                ttl = config.ttl, burnState = if (config.ttl > 0) {
                    BurnState.OPEN.value
                } else {
                    BurnState.CLOSE.value
                }
            )
            val meKeys = Keys(me.pubkey, me.secretKey)
            val triple = Event.createGroupMessageByOriginEvent(
                pubkey, genPubKey, MessageType.TEXT, plainText, meKeys, tags, burnData
            )
            val giftWrapperKeys = KeyUtils.generateKeys()
            val event = Event.createGiftWarp(
                genPubKey, triple.first, triple.third, giftWrapperKeys, burnData
            )
            events.add(event.toJson())
            GroupOperateManager.updateRoomBurnConfig(
                scope, pubkey, config,
                events, errorCb, successCb
            )
        } else {
            val events = mutableListOf<Event>()
            val keys = NostrClient.getKeys()
            val burnEvent = Event.createBurnConfig(pubkey, config.toJson(), keys)
            burnEventId = burnEvent.id
            events.add(burnEvent)
            val mpk = me?.pubkey
            mpk ?: return null
            ContactRelationshipRepo.instance.queryRelationshipOnlySync(
                pubkey, mpk
            )?.let { ship ->
                if (!ship.blocked && !ship.deleted) {
                    val event = NostrClient.publishDirectMessage(
                        pubkey, plainText, MessageType.TEXT, null, null, BurnData(
                            ttl = config.ttl, burnState = if (config.ttl > 0) {
                                BurnState.OPEN.value
                            } else {
                                BurnState.CLOSE.value
                            }
                        )
                    )
                    NostrClient.publishEvents(events)
                    DBOperatorManager.addSendDMEvent(event)
                    scope.launch {
                        ConversationRepository.burnConfig(
                            BurnConfigReq(
                                BurnChatType.DIRECT.value,
                                Sha256Utils.digestPubkeys(pubkey, mpk),
                                config.ttl
                            )
                        ).catchApiHttpException { }.collect {

                        }
                    }
                }
            }
        }
        return burnEventId
    }

}
