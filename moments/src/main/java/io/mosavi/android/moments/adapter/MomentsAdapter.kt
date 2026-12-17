package io.mosavi.android.moments.adapter

import android.animation.ObjectAnimator
import android.content.Intent
import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.TextView
import androidx.activity.result.ActivityResultLauncher
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatTextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.size.Size
import com.airbnb.lottie.LottieAnimationView
import com.drake.brv.listener.OnBindViewHolderListener
import com.drake.brv.utils.setup
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.model.MomentsSquareHeaderData
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.TextUtils
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.invisible
import io.mosavi.android.base.util.momentsAnimLoad
import io.mosavi.android.base.util.placeHolderLoad
import io.mosavi.android.base.util.setReplyWithMore
import io.mosavi.android.base.util.visible
import io.mosavi.android.media_preview.AvatarPreviewActivity
import io.mosavi.android.media_preview.ImagePreviewManager
import io.mosavi.android.moments.R
import io.mosavi.android.moments.data.Constant
import io.mosavi.android.moments.data.Constant.SQUARE_MAX_LIKES
import io.mosavi.android.moments.databinding.RecyclerItemMomentsCommentBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsContentBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsDividerBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsEmptyBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsHeaderBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsInteractiveHintBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsLikesBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsMoreCommentBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsMultipleImageBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsOptionBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsStateBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsUserBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsVideoBinding
import io.mosavi.android.moments.databinding.RecyclerItemSingleImageBinding
import io.mosavi.android.moments.manager.PublishMomentsManager
import io.mosavi.android.moments.model.MomentsContentData
import io.mosavi.android.moments.model.MomentsDivider
import io.mosavi.android.moments.model.MomentsImageData
import io.mosavi.android.moments.model.MomentsInteractiveHint
import io.mosavi.android.moments.model.MomentsLikesData
import io.mosavi.android.moments.model.MomentsMoreComment
import io.mosavi.android.moments.model.MomentsMultipleImagesData
import io.mosavi.android.moments.model.MomentsNoData
import io.mosavi.android.moments.model.MomentsOptionData
import io.mosavi.android.moments.model.MomentsPostStateData
import io.mosavi.android.moments.model.MomentsRealLikeData
import io.mosavi.android.moments.model.MomentsRealReplyData
import io.mosavi.android.moments.model.MomentsSquareEmptyData
import io.mosavi.android.moments.model.MomentsUserData
import io.mosavi.android.moments.model.MomentsVideoData
import io.mosavi.android.moments.ui.moments.details.MomentsDetailsActivity
import io.mosavi.android.moments.ui.moments.interactive.MomentsInteractiveActivity
import io.mosavi.android.moments.ui.moments.square.MomentsSquareActivity
import io.mosavi.android.moments.ui.preview.CommentPreviewActivity
import io.mosavi.android.moments.util.MomentsUtils
import io.mosavi.android.moments.widget.MomentsContentWindowManager
import io.mosavi.android.sdk.model.dto.TaskStatus
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.NetworkUtils
import io.mosavi.android.sdk.util.TimeUtils
import com.hjq.toast.Toaster
import com.xiaojinzi.component.impl.Router
import java.lang.ref.WeakReference


