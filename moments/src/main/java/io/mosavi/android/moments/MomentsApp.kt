package io.mosavi.android.moments

import android.app.Application
import io.mosavi.android.base.cache.MomentsCache
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.OnUserStateListener
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.eventbus.DeleteMomentsLike
import io.mosavi.android.base.model.eventbus.DeleteMomentsPost
import io.mosavi.android.base.model.eventbus.DeleteMomentsReply
import io.mosavi.android.base.model.eventbus.MomentsUnread
import io.mosavi.android.base.util.TextUtils
import io.mosavi.android.moments.data.Constant
import io.mosavi.android.moments.model.MomentsDivider
import io.mosavi.android.moments.model.MomentsLikesData
import io.mosavi.android.moments.model.MomentsMoreComment
import io.mosavi.android.moments.model.MomentsOptionData
import io.mosavi.android.moments.model.MomentsRealReplyData
import io.mosavi.android.moments.model.MomentsSquareEmptyData
import io.mosavi.android.moments.model.MomentsUserData
import io.mosavi.android.moments.ui.moments.square.MomentsSquareActivity
import io.mosavi.android.moments.util.MomentsUtils
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.dto.TaskType
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.net.ws.WsResultListener
import io.mosavi.android.sdk.nostr.data.WsResultManager
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.TasksRepo
import io.mosavi.android.sdk.repo.normal.callback.contactrelationship.ContactRelationshipOperateCallback
import io.mosavi.android.sdk.util.L
import com.xiaojinzi.component.anno.ModuleAppAnno
import com.xiaojinzi.component.application.IApplicationLifecycle
import java.util.UUID

@ModuleAppAnno
class MomentsApp : IApplicationLifecycle {


