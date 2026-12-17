package io.mosavi.android.moments.adapter

import android.text.method.LinkMovementMethod
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatTextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import coil.size.Size
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.TextUtils
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.invisible
import io.mosavi.android.base.util.momentsAnimLoad
import io.mosavi.android.base.util.setDetailsReply
import io.mosavi.android.base.util.visible
import io.mosavi.android.media_preview.ImagePreviewManager
import io.mosavi.android.moments.R
import io.mosavi.android.moments.databinding.RecyclerItemMomentsDetailsCommentBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsDetailsContentBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsDetailsLikesBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsDividerBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsMoreCommentBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsMultipleImageBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsOptionBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsUserBinding
import io.mosavi.android.moments.databinding.RecyclerItemMomentsVideoBinding
import io.mosavi.android.moments.databinding.RecyclerItemSingleImageBinding
import io.mosavi.android.moments.model.MomentsContentData
import io.mosavi.android.moments.model.MomentsDivider
import io.mosavi.android.moments.model.MomentsImageData
import io.mosavi.android.moments.model.MomentsLikesData
import io.mosavi.android.moments.model.MomentsMoreComment
import io.mosavi.android.moments.model.MomentsMultipleImagesData
import io.mosavi.android.moments.model.MomentsOptionData
import io.mosavi.android.moments.model.MomentsPostStateData
import io.mosavi.android.moments.model.MomentsRealLikeData
import io.mosavi.android.moments.model.MomentsRealReplyData
import io.mosavi.android.moments.model.MomentsUserData
import io.mosavi.android.moments.model.MomentsVideoData
import io.mosavi.android.moments.ui.moments.details.MomentsDetailsActivity
import io.mosavi.android.moments.util.MomentsUtils
import io.mosavi.android.moments.widget.MomentsContentWindowManager
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.util.NetworkUtils
import io.mosavi.android.sdk.util.TimeUtils
import com.hjq.toast.Toaster
import com.xiaojinzi.component.impl.Router
import java.lang.ref.WeakReference


