package io.mosavi.android.sdk.model.vo

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class SelectConversationRoom(val id: String?, val type: Int) : Parcelable {

}