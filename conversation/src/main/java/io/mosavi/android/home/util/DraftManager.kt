package io.mosavi.android.home.util

import android.os.Parcelable
import io.mosavi.android.base.util.AbsDraftManager
import io.mosavi.android.home.model.Draft
import io.mosavi.android.home.model.UserNameMentionable
import io.mosavi.android.sdk.MossSDK
import com.linkedin.android.spyglass.mentions.MentionsEditable

object DraftManager : AbsDraftManager<Draft>() {

    fun save(
        roomId: String, content: CharSequence, quoteId: String?, mentions: List<UserNameMentionable>
    ) {
        modify { drafts ->
            if (content.isEmpty() && quoteId == null && mentions.isEmpty()) {
                drafts.removeIf { it.roomId == roomId }
            } else {
                // Overwrite on save: editing a draft must also refresh createdAt. The old in-place field update didn't update the timestamp when "editing an existing draft",
                // so writing a draft the first time moved the conversation to the top of the list but editing it didn't
                drafts.removeIf { it.roomId == roomId }
                drafts.add(
                    Draft(
                        roomId,
                        MossSDK.getTimestamp(),
                        if (content is MentionsEditable) content else MentionsEditable(content),
                        quoteId,
                        mentions
                    )
                )
            }
            return@modify drafts
        }
    }

    fun get(roomId: String?): Draft? {
        getRealDrafts().forEach {
            if (it.roomId == roomId) {
                return it
            }
        }
        return null
    }

    override fun getParcelableCreator(): Parcelable.Creator<Draft> {
        return Draft.CREATOR
    }

    override fun getDraftKey(): String {
        return "draft"
    }

}