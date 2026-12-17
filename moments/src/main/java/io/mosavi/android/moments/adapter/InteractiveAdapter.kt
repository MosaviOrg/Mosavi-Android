package io.mosavi.android.moments.adapter

import android.text.Spannable
import android.text.SpannableString
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.utils.divider
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.util.FileProxyUtils
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.drawableStart
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.invisible
import io.mosavi.android.base.util.momentsLoad
import io.mosavi.android.base.util.setInteractiveContent
import io.mosavi.android.base.util.visible
import io.mosavi.android.moments.R
import io.mosavi.android.moments.databinding.RecyclerItemInteractiveBinding
import io.mosavi.android.moments.databinding.RecyclerItemInteractiveMoreAllBinding
import io.mosavi.android.moments.model.InteractiveMoreItem
import io.mosavi.android.moments.model.MomentsInteractiveItem
import io.mosavi.android.moments.ui.moments.details.MomentsDetailsActivity
import io.mosavi.android.moments.ui.moments.interactive.MomentsInteractiveActivity
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.nostr.model.MomentsMediaType
import io.mosavi.android.sdk.util.TimeUtils
import com.xiaojinzi.component.impl.Router

class InteractiveAdapter(recycler: RecyclerView) {

    private val adapter = recycler.linear().divider {
        setDrawable(io.mosavi.android.resource.R.drawable.bg_moments_interactive_divider)
    }.setup {
        addType<MomentsInteractiveItem>(R.layout.recycler_item_interactive)
        addType<InteractiveMoreItem>(R.layout.recycler_item_interactive_more_all)
        onBind {
            val m = getModel<Any>()
            when (m) {
                is MomentsInteractiveItem -> {
                    val binding = getBinding<RecyclerItemInteractiveBinding>()
                    var pubkey = ""
                    var avatar: String? = ""
                    var name: String? = ""
                    var time = 0L
                    if (m.likePost?.authorPubkey != null) {
                        pubkey = m.likePost.authorPubkey
                        avatar = m.likePost.authorAvatar
                        name = m.likePost.authorName
                        time = m.likePost.publishedAt
                        binding.interactiveItemReplied.text = ""
                        binding.interactiveItemReplied.drawableStart(R.drawable.icon_moments_likes)
                    } else if (m.replyPost?.authorPubkey != null) {
                        pubkey = m.replyPost.authorPubkey
                        avatar = m.replyPost.authorAvatar
                        name = m.replyPost.authorName
                        time = m.replyPost.publishedAt
                        binding.interactiveItemReplied.drawableStart(0)
                        var parentName = m.replyPost.replyToName
                        parentName = io.mosavi.android.base.util.TextUtils.getMomentsName(
                            parentName ?: ""
                        )
                        if (m.replyPost.deletedAt != null && m.replyPost.deletedAt != 0L) {
                            val place =
                                " ${getStr(R.string.moments_feed_message_center_comment_deleted)} "
                            val spannable = SpannableString(place)
                            spannable.setSpan(
                                BackgroundColorSpan(context.getColor(io.mosavi.android.resource.R.color.bg_color_component)),
                                0,
                                place.length,
                                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                            )
                            binding.interactiveItemReplied.text = spannable
                            binding.interactiveItemReplied.setTextColor(context.getColor(io.mosavi.android.resource.R.color.text_color_placeholder))
                        } else {
                            val fullText = if (m.replyPost.replyToName.isNullOrEmpty()) {
                                m.replyPost.content
                            } else {
                                getStr(
                                    io.mosavi.android.base.R.string.universal_label_value_format,
                                    "${getStr(io.mosavi.android.base.R.string.moments_feed_post_comment_reply_verb)}${m.replyPost.replyToName}",
                                    m.replyPost.content
                                )
                            }
                            binding.interactiveItemReplied.setTextColor(context.getColor(io.mosavi.android.resource.R.color.text_color_primary))
                            binding.interactiveItemReplied.setInteractiveContent(
                                fullText, "", m.replyPost.replyToName
                            )
                        }
                    } else {
                        binding.interactiveItemReplied.drawableStart(0)
                        binding.interactiveItemReplied.text = ""
                    }
                    binding.interactiveItemAvatar.avatar(pubkey, avatar)
                    binding.interactiveItemName.text = name
                    binding.interactiveItemTime.text = TimeUtils.getYYYYMMDDHHmmByMs(time)

                    val hasMedia = !m.rootPost?.mediaList.isNullOrEmpty()
                    if (hasMedia) {
                        binding.interactiveItemHostImage.visible()
                        val mediaItem = m.rootPost.mediaList[0]
                        val media = mediaItem.content
                        val isVideo = mediaItem.type == MomentsMediaType.VIDEO.type.toLong()
                        binding.interactiveItemHostVideoHolder.visible(isVideo)
                        val url = if (isVideo) {
                            FileProxyUtils.resolveMomentsVideoThumbUrl(media.url, media.thumbnail, media.cover)
                        } else {
                            FileProxyUtils.resolveMomentsImageThumbUrl(media.url, media.thumbnail)
                        }
                        binding.interactiveItemHostImage.momentsLoad(url)
                    } else {
                        binding.interactiveItemHostVideoHolder.gone()
                        binding.interactiveItemHostImage.invisible()
                    }
                    binding.interactiveItemHostContent.visible(!hasMedia)
                    binding.interactiveItemHostContent.text = m.rootPost?.content
                    binding.interactiveItemHostContent.apply {
                        maxLines = 3
                        ellipsize = TextUtils.TruncateAt.END
                    }
                }

                is InteractiveMoreItem -> {
                    val binding = getBinding<RecyclerItemInteractiveMoreAllBinding>()
                    binding.interactiveMoreAll.setText(m.content)
                }
            }
        }
        onClick(R.id.interactive_item_root) {
            val m = getModel<Any>()
            if (m is MomentsInteractiveItem) {
                val id = m.rootPost?.postId
                if (id != null) {
                    context.startActivity(MomentsDetailsActivity.intent(context, id))
                }
            }
        }
        onClick(R.id.interactive_item_avatar, R.id.interactive_item_name) {
            val m = getModel<Any>()
            if (m is MomentsInteractiveItem) {
                val id =
                    if (m.likePost?.authorPubkey != null) m.likePost.authorPubkey else m.replyPost?.authorPubkey
                if (id != null) {
                    Router.with(context).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Profile.PATH).putString(
                            RouterMap.Contact.Profile.Params.PUBKEY, id
                        ).forward()
                }
            }
        }
        onClick(R.id.interactive_more_all) {
            context.startActivity(MomentsInteractiveActivity.intentByAllInteractive(context))
        }
    }

    fun addData(items: List<Any>) {
        adapter.addModels(items)
    }

    fun setData(items: List<Any>) {
        adapter.models = items
    }

}