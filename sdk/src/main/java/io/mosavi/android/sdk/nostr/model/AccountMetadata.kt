package io.mosavi.android.sdk.nostr.model

import com.squareup.moshi.Json
import java.io.Serializable

open class AccountMetadata(
    var name: String? = null,
    var about: String? = null,
    var picture: String? = null,
    var gender: String? = null,
    var location: String? = null,
    val deleted: Boolean = false,
    var website: String? = null,
    var banner: String? = null,
    @Json(name = "display_name") var displayName: String? = null,
) : Serializable {
    companion object {
        const val serialVersionUID = 0L
    }
}

enum class Gender {
    male,
    female
}
