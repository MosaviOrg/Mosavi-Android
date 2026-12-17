package io.mosavi.android.base.model.eventbus

data class DeleteMomentsMedia(val position: Int)

data class DeleteMomentsPost(val postId: String)

data class RequestDeleteMomentsReply(
    val postId: String,
    val authorPubkey: String,
    val interactionId: String
)

data class DeleteMomentsReply(val postId: String, val authorPubkey: String, val replyId: String)

data class DeleteMomentsLike(val postId: String, val authorPubkey: String, val likeId: String)

data class MomentsUnread(
    var unread: Int,
    var newPostPubkey: String? = null,
    var pubkey: String? = null
)