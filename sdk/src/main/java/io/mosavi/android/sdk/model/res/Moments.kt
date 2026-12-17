package io.mosavi.android.sdk.model.res

data class UserMomentsPreview(val mediaList: List<UserMomentsPreviewMedia>)

data class UserMomentsPreviewMedia(
    val type: Int, val content: UserMomentsPreviewMediaData
)

data class UserMomentsPreviewMediaData(
    val url: String,
    var width: Int,
    var height: Int,
    var duration: Long?,
    var thumbnail: String?,
    var cover: String?,
)
