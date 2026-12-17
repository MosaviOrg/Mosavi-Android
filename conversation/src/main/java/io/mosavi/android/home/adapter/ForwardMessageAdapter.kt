package io.mosavi.android.home.adapter

import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.model.Divider
import io.mosavi.android.base.util.FileProxyUtils
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.avatarChannel
import io.mosavi.android.base.util.avatarGroup
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.mossFileKeyHeader
import io.mosavi.android.base.util.visible
import io.mosavi.android.home.R
import io.mosavi.android.home.databinding.RecyclerForwardMessageContactCardBinding
import io.mosavi.android.home.databinding.RecyclerForwardMessageFileBinding
import io.mosavi.android.home.databinding.RecyclerForwardMessageGroupCardBinding
import io.mosavi.android.home.databinding.RecyclerForwardMessageImageBinding
import io.mosavi.android.home.databinding.RecyclerForwardMessageMultiBinding
import io.mosavi.android.home.databinding.RecyclerForwardMessageTextBinding
import io.mosavi.android.home.databinding.RecyclerForwardRoomItemBinding
import io.mosavi.android.home.model.ForwardMessageType
import io.mosavi.android.home.model.ForwardRealMessage
import io.mosavi.android.home.model.ForwardRoomInfo
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.nostr.model.ShareGroup
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.util.TimeUtils
import io.mosavi.android.sdk.util.fromJson

class ForwardMessageAdapter(private val recycler: RecyclerView) {

    private val adapter by lazy {
        recycler.linear().setup {
            addType<ForwardRoomInfo>(R.layout.recycler_forward_room_item)
            addType<ForwardRealMessage> {
                return@addType when (type) {
                    MessageType.TEXT.value, ForwardMessageType.LINK.value -> {
                        R.layout.recycler_forward_message_text
                    }

                    MessageType.IMAGE.value, MessageType.VIDEO.value -> {
                        R.layout.recycler_forward_message_image
                    }

                    MessageType.FILE.value -> {
                        R.layout.recycler_forward_message_file
                    }

                    MessageType.GROUP_CARD.value -> {
                        R.layout.recycler_forward_message_group_card
                    }

                    MessageType.CONTACT_CARD.value -> {
                        R.layout.recycler_forward_message_contact_card
                    }

                    ForwardMessageType.LINK.value -> {
                        R.layout.recycler_forward_message_multi
                    }

                    else -> {
                        R.layout.recycler_forward_message_text
                    }
                }
            }
            addType<Divider>(R.layout.recycler_item_conversation_divider)
            onBind {
                when (val m = getModel<Any>()) {
                    is ForwardRoomInfo -> {
                        val binding = getBinding<RecyclerForwardRoomItemBinding>()
                        binding.shareRoomName.text = m.name
                        if (m.ttl != null && m.ttl > 0) {
                            binding.shareRoomBurn.text = TimeUtils.parseTTL(m.ttl).third
                            binding.shareRoomBurn.visible()
                        } else {
                            binding.shareRoomBurn.gone()
                        }
                        when (m.type) {
                            ConversationRoomType.PRIVATE.value -> {
                                binding.shareRoomAvatar.avatar(m.id, m.avatar)
                            }

                            ConversationRoomType.PRIVATE_GROUP.value -> {
                                binding.shareRoomAvatar.avatarGroup(m.avatar)
                            }

                            ConversationRoomType.CHANNEL.value -> {
                                binding.shareRoomAvatar.avatarChannel(m.avatar)
                            }
                        }
                    }

                    is ForwardRealMessage -> {
                        when (m.type) {
                            ForwardMessageType.LINK.value -> {
                                val binding = getBinding<RecyclerForwardMessageTextBinding>()
                                binding.shareMessageText.text =
                                    "[${getStr(R.string.se_single_chat_forward_link)}] ${m.content}"
                            }

                            ForwardMessageType.MULTI.value -> {
                                val binding = getBinding<RecyclerForwardMessageMultiBinding>()
                                binding.shareMessageText.text = m.content
                            }

                            MessageType.TEXT.value -> {
                                val binding = getBinding<RecyclerForwardMessageTextBinding>()
                                binding.shareMessageText.text = m.content
                            }

                            MessageType.IMAGE.value -> {
                                val binding = getBinding<RecyclerForwardMessageImageBinding>()
                                if (m.extra?.fileKey.isNullOrEmpty()) {
                                    binding.shareMessageImage.load(m.content)
                                } else {
                                    val url = FileProxyUtils.getChunkedFileUrl(m.extra.thumbnail)
                                        ?: FileProxyUtils.getChunkedFileUrl(m.content)
                                    binding.shareMessageImage.load(url) {
                                        mossFileKeyHeader(url, m.extra.fileKey)
                                    }
                                }
                                binding.shareMessageVideoDuration.gone()
                            }

                            MessageType.VIDEO.value -> {
                                val binding = getBinding<RecyclerForwardMessageImageBinding>()
                                if (m.extra?.fileKey.isNullOrEmpty()) {
                                    binding.shareMessageImage.load(m.extra?.cover ?: m.content)
                                } else {
                                    val url = FileProxyUtils.getChunkedFileUrl(m.extra.thumbnail)
                                        ?: FileProxyUtils.getChunkedFileUrl(m.content)
                                    binding.shareMessageImage.load(url) {
                                        mossFileKeyHeader(url, m.extra.fileKey)
                                    }
                                }
                                binding.shareMessageVideoDuration.visible()
                                binding.shareMessageVideoDuration.text =
                                    m.extra?.duration?.let { d ->
                                        TimeUtils.formatMilliseconds(d)
                                    }
                            }

                            MessageType.FILE.value -> {
                                val binding = getBinding<RecyclerForwardMessageFileBinding>()
                                val size = m.extra?.fileSize ?: 0
                                binding.shareMessageFile.setForwardFileContent(
                                    m.extra?.fileName,
                                    FileUtils.formatFileSize(size),
                                )
                            }

                            MessageType.GROUP_CARD.value -> {
                                val binding = getBinding<RecyclerForwardMessageGroupCardBinding>()
                                val group = m.content?.fromJson<ShareGroup>()
                                val shareUserName =
                                    UserMetadataRepo.instance.safeQuery(group?.sharedPubkey)
                                        ?.getRealName()
                                binding.conversationGroupCard.setForwardGroupContent(
                                    shareUserName, group?.name, group?.picture
                                )
                            }

                            MessageType.CONTACT_CARD.value -> {
                                val binding = getBinding<RecyclerForwardMessageContactCardBinding>()
                                val pk = EncodingUtils.npubNostrUriToNpubHex(m.content)
                                val c = UserMetadataRepo.instance.safeQuery(pk)
                                binding.conversationContactCard.setForwardCardContent(
                                    c?.pubkey, c?.name, c?.picture
                                )
                            }
                        }
                    }
                }
                onClick(R.id.share_room_item) {

                }
            }
        }
    }

    fun update(items: List<Any>) {
        adapter.models = items
    }
}
