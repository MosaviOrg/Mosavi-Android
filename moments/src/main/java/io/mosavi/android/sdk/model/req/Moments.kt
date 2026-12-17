package io.mosavi.android.sdk.model.req

import android.os.Parcelable
import io.mosavi.android.sdk.nostr.model.Event
import kotlinx.parcelize.Parcelize

@Parcelize
class CreateMomentsReq(
    var event: Event,
    val remindPubkeys: List<String>? = emptyList(),
    val visibility: List<String>? = emptyList(),
) : Parcelable

data class MomentsFeedReq(
    val cursor: String? = null,
    val direction: String? = null,
    val limit: Int = 20,
    val targetPubkey: String? = null,
    val type: String? = null,
)

enum class FeedDirection(val direction: String) {
    NEXT("next"), FORWARD("forward")
}

data class UserMomentsPreviewReq(val targetPubkey: String)

data class MomentsRelationReq(
    val friendRelations: List<MomentsRelationship>,
    val blockRelations: List<MomentsRelationship>,
    val method: String
)

enum class RelationshipMethod(val method: String) {
    UPSERT("upsert"), DELETE("delete")
}

data class MomentsRelationship(val pubkey: String, val updatedAt: Long)

class MomentsSettingReq(
    var momentsBackgroundUrl: String? = null,
    val defaultFriendsViewScopeDays: Int? = null,
    val strangersCanViewLastTen: Boolean? = null,
)

data class InteractiveReq(
    val type: String? = null,
    val cursor: String? = null,
    val direction: String? = null,
    val limit: Int = 20
)

enum class InteractiveType(val type: String) {
    ALL("all"),
    NEW("new");
}