package io.mosavi.android.call.model.req

import androidx.annotation.Keep
import com.squareup.moshi.JsonClass

@Keep
@JsonClass(generateAdapter = true)
internal data class CreateCallRequest(
    val conversationId: String,
    val chatType: Int,
    val isVideo: Boolean,
    val invitees: List<String>? = null,
)
