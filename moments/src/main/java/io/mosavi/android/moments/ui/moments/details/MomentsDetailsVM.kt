package io.mosavi.android.moments.ui.moments.details

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.eventbus.DeleteMomentsLike
import io.mosavi.android.base.model.eventbus.DeleteMomentsReply
import io.mosavi.android.base.util.MediaUtil
import io.mosavi.android.base.util.ToasterExt
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.moments.R
import io.mosavi.android.moments.data.MomentsRepository
import io.mosavi.android.moments.manager.PublishMomentsManager
import io.mosavi.android.moments.model.MomentsContentData
import io.mosavi.android.moments.model.MomentsDivider
import io.mosavi.android.moments.model.MomentsImageData
import io.mosavi.android.moments.model.MomentsLikesData
import io.mosavi.android.moments.model.MomentsMultipleImagesData
import io.mosavi.android.moments.model.MomentsOptionData
import io.mosavi.android.moments.model.MomentsPostData
import io.mosavi.android.moments.model.MomentsRealLikeData
import io.mosavi.android.moments.model.MomentsRealReplyData
import io.mosavi.android.moments.model.MomentsReplyData
import io.mosavi.android.moments.model.MomentsUserData
import io.mosavi.android.moments.model.MomentsVideoData
import io.mosavi.android.moments.model.SpamReportReq
import io.mosavi.android.moments.util.MomentsUtils
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.req.FeedDirection
import io.mosavi.android.sdk.model.req.MomentsFeedReq
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.util.MoshiUtil
import io.mosavi.android.sdk.util.toJson
import com.hjq.toast.Toaster
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MomentsDetailsVM : BaseVM<Triple<Int, ArrayList<Any>, Boolean>>() {

    companion object {
        const val REFRESH_DETAILS = 1
        const val LOAD_MORE_DETAILS = 2
        const val DETAIL_ERROR_CODE = 778899
        private const val REPORT_TYPE_MOMENT = "moment"
    }

    fun load(postId: String?) {
        fetchMomentsDetail(postId ?: "")
    }

    fun fetchMomentsDetail(postId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            MomentsRepository.requestMomentsDetails(postId).catchApiHttpException {
                _uiSharedState.emit(UiState.Error(ApiError.convert(DETAIL_ERROR_CODE, "")))
            }.collect {
                _uiSharedState.emit(
                    UiState.Success(
                        Triple(
                            REFRESH_DETAILS,
                            convertDetailsData(it),
                            (it.replyList?.size ?: 0) < (it.repliesCount ?: 0)
                        )
                    )
                )
            }
        }
    }

    fun requestMomentsReplies(
        postId: String,
        cursor: String,
        direction: String = FeedDirection.NEXT.direction,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            MomentsRepository.requestMomentsReplies(
                postId,
                MomentsFeedReq(cursor, direction, type = "comment", limit = 100)
            ).catchApiHttpException {
            }.collect {
                val replyList = it.replyList
                if (replyList.isNullOrEmpty()) {
                    _uiSharedState.emit(
                        UiState.Success(
                            Triple(
                                LOAD_MORE_DETAILS,
                                arrayListOf(),
                                false
                            )
                        )
                    )
                } else {
                    _uiSharedState.emit(
                        UiState.Success(
                            Triple(
                                LOAD_MORE_DETAILS,
                                convertRepliesData(postId, replyList),
                                it.hasMore ?: true
                            )
                        )
                    )
                }
            }
        }
    }

    fun interactionsMomentsPost(
        activity: MomentsDetailsActivity,
        postId: String,
        kind: Int,
        replyContent: String? = null,
        replyId: String? = null,
        replyPubkey: String? = null,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            if (kind == Event.Kind.MOSS_MOMENTS_REPLY)
                _uiSharedState.emit(UiState.Loading())
            MomentsUtils.createMomentsReq(postId, kind, replyContent, replyId, replyPubkey)
                ?.let { req ->
                    if (kind == Event.Kind.MOSS_MOMENTS_LIKE) {
                        UserManager.getCurrentUserProfile()?.let { user ->
                            val likeData = MomentsRealLikeData(
                                req.event.id,
                                user.pubkey,
                                user.getShowName(),
                                user.picture,
                                req.event.createdAt,
                            ).apply {
                                this.postId = postId
                            }
                            CoroutineEventBus.tryPost(likeData)
                        }
                    }
                    MomentsRepository.interactionsMomentsPost(postId, replyId ?: "", req)
                        .catchApiHttpException {
                            if (kind == Event.Kind.MOSS_MOMENTS_REPLY) {
                                activity.dismissLoadingDialog()
                                Toaster.show(R.string.moments_detail_comment_not_sent)
                            } else {
                                Toaster.show(R.string.moments_detail_like_not_sent)
                            }
                        }.collect {
                            if (kind == Event.Kind.MOSS_MOMENTS_REPLY) {
                                Toaster.show(io.mosavi.android.sdk.model.getStr(R.string.moments_feed_post_comment_sent_toast))
                            }
                            CoroutineEventBus.tryPost(
                                MomentsUtils.convertInteractionsData(it).first()
                            )
                        }
                }
        }
    }

    fun submitSpamReport(postId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            MomentsRepository.submitSpamReport(SpamReportReq(REPORT_TYPE_MOMENT, postId))
                .catchApiHttpException {
                }.collect {
                    ToasterExt.done(R.string.post_report_success_toast)
                }
        }
    }

    fun deleteMomentsPost(postId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            PublishMomentsManager.deleteMomentsPost(postId, {}, {
                Toaster.show(R.string.toast_network_error)
            })
        }
    }

    fun deleteMomentsPostInteractions(
        postId: String,
        authorPubkey: String,
        interactionId: String,
        isLike: Boolean
    ) {
        if (isLike) {
            CoroutineEventBus.tryPost(
                DeleteMomentsLike(postId, authorPubkey, interactionId)
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            MomentsRepository.deleteMomentsPostInteractions(interactionId)
                .catchApiHttpException {
                    Toaster.show(R.string.toast_network_error)
                }.collect {
                    if (isLike) {
                        CoroutineEventBus.tryPost(
                            DeleteMomentsLike(postId, authorPubkey, interactionId)
                        )
                    } else {
                        CoroutineEventBus.tryPost(
                            DeleteMomentsReply(postId, authorPubkey, interactionId)
                        )
                    }
                }
        }
    }

    private suspend fun convertDetailsData(data: MomentsPostData): ArrayList<Any> {
        val result = ArrayList<Any>()
        data.let { post ->
            val postContactInfo = ContactRepo.instance.getUserMetadataWithContact(post.authorPubkey)
            result.add(
                MomentsUserData(
                    post.postId,
                    postContactInfo?.pubkey ?: post.authorPubkey,
                    if (postContactInfo?.getShowName()?.isNotEmpty() == true)
                        postContactInfo.getShowName() else EncodingUtils.pubkeyShortKey(post.authorPubkey),
                    postContactInfo?.picture,
                    post.publishedAt ?: 0
                )
            )
            if (post.content.isNotEmpty()) {
                result.add(
                    MomentsContentData(post.postId, post.content)
                )
            } else {
                result.add(MomentsDivider(post.postId, 10))
            }
            val imageList = post.mediaList?.filter { it.type == 1 }
            if (imageList?.size == 1) {
                val image = MoshiUtil.fromJson<MomentsImageData>(imageList.first().content.toJson())
                image?.let {
                    val mediaRatio =
                        MediaUtil.getMomentsMediaRatio(image.width, image.height, false)
                    result.add(
                        MomentsUtils.convertImageData(
                            image,
                            mediaRatio.first,
                            mediaRatio.second,
                            post.postId
                        )
                    )
                }
            } else {
                if (!imageList.isNullOrEmpty()) {
                    val chunked = imageList.chunked(3)
                    chunked.forEach { list ->
                        val medias = ArrayList<MomentsImageData>()
                        list.forEach { item ->
                            val image = MoshiUtil.fromJson<MomentsImageData>(item.content.toJson())
                            image?.let {
                                medias.add(
                                    MomentsUtils.convertImageData(
                                        image,
                                        MediaUtil.momentsImageFixedSize,
                                        MediaUtil.momentsImageFixedSize,
                                        post.postId
                                    )
                                )
                            }
                        }
                        if (medias.isNotEmpty()) {
                            result.add(MomentsMultipleImagesData(medias, post.postId))
                        }
                    }
                    result.add(MomentsDivider(post.postId, 5))
                }
            }

            val videoList = post.mediaList?.filter { it.type == 2 }
            if (!videoList.isNullOrEmpty()) {
                val video = MoshiUtil.fromJson<MomentsVideoData>(videoList.first().content.toJson())
                video?.let {
                    result.add(MomentsUtils.convertVideoData(video, post.postId))
                }
            }
            val likeList = post.likeList
            if (!likeList.isNullOrEmpty()) {
                val user = UserManager.getCurrentUserProfile()
                val find = likeList.find { it.authorPubkey == user?.pubkey }
                result.add(
                    MomentsOptionData(
                        post.postId,
                        find != null,
                        post.authorPubkey,
                        find?.likeId
                    )
                )
                result.add(MomentsDivider(post.postId, 10))
                val likes = ArrayList<MomentsRealLikeData>()
                likeList.forEach { likeData ->
                    val likeContactInfo =
                        ContactRepo.instance.getUserMetadataWithContact(likeData.authorPubkey)
                    likes.add(
                        MomentsRealLikeData(
                            likeData.likeId,
                            likeData.authorPubkey,
                            likeContactInfo?.getShowName() ?: "",
                            likeContactInfo?.picture ?: "",
                            likeData.publishedAt
                        ).apply {
                            postId = post.postId
                        }
                    )
                }
                if (likeList.size < (post.likesCount ?: 0)) { //Details likes need to show more
                    likes.add(
                        MomentsRealLikeData(
                            "more likes",
                            "",
                            "",
                            "",
                            ((post.likesCount ?: 0) - likeList.size).toLong()
                        ).apply {
                            postId = post.postId
                        })
                }
                result.add(
                    MomentsLikesData(
                        post.postId, likes, (post.likesCount ?: 0),
                        !post.replyList.isNullOrEmpty()
                    )
                )
            } else {
                result.add(MomentsOptionData(post.postId, false, post.authorPubkey, null))
            }
            post.replyList?.let { replies ->
                if (replies.isNotEmpty()) {
                    if (post.likeList.isNullOrEmpty())
                        result.add(MomentsDivider(post.postId, 10))
                    replies.forEachIndexed { index, reply ->
                        var authorName = ""
                        var authorAvatar = ""
                        if (reply.authorPubkey.isNotEmpty()) {
                            val authorContactInfo =
                                ContactRepo.instance.getUserMetadataWithContact(reply.authorPubkey)
                            authorName = if (authorContactInfo?.getShowName()?.isNotEmpty() == true)
                                authorContactInfo.getShowName() else EncodingUtils.pubkeyShortKey(
                                reply.replyToPubkey
                            )
                            authorAvatar = authorContactInfo?.picture ?: ""
                        }
                        var replyToName: String? = null
                        var replyToAvatar: String? = null
                        if (!reply.replyToPubkey.isNullOrEmpty()) {
                            val replyContactInfo =
                                ContactRepo.instance.getUserMetadataWithContact(reply.replyToPubkey)
                            replyToName = if (replyContactInfo?.getShowName()?.isNotEmpty() == true)
                                replyContactInfo.getShowName() else EncodingUtils.pubkeyShortKey(
                                reply.replyToPubkey
                            )
                            replyToAvatar = replyContactInfo?.picture ?: ""
                        }
                        val reply = MomentsRealReplyData(
                            reply.replyId,
                            reply.authorPubkey,
                            authorName,
                            authorAvatar,
                            reply.content,
                            reply.replyToPubkey,
                            replyToName,
                            replyToAvatar,
                            reply.publishedAt,
                            isHasLikes = !post.likeList.isNullOrEmpty(),
                            isFirst = index == 0,
                            isLast = replies.size - 1 == index
                        ).apply {
                            postId = post.postId
                        }
                        result.add(reply)
                    }
                }
            }
        }
        return result
    }

    private suspend fun convertRepliesData(
        postId: String,
        replies: List<MomentsReplyData>
    ): ArrayList<Any> {
        val result = ArrayList<Any>()
        replies.forEachIndexed { index, reply ->
            var authorName = ""
            var authorAvatar = ""
            if (reply.authorPubkey.isNotEmpty()) {
                val authorContactInfo =
                    ContactRepo.instance.getUserMetadataWithContact(reply.authorPubkey)
                authorName = if (authorContactInfo?.getShowName()?.isNotEmpty() == true)
                    authorContactInfo.getShowName() else EncodingUtils.pubkeyShortKey(
                    reply.replyToPubkey
                )
                authorAvatar = authorContactInfo?.picture ?: ""
            }
            var replyToName: String? = null
            var replyToAvatar: String? = null
            if (!reply.replyToPubkey.isNullOrEmpty()) {
                val replyContactInfo =
                    ContactRepo.instance.getUserMetadataWithContact(reply.replyToPubkey)
                replyToName = if (replyContactInfo?.getShowName()?.isNotEmpty() == true)
                    replyContactInfo.getShowName() else EncodingUtils.pubkeyShortKey(reply.replyToPubkey)
                replyToAvatar = replyContactInfo?.picture ?: ""
            }
            result.add(
                MomentsRealReplyData(
                    reply.replyId,
                    reply.authorPubkey,
                    authorName,
                    authorAvatar,
                    reply.content,
                    reply.replyToPubkey,
                    replyToName,
                    replyToAvatar,
                    reply.publishedAt,
                    isHasLikes = false,
                    isFirst = false,
                    isLast = false
                ).apply {
                    this.postId = postId
                }
            )
        }
        return result
    }
}