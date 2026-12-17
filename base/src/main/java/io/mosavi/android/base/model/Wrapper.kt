package io.mosavi.android.base.model

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.mosavi.android.sdk.nostr.model.Filter

open class SelectWrapper<T>(
    open val data: T,
    var isSelected: Boolean = false,
    var selectEnable: Boolean = false,
) {

    fun selectToggle() {
        isSelected = !isSelected
    }

    fun selectEnableToggle() {
        selectEnable = !selectEnable
    }

}


class Divider(val start: Int) {

    companion object {
        const val DIVIDER_CONTACT = 1
        const val DIVIDER = 2
        const val DIVIDER_HOME_STICKY = 3
    }
}

class Footer(val text: String)

class EmptyItem(@StringRes val content: Int)

class StatusErrorItem(@DrawableRes val errorImageRes: Int, val content: String)

class GroupMessageFetch(
    val groupId: String,
    val genKeys: List<String>,
    val filter: Filter
)