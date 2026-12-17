package io.mosavi.android.moments.data

import io.mosavi.android.base.model.eventbus.MomentsUnread
import io.mosavi.android.sdk.util.RemoteConfigUtils

object Constant {
    //Max byte length of the main post text
    val HOST_CONTENT_LIMIT = RemoteConfigUtils.getMomentsConfig().maxBytesOfPostText

    //Max byte length of a comment
    val REPLY_CONTENT_LIMIT = RemoteConfigUtils.getMomentsConfig().maxBytesOfCommentText

    //Max number of posts being sent; beyond this no new post can be sent
    val HOST_PENDING_MAX_COUNT = RemoteConfigUtils.getMomentsConfig().limitOfLocalPosts

    //Max number of visible comments on the list page
    val SQUARE_MAX_COMMENTS = RemoteConfigUtils.getMomentsConfig().maxVisibleReplies

    //Max number of likes shown on the list page
    val SQUARE_MAX_LIKES = RemoteConfigUtils.getMomentsConfig().maxVisibleLikes

    //Moments square page cache duration, in milliseconds
    val SQUARE_PAGE_CACHE_DURATION = RemoteConfigUtils.getMomentsConfig().squarePageCacheDuration

    //Default max number of lines for Moments text on the list page
    val SQUARE_MAX_MOMENTS_CONTENT_LINES = RemoteConfigUtils.getMomentsConfig().maxNumberOfLines

    //Max number of lines for comment content on the list page
    val SQUARE_MAX_REPLY_LINES = RemoteConfigUtils.getMomentsConfig().maxNumberOfReplyLine

    //Max number of posts loaded on the list page
    val SQUARE_MAX_POSTS_LIMIT = RemoteConfigUtils.getMomentsConfig().maxNumberOfMomentsPost


    val squareMomentsDraft = HashMap<String, String>() //Comment drafts

    val squareMomentsPostCache = ArrayList<Any>() //Post cache

    var unread: MomentsUnread = MomentsUnread(0)

}