class MomentsAdapter(
    private val recycler: RecyclerView,
    private val activity: MomentsSquareActivity,
    private val user: User,
    momentsBgResult: ActivityResultLauncher<Intent>
) {
    private val weakActivity = WeakReference<AppCompatActivity>(activity)
    private var loadingView: LottieAnimationView? = null
    private val adapter = recycler.setup {
        addType<MomentsSquareHeaderData>(R.layout.recycler_item_moments_header)
        addType<MomentsUserData>(R.layout.recycler_item_moments_user)
        addType<MomentsContentData>(R.layout.recycler_item_moments_content)
        addType<MomentsImageData>(R.layout.recycler_item_single_image)
        addType<MomentsVideoData>(R.layout.recycler_item_moments_video)
        addType<MomentsMultipleImagesData>(R.layout.recycler_item_moments_multiple_image)
        addType<MomentsOptionData>(R.layout.recycler_item_moments_option)
        addType<MomentsLikesData>(R.layout.recycler_item_moments_likes)
        addType<MomentsRealReplyData>(R.layout.recycler_item_moments_comment)
        addType<MomentsMoreComment>(R.layout.recycler_item_moments_more_comment)
        addType<MomentsDivider>(R.layout.recycler_item_moments_divider)
        addType<MomentsPostStateData>(R.layout.recycler_item_moments_state)
        addType<MomentsSquareEmptyData>(R.layout.recycler_item_moments_empty)
        addType<MomentsInteractiveHint>(R.layout.recycler_item_moments_interactive_hint)
        addType<MomentsNoData>(R.layout.recycler_item_moments_no_data)
        onBind {
            when (val m = getModel<Any>()) {
                is MomentsSquareHeaderData -> {
                    val binding = getBinding<RecyclerItemMomentsHeaderBinding>()
                    loadingView = binding.squareLoading
                    if (m.momentsBackgroundUrl.isNotEmpty()) {
                        binding.momentsListTopBg.placeHolderLoad(
                            io.mosavi.android.resource.R.drawable.moments_list_default_bg,
                            m.momentsBackgroundUrl
                        )
                    } else {
                        binding.momentsListTopBg.setImageResource(io.mosavi.android.resource.R.drawable.moments_list_default_bg)
                    }
                    binding.tvMomentsHeaderName.text = m.name
                    binding.ivMomentsHeaderAvatar.avatar(null, m.avatar, null, 6f)
                }

                is MomentsUserData -> {
                    val binding = getBinding<RecyclerItemMomentsUserBinding>()
                    binding.ivMomentsAvatar.avatar(null, m.avatar)
                    binding.tvMomentsName.text = m.name
                    binding.tvMomentsTime.text = TimeUtils.getMomentsPostTime(m.createTime)
                    binding.rootMomentsUser.tag = m.createTime
                }

                is MomentsContentData -> {
                    val binding = getBinding<RecyclerItemMomentsContentBinding>()
                    binding.tvMomentsContent.maxLines = Constant.SQUARE_MAX_MOMENTS_CONTENT_LINES
                    if (m.isNeedExpanded == null) {
                        binding.tvMomentsContent.post {
                            val layout = binding.tvMomentsContent.layout
                            val maxLines = binding.tvMomentsContent.maxLines
                            val lineCount = binding.tvMomentsContent.lineCount
                            val isExceeded = when {
                                lineCount > maxLines -> true
                                lineCount == maxLines && layout.getEllipsisCount(maxLines - 1) > 0 -> true
                                else -> false
                            }
                            if (isExceeded || maxLines == Int.MAX_VALUE) {
                                binding.tvMomentsContentCollapsed.visible()
                                m.isNeedExpanded = true
                            } else {
                                binding.tvMomentsContentCollapsed.gone()
                                m.isNeedExpanded = false
                            }
                        }
                    } else {
                        if (m.isNeedExpanded == true) {
                            binding.tvMomentsContentCollapsed.visible()
                        } else {
                            binding.tvMomentsContentCollapsed.gone()
                        }
                    }
                    if (m.isExpanded) {
                        binding.tvMomentsContent.maxLines = Int.MAX_VALUE
                        binding.tvMomentsContentCollapsed.text =
                            getStr(R.string.moments_feed_post_text_collapse_btn)
                    } else {
                        binding.tvMomentsContent.maxLines =
                            Constant.SQUARE_MAX_MOMENTS_CONTENT_LINES
                        binding.tvMomentsContentCollapsed.text =
                            getStr(R.string.moments_feed_post_text_expand_btn)
                    }
                    binding.tvMomentsContent.text =
                        MomentsUtils.getRichMessage(weakActivity, m.content)
                    binding.tvMomentsContent.highlightColor = Color.TRANSPARENT
                    binding.tvMomentsContent.movementMethod = LinkMovementMethod.getInstance()
                }

                is MomentsImageData -> {
                    val binding = getBinding<RecyclerItemSingleImageBinding>()
                    val url = if (m.thumbnail.isNullOrBlank()) m.url else m.thumbnail
                    binding.ivMomentsSingleImage.updateLayoutParams<ConstraintLayout.LayoutParams> {
                        this.width = m.width
                        this.height = m.height
                    }
                    binding.ivMomentsSingleImage.momentsAnimLoad(
                        url, Size(m.width, m.height), { ->
                            m.isLoadSuccess = true
                        }, {
                            m.isLoadSuccess = false
                        })
                }

                is MomentsVideoData -> {
                    val binding = getBinding<RecyclerItemMomentsVideoBinding>()
                    val url = if (m.thumbnail.isNullOrBlank()) m.cover else m.thumbnail
                    binding.ivMomentsVideo.updateLayoutParams<ConstraintLayout.LayoutParams> {
                        this.width = m.width
                        this.height = m.height
                    }
                    binding.ivMomentsVideo.momentsAnimLoad(
                        url, Size(m.width, m.height), { ->
                            binding.ivConversationVideoPlay.visible()
                        }, {
                            binding.ivConversationVideoPlay.visible()
                        })
                }


                is MomentsMultipleImagesData -> {
                    val binding = getBinding<RecyclerItemMomentsMultipleImageBinding>()
                    if (m.medias.isNotEmpty()) {
                        val imageFirst = m.medias[0]
                        val url = if (imageFirst.thumbnail.isNullOrBlank()) imageFirst.url else imageFirst.thumbnail
                        binding.ivMomentsImageFirst.momentsAnimLoad(
                            url, Size(imageFirst.width, imageFirst.height), { ->
                                imageFirst.isLoadSuccess = true
                            }, {
                                imageFirst.isLoadSuccess = false
                            })
                    }
                    if (m.medias.size >= 2) {
                        val imageSecond = m.medias[1]
                        val url = if (imageSecond.thumbnail.isNullOrBlank()) imageSecond.url else imageSecond.thumbnail
                        binding.ivMomentsImageSecond.momentsAnimLoad(
                            url,
                            Size(imageSecond.width, imageSecond.height),
                            { ->
                                imageSecond.isLoadSuccess = true
                            },
                            {
                                imageSecond.isLoadSuccess = false
                            })
                        binding.ivMomentsImageSecond.visible()
                    } else {
                        binding.ivMomentsImageSecond.invisible()
                    }
                    if (m.medias.size >= 3) {
                        val imageThird = m.medias[2]
                        val url = if (imageThird.thumbnail.isNullOrBlank()) imageThird.url else imageThird.thumbnail
                        binding.ivMomentsImageThird.momentsAnimLoad(
                            url, Size(imageThird.width, imageThird.height), { ->
                                imageThird.isLoadSuccess = true
                            }, {
                                imageThird.isLoadSuccess = false
                            })
                        binding.ivMomentsImageThird.visible()
                    } else {
                        binding.ivMomentsImageThird.invisible()
                    }
                }

                is MomentsOptionData -> {
                    val binding = getBinding<RecyclerItemMomentsOptionBinding>()
                    if (m.authorPubkey == user.pubkey) {
                        binding.llMomentsDelete.visible()
                    } else {
                        binding.llMomentsDelete.invisible()
                    }
                    if (m.isLiked) {
                        binding.tvMomentsLike.text =
                            getStr(R.string.moments_feed_post_unlike_button_label)
                    } else {
                        binding.tvMomentsLike.text =
                            getStr(R.string.moments_feed_post_like_button_label)
                    }
                    binding.ivMomentsLike.bind(m.postId, m.isLiked)
                }

                is MomentsSquareEmptyData -> {
                    val binding = getBinding<RecyclerItemMomentsEmptyBinding>()
                    binding.tvMomentsSquareEmpty.text = m.text
                }

                is MomentsLikesData -> {
                    val binding = getBinding<RecyclerItemMomentsLikesBinding>()
                    setLikeNames(binding.tvMomentsLikes, m.likes, m.likesCount, m.postId)
                    if (m.isHasComments) {
                        binding.likesDivider.visible()
                    } else {
                        binding.likesDivider.invisible()
                    }
                }

                is MomentsRealReplyData -> {
                    val binding = getBinding<RecyclerItemMomentsCommentBinding>()
                    binding.tvMomentsComment.setReplyWithMore(
                        m.realContent ?: m.content,
                        m.authorName ?: "",
                        m.replyToName,
                        m.isWithMore == true,
                        getStr(R.string.moments_detail_page_title),
                        {
                            MomentsUtils.replyClick(user, m, activity) {
                                activity.showCommentInput(
                                    itemView,
                                    m.postId ?: "",
                                    m.replyId,
                                    m.authorPubkey,
                                    m.authorName
                                )
                            }
                        },
                        {
                            activity.startActivity(
                                CommentPreviewActivity.intent(
                                    activity,
                                    m.authorName ?: "",
                                    m.content
                                )
                            )
                        },
                        {
                            Router.with(activity).host(RouterMap.Contact.HOST)
                                .path(RouterMap.Contact.Profile.PATH)
                                .putString(
                                    RouterMap.Contact.Profile.Params.PUBKEY, m.authorPubkey
                                ).forward()
                        },
                        {
                            Router.with(activity).host(RouterMap.Contact.HOST)
                                .path(RouterMap.Contact.Profile.PATH)
                                .putString(
                                    RouterMap.Contact.Profile.Params.PUBKEY, m.replyToPubkey
                                ).forward()
                        }
                    )
                    binding.tvMomentsComment.onEmptyClick = {
                        MomentsUtils.replyClick(user, m, activity) {
                            activity.showCommentInput(
                                itemView,
                                m.postId ?: "",
                                m.replyId,
                                m.authorPubkey,
                                m.authorName
                            )
                        }
                    }
                }

                is MomentsMoreComment -> {
                    val binding = getBinding<RecyclerItemMomentsMoreCommentBinding>()
                    binding.tvMoreComment.text = m.text
                }

                is MomentsDivider -> {
                    val binding = getBinding<RecyclerItemMomentsDividerBinding>()
                    // Adjust width and height
                    val params = binding.momentsDivider.layoutParams
                    params.width = ViewGroup.LayoutParams.MATCH_PARENT
                    params.height = m.divider.dp2px()
                    binding.momentsDivider.layoutParams = params
                }

                is MomentsPostStateData -> {
                    val binding = getBinding<RecyclerItemMomentsStateBinding>()
                    if (m.status == TaskStatus.PENDING.status) {
                        binding.ivPostState.setImageResource(io.mosavi.android.resource.R.drawable.ic_loading_spinner)
                        binding.tvPostState.text =
                            getStr(R.string.moments_feed_post_send_failed_retrying)
                        val rotation = binding.ivPostState.tag as? PostStateRotation
                            ?: createPostStateRotation(binding.ivPostState)
                        rotation.shouldRun = true
                        // Don't start when not attached (views bound by prefetch may never appear on screen); the attach listener takes over
                        if (binding.ivPostState.isAttachedToWindow && !rotation.animator.isRunning) {
                            rotation.animator.start()
                        }
                    } else if (m.status == TaskStatus.FAILED.status) {
                        (binding.ivPostState.tag as? PostStateRotation)?.let {
                            it.shouldRun = false
                            it.animator.cancel()
                        }
                        binding.ivPostState.rotation = 0f
                        binding.ivPostState.setImageResource(io.mosavi.android.resource.R.drawable.ic_conversation_msg_error)
                        binding.tvPostState.text =
                            getStr(R.string.moments_feed_post_send_failed_tap_to_retry)
                    }
                }

                is MomentsInteractiveHint -> {
                    val binding = getBinding<RecyclerItemMomentsInteractiveHintBinding>()
                    binding.momentsItemInteractiveAvatar.avatar(null, m.avatar)
                    val hint =
                        getStr(
                            R.string.moments_feed_post_new_messages_banner_ios,
                            MomentsUtils.parseUnread(m.count)
                        )
                    binding.momentsItemInteractiveCount.text = hint
                }
            }
        }

        onLongClick(R.id.tv_moments_content) {
            val m = getModel<MomentsContentData>()
            MomentsContentWindowManager.pop(
                activity,
                m.content,
                itemView.findViewById<AppCompatTextView>(R.id.tv_moments_content)
            )
        }

        onLongClick(R.id.tv_moments_comment) {
            val m = getModel<MomentsRealReplyData>()
            MomentsContentWindowManager.pop(
                activity,
                m.content,
                itemView.findViewById<AppCompatTextView>(R.id.tv_moments_comment),
                io.mosavi.android.resource.R.color.bg_color_component_active
            )
        }

        onClick(R.id.moments_list_top_bg) {
            val m = getModel<MomentsSquareHeaderData>()
            momentsBgResult.launch(
                AvatarPreviewActivity.intentByMoments(
                    activity,
                    m.momentsBackgroundUrl,
                    user.pubkey == m.pubkey
                )
            )
        }
        onClick(R.id.iv_moments_header_avatar, R.id.tv_moments_header_name) {
            val m = getModel<MomentsSquareHeaderData>()
            Router.with(activity).host(RouterMap.Contact.HOST)
                .path(RouterMap.Contact.Profile.PATH)
                .putString(
                    RouterMap.Contact.Profile.Params.PUBKEY, m.pubkey
                ).forward()
        }
        onClick(R.id.tv_moments_name, R.id.iv_moments_avatar) {
            val m = getModel<MomentsUserData>()
            Router.with(activity).host(RouterMap.Contact.HOST)
                .path(RouterMap.Contact.Profile.PATH)
                .putString(
                    RouterMap.Contact.Profile.Params.PUBKEY, m.pubkey
                ).forward()
        }
        onClick(R.id.tv_moments_content_collapsed) {
            val m = getModel<MomentsContentData>()
            m.isExpanded = !m.isExpanded
            adapter.notifyItemChanged(bindingAdapterPosition)
        }
        onClick(R.id.tv_moments_content, R.id.tv_more_comment) {
            when (val m = getModel<Any>()) {
                is MomentsContentData -> {
                    intoDetailsPage(m.postId)
                }

                is MomentsMoreComment -> {
                    intoDetailsPage(m.postId)
                }
            }
        }
        onClick(R.id.iv_moments_video) {
            val m = getModel<MomentsVideoData>()
            ImagePreviewManager.preview(
                activity, 0, false, MomentsUtils.toImagePreview(listOf(m))
            )
        }
        onClick(R.id.iv_moments_single_image) {
            val m = getModel<MomentsImageData>()
            if (m.isLoadSuccess) {
                ImagePreviewManager.preview(
                    activity, MomentsUtils.toImagePreview(listOf(m))
                )
            }
        }
        onClick(R.id.iv_moments_image_first) {
            val m = getModel<MomentsMultipleImagesData>()
            previewMultiple(m, 0)
        }
        onClick(R.id.iv_moments_image_second) {
            val m = getModel<MomentsMultipleImagesData>()
            previewMultiple(m, 1)
        }
        onClick(R.id.iv_moments_image_third) {
            val m = getModel<MomentsMultipleImagesData>()
            previewMultiple(m, 2)
        }
        onClick(R.id.root_moments_state) {
            val m = getModel<MomentsPostStateData>()
            if (m.status == TaskStatus.FAILED.status) {
                m.status = TaskStatus.PENDING.status
                PublishMomentsManager.retryPublish(m.postId)
            }
        }
        onClick(R.id.root_moments_user) {
            val m = getModel<MomentsUserData>()
            intoDetailsPage(m.postId)
        }
        onClick(R.id.root_moments_video) {
            val m = getModel<MomentsVideoData>()
            intoDetailsPage(m.postId ?: "")
        }
        onClick(R.id.root_moments_image) {
            val m = getModel<MomentsImageData>()
            intoDetailsPage(m.postId ?: "")
        }
        onClick(R.id.root_moments_content) {
            val m = getModel<MomentsContentData>()
            intoDetailsPage(m.postId)
        }
        onClick(R.id.root_moments_multiple_image) {
            val m = getModel<MomentsMultipleImagesData>()
            intoDetailsPage(m.postId)
        }
        onClick(R.id.ll_moments_comment) {
            val m = getModel<MomentsOptionData>()
            val isPending =
                adapter.models?.any { it is MomentsPostStateData && it.postId == m.postId }
            if (isPending == true)
                return@onClick
            activity.showCommentInput(itemView, m.postId)
        }
        onClick(R.id.ll_moments_likes) {
            if (!NetworkUtils.checkNetworkConnected()) {
                Toaster.show(R.string.toast_network_error)
                return@onClick
            }
            val m = getModel<MomentsOptionData>()
            val isPending =
                adapter.models?.any { it is MomentsPostStateData && it.postId == m.postId }
            if (isPending == true)
                return@onClick
            if (m.isLiked) {
                val likesData = adapter.models?.filterIsInstance<MomentsLikesData>()
                    ?.find { it.postId == m.postId }
                val find = likesData?.likes?.find { it.likeId == m.likeId }
                find?.let { likeData ->
                    activity.deleteLikes(likeData.postId, likeData.authorPubkey, likeData.likeId)
                }
            } else {
                getBinding<RecyclerItemMomentsOptionBinding>().ivMomentsLike.playLikeAnimation()
                activity.addLiked(m.postId)
            }
        }
        onClick(R.id.ll_moments_delete) {
            val m = getModel<MomentsOptionData>()
            val isPending =
                adapter.models?.any { it is MomentsPostStateData && it.postId == m.postId }
            activity.supportFragmentManager.let { sf ->
                sf.setFragmentResultListener(
                    AlertDialogFragment.REQUEST_KEY, activity
                ) { _, bundle ->
                    if (bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)) {
                        if (isPending == false && !NetworkUtils.checkNetworkConnected()) {
                            Toaster.show(R.string.toast_network_error)
                            return@setFragmentResultListener
                        }
                        activity.deleteMomentsPost(m.postId)
                    }
                }
            }
            val f = AlertDialogFragment.newInstance(
                if (isPending == true) R.string.moments_detail_delete_failed_post_popup_content else R.string.moments_delete_post_dialog_confirm_content,
                null,
                io.mosavi.android.base.R.string.universal_cancel_button,
                R.string.universal_delete,
                io.mosavi.android.resource.R.color.error_6,
                true
            )
            f.show(activity.supportFragmentManager, AlertDialogFragment.TAG)
        }
        onClick(R.id.moments_item_interactive) {
            activity.startActivity(MomentsInteractiveActivity.intentByInteractive(activity))
            removeInteractiveHint(activity)
        }
    }

    fun setLikeNames(
        textView: TextView,
        likes: List<MomentsRealLikeData>,
        likesCount: Int,
        postId: String
    ) {
        val names = likes.take(SQUARE_MAX_LIKES).map {
            TextUtils.getMomentsName(it.authorName ?: "")
        }.toMutableList()
        var isOverLimit = false
        if (likes.size > SQUARE_MAX_LIKES) {
            isOverLimit = true
            names.add(" " + getStr(R.string.moments_feed_post_and_more_likes_count, likesCount))
        }
        val separator = getStr(io.mosavi.android.base.R.string.universal_list_separator)
        val fullText = if (isOverLimit) {
            if (names.isNotEmpty()) {
                names.dropLast(1).joinToString(separator) + names.last()
            } else {
                ""
            }
        } else {
            names.joinToString(separator)
        }
        val spannableString = SpannableString(fullText)
        var startIndex = 0
        names.forEachIndexed { index, name ->
            val endIndex = startIndex + name.length
            val clickableSpan = object : ClickableSpan() {
                override fun onClick(widget: View) {
                    if (index >= 0 && index < likes.size) {
                        if (index == names.size - 1) { //The last one
                            if (isOverLimit) {
                                intoDetailsPage(postId)
                            } else {
                                intoProfilePage(likes[index].authorPubkey)
                            }
                        } else {
                            intoProfilePage(likes[index].authorPubkey)
                        }
                    }
                }

                override fun updateDrawState(ds: android.text.TextPaint) {
                    super.updateDrawState(ds)
                    ds.color = ContextCompat.getColor(
                        activity,
                        io.mosavi.android.resource.R.color.text_color_moments
                    )
                    ds.isUnderlineText = false  // No underline
                }
            }
            spannableString.setSpan(
                clickableSpan,
                startIndex,
                endIndex,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            startIndex = if (index == names.size - 2) { //The second to last
                if (isOverLimit) {
                    endIndex //The last string beyond the max like limit has no separator
                } else {
                    endIndex + separator.length // skip the separator
                }
            } else {
                endIndex + separator.length // skip the separator
            }
        }
        textView.text = spannableString
        textView.movementMethod = LinkMovementMethod.getInstance() // Make clicks work
    }

    private fun intoProfilePage(pubkey: String) {
        Router.with(activity).host(RouterMap.Contact.HOST)
            .path(RouterMap.Contact.Profile.PATH)
            .putString(
                RouterMap.Contact.Profile.Params.PUBKEY, pubkey
            ).forward()
    }

    private fun intoDetailsPage(postId: String) {
        val isPending = adapter.models?.any { it is MomentsPostStateData && it.postId == postId }
        if (isPending == false) {
            Constant.squareMomentsPostCache.clear()
            val postAllData = findAllDataByPostId(postId)
            while (postAllData.isNotEmpty() && postAllData.last() is MomentsDivider) {
                postAllData.removeAt(postAllData.size - 1)
            }
            Constant.squareMomentsPostCache.addAll(postAllData)
            activity.startActivity(MomentsDetailsActivity.intent(activity, postId))
        }
    }

    private fun findAllDataByPostId(postId: String): ArrayList<Any> {
        val result = ArrayList<Any>()
        val models = adapter.models
        models?.forEach { item ->
            when (item) {
                is MomentsUserData -> {
                    if (item.postId == postId) {
                        result.add(item)
                    }
                }

                is MomentsContentData -> {
                    if (item.postId == postId) {
                        result.add(item)
                    }
                }

                is MomentsImageData -> {
                    if (item.postId == postId) {
                        result.add(item)
                    }
                }

                is MomentsVideoData -> {
                    if (item.postId == postId) {
                        result.add(item)
                    }
                }

                is MomentsMultipleImagesData -> {
                    if (item.postId == postId) {
                        result.add(item)
                    }
                }

                is MomentsOptionData -> {
                    if (item.postId == postId) {
                        result.add(item)
                    }
                }

                is MomentsLikesData -> {
                    if (item.postId == postId) {
                        result.add(item)
                    }
                }

                is MomentsRealReplyData -> {
                    if (item.postId == postId) {
                        result.add(item)
                    }
                }

                is MomentsDivider -> {
                    if (item.postId == postId) {
                        result.add(item)
                    }
                }

                is MomentsPostStateData -> {
                    if (item.postId == postId) {
                        result.add(item)
                    }
                }
            }
        }
        return result
    }

    private fun previewMultiple(data: MomentsMultipleImagesData, index: Int) {
        val filter = adapter.models?.filterIsInstance<MomentsMultipleImagesData>()
            ?.filter { it.postId == data.postId }
        if (!filter.isNullOrEmpty()) {
            // The preview only includes successfully loaded images, so map the tapped position to the index in the filtered list
            var clickPosition = -1
            val images = ArrayList<MomentsImageData>()
            filter.forEach { multipleData ->
                multipleData.medias.forEachIndexed { subIndex, image ->
                    if (image.isLoadSuccess) {
                        if (multipleData === data && subIndex == index) clickPosition = images.size
                        images.add(image)
                    }
                }
            }
            // Don't open the preview if the tapped image failed to load, same as for a single image
            if (clickPosition < 0) return
            ImagePreviewManager.preview(
                activity, clickPosition, false, MomentsUtils.toImagePreview(images)
            )
        }
    }

    fun addReply(reply: MomentsRealReplyData) {
        MomentsUtils.addReply(adapter, reply, true) {}
    }

    fun addLike(data: MomentsRealLikeData) {
        MomentsUtils.addLike(adapter, data, user)
    }

    fun deleteLike(postId: String, authorPubkey: String, likeId: String) {
        MomentsUtils.deleteLike(adapter, postId, authorPubkey, likeId, user)
    }

    fun deleteReply(postId: String, replyId: String) {
        MomentsUtils.deleteReply(adapter, postId, replyId)
    }

    fun updatePostTime(view: View) {
        val t = view.findViewById<AppCompatTextView>(R.id.tv_moments_time)
        if (t != null) {
            t.text = TimeUtils.getMomentsPostTime(view.tag as Long)
        }
    }

    fun addHeader(header: MomentsSquareHeaderData) {
        if (adapter.headers.isEmpty()) {
            adapter.addHeader(header)
        } else {
            updateHeader(header)
        }
    }

    fun updateHeader(header: MomentsSquareHeaderData) {
        adapter.clearHeader()
        adapter.addHeader(header)
    }

    fun addOnBindViewHolders(listener: OnBindViewHolderListener) {
        adapter.onBindViewHolders.add(listener)
    }

    fun addPost(list: ArrayList<Any>) {
        val models = adapter.models
        val hasEmpty = models?.any { it is MomentsSquareEmptyData }
        if (models.isNullOrEmpty() || hasEmpty == true) {
            list.add(0, MomentsDivider("", 40))
            adapter.models = list
        } else {
            val hints = models.filterIsInstance<MomentsInteractiveHint>()
            if (hints.isEmpty()) {
                adapter.addModels(list, false, 1)
            } else {
                adapter.addModels(list, false, models.indexOf(hints.first()) + 1)
            }
        }
    }

    fun updateSendingPost(postId: String) {
        val models = adapter.models
        if (!models.isNullOrEmpty()) {
            val find = models.find { it is MomentsPostStateData && it.postId == postId }
            if (find != null && find is MomentsPostStateData) {
                find.status = TaskStatus.FAILED.status
                adapter.notifyItemChanged(models.indexOf(find) + 1)
            }
        }
    }

    fun deletePost(postId: String, source: String?) {
        val models = adapter._data
        val deletePostIndexes = MomentsUtils.getDeletePostIndexes(models, postId)
        if (deletePostIndexes.isNotEmpty()) {
            deletePostIndexes.reversed().forEach { deleteIndex ->
                models?.removeAt(deleteIndex)
                adapter.notifyItemRemoved(deleteIndex + 1)
            }
            if (adapter.models?.any { it is MomentsUserData } == false && models?.any { it is MomentsSquareEmptyData } == false) {
                //All posts have been deleted
                val emptyContent = if (source == null) { //Moments square
                    getStr(R.string.moments_no_friends_posts_empty_state)
                } else {
                    if (source == user.pubkey) { //Your own Moments
                        getStr(R.string.moments_my_empty_try_first_moment)
                    } else {
                        ""
                    }
                }
                adapter.addModels(listOf(MomentsSquareEmptyData(emptyContent)))
            }
        }
    }

    fun addData(list: ArrayList<Any>, isSquare: Boolean, isOverPostLimit: (() -> Unit)) {
        val posts = adapter.models?.filterIsInstance<MomentsUserData>()
        if (isSquare && !posts.isNullOrEmpty() && posts.size >= Constant.SQUARE_MAX_POSTS_LIMIT) { //Max load limit exceeded
            isOverPostLimit()
            if (adapter.models?.filterIsInstance<MomentsNoData>()?.isEmpty() == true) {
                adapter.addModels(listOf(MomentsNoData("")))
            }
        } else {
            val noData = list.filterIsInstance<MomentsNoData>()
            if (noData.isNotEmpty()
                && adapter.models?.filterIsInstance<MomentsNoData>()?.isEmpty() == false
            ) {
                return
            }
            adapter.addModels(list)
        }
    }

    fun resetData(list: ArrayList<Any>) {
        adapter.models = list.toList()
        val interactiveHint = activity.momentsInteractiveHint
        if (interactiveHint != null) {
            addInteractiveHint(interactiveHint)
        }
    }

    fun loadPageCacheData(list: ArrayList<Any>, smoothPosition: Int?, isSmooth: Boolean) {
        resetData(list)
        if (smoothPosition != null && isSmooth) {
            if (smoothPosition >= 0 && smoothPosition < (adapter.models?.size ?: 0))
                try {
                    L.e("MomentsCache smoothPosition :$smoothPosition")
                    (recycler.layoutManager as? LinearLayoutManager)
                        ?.scrollToPositionWithOffset(smoothPosition, 0)
                } catch (e: Exception) {
                    L.e(e)
                }
        }
    }

    fun getAllData(): ArrayList<Any>? {
        return adapter.models as ArrayList<Any>?
    }

    fun getMomentsHeader(onResult: (LottieAnimationView?) -> Unit) {
        recycler.post { onResult(loadingView) }
    }

    fun addInteractiveHint(data: MomentsInteractiveHint) {
        removeInteractiveHint(null)
        adapter.addModels(listOf(data), false, 1)
    }

    fun removeInteractiveHint(activity: MomentsSquareActivity?) {
        val models = adapter._data
        val find = models?.find { it is MomentsInteractiveHint }
        if (find != null) {
            val indexOf = models.indexOf(find)
            models.removeAt(indexOf)
            adapter.notifyItemRemoved(indexOf + 1)
            activity?.clearInteractiveHint()
        }
    }

    private class PostStateRotation(
        val animator: ObjectAnimator
    ) {
        var shouldRun = false
    }

    private fun createPostStateRotation(view: View): PostStateRotation {
        val rotation = PostStateRotation(
            ObjectAnimator.ofFloat(view, "rotation", 0f, 360f).apply {
                duration = 1000
                repeatCount = ObjectAnimator.INFINITE
                interpolator = LinearInterpolator()
            }
        )
        view.tag = rotation
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                // A ViewHolder cached by RecyclerView doesn't trigger onBind when it comes back on screen, so restore the animation from the last bound state
                if (rotation.shouldRun && !rotation.animator.isRunning) {
                    rotation.animator.start()
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                rotation.animator.cancel()
            }
        })
        return rotation
    }

}
