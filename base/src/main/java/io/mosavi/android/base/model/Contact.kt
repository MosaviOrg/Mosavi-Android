package io.mosavi.android.base.model

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

data class HeaderItem(
    val headerType: String,
    @StringRes val name: Int,
    @DrawableRes val icon: Int,
    val count: Int = 0,
) {

    companion object {
        const val SEARCH = "search"
        const val FRIEND = "friend"
        const val GROUP = "group"
        const val TAG = "tag"
        const val MENTION_ALL = "mention_all"
        const val CHANNEL = "channel"

        const val ALBUM = "album"
        const val CAMERA = "camera"
        const val CONTACT_CARD = "contact_card"
        const val VOICE_CALL = "voice_call"
        const val VIDEO_CALL = "video_call"
        const val GROUP_CALL = "group_call"
        const val FILE = "file"

        const val SELECT_CONTACT = "select_contact"
        const val SELECT_GROUP = "select_group"
        const val SELECT_CHANNEL = "select_channel"
    }
}

data class ProfileUser(
    val pubkey: String? = null,
    var name: String? = null,
    val avatar: Any? = null,
    val type: ProfileActionType
)

enum class ProfileActionType {
    USER,
    ADMIN_ADD,
    MINUS,
    SHARE,
    MEMBER_ADD
}



