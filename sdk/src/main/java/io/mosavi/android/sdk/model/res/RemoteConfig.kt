package io.mosavi.android.sdk.model.res

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ChatConfig(
    @Json(name = "max_bytes_of_msg_text") val maxBytesOfMsgText: Int = 16000,
    @Json(name = "max_mb_of_msg_image") val maxMbOfMsgImage: Int = 50,
    @Json(name = "max_mb_of_msg_video") val maxMbOfMsgVideo: Int = 50,
    @Json(name = "max_mb_of_msg_file") val maxMbOfMsgFile: Int = 50,
    @Json(name = "notification_content_limit") val notificationContentLimit: Int = 30,
    @Json(name = "max_folded_text_lines") val maxFoldedTextLines: Int = 10,
    @Json(name = "max_displayed_text_lines") val maxDisplayedTextLines: Int = 10,
    @Json(name = "media_compress_threshold") val mediaCompressThreshold: Int = 100,
    @Json(name = "max_number_of_shared_files") val maxNumberOfSharedFiles: Int = 9,
    @Json(name = "max_number_of_shared_chats") val maxNumberOfSharedChats: Int = 9,
    @Json(name = "delay_reedit_duration") val delayReeditDuration: Int = 180,
    @Json(name = "enable_bar_message_forward") val enableBarMessageForward: Boolean = false,
    @Json(name = "max_group_member_count") val maxGroupMemberCount: Int = 1000,
    @Json(name = "max_BAR_message_expired_time") val maxBarMessageExpiredTime: Long = 2592000,
    @Json(name = "team_msg_polling_frequency") val teamMsgPollingFrequency: Int = 10,
    @Json(name = "group_admin_max_count") val groupAdminMaxCount: Int = 3,
    @Json(name = "max_channel_member_count") val maxChannelMemberCount: Int = 1000,
    @Json(name = "channel_admin_max_count") val channelAdminMaxCount: Int = 10,
    @Json(name = "share_link_domains") val shareLinkDomains: List<String> = listOf(),
    @Json(name = "channel_select_member_max_count") val channelSelectMemberMaxCount: Int = 50
)

@JsonClass(generateAdapter = true)
data class CallConfig(
    @Json(name = "max_calling_member_count") val maxCallingMemberCount: Int = 15,
    @Json(name = "enable_new_call_version_tips") val enableNewCallVersionTips: Boolean = false
)

@JsonClass(generateAdapter = true)
data class MomentsConfig(
    @Json(name = "square_page_cache_duration") val squarePageCacheDuration: Int = 180,
    @Json(name = "max_mb_of_image") val maxMbOfImage: Int = 50,
    @Json(name = "max_mb_of_video") val maxMbOfVideo: Int = 50,
    @Json(name = "max_number_of_lines") val maxNumberOfLines: Int = 10,
    @Json(name = "max_bytes_of_post_text") val maxBytesOfPostText: Int = 16000,
    @Json(name = "limit_of_local_posts") val limitOfLocalPosts: Int = 5,
    @Json(name = "max_bytes_of_comment_text") val maxBytesOfCommentText: Int = 3000,
    @Json(name = "max_visible_replies") val maxVisibleReplies: Int = 10,
    @Json(name = "max_number_of_reply_line") val maxNumberOfReplyLine: Int = 4,
    @Json(name = "max_visible_likes") val maxVisibleLikes: Int = 20,
    @Json(name = "max_number_of_moments_post") val maxNumberOfMomentsPost: Int = 600
)

@JsonClass(generateAdapter = true)
data class AndroidAppConfig(
    @Json(name = "event_fetch_mode") val eventFetchMode: String = "api"
)

@JsonClass(generateAdapter = true)
data class AndroidCrashConfig(
    @Json(name = "crash_enabled") val crashEnabled: Boolean = true,
    @Json(name = "show_crash_activity_in_background") val showCrashActivityInBackground: Boolean = false
)

@JsonClass(generateAdapter = true)
data class AndroidLogConfig(
    @Json(name = "encrypt_log_enabled") val encryptLogEnabled: Boolean = true
)

/** Local default of [RegexConfig.forbiddenNamePattern]. */
private val DEFAULT_FORBIDDEN_NAME_PATTERNS =
    listOf("[mMмМμµ][ ._-]*[oO0оОοΟø][ ._-]*[sS5\$ѕЅ§][ ._-]*[aA4@аАαΑ][ ._-]*[vVνυ][ ._-]*[iI1lLіІιΙ|!]")

@JsonClass(generateAdapter = true)
data class RegexConfig(
    /**
     * Regexes that names (username, group name, channel name) must not match, as delivered by remote config;
     * when config is not fetched or lacks this field, falls back to [DEFAULT_FORBIDDEN_NAME_PATTERNS], which blocks "Mosavi"
     * including case, leet characters and Unicode homoglyph variants.
     * Letters may be separated by [ ._-]; use with the IGNORE_CASE flag.
     *
     * Payload example: { "forbidden_name_patterns": ["<regex>"] }
     */
    @Json(name = "forbidden_name_patterns")
    val forbiddenNamePattern: List<String> = DEFAULT_FORBIDDEN_NAME_PATTERNS

)

@JsonClass(generateAdapter = true)
data class UploadFileConfig(
    @Json(name = "upload_chunk_size") val uploadChunkSize: Int = 5,
    @Json(name = "upload_chunk_size_for_video") val uploadChunkSizeForVideo: Int = 1,
    @Json(name = "upload_concurrent_chunk_upload_per_file") val uploadConcurrentChunkUploadPerFile: Int = 5,
    @Json(name = "upload_chunk_concurrent_count") val uploadChunkConcurrentCount: Int = 1,
    @Json(name = "upload_normal_concurrent_count") val uploadNormalConcurrentCount: Int = 3
)






