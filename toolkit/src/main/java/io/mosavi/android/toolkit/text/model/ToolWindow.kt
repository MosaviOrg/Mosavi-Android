package io.mosavi.android.toolkit.text.model

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

enum class ToolItem(@DrawableRes var icon: Int, @StringRes var title: Int) {
    COPY(
        io.mosavi.android.resource.R.drawable.ic_tool_pop_copy,
        io.mosavi.android.base.R.string.chat_message_menu_copy
    ),
    SHARE(
        io.mosavi.android.resource.R.drawable.ic_tool_pop_copy,
        io.mosavi.android.base.R.string.toast_copy_success
    ),
    SELECT_ALL(
        io.mosavi.android.resource.R.drawable.ic_tool_pop_copy,
        io.mosavi.android.base.R.string.chat_message_menu_select_all
    ),
    QUOTE(
        io.mosavi.android.resource.R.drawable.ic_tool_pop_copy,
        io.mosavi.android.base.R.string.chat_message_menu_quote
    ),
    DELETE(
        io.mosavi.android.resource.R.drawable.ic_tool_pop_copy,
        io.mosavi.android.base.R.string.chat_message_menu_delete
    ),
    RECALL(
        io.mosavi.android.resource.R.drawable.ic_tool_pop_copy,
        io.mosavi.android.base.R.string.chat_message_menu_recall
    )
}