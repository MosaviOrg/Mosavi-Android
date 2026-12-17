package io.mosavi.android.base.crash

import android.os.Parcelable
import io.mosavi.android.base.R
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.account.User
import kotlinx.parcelize.IgnoredOnParcel
import kotlinx.parcelize.Parcelize


@Parcelize
data class SimpleUser(
    val name: String,
    val avatar: String,
    val pubkey: String,
    val isCurrentUser: Boolean,
    val description: String
): Parcelable {
    /** Loaded by the crash process from UserSecretStore, so private keys never travel through the Intent. */
    @IgnoredOnParcel
    var privateKey: String = ""
}

fun User.toSimpleUser(): SimpleUser {
    return SimpleUser(
        name = this.getShowName(),
        avatar = this.picture ?: "",
        pubkey = this.pubkey,
        isCurrentUser = isCurrent,
        description = if (isCurrent) {
            getStr( R.string.multi_account_logged_in)
        } else {
            ""
        }
    )
}