class MomentsDetailsAdapter(
    private val recycler: RecyclerView,
    private val activity: MomentsDetailsActivity,
    private val user: User,
) {
    private val weakActivity = WeakReference<AppCompatActivity>(activity)
    private val adapter = recycler.linear().setup {
        addType<MomentsUserData>(R.layout.recycler_item_moments_user)
        addType<MomentsContentData>(R.layout.recycler_item_moments_details_content)
        addType<MomentsVideoData>(R.layout.recycler_item_moments_video)
        addType<MomentsImageData>(R.layout.recycler_item_single_image)
        addType<MomentsMultipleImagesData>(R.layout.recycler_item_moments_multiple_image)
        addType<MomentsOptionData>(R.layout.recycler_item_moments_option)
        addType<MomentsLikesData>(R.layout.recycler_item_moments_details_likes)
        addType<MomentsRealReplyData>(R.layout.recycler_item_moments_details_comment)
        addType<MomentsDivider>(R.layout.recycler_item_moments_divider)
        onBind {
            when (val m = getModel<Any>()) {
                is MomentsUserData -> {
                    val binding = getBinding<RecyclerItemMomentsUserBinding>()
                    binding.ivMomentsAvatar.avatar(null, m.avatar)
                    binding.tvMomentsName.text = m.name
                    binding.tvMomentsTime.text = TimeUtils.getYYYYMMDDHHmmByMs(m.createTime)
                }

                is MomentsContentData -> {
                    val binding = getBinding<RecyclerItemMomentsDetailsContentBinding>()
                    binding.tvMomentsDetailsContent.text =
                        MomentsUtils.getRichMessage(weakActivity, m.content)
                    binding.tvMomentsDetailsContent.movementMethod =
                        LinkMovementMethod.getInstance()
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

                is MomentsImageData -> {
                    val binding = getBinding<RecyclerItemSingleImageBinding>()
                    val url = if (m.thumbnail.isNullOrBlank()) m.url else m.thumbnail
                    binding.ivMomentsSingleImage.updateLayoutParams<ConstraintLayout.LayoutParams> {
                        this.width = m.width
                        this.height = m.height
                        val ratio = if (width > height) "h," else "w,"
                        dimensionRatio = (ratio)
                    }
                    binding.ivMomentsSingleImage.momentsAnimLoad(
                        url, Size(m.width, m.height), { ->
                            m.isLoadSuccess = true
                        }, {
                            m.isLoadSuccess = false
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

                is MomentsLikesData -> {
                    val binding = getBinding<RecyclerItemMomentsDetailsLikesBinding>()
                    val likeAdapter = MomentsLikeAdapter(binding.rvMomentsLikes, activity)
                    likeAdapter.addData(m.likes)
                    if (m.isHasComments) {
                        binding.likesDivider.visible()
                    } else {
                        binding.likesDivider.invisible()
                    }
                }

                is MomentsRealReplyData -> {
                    val binding = getBinding<RecyclerItemMomentsDetailsCommentBinding>()
                    if (m.isFirst) {
                        binding.ivMomentsDetailsReply.visible()
                    } else {
                        binding.ivMomentsDetailsReply.invisible()
                    }
                    binding.ivMomentsDetailsReplyAvatar.avatar(m.authorPubkey, m.authorAvatar)
                    binding.tvMomentsDetailsReplyName.text =
                        TextUtils.getMomentsName(m.authorName ?: "")
                    binding.tvMomentsDetailsReplyTime.text =
                        TimeUtils.getYYYYMMDDHHmmByMs(m.publishedAt)
                    binding.tvMomentsDetailsReplyContent.setDetailsReply(
                        m.content,
                        m.replyToName,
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
                            Router.with(activity).host(RouterMap.Contact.HOST)
                                .path(RouterMap.Contact.Profile.PATH)
                                .putString(
                                    RouterMap.Contact.Profile.Params.PUBKEY, m.replyToPubkey
                                ).forward()
                        }
                    )
                    binding.tvMomentsDetailsReplyContent.onEmptyClick = {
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
            }
        }

        onLongClick(R.id.tv_moments_details_content) {
            val m = getModel<MomentsContentData>()
            MomentsContentWindowManager.pop(
                activity,
                m.content,
                itemView.findViewById<AppCompatTextView>(R.id.tv_moments_details_content)
            )
        }
        onLongClick(R.id.tv_moments_details_reply_content) {
            val m = getModel<MomentsRealReplyData>()
            MomentsContentWindowManager.pop(
                activity,
                m.content,
                itemView.findViewById<AppCompatTextView>(R.id.tv_moments_details_reply_content),
                io.mosavi.android.resource.R.color.bg_color_component_active
            )
        }

        onClick(R.id.tv_moments_name, R.id.iv_moments_avatar) {
            val m = getModel<MomentsUserData>()
            Router.with(activity).host(RouterMap.Contact.HOST)
                .path(RouterMap.Contact.Profile.PATH)
                .putString(
                    RouterMap.Contact.Profile.Params.PUBKEY, m.pubkey
                ).forward()
        }
        onClick(R.id.ll_moments_comment) {
            val m = getModel<MomentsOptionData>()
            activity.showCommentInput(itemView, m.postId)
        }
        onClick(R.id.root_moments_details_comment) {
            val m = getModel<MomentsRealReplyData>()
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
        onClick(R.id.ll_moments_likes) {
            if (!NetworkUtils.checkNetworkConnected()) {
                Toaster.show(R.string.toast_network_error)
                return@onClick
            }
            val m = getModel<MomentsOptionData>()
            if (m.isLiked) {
                val likesData = adapter.models?.filterIsInstance<MomentsLikesData>()
                    ?.find { it.postId == m.postId }
                val find = likesData?.likes?.find { it.likeId == m.likeId }
                find?.let { likeData ->
                    activity.deleteLiked(likeData.authorPubkey, likeData.likeId)
                }
            } else {
                getBinding<RecyclerItemMomentsOptionBinding>().ivMomentsLike.playLikeAnimation()
                activity.addLiked(m.postId)
            }
        }
        onClick(R.id.tv_moments_details_reply_name, R.id.iv_moments_details_reply_avatar) {
            val m = getModel<MomentsRealReplyData>()
            Router.with(activity).host(RouterMap.Contact.HOST)
                .path(RouterMap.Contact.Profile.PATH)
                .putString(
                    RouterMap.Contact.Profile.Params.PUBKEY, m.authorPubkey
                ).forward()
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
                        if (!NetworkUtils.checkNetworkConnected()) {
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

    fun addLike(data: MomentsRealLikeData) {
        MomentsUtils.addLike(adapter, data, user)
    }

    fun addReply(reply: MomentsRealReplyData) {
        MomentsUtils.addReply(adapter, reply, false) {
            smoothToLast()
        }
    }

    fun deleteLike(postId: String, authorPubkey: String, likeId: String) {
        MomentsUtils.deleteLike(adapter, postId, authorPubkey, likeId, user)
    }

    fun deleteReply(postId: String, replyId: String) {
        MomentsUtils.deleteReply(adapter, postId, replyId)
    }

    fun resetData(data: List<Any>) {
        val models = adapter._data
        if (models.isNullOrEmpty()) {
            deepCopyResetData(data)
        } else {
            val originLikesData = models.filterIsInstance<MomentsLikesData>()
            val newLikesData = data.filterIsInstance<MomentsLikesData>()
            if (originLikesData.size != newLikesData.size) {
                deepCopyResetData(data)
                return
            } else {
                if (originLikesData.isNotEmpty()) {
                    val originLikes = originLikesData.first().likes
                    val newLikes = newLikesData.first().likes
                    val originLikeIds = originLikes.map { it.likeId }.toSet()
                    val newLikeIds = newLikes.map { it.likeId }.toSet()
                    val removed = originLikes.filter { it.likeId !in newLikeIds } //Refresh the page directly if cached data was deleted
                    val diffLikes = newLikes.filter { it.likeId !in originLikeIds }
                    if (diffLikes.isNotEmpty() || removed.isNotEmpty()) {//Refresh the page directly if cached likes differ from the API response
                        deepCopyResetData(data)
                        return
                    }
                }
            }
            val originReplies = models.filterIsInstance<MomentsRealReplyData>()
            val newReplies = data.filterIsInstance<MomentsRealReplyData>()
            val originReplyIds = originReplies.map { it.replyId }.toSet()
            val newReplyIds = newReplies.map { it.replyId }.toSet()
            val removed = originReplies.filter { it.replyId !in newReplyIds } //Refresh the page directly if cached data was deleted
            val diffReplies = newReplies.filter { it.replyId !in originReplyIds }
            if (removed.isNotEmpty()) {
                deepCopyResetData(data)
            } else {
                if (diffReplies.isNotEmpty())
                    adapter.addModels(diffReplies)
            }
        }
    }


    fun addData(data: List<MomentsRealReplyData>) {
        if (data.isEmpty())
            return
        val firstTime = data.first().publishedAt ?: 0L
        val models = adapter._data
        val correctTime =
            models?.filterIsInstance<MomentsRealReplyData>()
                ?.find { (it.publishedAt ?: 0L) > firstTime }
        if (correctTime == null) {
            val lastReply =
                models?.filterIsInstance<MomentsRealReplyData>()?.find { it.isLast }
            if (lastReply != null) {
                lastReply.isLast = false
                adapter.notifyItemChanged(models.indexOf(lastReply))
            }
            data.last().isLast = true
            adapter.addModels(data)
        } else {
            val ids1 = models.filterIsInstance<MomentsRealReplyData>().map { it.replyId }.toSet()
            val ids2 = data.map { it.replyId }.toSet()
            val commonIds = ids1.intersect(ids2) // Set of shared ids
            val hasSameId = commonIds.isNotEmpty()
            if (hasSameId) { //Duplicate comments
                data.last().isLast = true
                commonIds.reversed().forEach { replyId ->
                    val find = models.find { it is MomentsRealReplyData && it.replyId == replyId }
                    val indexOfRemove = models.indexOf(find)
                    models.remove(find)
                    adapter.notifyItemRemoved(indexOfRemove)
                }
                adapter.addModels(data, true, models.indexOf(correctTime))
            } else {
                adapter.addModels(data, true, models.indexOf(correctTime))
            }
        }
    }

    fun deepCopyResetData(data: List<Any>) {
        adapter.models = data.map {
            when (it) {
                is MomentsRealReplyData -> it.copy() // Assumes no complex references in inner fields
                is MomentsLikesData -> it.copy(
                    likes = ArrayList(it.likes.map { like -> like.copy() }) // Deep copy of the likes list
                )

                is MomentsOptionData -> it.copy()
                else -> it
            }
        }.toMutableList()
    }


    fun smoothToLast() {
        val models = adapter.models
        if (!models.isNullOrEmpty())
            recycler.scrollToPosition(models.size - 1)
    }

}
