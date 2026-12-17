package io.mosavi.android.sdk.model.res

import com.squareup.moshi.Json


class TeamProfileInfo(
    @Json(name = "session_id") val sessionId: String,
    val type: Int,
    @Json(name = "created_at") val createdAt: Long,
    @Json(name = "updated_at") val updatedAt: Long,
    val info: List<TeamProfile>,
)

class TeamProfile(
    @Json(name = "avatar_url") val avatarUrl: String,
    val description: String,
    val lang: String,
    val name: String,
    @Json(name = "name_color") val nameColor: String
)

class TeamMessagesInfo(
    @Json(name = "session_id") val sessionId: String,
    val type: Int,
    val messages: List<TeamMessage>
)

class TeamMessage(
    val seq: String,
    @Json(name = "received_at") val receivedAt: Long,
    @Json(name = "deleted_at") val deletedAt: Long?,
    val event: TeamMessageEvent,
)

class TeamMessageEvent(
    val content: String,
    val lang: String,
    val title: String?,
    @Json(name = "message_type") val messageType: Int,
    @Json(name = "created_at") val createdAt: Long
)