    private var wsResultListener: WsResultListener = object : WsResultListener {
        override fun onOpen() {
            L.d("open")
        }

        override fun onClosed() {
            L.d("close")
        }

        override fun onFailed(t: Throwable) {
            L.e(t)
        }

        override fun onMessage(message: String) {
            val parseMomentsWs = MomentsUtils.parseMomentsWs(message, true)
            parseMomentsWs.likes.forEach { likeData ->
                if (likeData.deletedAt == null) {
                    CoroutineEventBus.tryPost(likeData)
                } else {
                    CoroutineEventBus.tryPost(
                        DeleteMomentsLike(
                            likeData.postId, likeData.authorPubkey, likeData.likeId
                        )
                    )
                }
            }
            parseMomentsWs.replies.forEach { replyData ->
                if (replyData.deletedAt == null) {
                    CoroutineEventBus.tryPost(replyData)
                } else {
                    CoroutineEventBus.tryPost(
                        DeleteMomentsReply(
                            replyData.postId ?: "", replyData.authorPubkey, replyData.replyId
                        )
                    )
                }
            }
            parseMomentsWs.posts.forEach { postData ->
                if (postData.deletedAt != null) {
                    CoroutineEventBus.tryPost(DeleteMomentsPost(postData.postId))
                }
            }

            val currentActivity = MossSDK.getCurrentActivity()
            val leaveSquareTime = MomentsCache.leaveSquareTime
            if (currentActivity != null && currentActivity !is MomentsSquareActivity //The current page isn't the Moments square
                && leaveSquareTime > 0
                && MomentsUtils.isInSquareCacheDuration(
                    System.currentTimeMillis(), leaveSquareTime
                )
            ) { //There is a square cache and it is within 3 minutes
                MomentsCache.getSquarePageCache { cacheList ->
                    try {
                        val currentUser = UserManager.getCurrentUserProfile()
                        if (!cacheList.isNullOrEmpty()) { //Cache is not empty
                            parseMomentsWs.likes.forEach { likeData ->
                                if (likeData.deletedAt == null) { //New like
                                    val likesData = cacheList.filterIsInstance<MomentsLikesData>()
                                        .find { it.postId == likeData.postId }
                                    if (likesData == null || !likesData.likes.any { it.likeId == likeData.likeId || it.authorPubkey == likeData.authorPubkey }) {//This like isn't included yet
                                        val optionData =
                                            cacheList.filterIsInstance<MomentsOptionData>()
                                                .find { it.postId == likeData.postId }
                                        if (optionData != null) { //Hasn't liked this post
                                            val optionIndex = cacheList.indexOf(optionData)
                                            if (likeData.authorPubkey == currentUser?.pubkey) { //It's you, so update the like UI
                                                optionData.isLiked = true
                                                optionData.likeId = likeData.likeId
                                            }
                                            if (likesData == null) { //Nobody has liked this post yet
                                                val hasReply =
                                                    cacheList.any { it is MomentsRealReplyData && it.postId == likeData.postId }
                                                if (hasReply) { //Having comments means a divider was already added below the option
                                                    cacheList.add(
                                                        optionIndex + 2,
                                                        MomentsLikesData(
                                                            likeData.postId,
                                                            arrayListOf(likeData),
                                                            1,
                                                            hasReply
                                                        )
                                                    )
                                                } else { //No comments means there is no divider below the option
                                                    cacheList.addAll(
                                                        optionIndex + 1,
                                                        listOf(
                                                            MomentsDivider(
                                                                likeData.postId, 10
                                                            ), MomentsLikesData(
                                                                likeData.postId,
                                                                arrayListOf(likeData),
                                                                1,
                                                                hasReply
                                                            )
                                                        )
                                                    )
                                                }
                                            } else { //Add a like to existing like info
                                                likesData.likesCount = likesData.likesCount + 1
                                                likesData.likes.add(likeData)
                                            }
                                        }
                                    }
                                } else { //Remove like
                                    val likesResult = cacheList.filterIsInstance<MomentsLikesData>()
                                        .find { it.postId == likeData.postId }
                                    if (likesResult != null) { //Someone has liked this post
                                        val likes = likesResult.likes
                                        if (likes.removeIf { it.likeId == likeData.likeId }) {
                                            if (likeData.authorPubkey == currentUser?.pubkey) { //It's you, so update the like UI
                                                val optionData =
                                                    cacheList.filterIsInstance<MomentsOptionData>()
                                                        .find { it.postId == likeData.postId }
                                                optionData?.likeId = ""
                                                if (optionData != null && optionData.isLiked) {
                                                    optionData.isLiked = false
                                                }
                                            }
                                            val index = cacheList.indexOf(likesResult)
                                            likesResult.likesCount = likesResult.likesCount - 1
                                            if (likes.isEmpty()) {
                                                cacheList.removeAt(index)
                                                val hasReplies =
                                                    cacheList.filterIsInstance<MomentsRealReplyData>()
                                                        .any { it.postId == likeData.postId }
                                                if (!hasReplies) { //Neither likes nor comments
                                                    val optionData =
                                                        cacheList.filterIsInstance<MomentsOptionData>()
                                                            .find { it.postId == likeData.postId }
                                                    if (optionData != null) { //To remove the previously added divider
                                                        val optionNextIndex =
                                                            cacheList.indexOf(optionData) + 1
                                                        val optionNext = cacheList[optionNextIndex]
                                                        if (optionNext is MomentsDivider && optionNext.divider == 10) {
                                                            cacheList.removeAt(optionNextIndex)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            parseMomentsWs.replies.forEach { replyData ->
                                val isHave = cacheList.filterIsInstance<MomentsRealReplyData>()
                                    .any { it.replyId == replyData.replyId }
                                if (replyData.deletedAt == null) { //New comment
                                    if (!isHave) { //Handle it only if the comment doesn't exist yet
                                        val moreComments =
                                            cacheList.any { it is MomentsMoreComment && it.postId == replyData.postId }
                                        if (!moreComments) {//Display limit not reached
                                            replyData.authorName =
                                                TextUtils.getMomentsName(replyData.authorName)
                                            replyData.replyToName =
                                                TextUtils.getMomentsName(replyData.replyToName)
                                            val realReplyData = MomentsUtils.getRealReplyContent(
                                                replyData,
                                                getStr(R.string.moments_detail_page_title)
                                            )
                                            cacheList.filterIsInstance<MomentsRealReplyData>()
                                                .filter { it.postId == replyData.postId }
                                                .let { list ->
                                                    if (list.isNotEmpty()) {
                                                        val last = list.last()
                                                        val indexOf = cacheList.indexOf(last)
                                                        if (list.size >= Constant.SQUARE_MAX_COMMENTS) {
                                                            cacheList.add(
                                                                indexOf + 1, MomentsMoreComment(
                                                                    replyData.postId ?: "",
                                                                    getStr(R.string.moments_feed_post_comment_view_more)
                                                                )
                                                            )
                                                        } else {
                                                            cacheList.add(
                                                                indexOf + 1,
                                                                realReplyData
                                                            )
                                                        }
                                                    } else { //This post has no comments yet
                                                        val likes =
                                                            cacheList.filterIsInstance<MomentsLikesData>()
                                                                .find { it.postId == replyData.postId }
                                                        if (likes == null) { //No likes
                                                            val option =
                                                                cacheList.find { it is MomentsOptionData && it.postId == replyData.postId }
                                                            if (option != null) {
                                                                val indexOf =
                                                                    cacheList.indexOf(option)
                                                                cacheList.addAll(
                                                                    indexOf + 1,
                                                                    listOf(
                                                                        MomentsDivider(
                                                                            replyData.postId ?: "",
                                                                            10
                                                                        ), realReplyData
                                                                    ),
                                                                )
                                                            }
                                                        } else {
                                                            likes.isHasComments = true
                                                            val indexOf = cacheList.indexOf(likes)
                                                            cacheList.add(
                                                                indexOf + 1,
                                                                realReplyData
                                                            )
                                                        }
                                                    }
                                                }
                                        }
                                    }
                                } else { //Delete comment
                                    if (isHave) {
                                        val replyData =
                                            cacheList.filterIsInstance<MomentsRealReplyData>()
                                                .find { it.postId == replyData.postId && it.replyId == replyData.replyId }
                                        if (replyData != null) {
                                            val index = cacheList.indexOf(replyData)
                                            cacheList.removeAt(index)
                                            val hasReplies =
                                                cacheList.filterIsInstance<MomentsRealReplyData>()
                                                    .any { it.postId == replyData.postId }
                                            if (!hasReplies) { //No other comments on this post after deleting this one
                                                val likesData =
                                                    cacheList.filterIsInstance<MomentsLikesData>()
                                                        .find { it.postId == replyData.postId }
                                                if (likesData != null) {
                                                    likesData.isHasComments = false
                                                } else { //Neither likes nor comments
                                                    val optionData =
                                                        cacheList.filterIsInstance<MomentsOptionData>()
                                                            .find { it.postId == replyData.postId }
                                                    if (optionData != null) { //To remove the previously added divider
                                                        val optionNextIndex =
                                                            cacheList.indexOf(optionData) + 1
                                                        val optionNext = cacheList[optionNextIndex]
                                                        if (optionNext is MomentsDivider && optionNext.divider == 10) {
                                                            cacheList.removeAt(optionNextIndex)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            parseMomentsWs.posts.forEach { postData ->
                                val deletePostIndexes =
                                    MomentsUtils.getDeletePostIndexes(
                                        cacheList.toMutableList(), postData.postId
                                    )
                                if (deletePostIndexes.isNotEmpty()) {
                                    deletePostIndexes.reversed().forEach { deleteIndex ->
                                        cacheList.removeAt(deleteIndex)
                                    }
                                    if (!cacheList.any { it is MomentsUserData } && !cacheList.any { it is MomentsSquareEmptyData }) {
                                        //All posts have been deleted
                                        val emptyContent =
                                            getStr(R.string.moments_no_friends_posts_empty_state)
                                        cacheList.add(MomentsSquareEmptyData(emptyContent))
                                    }
                                }
                            }
                            MomentsCache.writeSquarePageCache(cacheList)
                        }
                    } catch (e: Exception) {
                        L.e(e)
                    }
                }
            }
        }
    }

    override fun onCreate(app: Application) {
        UserManager.addOnUserStateListener(object : OnUserStateListener {
            override fun onLogin(user: User) {
                MomentsUtils.notifyUnreadHint()
            }

            override fun onLogout(user: User) {
                Constant.unread = MomentsUnread(0)
                CoroutineEventBus.tryPostSticky(Constant.unread)
                MomentsCache.clearMomentsSoftCache()
            }
        })
        WsResultManager.addListener(wsResultListener)
        UserManager.getCurrentUserProfile()?.pubkey?.let {
            TasksRepo.instance.updateAllFailedStatus(TaskType.MOMENTS_POST)
        }
        ContactRelationshipRepo.instance.observer.addObserver(UUID.randomUUID().toString(), object :
            ContactRelationshipOperateCallback {
            override fun onCreate(data: ContactRelationship) {
                MomentsCache.clearCache()
            }

            override fun onUpdate(data: ContactRelationship) {
                MomentsCache.clearCache()
            }

            override fun onDelete(data: ContactRelationship) {
            }
        })
    }

    override fun onDestroy() {
        WsResultManager.removeListener(wsResultListener)
    }

}