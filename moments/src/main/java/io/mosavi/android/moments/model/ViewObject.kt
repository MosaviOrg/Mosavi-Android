package io.mosavi.android.moments.model

import android.os.Parcelable
import io.mosavi.android.base.model.MomentsSquareHeaderData
import com.squareup.moshi.Json
import kotlinx.parcelize.Parcelize
import java.io.Serializable

/** Report request body; type is currently always "moment" and reportId is the post id */
data class SpamReportReq(val type: String, @Json(name = "report_id") val reportId: String)

data class MomentsSquareData(
    val momentsUserSetting: MomentsSquareHeaderData?,
    val postList: List<MomentsPostData>?,
)

class MomentsPostData(
    val authorPubkey: String,
    val content: String,
    val mediaList: List<MomentsMediaData>?,
    val likeList: List<MomentsLikeData>?,
    val likesCount: Int?,
    val replyList: List<MomentsReplyData>?,
    val repliesCount: Int?,
    val publishedAt: Long?,
    val deletedAt: Long? = null,
    var isSelfInvolved: Boolean? = null
) {
    lateinit var postId: String
}

data class MomentsSendingPostData(
    val content: String, val mediaList: List<MomentsMediaData>?
)


data class MomentsMediaData(
    val type: Int, val content: Any
)

data class MomentsImageData(
    val url: String,
    var width: Int,
    var height: Int,
    val thumbnail: String?,
    var isLoadSuccess: Boolean = false,
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }

    var postId: String? = null
}

data class MomentsVideoData(
    val url: String,
    var width: Int,
    var height: Int,
    val duration: Long,
    val thumbnail: String?,
    val cover: String? = null,
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }

    var postId: String? = null
}

data class MomentsReplyData(
    val replyId: String,
    val authorPubkey: String,
    val content: String,
    val replyToPubkey: String?,
    val mediaList: List<MomentsMediaData>?,
    val publishedAt: Long,
    val deletedAt: Long?,
)

data class MomentsInteractionsData(
    val postId: String,
    val replyId: String?,

    val likeId: String?,
    val authorPubkey: String,
    val replyToPubkey: String?,
    val content: String,
    val mediaList: List<MomentsMediaData>?,
    val publishedAt: Long
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }
}

data class MomentsUserData(
    val postId: String,
    val pubkey: String,
    val name: String,
    val avatar: String?,
    val createTime: Long
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }
}

data class MomentsContentData(
    val postId: String,
    val content: String,
    var isExpanded: Boolean = false,
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }

    var isNeedExpanded: Boolean? = null
}

data class MomentsMultipleImagesData(
    val medias: List<MomentsImageData>, var postId: String
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }
}

data class MomentsOptionData(
    val postId: String,
    var isLiked: Boolean,
    var authorPubkey: String,
    var likeId: String?,
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }
}

data class MomentsLikesData(
    val postId: String,
    val likes: ArrayList<MomentsRealLikeData>,
    var likesCount: Int,
    var isHasComments: Boolean
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }
}

data class MomentsLikeData(
    val likeId: String, val authorPubkey: String, val publishedAt: Long
)

data class MomentsRealLikeData(
    val likeId: String,
    val authorPubkey: String,
    var authorName: String?,
    var authorAvatar: String?,
    val publishedAt: Long?,
    val deletedAt: Long? = null,
    var isSelfInvolved: Boolean? = null
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }

    var postId: String = ""
}

data class MomentsRealReplyData(
    val replyId: String,
    val authorPubkey: String,
    var authorName: String?,
    var authorAvatar: String?,
    var content: String,
    val replyToPubkey: String?,
    var replyToName: String?,
    var replyToAvatar: String?,
    val publishedAt: Long?,
    val deletedAt: Long? = null,
    var isHasLikes: Boolean = false,
    var isFirst: Boolean = false,
    var isLast: Boolean = false,
    var isSelfInvolved: Boolean? = null,
    var postId: String? = null,
    var realContent: String? = null,
    var isWithMore: Boolean? = null
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }
}

data class MomentsMoreComment(
    val postId: String, val text: String
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }
}

data class MomentsDivider(
    val postId: String, val divider: Int
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }
}

data class MomentsPostStateData(
    val postId: String, var status: Int
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }
}

data class MomentsSquareEmptyData(
    val text: String
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }
}

data class MomentsNoData(
    val text: String
) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }
}

data class MomentsInteractiveHint(val avatar: String?, val count: Int) : Serializable {
    companion object {
        private const val serialVersionUID = 0L
    }
}

@Parcelize
data class MomentsDraft(val event: String) : Parcelable

data class InteractiveMoreItem(
    val content: Int
)

@Parcelize
data class InteractiveDraft(val content: String) : Parcelable

data class MomentsRepliesData(
    val postId: String,
    val hasMore: Boolean?,
    val nextCursor: String,
    var replyList: List<MomentsReplyData>?
)

