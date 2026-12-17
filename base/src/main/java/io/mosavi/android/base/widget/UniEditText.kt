package io.mosavi.android.base.widget

import android.content.Context
import android.util.AttributeSet
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import io.mosavi.android.resource.R
import com.linkedin.android.spyglass.mentions.MentionSpanConfig
import com.linkedin.android.spyglass.ui.MentionsEditText


class UniEditText(
    context: Context,
    attrs: AttributeSet? = null,
) : MentionsEditText(
    context, attrs
) {

    init {
        setMentionSpanConfig(
            MentionSpanConfig.Builder()
                .setMentionTextColor(resources.getColor(R.color.text_color_primary))
                .setSelectedMentionTextBackgroundColor(resources.getColor(R.color.brand_7))
                .setSelectedMentionTextColor(resources.getColor(R.color.text_color_primary))
                .build()
        )
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val connection = super.onCreateInputConnection(outAttrs)
        outAttrs.imeOptions = outAttrs.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION.inv()
        outAttrs.imeOptions = outAttrs.imeOptions or EditorInfo.IME_ACTION_SEND
        return connection
    }
}