data class EventSyncStatus(
    val eventId: String,
    var syncSuccess: Boolean,
    var nextEventId: String?,
    var uploadIds: MutableList<String> = mutableListOf()
)

class MomentsWsData() {
    var posts: MutableList<WsMomentsPostData> = mutableListOf()
    var replies: MutableList<MomentsRealReplyData> = mutableListOf()
    var likes: MutableList<MomentsRealLikeData> = mutableListOf()
}


data class WsMomentsPost(
    val type: String, val postId: String, val post: WsMomentsPostData
)

data class WsMomentsLike(
    val type: String, val postId: String, val like: MomentsRealLikeData, val post: WsMomentsPostData
)

data class WsMomentsReply(
    val type: String,
    val postId: String,
    val reply: MomentsRealReplyData,
    val post: WsMomentsPostData
)

data class MomentsInteractiveRes(
    val hasMore: Boolean?, val nextCursor: String, var list: List<MomentsInteractiveItem>?
)

data class MomentsInteractiveItem(
    val rootPost: InteractiveRootPost?,
    val replyPost: InteractiveReplyPost?,
    val likePost: InteractiveLikePost?,
)


/**
 * Like info (present when the interaction type is like)
 */
data class InteractiveLikePost(
    /**
     * Liker's public key
     */
    val authorPubkey: String,

    /**
     * Deletion time (13-digit timestamp, optional)
     */
    val deletedAt: Long? = null,

    /**
     * Like ID
     */
    val likeId: String,

    /**
     * Like time (13-digit timestamp)
     */
    val publishedAt: Long,
    var authorAvatar: String?,
    var authorName: String?,
)

/**
 * Empty object (when interacting directly with the root post)
 *
 * Parent post info (when replying to a reply)
 *
 * ReplyPost, a reply to a post (can be replied to further, forming a hierarchy)
 *
 * Reply info (present when the interaction type is reply)
 */
data class InteractiveParentPost(
    /**
     * Replier's public key
     */
    val authorPubkey: String? = null,

    /**
     * Reply text content
     */
    val content: String? = null,

    /**
     * Images in the reply (may be empty)
     */
    val mediaList: List<MediaItem>? = null,

    /**
     * Reply time
     */
    val publishedAt: Long? = null,

    /**
     * Reply post ID
     */
    val replyId: String? = null,

    /**
     * Author info of the replied-to post
     */
    val replyToPubkey: String? = null,

    var authorName: String? = null
)

/**
 * MediaItem, a media resource
 *
 * MediaItemImage, a media resource
 *
 * MediaItemVideo
 *
 * MediaItemAudioNull
 */
data class MediaItem(
    val content: ContentClass,

    /**
     * 1=image
     *
     * 2=video
     *
     * 3=audio
     */
    val type: Long
)

/**
 * ImageData, media resource details
 *
 * VideoData, media resource details
 *
 * AudioData, media resource details
 */
data class ContentClass(
    /**
     * Height of the image or video
     */
    val height: Long? = null,

    /**
     * Media resource URL
     */
    val url: String,

    /**
     * Width of the image or video
     */
    val width: Long? = null,

    /**
     * Video cover URL
     */
    val cover: String? = null,

    /**
     * Relative filePath of the chunked-upload thumbnail (empty for old data)
     */
    val thumbnail: String? = null,

    /**
     * Video duration, in milliseconds
     *
     * Resource duration, in milliseconds
     */
    val duration: Long? = null
)

/**
 * Parent post info (when replying to a reply)
 *
 * ReplyPost, a reply to a post (can be replied to further, forming a hierarchy)
 *
 * Reply info (present when the interaction type is reply)
 */
data class InteractiveReplyPost(
    /**
     * Replier's public key
     */
    val authorPubkey: String,

    /**
     * Reply text content
     */
    val content: String,

    /**
     * Images in the reply (may be empty)
     */
    val mediaList: List<MediaItem>?,

    /**
     * Reply time
     */
    val publishedAt: Long,

    /**
     * Reply post ID
     */
    val replyId: String,

    /**
     * Author info of the replied-to post
     */
    val replyToPubkey: String,

    var authorAvatar: String?,
    var authorName: String?,
    var replyToName: String?,
    var replyToAvatar: String?,

    val deletedAt: Long? = null
)

/**
 * Root post info
 *
 * RootPostInfo, root post info
 */
data class InteractiveRootPost(
    /**
     * Author's public key
     */
    val authorPubkey: String,

    /**
     * Post content
     */
    val content: String,

    /**
     * Media list
     */
    val mediaList: List<MediaItem>,

    /**
     * Post ID
     */
    val postId: String
)

class WsMomentsPostData(
    var postId: String,
    var authorPubkey: String?,
    val deletedAt: Long? = null,
    var isSelfInvolved: Boolean? = null,
    var content: String? = null,
    val mediaList: List<MomentsMediaData>? = null,
    val publishedAt: Long? = null
)